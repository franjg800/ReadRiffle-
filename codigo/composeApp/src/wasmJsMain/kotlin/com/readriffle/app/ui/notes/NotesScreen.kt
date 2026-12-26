package com.readriffle.app.ui.notes

import com.readriffle.app.ui.common.desktopCentered
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.readriffle.app.R
import com.readriffle.app.platform.File
import com.readriffle.app.ui.common.DockDestination
import com.readriffle.app.ui.common.MainDock
import com.readriffle.app.ui.common.ScreenTitle
import com.readriffle.app.viewmodel.NoteEntry
import com.readriffle.app.viewmodel.NotesViewModel
import com.readriffle.app.platform.SimpleDateFormat
import com.readriffle.app.platform.Date

/**
 * Notas: cuarto icono del dock flotante. Junta en una sola lista cronológica los subrayados y
 * las notas sueltas de TODOS los libros de la biblioteca -- lo que pidió el usuario ("una
 * sección nueva que serán estás notas y las frases resaltadas") -- cada entrada referida a
 * libro, capítulo, página y fecha. Toca una entrada para saltar directamente a esa posición del
 * libro (RSVP o modo normal, el que tuviera activo esa lectura).
 */
@Composable
fun NotesScreen(
    viewModel: NotesViewModel,
    onOpenLibrary: () -> Unit,
    onOpenStore: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAt: (bookId: String, chapterIndex: Int, wordIndex: Int) -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    // Filtro de la lista (rediseño 2.7): 0 = todas, 1 = subrayados, 2 = notas (e imágenes).
    var filter by remember { mutableStateOf(0) }

    // El dock inferior navega entre Biblioteca/Notas/Convertir/Ajustes con `saveState`/
    // `restoreState` (ver `AppNavigation.navigateTopLevel`), así que este `NotesViewModel` se
    // crea UNA SOLA VEZ y se reutiliza en cada visita -- su `init{}` solo llama a `refresh()` la
    // primera vez. Sin esto, una nota guardada desde la pantalla de lectura nunca aparecía aquí
    // hasta reiniciar la app, porque la lista en memoria nunca se recargaba (mismo patrón que ya
    // usa `LibraryScreen` para refrescar la portada destacada al volver).
    LaunchedEffect(Unit) {
        viewModel.refresh()
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding).desktopCentered(900.dp)) {
            when {
                uiState.isLoading -> CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.primary
                )
                uiState.entries.isEmpty() -> EmptyNotes(modifier = Modifier.align(Alignment.Center))
                else -> LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(start = 24.dp, top = 32.dp, end = 24.dp, bottom = 110.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item { NotesHeader() }
                    item {
                        val highlights = uiState.entries.count { it.isHighlight }
                        NotesFilterChips(
                            selected = filter,
                            counts = listOf(uiState.entries.size, highlights, uiState.entries.size - highlights),
                            onSelect = { filter = it }
                        )
                    }
                    val visible = when (filter) {
                        1 -> uiState.entries.filter { it.isHighlight }
                        2 -> uiState.entries.filter { !it.isHighlight }
                        else -> uiState.entries
                    }
                    items(visible, key = { it.id }) { entry ->
                        NoteCard(
                            entry = entry,
                            onClick = { onOpenAt(entry.bookId, entry.chapterIndex, entry.jumpToWordIndex) },
                            onDelete = { viewModel.deleteEntry(entry) }
                        )
                    }
                }
            }

            MainDock(
                current = DockDestination.NOTES,
                onLibrary = onOpenLibrary,
                onNotes = {},
                onStore = onOpenStore,
                onSettings = onOpenSettings,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

@Composable
internal fun NotesHeader() {
    Column {
        ScreenTitle(text = stringResource(R.string.notes_title))
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.notes_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun EmptyNotes(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.notes_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.notes_empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

private val dateFormatter = SimpleDateFormat("d MMM yyyy")

/**
 * Tarjeta de una entrada: una etiqueta pequeña en versalitas (Subrayado/Nota, mismo lenguaje
 * visual que [com.readriffle.app.ui.settings.SettingsScreen]'s SectionLabel), el texto citado
 * (si es un subrayado) en cursiva, el comentario del usuario si lo hay, y la referencia
 * libro · capítulo · página · fecha al pie, en el color secundario.
 */
@Composable
internal fun NoteCard(entry: NoteEntry, onClick: () -> Unit, onDelete: () -> Unit) {
    val dateLabel = dateFormatter.format(Date(entry.createdAtMillis))
    val reference = if (entry.totalPages > 0) {
        stringResource(
            R.string.note_reference_format,
            entry.bookTitle,
            entry.chapterTitle,
            entry.pageNumber,
            entry.totalPages,
            dateLabel
        )
    } else {
        stringResource(R.string.note_reference_format_no_pages, entry.bookTitle, entry.chapterTitle, dateLabel)
    }

    // Sin caja (rediseño 2.7): una barra a la izquierda dice el tipo. Ocre continua = subrayado,
    // turquesa discontinua = nota, verde = imagen. La forma distingue el tipo aun sin color.
    val barColor = when {
        entry.isImage -> MaterialTheme.colorScheme.primary
        entry.isHighlight -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.tertiary
    }
    val dashed = !entry.isHighlight && !entry.isImage
    var menu by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val w = 4.dp.toPx()
                drawLine(
                    color = barColor, start = Offset(w / 2, 0f), end = Offset(w / 2, size.height), strokeWidth = w,
                    pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 7f)) else null
                )
            }
            .clickable(onClick = onClick)
            .padding(start = 16.dp, top = 6.dp, bottom = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TypeTag(
                label = stringResource(
                    when {
                        entry.isImage -> R.string.notes_type_image
                        entry.isHighlight -> R.string.notes_type_highlight
                        else -> R.string.notes_type_note
                    }
                ),
                color = barColor
            )
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_horiz),
                        contentDescription = "Más opciones",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.notes_delete), color = MaterialTheme.colorScheme.error) },
                        onClick = { menu = false; onDelete() }
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        // Imagen generada con IA: se muestra por encima de la descripción/prompt (que ya viaja
        // en [NoteEntry.quotedText], igual que la cita de un subrayado) -- pedido explícito:
        // "que se guarde la imagen y la descripción... en la sección de notas".
        if (entry.isImage && entry.imagePath != null) {
            AsyncImage(
                model = File(entry.imagePath),
                contentDescription = entry.quotedText,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(12.dp))
            )
            Spacer(Modifier.height(10.dp))
        }

        entry.quotedText?.let { quoted ->
            Text(
                text = "“$quoted”",
                style = MaterialTheme.typography.bodyLarge,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 4
            )
        }

        entry.noteText?.let { note ->
            if (entry.quotedText != null) Spacer(Modifier.height(8.dp))
            Text(
                text = note,
                style = MaterialTheme.typography.bodyMedium,
                color = if (entry.quotedText != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                maxLines = 6
            )
        }

        Spacer(Modifier.height(12.dp))

        Text(
            text = reference,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Etiqueta del tipo en versalitas, en el color de su barra. */
@Composable
private fun TypeTag(label: String, color: Color) {
    Text(
        text = label.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.4.sp,
        color = color
    )
}

/** Filtros Todas / Subrayados / Notas: el elegido en verde lleno, el resto con borde fino. */
@Composable
internal fun NotesFilterChips(selected: Int, counts: List<Int>, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Todas", "Subrayados", "Notas").forEachIndexed { i, label ->
            val on = i == selected
            val shape = RoundedCornerShape(6.dp)
            Row(
                Modifier.clip(shape)
                    .background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .border(1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
                    .clickable { onSelect(i) }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    "$label ${counts.getOrElse(i) { 0 }}", fontSize = 13.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
