package com.readriffle.app.data.synopsis

import com.readriffle.app.data.ratings.CommunityRatingsClient
import kotlinx.coroutines.CancellationException
import com.readriffle.app.platform.URLEncoder
import com.readriffle.app.platform.httpRequest
import com.readriffle.app.platform.jsonpRequest
import org.json.JSONObject

/** Ninguna web ha contestado: no hay conexión (o están caídas). */
class SynopsisOfflineException : Exception("Sin conexión")

data class Synopsis(val text: String, val source: String)

/**
 * Busca en internet la sinopsis de un libro que no la trae en su EPUB: Apple Books (tienda de
 * España) y, si no, Google Books. Sin cuentas ni IA. Solo acepta la ficha de un libro con el mismo
 * título y autor, y descarta los textos en inglés salvo que el libro esté en inglés.
 */
object SynopsisClient {

    internal class Candidate(val title: String, val author: String, val description: String)

    /** null = se ha buscado y no hay. Lanza [SynopsisOfflineException] si ninguna fuente ha contestado. */
    suspend fun fetch(title: String, author: String, isbn: String?, language: String?): Synopsis? {
        var answered = false
        val sources = listOf<Pair<String, suspend () -> List<Candidate>?>>(
            "Apple Books" to { isbn?.let { apple("lookup?isbn=${enc(it)}&country=es") } },
            "Apple Books" to { apple("search?term=${enc("${CommunityRatingsClient.cleanTitle(title)} ${realAuthor(author)}".trim())}&media=ebook&entity=ebook&country=es&limit=15") },
            "Google Books" to { google(title, realAuthor(author), language) }
        )
        for ((name, search) in sources) {
            val found = try {
                search() ?: continue
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                continue
            }
            answered = true
            pick(found, title, author, language)?.let { return Synopsis(it, name) }
        }
        if (!answered) throw SynopsisOfflineException()
        return null
    }

    private fun realAuthor(author: String) = if (author.trim().equals("Autor desconocido", true)) "" else author.trim()

    /** La mejor ficha: primero título idéntico y después parecido; nunca la de una saga o un pack. */
    internal fun pick(candidates: List<Candidate>, title: String, author: String, language: String?): String? {
        val wanted = words(title)
        val knownAuthor = realAuthor(author)
        return candidates
            .filter { CommunityRatingsClient.matches(title, knownAuthor, it.title, it.author) }
            .map { it to similarity(wanted, words(it.title)) }
            .filter { (_, s) -> s >= if (knownAuthor.isEmpty()) 1f else 0.6f }
            .sortedByDescending { it.second }
            .firstNotNullOfOrNull { (c, _) ->
                SynopsisText.clean(c.description)?.takeIf { language?.startsWith("en", true) == true || !SynopsisText.looksEnglish(it) }
            }
    }

    private fun words(t: String): Set<String> =
        CommunityRatingsClient.norm(CommunityRatingsClient.cleanTitle(t)).split(' ').filter { it.isNotEmpty() }.toSet()

    private fun similarity(a: Set<String>, b: Set<String>): Float =
        if (a.isEmpty() || b.isEmpty()) 0f else a.intersect(b).size.toFloat() / a.union(b).size

    private suspend fun apple(path: String): List<Candidate> = parseApple(jsonp("https://itunes.apple.com/$path"))

    internal fun parseApple(json: String): List<Candidate> {
        val results = JSONObject(json).optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).map { results.getJSONObject(it) }
            .map { Candidate(it.optString("trackName"), it.optString("artistName"), it.optString("description")) }
    }

    private suspend fun google(title: String, author: String, language: String?): List<Candidate> {
        val lang = if (language?.startsWith("en", true) == true) "en" else "es"
        val q = "intitle:${enc(CommunityRatingsClient.cleanTitle(title))}" + if (author.isNotEmpty()) "+inauthor:${enc(author)}" else ""
        return parseGoogle(get("https://www.googleapis.com/books/v1/volumes?q=$q&maxResults=15&printType=books&langRestrict=$lang"))
    }

    internal fun parseGoogle(json: String): List<Candidate> {
        val items = JSONObject(json).optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { items.getJSONObject(it).optJSONObject("volumeInfo") }.map { v ->
            val authors = v.optJSONArray("authors")?.let { a -> (0 until a.length()).joinToString(", ") { a.optString(it) } }.orEmpty()
            Candidate(v.optString("title"), authors, v.optString("description"))
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private suspend fun get(url: String): String {
        val r = httpRequest("GET", url)
        if (!r.ok) error("HTTP ${r.code}")
        return r.text()
    }

    /** Apple no deja pedir su API desde otras webs (CORS): se usa JSONP. */
    private suspend fun jsonp(url: String): String = jsonpRequest(url).ifBlank { error("Sin respuesta") }
}
