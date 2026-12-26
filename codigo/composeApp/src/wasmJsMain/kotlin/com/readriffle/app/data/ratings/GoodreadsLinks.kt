package com.readriffle.app.data.ratings

import com.readriffle.app.platform.SimplePrefs
import com.readriffle.app.platform.URLEncoder
import com.readriffle.app.platform.httpRequest
import org.json.JSONArray
import org.json.JSONObject

/**
 * Dirección de un libro en Goodreads. Goodreads no deja consultar sus datos desde otras apps, así
 * que el número de ficha se busca en Open Library, que lo publica en abierto. Si no lo tiene, se
 * usa la búsqueda de Goodreads por título y autor.
 */
object GoodreadsLinks {
    private val prefs = SimplePrefs("goodreads_ids")

    fun bookUrl(id: String) = "https://www.goodreads.com/book/show/$id"

    fun searchUrl(title: String, author: String): String =
        "https://www.goodreads.com/search?q=" + enc("${CommunityRatingsClient.cleanTitle(title)} $author".trim())

    /** Ficha exacta si se conoce; si no, la búsqueda. */
    suspend fun resolve(title: String, author: String, isbn: String?): String {
        val key = "$title|$author|${isbn.orEmpty()}"
        prefs.getString(key, null)?.let { return bookUrl(it) }
        val id = findId(title, author, isbn) ?: return searchUrl(title, author)
        prefs.putString(key, id)
        return bookUrl(id)
    }

    private suspend fun findId(title: String, author: String, isbn: String?): String? {
        if (isbn != null) {
            runCatching { get("https://openlibrary.org/isbn/$isbn.json")?.let(::idFromEdition) }.getOrNull()?.let { return it }
        }
        val url = "https://openlibrary.org/search.json?title=${enc(CommunityRatingsClient.cleanTitle(title))}" +
            (if (author.isNotBlank()) "&author=${enc(author)}" else "") + "&fields=title,author_name,id_goodreads&limit=10"
        return runCatching { get(url)?.let { idFromSearch(it, title, author) } }.getOrNull()
    }

    private fun idFromEdition(json: String): String? =
        JSONObject(json).optJSONObject("identifiers")?.optJSONArray("goodreads").firstId()

    private fun idFromSearch(json: String, title: String, author: String): String? {
        val docs = JSONObject(json).optJSONArray("docs") ?: return null
        for (i in 0 until docs.length()) {
            val d = docs.getJSONObject(i)
            val names = d.optJSONArray("author_name")?.let { a -> (0 until a.length()).joinToString(", ") { a.optString(it) } }.orEmpty()
            if (!CommunityRatingsClient.matches(title, author, d.optString("title"), names)) continue
            d.optJSONArray("id_goodreads").firstId()?.let { return it }
        }
        return null
    }

    private fun JSONArray?.firstId(): String? =
        this?.let { a -> (0 until a.length()).map { a.optString(it) }.firstOrNull { id -> id.isNotEmpty() && id.all { c -> c in '0'..'9' } } }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private suspend fun get(url: String): String? = httpRequest("GET", url).takeIf { it.ok }?.text()
}
