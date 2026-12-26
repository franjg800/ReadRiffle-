package com.readriffle.app.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import com.readriffle.app.platform.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.readriffle.app.R

/** Las cuatro secciones principales de la app, accesibles desde el dock flotante inferior. */
enum class DockDestination { LIBRARY, NOTES, STORE, SETTINGS }

/**
 * Barra inferior de las cuatro secciones (rediseño "Ex libris", 2.7): plana, a todo el ancho, con
 * un filete fino arriba y solo iconos. La sección activa se marca con una cinta de marcapáginas
 * verde que cuelga del filete, con el icono en color papel. Sustituye a la píldora flotante.
 */
@Composable
fun MainDock(
    current: DockDestination,
    onLibrary: () -> Unit,
    onNotes: () -> Unit,
    onStore: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    // En ordenador la navegación va en la barra lateral (ver DesktopSidebar).
    if (LocalWide.current) return

    val rule = MaterialTheme.colorScheme.outlineVariant
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .drawBehind { drawLine(rule, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.dp.toPx()) }
            .navigationBarsPadding()
            .height(64.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.Top
    ) {
        DockItem(R.drawable.ic_nav_library, stringResource(R.string.dock_library), current == DockDestination.LIBRARY, onLibrary)
        DockItem(R.drawable.ic_nav_notes, stringResource(R.string.dock_notes), current == DockDestination.NOTES, onNotes)
        DockItem(R.drawable.ic_nav_store, stringResource(R.string.dock_store), current == DockDestination.STORE, onStore)
        DockItem(R.drawable.ic_nav_settings, stringResource(R.string.dock_settings), current == DockDestination.SETTINGS, onSettings)
    }
}

/** Forma de la cinta de marcapáginas: rectángulo con una muesca en V en la parte de abajo. */
private val RibbonShape = GenericShape { size, _ ->
    moveTo(0f, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width, size.height)
    lineTo(size.width / 2f, size.height * 0.80f)
    lineTo(0f, size.height)
    close()
}

/** Un icono de la barra; el activo lleva la cinta verde detrás y el icono en color papel. */
@Composable
private fun DockItem(iconRes: Int, label: String, selected: Boolean, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val ribbon by animateFloatAsState(if (selected) 1f else 0f, animationSpec = tween(260), label = "dock-cinta")
    val tint by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "dock-tint"
    )
    Box(
        modifier = Modifier
            .width(64.dp)
            .fillMaxHeight()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .semantics { contentDescription = label; this.selected = selected },
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            Modifier
                .width(44.dp)
                .height(54.dp * ribbon)
                .clip(RibbonShape)
                .background(primary)
        )
        Icon(
            painterResource(iconRes), contentDescription = null, tint = tint,
            modifier = Modifier.padding(top = if (selected) 12.dp else 18.dp).size(24.dp)
        )
    }
}
