package com.readriffle.app.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.readriffle.app.R
import com.readriffle.app.theme.TitleDisplayFontFamily

/**
 * Barra lateral del diseño de ordenador (sustituye a la barra inferior del móvil), en el estilo "Ex
 * libris": plana, con un filete a la derecha. La sección elegida lleva la misma cinta de
 * marcapáginas verde, aquí tumbada, que se desliza de una a otra. Abajo, la sincronización y los atajos.
 */
@Composable
fun DesktopSidebar(
    current: DockDestination?,
    onSelect: (DockDestination) -> Unit,
    syncEmail: String?,
    isSyncing: Boolean,
    onSync: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val rule = MaterialTheme.colorScheme.outlineVariant
    val items = listOf(
        Triple(DockDestination.LIBRARY, "Biblioteca", R.drawable.ic_nav_library),
        Triple(DockDestination.NOTES, "Notas", R.drawable.ic_nav_notes),
        Triple(DockDestination.STORE, "Tienda", R.drawable.ic_nav_store),
        Triple(DockDestination.SETTINGS, "Ajustes", R.drawable.ic_nav_settings)
    )
    val selectedIndex = items.indexOfFirst { it.first == current }
    val itemHeight = 52.dp
    val gap = 6.dp
    val indicatorY by animateDpAsState(
        (itemHeight + gap) * selectedIndex.coerceAtLeast(0),
        spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow), label = "indicador-lateral"
    )
    val indicatorAlpha by animateFloatAsState(if (selectedIndex >= 0) 1f else 0f, label = "indicador-alfa")

    Column(
        Modifier.width(264.dp).fillMaxHeight()
            .background(MaterialTheme.colorScheme.background)
            .drawBehind { drawLine(rule, Offset(size.width, 0f), Offset(size.width, size.height), 1.dp.toPx()) }
            .padding(vertical = 26.dp)
    ) {
        // Logo
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(start = 24.dp, bottom = 34.dp)) {
            Image(
                painterResource(R.drawable.ic_launcher_foreground), null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(8.dp))
                    .graphicsLayer { scaleX = 1.5f; scaleY = 1.5f }
            )
            Text("Book Room", fontFamily = TitleDisplayFontFamily, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = primary)
        }

        Box(Modifier.padding(end = 26.dp)) {
            // Cinta que se desliza hasta la sección elegida.
            Box(
                Modifier.offset(y = indicatorY).fillMaxWidth().height(itemHeight)
                    .graphicsLayer { alpha = indicatorAlpha }
                    .clip(RibbonSide)
                    .background(primary)
            )
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                items.forEachIndexed { i, (dest, label, icon) ->
                    SidebarItem(label, icon, selected = i == selectedIndex, height = itemHeight) { onSelect(dest) }
                }
            }
        }

        Spacer(Modifier.weight(1f))

        // Sincronización
        Column(
            Modifier.padding(horizontal = 24.dp).fillMaxWidth()
                .drawBehind {
                    drawLine(rule, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
                    drawLine(rule, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
                }
                .clickable(onClick = onSync).handCursor().padding(vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isSyncing) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = primary)
                else Box(Modifier.size(8.dp).clip(CircleShape).background(if (syncEmail != null) Color(0xFF3FB27F) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)))
                Text(
                    if (syncEmail != null) "Sincronizado con Drive" else "Sin sincronizar",
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                syncEmail ?: "Pulsa para conectar Google Drive",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            "Atajos: ← → pasar página · Espacio leer/pausar · Esc volver",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(top = 12.dp, start = 24.dp, end = 24.dp)
        )
    }
}

/** La cinta de [MainDock] tumbada: sale del borde izquierdo y termina en la muesca en V. */
private val RibbonSide = GenericShape { size, _ ->
    moveTo(0f, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width - size.height * 0.28f, size.height / 2f)
    lineTo(size.width, size.height)
    lineTo(0f, size.height)
    close()
}

@Composable
private fun SidebarItem(label: String, icon: Int, selected: Boolean, height: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val content by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary else if (hovered) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        tween(220), label = "color-item"
    )
    val hoverBg by animateFloatAsState(if (hovered && !selected) 1f else 0f, label = "hover-item")
    val shift by animateDpAsState(if (hovered && !selected) 4.dp else 0.dp, label = "desplazar-item")
    Row(
        Modifier.fillMaxWidth().height(height)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f * hoverBg))
            .hoverable(interaction).handCursor()
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(start = 26.dp + shift, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(painterResource(icon), null, tint = content, modifier = Modifier.size(21.dp))
        Text(label, fontSize = 15.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = content)
    }
}
