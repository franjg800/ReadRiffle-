package com.readriffle.app.platform

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.launch

private fun Color.hex(): String = "#" + (toArgb() and 0xFFFFFF).toString(16).padStart(6, '0').uppercase()

/**
 * Abre el conversor de PDF a EPUB (pantalla HTML sobre la app) con los colores del tema actual.
 * Cuando el usuario elige «Añadir a la biblioteca», [onEpub] recibe el nombre y los bytes del EPUB.
 */
@Composable
fun rememberConverterLauncher(onEpub: suspend (name: String, bytes: ByteArray) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val cb = rememberUpdatedState(onEpub)
    val c = MaterialTheme.colorScheme
    val dark = c.background.luminance() < 0.5f
    val opts = """{"dark":$dark,"colors":{"bg":"${c.background.hex()}","surface":"${c.surface.hex()}","fg":"${c.onBackground.hex()}","muted":"${c.onSurfaceVariant.hex()}","line":"${c.outlineVariant.hex()}","accent":"${c.primary.hex()}","onAccent":"${c.onPrimary.hex()}","danger":"${c.error.hex()}"}}"""
    return remember(opts) {
        {
            jsConvertOpen(opts) { code ->
                if (code == 1) {
                    val name = jsConvertName()
                    val bytes = jsConvertData().latin1ToBytes()
                    jsConvertClear()
                    scope.launch { cb.value(name, bytes) }
                }
            }
        }
    }
}
