package com.readriffle.app.data.tts

import com.readriffle.app.data.model.PunctuationPause
import com.readriffle.app.data.model.RsvpToken

/**
 * Un fragmento de texto listo para pasar a [android.speech.tts.TextToSpeech.speak] de una vez.
 * [startWordIndex] es la palabra (índice dentro del capítulo, el mismo que usa RSVP) por la que
 * empieza este fragmento -- así la narración puede guardar y reanudar progreso con la misma
 * granularidad que el resto de la app.
 */
data class SpeechChunk(val text: String, val startWordIndex: Int)

/**
 * Trocea un capítulo ya tokenizado en fragmentos aptos para el motor de voz de Android, que
 * rechaza cadenas de más de ~4000 caracteres (`TextToSpeech.getMaxSpeechInputLength()`). En vez
 * de cortar por caracteres a lo bruto, reconstruye el texto uniendo los mismos tokens que usa
 * RSVP (separados por espacios) y prefiere cortar en un final de frase/párrafo una vez superado
 * un umbral razonable del presupuesto de caracteres, para que la voz no se corte a media frase
 * más de lo imprescindible.
 */
object SpeechChunker {
    // Fragmentos deliberadamente pequeños (antes 3500): el motor de voz de Android no permite
    // reanudar a media frase, así que al pausar y reanudar se retoma siempre desde el INICIO del
    // fragmento actual -- con fragmentos grandes eso se notaba como "se reinicia el capítulo".
    // Con ~900 caracteres (uno o dos párrafos cortos) la pérdida al reanudar es, como mucho,
    // de unos segundos, no de todo el capítulo.
    private const val MAX_CHUNK_CHARS = 900
    private const val PREFERRED_BREAK_FRACTION = 0.55f

    fun chunk(tokens: List<RsvpToken>): List<SpeechChunk> {
        if (tokens.isEmpty()) return emptyList()

        val chunks = mutableListOf<SpeechChunk>()
        val sb = StringBuilder()
        var chunkStart = 0
        var count = 0

        fun flush(nextStart: Int) {
            if (sb.isNotEmpty()) {
                chunks.add(SpeechChunk(sb.toString(), chunkStart))
                sb.clear()
            }
            chunkStart = nextStart
            count = 0
        }

        for (i in tokens.indices) {
            val token = tokens[i]
            if (token.isImage) { flush(i + 1); continue } // una imagen no se narra
            val separator = if (count > 0) " " else ""
            if (sb.length + separator.length + token.display.length > MAX_CHUNK_CHARS && count > 0) {
                flush(i)
            }
            sb.append(if (sb.isEmpty()) "" else " ").append(token.display)
            count++

            val isSentenceBoundary = token.pauseAfter == PunctuationPause.SENTENCE_END ||
                token.pauseAfter == PunctuationPause.PARAGRAPH_END ||
                token.pauseAfter == PunctuationPause.CHAPTER_END
            if (isSentenceBoundary && sb.length > MAX_CHUNK_CHARS * PREFERRED_BREAK_FRACTION) {
                flush(i + 1)
            }
        }
        if (sb.isNotEmpty()) chunks.add(SpeechChunk(sb.toString(), chunkStart))
        return chunks
    }
}
