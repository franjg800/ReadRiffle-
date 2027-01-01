package com.readriffle.app.data.synopsis

import com.readriffle.app.data.model.BookMeta
import com.readriffle.app.data.repository.LibraryRepository
import com.readriffle.app.platform.System
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Pone la sinopsis a cada libro sin que haya que pedirla: al añadirlo, al llegar de otro aparato y,
 * en los que ya estaban, al abrir la app. Primero la del EPUB y, si no trae, la de internet.
 */
class SynopsisFiller(
    private val repository: LibraryRepository,
    private val fetch: suspend (String, String, String?, String?) -> Synopsis? = SynopsisClient::fetch
) {
    enum class Result { FOUND, NOT_FOUND, OFFLINE }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val bookMutex = Mutex()
    private val sweepMutex = Mutex()

    /** Un libro recién añadido. */
    fun fillAsync(bookId: String) {
        scope.launch { runCatching { fill(bookId) } }
    }

    /** Repasa la biblioteca entera, despacio para no saturar las webs. Sin conexión, lo deja para otro día. */
    fun fillMissingAsync() {
        scope.launch {
            if (!sweepMutex.tryLock()) return@launch
            try {
                // Se vuelve a mirar la biblioteca en cada vuelta: al sincronizar pueden llegar libros nuevos.
                val tried = mutableSetOf<String>()
                while (true) {
                    val book = repository.loadLibrary().firstOrNull { it.id !in tried && needsSearch(it) } ?: break
                    tried += book.id
                    if (runCatching { fill(book.id) }.getOrNull() == Result.OFFLINE) break
                    if (repository.loadLibrary().find { it.id == book.id }?.synopsisSource != SynopsisText.SOURCE_EPUB) delay(PAUSE_MILLIS)
                }
            } finally {
                sweepMutex.unlock()
            }
        }
    }

    /** [force] = buscar otra vez aunque se haya buscado hace poco. */
    suspend fun fill(bookId: String, force: Boolean = false): Result = bookMutex.withLock {
        val book = repository.loadLibrary().find { it.id == bookId } ?: return@withLock Result.NOT_FOUND
        if (book.synopsis != null) return@withLock Result.FOUND
        if (!force && !needsSearch(book)) return@withLock Result.NOT_FOUND
        val info = repository.epubInfo(book)
        val found = info.synopsis?.let { Synopsis(it, SynopsisText.SOURCE_EPUB) } ?: try {
            fetch(book.title, book.author, repository.isbnFor(book), info.language)
        } catch (e: SynopsisOfflineException) {
            return@withLock Result.OFFLINE
        }
        repository.setSynopsis(book, found?.text, found?.source)
        if (found != null) Result.FOUND else Result.NOT_FOUND
    }

    companion object {
        private const val RETRY_MILLIS = 14L * 86_400_000L
        private const val PAUSE_MILLIS = 3_500L

        internal fun needsSearch(book: BookMeta, now: Long = System.currentTimeMillis()): Boolean =
            book.synopsis == null && now - book.synopsisCheckedAtMillis > RETRY_MILLIS
    }
}
