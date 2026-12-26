package com.readriffle.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.readriffle.app.R
import com.readriffle.app.data.model.BookMeta
import kotlin.math.ceil

/**
 * Formatea minutos restantes de lectura como "1 h 30 min" (si hay al menos una hora) o
 * "45 min" (si no la hay) -- pedido explícito del usuario, igual que el tiempo restante de un
 * audiolibro. Un único punto compartido entre la pantalla RSVP y la Biblioteca para que ambas
 * formateen exactamente igual.
 */
@Composable
fun formatRemainingTime(totalMinutes: Int): String {
    val minutes = totalMinutes.coerceAtLeast(0)
    val hours = minutes / 60
    val mins = minutes % 60
    return if (hours > 0) {
        stringResource(R.string.time_remaining_hours_minutes_format, hours, mins)
    } else {
        stringResource(R.string.time_remaining_minutes_format, mins)
    }
}

/**
 * Minutos restantes de un libro de la Biblioteca (sin tener el `ReadingViewModel` cargado, que
 * solo existe mientras se está leyendo) -- a partir del total de palabras ya persistido en
 * [BookMeta.totalWordCount] (ver `LibraryRepository.finishImport`/`updateTotalWordCount`), su
 * fracción de progreso del libro completo, y la última velocidad (PPM) usada, pedida
 * explícitamente: "el tiempo que queda total del libro a la velocidad a la que estamos yendo".
 * 0 en libros aún no retocados desde que existe este campo (`totalWordCount == 0`) hasta que se
 * abran una vez y se rellene solo.
 */
fun bookMinutesRemaining(meta: BookMeta, wpm: Int): Int {
    if (meta.totalWordCount <= 0 || wpm <= 0) return 0
    val wordsRemaining = (meta.totalWordCount * (1f - meta.progressFraction.coerceIn(0f, 1f))).toInt().coerceAtLeast(0)
    if (wordsRemaining == 0) return 0
    return ceil(wordsRemaining.toFloat() / wpm.toFloat()).toInt()
}

/**
 * Páginas "de papel" (rediseño 2.8). Un EPUB no tiene páginas fijas: en pantalla dependen del
 * tamaño de letra y del aparato. Para que el número sea el mismo en el móvil y en el Kindle se
 * cuenta 1 página = 250 palabras, lo habitual en un libro de bolsillo en español.
 */
const val WORDS_PER_PAGE = 250

fun pagesForWords(words: Int): Int = if (words <= 0) 0 else (words + WORDS_PER_PAGE - 1) / WORDS_PER_PAGE

/** Páginas totales del libro (0 si aún no se conoce su número de palabras). */
fun bookTotalPages(meta: BookMeta): Int = pagesForWords(meta.totalWordCount)

/** Página en la que vas, contando desde 1. */
fun bookCurrentPage(meta: BookMeta): Int {
    val total = bookTotalPages(meta)
    if (total == 0) return 0
    return (meta.progressFraction.coerceIn(0f, 1f) * total).toInt().coerceIn(1, total)
}

/** Páginas que te faltan para terminarlo. */
fun bookPagesLeft(meta: BookMeta): Int {
    val total = bookTotalPages(meta)
    return (total - (meta.progressFraction.coerceIn(0f, 1f) * total).toInt()).coerceIn(0, total)
}

/** "1.234": miles con punto, como se escribe en español. */
fun formatThousands(n: Int): String = com.readriffle.app.platform.formatInt(n)
