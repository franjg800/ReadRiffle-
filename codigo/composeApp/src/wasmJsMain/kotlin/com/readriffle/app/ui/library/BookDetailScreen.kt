package com.readriffle.app.ui.library

import com.readriffle.app.ui.common.formatThousands
import com.readriffle.app.ui.common.bookPagesLeft
import com.readriffle.app.ui.common.bookTotalPages
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.border
import com.readriffle.app.platform.System
import com.readriffle.app.platform.shareText
import com.readriffle.app.platform.formatInt
import com.readriffle.app.platform.SimpleDateFormat
import com.readriffle.app.ui.common.desktopCentered
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import com.readriffle.app.platform.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.readriffle.app.R
import com.readriffle.app.data.model.BookMeta
import com.readriffle.app.theme.TitleDisplayFontFamily
import com.readriffle.app.ui.common.BookRoomDialog
import com.readriffle.app.ui.common.BookRoomDialogText
import com.readriffle.app.ui.common.BookRoomTextField
import com.readriffle.app.ui.common.bookMinutesRemaining
import com.readriffle.app.ui.common.formatRemainingTime
import com.readriffle.app.ui.common.squircleShape
import com.readriffle.app.viewmodel.BookDetailViewModel
import com.readriffle.app.viewmodel.SynopsisStatus
import com.readriffle.app.platform.File
import com.readriffle.app.platform.Date
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * La "pantalla principal" de cada libro: portada grande, título, autor, progreso y estadísticas.
 * Pensada también para hacer una captura de pantalla bonita y compartirla.
 */
@Composable
fun BookDetailScreen(
    viewModel: BookDetailViewModel,
    onBack: () -> Unit,
    onRead: (String) -> Unit,
    onListen: (String) -> Unit,
    onOpenRead: (String) -> Unit = {}
) {
    val state by viewModel.uiState.collectAsState()
    var markingRead by remember { mutableStateOf(false) }
    val picker by viewModel.picker.collectAsState()
    LaunchedEffect(Unit) { viewModel.refresh() }

    val book = state.book
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        when {
            state.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            book == null -> LaunchedEffect(Unit) { onBack() }
            else -> BookDetailContent(
                book, state.wpm, onBack, onRead, onListen, viewModel::editBook, viewModel::openCoverPicker,
                onMarkRead = { if (book.isFinished) onOpenRead("lib:${book.id}") else markingRead = true },
                synopsisStatus = state.synopsis,
                onSearchSynopsis = { viewModel.loadSynopsis(force = true) }
            ) { viewModel.deleteBook(onBack) }
        }
        if (markingRead && book != null) {
            com.readriffle.app.ui.read.FinishBookSheet(
                heading = book.title,
                celebrate = true,
                initial = book.finished?.copy(finishedAtMillis = System.currentTimeMillis()),
                quotes = book.highlights.sortedBy { it.createdAtMillis }.map { it.text.trim() }.filter { it.isNotEmpty() },
                onSave = { record, _, _ -> viewModel.markRead(record); markingRead = false; onOpenRead("lib:${book.id}") },
                onDismiss = { markingRead = false }
            )
        }
        val p = picker
        if (p != null && book != null) {
            CoverPickerOverlay(
                state = p, bookTitle = book.title,
                onQueryChange = viewModel::setCoverQuery,
                onSearch = { viewModel.searchCovers(it) },
                onApply = viewModel::applyCover,
                onClose = viewModel::closeCoverPicker
            )
        }
    }
}

@Composable
internal fun BookDetailContent(
    book: BookMeta,
    wpm: Int,
    onBack: () -> Unit,
    onRead: (String) -> Unit,
    onListen: (String) -> Unit,
    onEdit: (String, String) -> Unit,
    onChangeCover: () -> Unit,
    onMarkRead: () -> Unit = {},
    synopsisStatus: SynopsisStatus = SynopsisStatus.NOT_FOUND,
    onSearchSynopsis: () -> Unit = {},
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val wide = com.readriffle.app.ui.common.LocalWide.current
    var confirmDelete by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val pct = (book.progressFraction.coerceIn(0f, 1f) * 100).roundToInt()
    val finished = book.progressFraction >= 0.99f
    val started = book.progressFraction > 0f || book.lastOpenedAtMillis > 0L
    val primary = MaterialTheme.colorScheme.primary
    val rule = MaterialTheme.colorScheme.outlineVariant
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    var menu by remember { mutableStateOf(false) }
    val share: () -> Unit = {
        val text = context.getString(R.string.book_detail_share_text, book.title, book.author, pct)
        scope.launch { shareText(text, book.title) }
    }

    val coverAndTitle: @Composable () -> Unit = {
        // Portada
        Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.fillMaxWidth(if (wide) 0.86f else 0.5f).aspectRatio(2f / 3f)
                    .shadow(10.dp, RoundedCornerShape(4.dp), ambientColor = Color(0x553C2814), spotColor = Color(0x553C2814))
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(onClick = onChangeCover)
            ) {
                if (book.coverPath != null) {
                    AsyncImage(
                        model = File(book.coverPath), contentDescription = book.title,
                        modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop
                    )
                } else {
                    Box(
                        Modifier.fillMaxSize().background(Brush.linearGradient(listOf(primary.copy(alpha = 0.5f), primary.copy(alpha = 0.15f))))
                            .padding(18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            book.title, fontFamily = TitleDisplayFontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp,
                            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onBackground, maxLines = 5, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                book.title, modifier = Modifier.fillMaxWidth(), fontFamily = TitleDisplayFontFamily, fontWeight = FontWeight.Bold,
                fontSize = 28.sp, lineHeight = 32.sp, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onBackground, maxLines = 3, overflow = TextOverflow.Ellipsis
            )
            if (book.author.isNotBlank()) Text(
                book.author, fontSize = 15.sp, fontStyle = FontStyle.Italic, color = muted,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            )
        }
    }

    val progressAndData: @Composable () -> Unit = {
        val remaining = bookMinutesRemaining(book, wpm)
        // Progreso: % grande a la izquierda, capítulo y tiempo restante a la derecha.
        Column(Modifier.padding(horizontal = 24.dp).padding(top = 20.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("$pct", fontFamily = TitleDisplayFontFamily, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 42.sp, color = primary)
                Text(" %", fontFamily = TitleDisplayFontFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = primary, modifier = Modifier.padding(bottom = 5.dp))
                Spacer(Modifier.weight(1f))
                val chapter = stringResource(R.string.book_detail_chapter_of, (book.lastChapterIndex + 1).coerceAtMost(book.chapterCount.coerceAtLeast(1)), book.chapterCount)
                Text(
                    if (finished) stringResource(R.string.book_detail_finished)
                    else if (remaining > 0) "$chapter · quedan ${formatRemainingTime(remaining)}" else chapter,
                    fontSize = 13.sp, color = muted, textAlign = TextAlign.End, modifier = Modifier.padding(bottom = 6.dp, start = 12.dp)
                )
            }
            Box(
                Modifier.fillMaxWidth().padding(top = 8.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(rule)
            ) {
                Box(Modifier.fillMaxWidth(book.progressFraction.coerceIn(0f, 1f)).height(4.dp).clip(RoundedCornerShape(2.dp)).background(primary))
            }

            // Acciones: leer (principal), escuchar y marcar como leído (secundarias, solo icono).
            Row(Modifier.padding(top = 16.dp).height(50.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(primary)
                        .clickable { onRead(book.id) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    Icon(painterResource(R.drawable.ic_play), null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(13.dp))
                    Text(
                        stringResource(if (started || finished) R.string.book_detail_continue else R.string.book_detail_start),
                        fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary
                    )
                }
                OutlinedSquareButton(R.drawable.ic_headphones, stringResource(R.string.book_detail_listen), filled = false) { onListen(book.id) }
                OutlinedSquareButton(
                    R.drawable.ic_check,
                    if (book.isFinished) "Leído · ver ficha" else "Marcar como leído",
                    filled = book.isFinished, onClick = onMarkRead
                )
            }
        }

        SynopsisSection(book, synopsisStatus, onSearchSynopsis, Modifier.padding(horizontal = 24.dp).padding(top = 24.dp))

        // Datos del libro: tabla 2x2 con filetes, sin cajas.
        val totalMinutes = if (book.totalWordCount > 0 && wpm > 0) ceil(book.totalWordCount.toFloat() / wpm).toInt() else 0
        val pages = bookTotalPages(book)
        val stats = listOf(
            (if (pages > 0) formatThousands(pages) else "—") to "páginas",
            (if (pages > 0) formatThousands(bookPagesLeft(book)) else "—") to "te faltan",
            (if (totalMinutes > 0) formatRemainingTime(totalMinutes) else "—") to "duración",
            book.chapterCount.toString() to "capítulos",
            (if (book.totalWordCount > 0) formatInt(book.totalWordCount) else "—") to "palabras",
            stringResource(R.string.book_detail_wpm_value, wpm) to "tu ritmo"
        )
        Column(Modifier.padding(horizontal = 24.dp).padding(top = 22.dp)) {
            HorizontalRule(rule)
            stats.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    row.forEachIndexed { i, (value, label) ->
                        if (i == 1) Box(Modifier.width(1.dp).fillMaxHeight().background(rule))
                        Column(Modifier.weight(1f).padding(start = if (i == 1) 16.dp else 0.dp, top = 11.dp, bottom = 11.dp)) {
                            Text(value, fontFamily = TitleDisplayFontFamily, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(label, fontSize = 12.sp, color = muted)
                        }
                    }
                }
                HorizontalRule(rule)
            }
            // Subrayados, notas y marcadores en una sola fila.
            Row(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CountChip(R.drawable.ic_highlight, book.highlights.size, "subrayados")
                CountChip(R.drawable.ic_note_simple, book.notes.size, "notas")
                CountChip(R.drawable.ic_bookmark, book.bookmarks.size, "marcadores")
            }
            HorizontalRule(rule)
            com.readriffle.app.ui.read.GoodreadsCard(
                title = book.title, author = book.author, isbn = book.isbn, modifier = Modifier.padding(vertical = 16.dp)
            )
            HorizontalRule(rule)
            val dateFmt = remember { SimpleDateFormat("d MMM yyyy") }
            Text(
                stringResource(R.string.book_detail_added, dateFmt.format(Date(book.addedAtMillis))) +
                    if (book.lastOpenedAtMillis > 0L) " · " + stringResource(R.string.book_detail_last_read, dateFmt.format(Date(book.lastOpenedAtMillis))) else "",
                fontSize = 12.sp, fontStyle = FontStyle.Italic, color = muted, modifier = Modifier.padding(top = 10.dp)
            )
        }
    }

    // Ficha del libro (rediseño 2.7): todo en una pantalla y sin cajas. Portada, título, % y un
    // botón principal; los datos en una tabla con filetes finos; lo que se usa poco (editar,
    // portada, compartir, eliminar) en el menú ⋯ para no tocarlo sin querer.
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
            .padding(bottom = 28.dp).then(Modifier.desktopCentered(1040.dp))
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlainIconButton(R.drawable.ic_arrow_back, stringResource(R.string.book_detail_back), onBack)
            PlainIconButton(R.drawable.ic_more_horiz, "Más opciones") { menu = true }
        }

        if (wide) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column(Modifier.weight(0.4f)) { coverAndTitle() }
                Column(Modifier.weight(0.6f)) { progressAndData() }
            }
        } else {
            coverAndTitle()
            progressAndData()
        }
    }

    if (menu) {
        BookActionsSheet(
            isFinished = book.isFinished,
            onDismiss = { menu = false },
            onMarkRead = { menu = false; onMarkRead() },
            onListen = { menu = false; onListen(book.id) },
            onEdit = { menu = false; editing = true },
            onChangeCover = { menu = false; onChangeCover() },
            onShare = { menu = false; share() },
            onDelete = { menu = false; confirmDelete = true }
        )
    }

    if (editing) {
        EditBookDialog(book.title, book.author, onDismiss = { editing = false }, onSave = { t, a -> onEdit(t, a); editing = false })
    }

    if (confirmDelete) {
        BookRoomDialog(
            title = stringResource(R.string.book_detail_delete_title, book.title),
            onDismiss = { confirmDelete = false },
            confirmText = stringResource(R.string.book_detail_delete_confirm),
            destructive = true,
            dismissText = stringResource(R.string.book_detail_delete_cancel),
            onConfirm = { confirmDelete = false; onDelete() }
        ) { BookRoomDialogText(stringResource(R.string.book_detail_delete_text)) }
    }
}

@Composable
private fun EditBookDialog(title: String, author: String, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var t by remember { mutableStateOf(title) }
    var a by remember { mutableStateOf(author) }
    BookRoomDialog(
        title = "Editar libro",
        onDismiss = onDismiss,
        confirmText = "Guardar",
        confirmEnabled = t.isNotBlank(),
        onConfirm = { onSave(t, a) }
    ) {
        BookRoomTextField(value = t, onValueChange = { t = it }, label = "Título", singleLine = false, maxLines = 4)
        BookRoomTextField(value = a, onValueChange = { a = it }, label = "Autor", onAction = { if (t.isNotBlank()) onSave(t, a) })
    }
}

@Composable
private fun PlainIconButton(iconRes: Int, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(iconRes), description, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
    }
}

/** Botón cuadrado con borde verde y solo icono (Escuchar, Marcar como leído). */
@Composable
private fun OutlinedSquareButton(iconRes: Int, description: String, filled: Boolean, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    Box(
        Modifier.size(50.dp).clip(RoundedCornerShape(8.dp))
            .background(if (filled) primary.copy(alpha = 0.12f) else Color.Transparent)
            .border(1.5.dp, primary, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(iconRes), description, tint = primary, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun HorizontalRule(color: Color) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(color))
}

@Composable
private fun CountChip(iconRes: Int, count: Int, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(iconRes), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
        Text(" $count", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
        Text(" $label", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Menú ⋯ de la ficha: hoja inferior con las acciones menos frecuentes; Eliminar en terracota. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookActionsSheet(
    isFinished: Boolean,
    onDismiss: () -> Unit,
    onMarkRead: () -> Unit,
    onListen: () -> Unit,
    onEdit: () -> Unit,
    onChangeCover: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            SheetRow(R.drawable.ic_check, if (isFinished) "Ver ficha de leído" else "Marcar como leído", onClick = onMarkRead)
            SheetRow(R.drawable.ic_headphones, "Escuchar", onClick = onListen)
            SheetRow(R.drawable.ic_edit, "Editar título y autor", onClick = onEdit)
            SheetRow(R.drawable.ic_cover_image, "Cambiar portada", onClick = onChangeCover)
            SheetRow(R.drawable.ic_share, "Compartir", onClick = onShare)
            SheetRow(R.drawable.ic_close, "Eliminar de la biblioteca", destructive = true, onClick = onDelete)
        }
    }
}

@Composable
private fun SheetRow(iconRes: Int, label: String, destructive: Boolean = false, onClick: () -> Unit) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(painterResource(iconRes), null, tint = if (destructive) color else MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Text(label, fontSize = 16.sp, color = color)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
}
