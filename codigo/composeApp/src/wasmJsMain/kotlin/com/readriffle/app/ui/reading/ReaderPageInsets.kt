package com.readriffle.app.ui.reading

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import com.readriffle.app.platform.jsSafeBottom

/**
 * Márgenes del texto en el modo libro. Los usan a la vez la paginación ([ReadingScreen]) y el
 * pintado ([NormalReaderContent]): si no coinciden al píxel, la última línea de cada página sale
 * cortada, así que solo se calculan aquí.
 */
data class ReaderPageInsets(val start: Dp, val top: Dp, val end: Dp, val bottom: Dp) {
    val horizontal: Dp get() = start + end
    val vertical: Dp get() = top + bottom
}

/** Ancho máximo de la columna de texto en horizontal: unas 85-95 letras por línea a tamaño normal. */
private val LandscapeMaxTextWidth = 640.dp

/**
 * - **Vertical**: los de siempre (24dp a los lados, 88 arriba y 86 abajo), sin tocar.
 * - **Horizontal** (pedido por el usuario: "no se ve bien, ajusta los márgenes laterales y
 *   minimiza los de arriba y abajo para que quepan más líneas"):
 *   - Laterales: antes eran 24dp fijos, y en horizontal la barra de navegación y el recorte de la
 *     cámara caen justo a los lados y tapaban el principio o el final de las líneas. Ahora se
 *     respeta esa zona segura y, además, la columna de texto se limita a [LandscapeMaxTextWidth]
 *     y se centra, para que las líneas no crucen toda la pantalla.
 *   - Arriba: solo la barra de estado + la etiqueta "Capítulo X · Y%" (unos 30dp en total).
 *   - Abajo: solo la zona segura + 16dp. Con letra normal caben ~3-4 líneas más por página.
 */
@Composable
fun rememberReaderPageInsets(maxWidth: Dp, maxHeight: Dp): ReaderPageInsets {
    if (maxWidth <= maxHeight) return ReaderPageInsets(24.dp, 88.dp, 24.dp, 86.dp)

    // Los laterales seguros (cámara, bordes) ya los descuenta la página: ver #app en index.html.
    val bottomSafe = remember(maxWidth) { jsSafeBottom().dp }
    val statusTop = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }

    val usable = maxWidth
    val textWidth = min(usable - 64.dp, LandscapeMaxTextWidth).coerceAtLeastDp(200.dp)
    val side = max((usable - textWidth) / 2, 32.dp)
    return ReaderPageInsets(
        start = side,
        top = statusTop + 30.dp,
        end = side,
        bottom = bottomSafe + 16.dp
    )
}

private fun Dp.coerceAtLeastDp(minimum: Dp): Dp = if (this < minimum) minimum else this
