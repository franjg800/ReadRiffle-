package com.readriffle.app.ui.library

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.readriffle.app.data.model.BookMeta
import com.readriffle.app.data.synopsis.SynopsisText
import com.readriffle.app.theme.TitleDisplayFontFamily
import com.readriffle.app.viewmodel.SynopsisStatus

private const val COLLAPSED_LINES = 5

/** "De qué va": la sinopsis del libro, plegada a unas líneas; al tocarla se abre entera. */
@Composable
internal fun SynopsisSection(book: BookMeta, status: SynopsisStatus, onSearch: () -> Unit, modifier: Modifier = Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val primary = MaterialTheme.colorScheme.primary
    val synopsis = book.synopsis
    var expanded by remember(synopsis) { mutableStateOf(false) }
    var overflows by remember(synopsis) { mutableStateOf(false) }

    Column(modifier.fillMaxWidth()) {
        Text(
            "De qué va", fontFamily = TitleDisplayFontFamily, fontWeight = FontWeight.Bold, fontSize = 19.sp,
            color = MaterialTheme.colorScheme.onBackground
        )
        if (synopsis != null) {
            Column(
                Modifier.fillMaxWidth().animateContentSize()
                    .clickable(enabled = overflows || expanded) { expanded = !expanded }
            ) {
                Text(
                    synopsis, fontSize = 15.sp, lineHeight = 22.sp, color = MaterialTheme.colorScheme.onBackground,
                    maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_LINES, overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
                    modifier = Modifier.padding(top = 6.dp)
                )
                if (overflows || expanded) Text(
                    if (expanded) "Leer menos" else "Leer más",
                    fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primary, modifier = Modifier.padding(vertical = 8.dp)
                )
            }
            val source = book.synopsisSource
            if (source != null && source != SynopsisText.SOURCE_EPUB) Text(
                "Sinopsis de $source", fontSize = 12.sp, fontStyle = FontStyle.Italic, color = muted,
                modifier = Modifier.padding(top = if (overflows || expanded) 0.dp else 6.dp)
            )
        } else {
            Text(
                when (status) {
                    SynopsisStatus.LOADING -> "Buscando la sinopsis…"
                    SynopsisStatus.NOT_FOUND -> "No he encontrado la sinopsis de este libro."
                    SynopsisStatus.OFFLINE -> "Sin conexión. La buscaré cuando vuelva internet."
                },
                fontSize = 15.sp, lineHeight = 22.sp, fontStyle = FontStyle.Italic, color = muted, modifier = Modifier.padding(top = 6.dp)
            )
            if (status != SynopsisStatus.LOADING) Text(
                "Buscar otra vez", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primary,
                modifier = Modifier.clickable(onClick = onSearch).padding(vertical = 8.dp)
            )
        }
    }
}
