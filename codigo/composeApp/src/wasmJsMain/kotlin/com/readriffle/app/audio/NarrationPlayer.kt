package com.readriffle.app.audio

import com.readriffle.app.R
import com.readriffle.app.data.model.Book
import com.readriffle.app.data.model.BookMeta
import com.readriffle.app.data.preferences.UserPreferencesRepository
import com.readriffle.app.data.repository.LibraryRepository
import com.readriffle.app.data.tokenizer.WordTokenizer
import com.readriffle.app.data.tts.NarrationVoiceOption
import com.readriffle.app.data.tts.SpeechChunk
import com.readriffle.app.data.tts.SpeechChunker
import com.readriffle.app.platform.jsTtsCancel
import com.readriffle.app.platform.jsTtsOnVoices
import com.readriffle.app.platform.jsTtsSpeak
import com.readriffle.app.platform.jsTtsUnlock
import com.readriffle.app.platform.jsTtsVoices
import androidx.compose.ui.res.appString
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Lo que pinta la pantalla del reproductor (mismos datos que en Android). */
data class NarrationUiState(
    val bookId: String,
    val bookTitle: String = "",
    val author: String = "",
    val coverPath: String? = null,
    val chapterIndex: Int = 0,
    val chapterTitle: String = "",
    val totalChapters: Int = 0,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = true,
    val speechRate: Float = 1f,
    val chapterProgressFraction: Float = 0f,
    val elapsedSeconds: Int = 0,
    val totalSeconds: Int = 0,
    val availableVoices: List<NarrationVoiceOption> = emptyList(),
    val selectedVoiceId: String = ""
)

data class NarrationVoices(val options: List<NarrationVoiceOption> = emptyList(), val selectedId: String = "")

/**
 * Narración del libro por voz en la web: hace lo que NarrationService en Android, pero con las
 * voces del navegador (`speechSynthesis`), que son las del propio iPhone u ordenador y gratis.
 * El capítulo se trocea con [SpeechChunker] usando los mismos índices de palabra que RSVP, así que
 * la posición se guarda y se sincroniza igual que en los otros modos.
 *
 * Diferencia obligada: una web no tiene servicio en segundo plano ni controles en la pantalla de
 * bloqueo, así que solo suena con Book Room abierta.
 */
class NarrationPlayer(
    private val libraryRepository: LibraryRepository,
    private val preferences: UserPreferencesRepository
) {
    private val scope = MainScope()
    private var loadJob: Job? = null

    private val _state = MutableStateFlow<NarrationUiState?>(null)
    val state: StateFlow<NarrationUiState?> = _state.asStateFlow()
    private val _voices = MutableStateFlow(NarrationVoices())
    val voices: StateFlow<NarrationVoices> = _voices.asStateFlow()

    private var meta: BookMeta? = null
    private var book: Book? = null
    /** Palabras de cada capítulo, para guardar el progreso sobre el libro entero. */
    private var chapterWordCounts: List<Int> = emptyList()
    private var chapterIndex = 0
    private var chunks: List<SpeechChunk> = emptyList()
    private var chunkIndex = 0
    private var wantsToPlay = false
    private var speechRate = 1f
    private var savedVoiceId = ""

    /** Palabra (índice de capítulo) que se está oyendo ahora mismo. */
    private var currentWord = 0
    /** Cada `speak` lleva un número: los avisos de uno ya cancelado se ignoran. */
    private var utterance = 0

    private val chapterWords: Int get() = chapterWordCounts.getOrElse(chapterIndex) { 0 }

    init {
        scope.launch {
            savedVoiceId = runCatching { preferences.preferencesFlow.first().narrationVoiceId }.getOrDefault("")
            jsTtsOnVoices { refreshVoices() }
            refreshVoices()
        }
    }

    /** Hasta tres voces en español, primero las del propio aparato (la primera es la de serie). */
    private fun refreshVoices() {
        val ids = jsTtsVoices(MAX_VOICE_OPTIONS).split('\n').filter { it.isNotEmpty() }
        val options = ids.mapIndexed { i, id ->
            NarrationVoiceOption(id, if (i == 0) appString(R.string.player_voice_default) else appString(R.string.player_voice_alt, i + 1))
        }
        _voices.value = NarrationVoices(options, savedVoiceId.takeIf { it in ids } ?: ids.firstOrNull().orEmpty())
        publish()
    }

    /** Safari exige que la primera voz se pida dentro de un toque: se llama en el propio botón. */
    fun unlock() = jsTtsUnlock()

    /** Empieza o reanuda el libro desde la última posición guardada (en cualquier modo de lectura). */
    fun start(bookId: String) {
        wantsToPlay = true
        loadJob?.cancel()
        if (meta?.id != bookId) { jsTtsCancel(); utterance++; _state.value = NarrationUiState(bookId, speechRate = speechRate) }
        loadJob = scope.launch {
            if (meta?.id != bookId || book == null) {
                val before = libraryRepository.loadLibrary().find { it.id == bookId } ?: return@launch
                val loaded = libraryRepository.loadBookContent(before)
                book = loaded
                chapterWordCounts = loaded.chapters.map { WordTokenizer.tokenize(it.text).size }
            }
            // Se vuelve a leer: cargar el libro puede haber trasladado la posición guardada.
            val fresh = libraryRepository.loadLibrary().find { it.id == bookId } ?: return@launch
            meta = fresh
            val last = (chapterWordCounts.size - 1).coerceAtLeast(0)
            prepareChapter(fresh.lastChapterIndex.coerceIn(0, last), fresh.lastWordIndex)
            if (wantsToPlay) speak() else publish(playing = false)
        }
    }

    fun pause() {
        val hadBook = _state.value?.isPlaying == true
        wantsToPlay = false
        utterance++
        jsTtsCancel()
        publish(playing = false)
        if (hadBook) persist()
    }

    fun skipNext() = skipChapter(+1)
    fun skipPrevious() = skipChapter(-1)

    fun setSpeed(rate: Float) {
        speechRate = rate.coerceIn(0.5f, 2f)
        if (wantsToPlay && book != null) speak() else publish()
    }

    fun seekToFraction(fraction: Float) = seekToWord((fraction.coerceIn(0f, 1f) * chapterWords).roundToInt())

    /** El navegador no dice la posición real del audio: se estima con la velocidad de la voz. */
    fun skipSeconds(seconds: Int) = seekToWord((currentWord + WORDS_PER_SECOND_AT_1X * speechRate * seconds).roundToInt())

    fun setVoice(voiceId: String) {
        if (voiceId == _voices.value.selectedId) return
        savedVoiceId = voiceId
        _voices.update { it.copy(selectedId = voiceId) }
        scope.launch { runCatching { preferences.setNarrationVoiceId(voiceId) } }
        if (wantsToPlay && book != null) speak() else publish()
    }

    private fun prepareChapter(index: Int, fromWord: Int) {
        val chapter = book?.chapters?.getOrNull(index) ?: return
        chapterIndex = index
        chunks = SpeechChunker.chunk(WordTokenizer.tokenize(chapter.text))
        currentWord = fromWord.coerceIn(0, (chapterWords - 1).coerceAtLeast(0))
        chunkIndex = chunks.indexOfLast { it.startWordIndex <= currentWord }.coerceAtLeast(0)
    }

    private fun skipChapter(direction: Int) {
        val target = (chapterIndex + direction).coerceIn(0, (chapterWordCounts.size - 1).coerceAtLeast(0))
        if (book == null || target == chapterIndex) return
        prepareChapter(target, 0)
        persist()
        if (wantsToPlay) speak() else publish()
    }

    private fun seekToWord(word: Int) {
        if (book == null || chapterWords <= 0) return
        currentWord = word.coerceIn(0, chapterWords - 1)
        chunkIndex = chunks.indexOfLast { it.startWordIndex <= currentWord }.coerceAtLeast(0)
        persist()
        if (wantsToPlay) speak() else publish()
    }

    /** Lee desde [currentWord] hasta el final del fragmento actual y encadena con el siguiente. */
    private fun speak() {
        val chunk = chunks.getOrNull(chunkIndex)
        if (chunk == null) { nextChapter(); return }
        val words = chunk.text.split(' ')
        val offset = (currentWord - chunk.startWordIndex).coerceIn(0, words.size - 1)
        val firstWord = chunk.startWordIndex + offset
        val spoken = words.subList(offset, words.size)
        currentWord = firstWord
        val id = ++utterance
        var charAt = 0
        val starts = IntArray(spoken.size) { i -> charAt.also { charAt += spoken[i].length + 1 } }
        jsTtsSpeak(
            spoken.joinToString(" "), speechRate.toDouble(), _voices.value.selectedId,
            { charIndex ->
                if (id == utterance) {
                    currentWord = firstWord + starts.indexOfLast { it <= charIndex }.coerceAtLeast(0)
                    publish()
                }
            },
            { ok -> if (id == utterance) onChunkDone(ok) }
        )
        publish(playing = true)
    }

    private fun onChunkDone(ok: Boolean) {
        if (!wantsToPlay) return
        // Si el navegador no ha dejado hablar (o se ha cortado la voz), queda en pausa en su sitio.
        if (!ok) { wantsToPlay = false; publish(playing = false); persist(); return }
        chunkIndex++
        chunks.getOrNull(chunkIndex)?.let { currentWord = it.startWordIndex }
        persist()
        speak()
    }

    private fun nextChapter() {
        if (chapterIndex < chapterWordCounts.size - 1) {
            prepareChapter(chapterIndex + 1, 0)
            persist()
            speak()
        } else {
            wantsToPlay = false
            publish(playing = false)
            persist()
        }
    }

    private fun persist() {
        val id = meta?.id ?: return
        val total = chapterWordCounts.sum().coerceAtLeast(1)
        val overall = (chapterWordCounts.take(chapterIndex).sum() + currentWord).toFloat() / total
        runCatching { libraryRepository.updateProgressNow(id, chapterIndex, currentWord, overall) }
    }

    private fun publish(playing: Boolean = _state.value?.isPlaying ?: false) {
        val m = meta ?: return
        val b = book ?: return
        if (_state.value?.bookId != m.id) return
        val wordsPerSecond = WORDS_PER_SECOND_AT_1X * speechRate
        _state.value = NarrationUiState(
            bookId = m.id, bookTitle = m.title, author = m.author, coverPath = m.coverPath,
            chapterIndex = chapterIndex, chapterTitle = b.chapters.getOrNull(chapterIndex)?.title.orEmpty(),
            totalChapters = b.chapters.size, isPlaying = playing, isLoading = false, speechRate = speechRate,
            chapterProgressFraction = if (chapterWords == 0) 0f else (currentWord.toFloat() / chapterWords).coerceIn(0f, 1f),
            elapsedSeconds = (currentWord / wordsPerSecond).roundToInt(),
            totalSeconds = (chapterWords / wordsPerSecond).roundToInt(),
            availableVoices = _voices.value.options, selectedVoiceId = _voices.value.selectedId
        )
    }

    private companion object {
        const val MAX_VOICE_OPTIONS = 3
        /** Palabras por segundo estimadas a velocidad 1x (para los 10 segundos y el tiempo mostrado). */
        const val WORDS_PER_SECOND_AT_1X = 2.5f
    }
}
