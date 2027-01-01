package com.readriffle.app.data.synopsis

import com.readriffle.app.platform.htmlToPlainText

/** Limpieza y comprobaciones del texto de una sinopsis (viene con HTML, entidades o espacios raros). */
object SynopsisText {
    /** Valor de `BookMeta.synopsisSource` cuando la sinopsis viene en los metadatos del propio EPUB. */
    const val SOURCE_EPUB = "EPUB"

    private const val MIN_LENGTH = 40
    private const val MAX_LENGTH = 4_000
    private val tag = Regex("</?[a-zA-Z][^>]*>")
    private val escapedTag = Regex("&lt;/?[a-zA-Z]")

    /** Texto plano con párrafos separados por una línea en blanco, o null si no hay nada aprovechable. */
    fun clean(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var html: String = raw
        // Algunos EPUB traen el HTML escapado dos veces.
        if (!tag.containsMatchIn(html) && escapedTag.containsMatchIn(html)) html = plain(html)
        // Sin etiquetas, los saltos de línea son los párrafos; con ellas, mandan las etiquetas.
        if (!tag.containsMatchIn(html)) html = html.trim().replace(Regex("\\r?\\n"), "<br>")
        val text = plain(html).replace('\u00A0', ' ').replace("\uFFFC", "")
            .lines().map { it.replace(Regex("[ \\t]+"), " ").trim() }.filter { it.isNotEmpty() }
            .joinToString("\n\n")
        if (text.length < MIN_LENGTH) return null
        return if (text.length <= MAX_LENGTH) text else text.take(MAX_LENGTH).substringBeforeLast(' ') + "…"
    }

    private fun plain(html: String): String = htmlToPlainText(html)

    private val englishWords = setOf("the", "and", "of", "is", "his", "her", "with", "that", "from", "this", "by", "for")
    private val spanishWords = setOf("el", "la", "los", "las", "de", "del", "que", "y", "en", "una", "con", "por", "su")

    fun looksEnglish(text: String): Boolean {
        val words = text.lowercase().split(Regex("[^\\p{L}]+"))
        return words.count { it in englishWords } > words.count { it in spanishWords }
    }
}
