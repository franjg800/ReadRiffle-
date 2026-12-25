package com.readriffle.app.ui.read

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.readriffle.app.data.ratings.GoodreadsLinks
import com.readriffle.app.platform.openUrl
import com.readriffle.app.theme.TitleDisplayFontFamily
import com.readriffle.web.res.Res
import com.readriffle.web.res.ic_open_external
import org.jetbrains.compose.resources.painterResource

private val CoverBrown = Color(0xFF4A2C17)
private val CoverCream = Color(0xFFF4EDE1)

/**
 * Opiniones de Goodreads de un libro. Una web no puede saber si la app de Goodreads está instalada
 * ni incrustar su página, así que hay un solo botón: el navegador decide si abre la app o la web.
 *
 * La dirección se busca al enseñar la tarjeta y no al pulsar: Safari bloquea las ventanas que se
 * abren después de una espera. Mientras no se conoce la ficha exacta, el botón abre la búsqueda.
 */
@Composable
fun GoodreadsCard(title: String, author: String, isbn: String?, modifier: Modifier = Modifier) {
    var url by remember(title, author, isbn) { mutableStateOf(GoodreadsLinks.searchUrl(title, author)) }
    LaunchedEffect(title, author, isbn) { url = GoodreadsLinks.resolve(title, author, isbn) }
    val onPrimary = MaterialTheme.colorScheme.onPrimary

    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            GoodreadsBook()
            Column(Modifier.weight(1f)) {
                Text(
                    "Opiniones en Goodreads", fontFamily = TitleDisplayFontFamily, fontWeight = FontWeight.Bold,
                    fontSize = 19.sp, lineHeight = 23.sp, color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    "Notas y reseñas de otros lectores", fontSize = 13.sp, lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primary)
                .clickable { openUrl(url) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            Icon(painterResource(Res.drawable.ic_open_external), null, tint = onPrimary, modifier = Modifier.size(18.dp))
            Text("Ver opiniones", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = onPrimary)
        }
    }
}

/** Un librito de tapa marrón con su lomo y una "g": guiño a Goodreads sin copiar su logotipo. */
@Composable
private fun GoodreadsBook() {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val cover = if (dark) CoverCream else CoverBrown
    val ink = if (dark) CoverBrown else CoverCream
    val shape = RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp, topEnd = 6.dp, bottomEnd = 6.dp)
    Row(Modifier.size(width = 42.dp, height = 56.dp).shadow(4.dp, shape).clip(shape).background(cover)) {
        Box(Modifier.width(6.dp).fillMaxHeight().background(ink.copy(alpha = 0.16f)))
        Box(Modifier.width(1.dp).fillMaxHeight().background(ink.copy(alpha = 0.35f)))
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Text(
                "g", fontFamily = TitleDisplayFontFamily, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 30.sp,
                color = ink, modifier = Modifier.padding(bottom = 6.dp)
            )
        }
    }
}
