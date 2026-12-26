package com.readriffle.app.ui.library

import com.readriffle.app.platform.rememberFilePicker
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import com.readriffle.app.ui.common.pagesForWords
import com.readriffle.app.ui.common.formatThousands
import com.readriffle.app.ui.common.bookPagesLeft
import com.readriffle.app.ui.common.bookCurrentPage
import com.readriffle.app.ui.common.bookTotalPages
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.animation.togetherWith
import com.readriffle.app.ui.read.appearIn
import com.readriffle.app.ui.common.desktopCentered
import com.readriffle.app.ui.common.hoverLift
import com.readriffle.app.ui.common.handCursor
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.mutableStateListOf
import com.readriffle.app.data.stats.StatsSummary
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.readriffle.app.R
import com.readriffle.app.theme.TitleDisplayFontFamily
import com.readriffle.app.data.model.BookMeta
import com.readriffle.app.ui.common.BookRoomDialog
import com.readriffle.app.ui.common.BookRoomDialogText
import com.readriffle.app.ui.common.BookRoomTextField
import com.readriffle.app.ui.common.DockDestination
import com.readriffle.app.ui.common.MainDock
import com.readriffle.app.ui.common.ScreenTitle
import com.readriffle.app.ui.common.bookMinutesRemaining
import com.readriffle.app.ui.common.formatRemainingTime
import com.readriffle.app.viewmodel.LibraryViewModel
import com.readriffle.app.viewmodel.LibrarySection
import com.readriffle.app.viewmodel.SyncViewModel
import com.readriffle.app.platform.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    syncViewModel: SyncViewModel,
    onOpenBook: (String) -> Unit,
    onContinue: (String) -> Unit,
    onOpenNotes: () -> Unit,
    onOpenStore: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenStats: () -> Unit,
    onLockCover: (BookMeta) -> Unit,
    onOpenRead: (String) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsState()
    val syncState by syncViewModel.uiState.collectAsState()
    val context = LocalContext.current
    var pendingDelete by remember { mutableStateOf<BookMeta?>(null) }
    var actionsFor by remember { mutableStateOf<BookMeta?>(null) }
    var addingRead by remember { mutableStateOf(false) }

    // Selector de archivos: en el iPhone abre la app Archivos (iCloud, descargas...). Se pueden
    // elegir varios EPUB a la vez.
    val importPicker = rememberFilePicker(".epub,application/epub+zip", multiple = true) { files ->
        viewModel.importFiles(files)
    }

    // Refresca al volver a la Biblioteca (p. ej. tras cerrar un libro): la portada destacada, las
    // estadísticas y el último subrayado se actualizan al momento.
    LaunchedEffect(Unit) {
        viewModel.refresh()
    }
    // Sincroniza con Drive al entrar (no hace nada si no hay cuenta conectada).
    LaunchedEffect(Unit) {
        syncViewModel.syncNow(interactive = false)
    }
    LaunchedEffect(syncState.lastSyncedAtMillis) {
        if (syncState.lastSyncedAtMillis > 0L) viewModel.refresh()
    }

    val addFile = {
        if (uiState.tab == com.readriffle.app.viewmodel.LibraryTab.READ) addingRead = true
        else importPicker()
    }
    val pickFolder = {}

    // Portadas que ya han hecho su animación de entrada (para no repetirla al volver a hacer scroll).
    val seenTiles = remember { mutableSetOf<Any>() }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            val readTab = uiState.tab == com.readriffle.app.viewmodel.LibraryTab.READ
            val wide = com.readriffle.app.ui.common.LocalWide.current
            val sidePad = if (wide) 40.dp else 20.dp
            Column(Modifier.fillMaxSize().desktopCentered(1320.dp)) {
                // Cabecera fija: título, botón + y selector Leyendo | Leídos (en ordenador, todo en una fila).
                Column(Modifier.padding(horizontal = sidePad)) {
                    LibraryHeader(
                        onOpenStats = onOpenStats,
                        hasFolder = uiState.importFolderUri.isNotBlank(),
                        onAddFile = addFile, onPickFolder = pickFolder,
                        onScanFolder = {},
                        onClearFolder = {},
                        readTab = readTab,
                        tabs = if (wide) ({
                            Box(Modifier.width(400.dp).padding(end = 18.dp)) {
                                LibraryTabs(uiState.tab, uiState.readingBooks.size, uiState.readEntries.size, viewModel::selectTab)
                            }
                        }) else null
                    )
                    if (!wide) LibraryTabs(uiState.tab, uiState.readingBooks.size, uiState.readEntries.size, viewModel::selectTab)
                }
                androidx.compose.animation.AnimatedContent(
                    targetState = uiState.tab,
                    transitionSpec = {
                        val forward = targetState == com.readriffle.app.viewmodel.LibraryTab.READ
                        val enter = androidx.compose.animation.slideInHorizontally(
                            androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow)
                        ) { w -> if (forward) w / 3 else -w / 3 } + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(260, delayMillis = 60)) +
                            androidx.compose.animation.scaleIn(initialScale = 0.97f, animationSpec = androidx.compose.animation.core.tween(320))
                        val exit = androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(240)) { w -> if (forward) -w / 4 else w / 4 } +
                            androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(160))
                        (enter togetherWith exit).using(androidx.compose.animation.SizeTransform(clip = false))
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    label = "pestana-biblioteca"
                ) { tab ->
                    Box(Modifier.fillMaxSize()) {
                        when {
                            uiState.isLoading && uiState.books.isEmpty() && uiState.readEntries.isEmpty() ->
                                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                            tab == com.readriffle.app.viewmodel.LibraryTab.READ -> ReadShelf(
                                wide = wide,
                                entries = uiState.readEntries,
                                onOpen = onOpenRead,
                                onAdd = { addingRead = true }
                            )
                            uiState.readingBooks.isEmpty() -> EmptyLibrary(modifier = Modifier.align(Alignment.Center))
                            else -> {
                                val reading = uiState.readingBooks
                                val finishedBooks = reading.filter { it.progressFraction >= 0.99f }
                                val unfinishedBooks = reading.filter { it.progressFraction < 0.99f }
                                val full: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }

                                LazyVerticalGrid(
                                    columns = if (wide) GridCells.Adaptive(168.dp) else GridCells.Fixed(3),
                                    contentPadding = PaddingValues(start = sidePad, top = 8.dp, end = sidePad, bottom = if (wide) 48.dp else 120.dp),
                                    horizontalArrangement = Arrangement.spacedBy(if (wide) 26.dp else 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(if (wide) 26.dp else 16.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    // --- "Hoy": continuar leyendo, ritmo y último subrayado -----------------
                                    val current = uiState.currentBook
                                    if (wide && current != null) {
                                        // Ordenador: "Continúa leyendo" y las cifras del día, lado a lado.
                                        item(span = full) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                                Box(Modifier.weight(2.2f).appearIn(0, "hero", seenTiles)) {
                                                    CurrentlyReadingHero(
                                                        meta = current,
                                                        wpm = uiState.lastWpm,
                                                        onContinue = { onContinue(current.id) },
                                                        onLock = { onLockCover(current) }
                                                    )
                                                }
                                                Box(Modifier.weight(1f).appearIn(1, "stats", seenTiles)) {
                                                    StatsStrip(uiState.stats, onClick = onOpenStats, vertical = true)
                                                }
                                            }
                                        }
                                    } else {
                                        current?.let { cur ->
                                            item(span = full) {
                                                Box(Modifier.appearIn(0, "hero", seenTiles)) {
                                                    CurrentlyReadingHero(
                                                        meta = cur,
                                                        wpm = uiState.lastWpm,
                                                        onContinue = { onContinue(cur.id) },
                                                        onLock = { onLockCover(cur) }
                                                    )
                                                }
                                            }
                                        }
                                        item(span = full) { Box(Modifier.appearIn(1, "stats", seenTiles)) { StatsStrip(uiState.stats, onClick = onOpenStats) } }
                                    }
                                    itemsIndexed(unfinishedBooks, key = { _, m -> m.id }) { i, meta ->
                                        Box(Modifier.appearIn(2 + i, meta.id, seenTiles)) {
                                            CoverTile(meta, onClick = { onOpenBook(meta.id) }, onLongClick = { actionsFor = meta })
                                        }
                                    }
                                    if (finishedBooks.isNotEmpty()) {
                                        item(span = full) {
                                            LibrarySectionLabel(
                                                text = stringResource(R.string.library_section_finished),
                                                modifier = Modifier.padding(top = 10.dp, start = 4.dp)
                                            )
                                        }
                                        itemsIndexed(finishedBooks, key = { _, m -> m.id }) { i, meta ->
                                            Box(Modifier.appearIn(2 + unfinishedBooks.size + i, meta.id, seenTiles)) {
                                                CoverTile(meta, onClick = { onOpenBook(meta.id) }, onLongClick = { actionsFor = meta })
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (uiState.isImporting) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            MainDock(
                current = DockDestination.LIBRARY,
                onLibrary = {},
                onNotes = onOpenNotes,
                onStore = onOpenStore,
                onSettings = onOpenSettings,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }

    uiState.importError?.let { error ->
        BookRoomDialog(
            title = "No se pudo importar", onDismiss = viewModel::dismissError,
            confirmText = "Vale", onConfirm = viewModel::dismissError, dismissText = null
        ) { BookRoomDialogText(error) }
    }
    uiState.folderImportMessage?.let { message ->
        BookRoomDialog(
            title = "Carpeta del móvil", onDismiss = viewModel::dismissFolderMessage,
            confirmText = "Vale", onConfirm = viewModel::dismissFolderMessage, dismissText = null
        ) { BookRoomDialogText(message) }
    }

    // Menú de acciones de un libro (pulsación larga)
    actionsFor?.let { meta ->
        BookRoomDialog(
            title = meta.title, onDismiss = { actionsFor = null },
            confirmText = "Eliminar de la biblioteca", destructive = true,
            onConfirm = { pendingDelete = meta; actionsFor = null },
            dismissText = "Cerrar"
        ) {}
    }

    if (addingRead) {
        com.readriffle.app.ui.read.FinishBookSheet(
            heading = "Un libro que has leído",
            askTitleAuthor = true,
            onSave = { record, title, author -> viewModel.addExternalRead(title, author, record); addingRead = false },
            onDismiss = { addingRead = false }
        )
    }

    pendingDelete?.let { meta ->
        BookRoomDialog(
            title = "¿Eliminar \"${meta.title}\"?", onDismiss = { pendingDelete = null },
            confirmText = "Eliminar", destructive = true,
            onConfirm = { viewModel.deleteBook(meta.id); pendingDelete = null }
        ) { BookRoomDialogText("Se borrará de tu biblioteca junto con su progreso de lectura.") }
    }
}

/** Cabecera: título grande + botón de añadir con menú (archivo, carpeta vigilada). */
@Composable
internal fun LibraryHeader(
    onOpenStats: () -> Unit,
    hasFolder: Boolean,
    onAddFile: () -> Unit,
    onPickFolder: () -> Unit,
    onScanFolder: () -> Unit,
    onClearFolder: () -> Unit,
    readTab: Boolean = false,
    tabs: (@Composable () -> Unit)? = null
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ScreenTitle(text = stringResource(R.string.library_title), modifier = Modifier.weight(1f))
        tabs?.invoke()
        val addBookDescription = stringResource(R.string.library_add_book)
        Box {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = addBookDescription,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(32.dp)
                    .hoverLift(RoundedCornerShape(8.dp), lift = 1.1f, elevation = 0.dp)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onAddFile() }
                    .semantics { contentDescription = addBookDescription }
            )
        }
    }
}

/**
 * El libro que estás leyendo (rediseño 2.7): portada grande y, al lado, solo el título, el % en
 * grande, una barra fina, capítulo y tiempo restante, y el botón "Seguir". Sin caja de fondo ni
 * textos de relleno ("Continúa leyendo", autor). Mantener pulsada la portada bloquea con ella.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CurrentlyReadingHero(meta: BookMeta, wpm: Int, onContinue: () -> Unit, onLock: () -> Unit) {
    val progress = meta.progressFraction.coerceIn(0f, 1f)
    val percent = (progress * 100).roundToInt()
    val minutesRemaining = bookMinutesRemaining(meta, wpm)
    val totalPages = bookTotalPages(meta)
    val info = if (totalPages > 0) {
        "Pág. ${formatThousands(bookCurrentPage(meta))} de ${formatThousands(totalPages)} · quedan ${formatThousands(bookPagesLeft(meta))}"
    } else buildString {
        append("Cap. ").append(meta.lastChapterIndex + 1)
        if (minutesRemaining > 0) append(" · ").append(formatRemainingTime(minutesRemaining))
    }
    val primary = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(225.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        BookCoverImage(
            meta = meta,
            modifier = Modifier
                .width(150.dp)
                .fillMaxHeight()
                .shadow(8.dp, RoundedCornerShape(4.dp), ambientColor = Color(0x553C2814), spotColor = Color(0x553C2814))
                .clip(RoundedCornerShape(4.dp))
                .combinedClickable(onClick = onContinue, onLongClick = onLock)
        )
        Column(modifier = Modifier.weight(1f).fillMaxHeight().padding(vertical = 2.dp)) {
            Text(
                text = meta.title,
                fontFamily = TitleDisplayFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                lineHeight = 26.sp,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.Bottom) {
                Text("$percent", fontFamily = TitleDisplayFontFamily, fontWeight = FontWeight.Bold, fontSize = 44.sp, lineHeight = 46.sp, color = primary)
                Text(" %", fontFamily = TitleDisplayFontFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = primary, modifier = Modifier.padding(bottom = 7.dp))
            }
            Box(
                modifier = Modifier.padding(top = 6.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.outlineVariant)
            ) {
                Box(Modifier.fillMaxWidth(progress).height(4.dp).clip(RoundedCornerShape(2.dp)).background(primary))
            }
            Text(
                text = info,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp)
            )
            Row(
                modifier = Modifier.padding(top = 14.dp).fillMaxWidth().height(44.dp).clip(RoundedCornerShape(8.dp))
                    .background(primary).clickable(onClick = onContinue),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                Icon(painterResource(R.drawable.ic_play), null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(12.dp))
                Text("Seguir", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}

/**
 * Tres cifras bajo el libro actual (rediseño 2.8): hoy, racha y páginas de la semana, separadas
 * por filetes finos, sin cajas. Al tocarlas se abren las estadísticas con gráficos.
 */
@Composable
internal fun StatsStrip(stats: StatsSummary, onClick: () -> Unit, vertical: Boolean = false) {
    val rule = MaterialTheme.colorScheme.outlineVariant
    if (vertical) {
        // Ordenador: las mismas tres cifras, una debajo de otra, al lado del libro actual.
        Column(
            Modifier.fillMaxWidth().padding(top = 6.dp).height(225.dp).clickable(onClick = onClick).handCursor()
                .drawBehind { drawLine(rule, Offset(0f, 0f), Offset(0f, size.height), 1.dp.toPx()) }
                .padding(start = 26.dp)
        ) {
            val row = Modifier.weight(1f).fillMaxWidth().wrapContentHeight(Alignment.CenterVertically)
            StatCell(formatMinutes(stats.todaySeconds), "hoy", row)
            Box(Modifier.fillMaxWidth().height(1.dp).background(rule))
            StatCell(if (stats.streak == 1) "1 día" else "${stats.streak} días", "racha", row)
            Box(Modifier.fillMaxWidth().height(1.dp).background(rule))
            StatCell("${formatThousands(pagesForWords(stats.weekWords))} págs", "esta semana", row)
        }
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            .drawBehind {
                drawLine(rule, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
                drawLine(rule, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            }
            .clickable(onClick = onClick)
            .height(IntrinsicSize.Min)
            .padding(vertical = 10.dp)
    ) {
        StatCell(formatMinutes(stats.todaySeconds), "hoy", Modifier.weight(1f))
        Box(Modifier.width(1.dp).fillMaxHeight().background(rule))
        StatCell(if (stats.streak == 1) "1 día" else "${stats.streak} días", "racha", Modifier.weight(1f).padding(start = 14.dp))
        Box(Modifier.width(1.dp).fillMaxHeight().background(rule))
        StatCell("${formatThousands(pagesForWords(stats.weekWords))} págs", "esta semana", Modifier.weight(1f).padding(start = 14.dp))
    }
}

@Composable
private fun StatCell(value: String, label: String, modifier: Modifier) {
    Column(modifier = modifier) {
        Text(value, fontFamily = TitleDisplayFontFamily, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = MaterialTheme.colorScheme.onBackground, maxLines = 1)
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

internal fun formatMinutes(seconds: Int): String {
    val m = seconds / 60
    return if (m < 60) "$m min" else "${m / 60} h ${m % 60} min"
}

internal fun formatWords(words: Int): String = when {
    words >= 10_000 -> "${words / 1000}k palabras"
    words >= 1000 -> androidx.compose.ui.res.fixed(words / 1000.0, 1) + "k palabras"
    else -> "$words palabras"
}

/** Portada del libro; si no tiene, un degradado con el título (distinto por libro). */
@Composable
internal fun BookCoverImage(meta: BookMeta, modifier: Modifier = Modifier) {
    val palette = listOf(
        0xFF3D5A80 to 0xFF1F2F46, 0xFF8E4A49 to 0xFF4A2424, 0xFF4F6F52 to 0xFF273A29,
        0xFF7A5C8E to 0xFF3D2D4A, 0xFFB5833A to 0xFF5E4219, 0xFF2F6F73 to 0xFF173A3C
    )
    val (c1, c2) = palette[(meta.title.hashCode() and 0x7fffffff) % palette.size]
    Box(modifier = modifier.background(Brush.linearGradient(listOf(Color(c1), Color(c2))))) {
        if (meta.coverPath != null && File(meta.coverPath).exists()) {
            AsyncImage(
                model = File(meta.coverPath),
                contentDescription = meta.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = meta.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.92f),
                    textAlign = TextAlign.Center,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Una portada de la cuadrícula con una barra de progreso fina debajo (sin título: la portada ya lo dice). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CoverTile(meta: BookMeta, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        BookCoverImage(
            meta,
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .hoverLift(RoundedCornerShape(3.dp))
                .shadow(4.dp, RoundedCornerShape(3.dp), ambientColor = Color(0x403C2814), spotColor = Color(0x403C2814))
                .clip(RoundedCornerShape(3.dp))
        )
        Box(
            modifier = Modifier.padding(top = 7.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.outlineVariant)
        ) {
            Box(Modifier.fillMaxWidth(meta.progressFraction.coerceIn(0f, 1f)).height(3.dp).background(MaterialTheme.colorScheme.primary))
        }
    }
}

@Composable
private fun LibrarySectionLabel(text: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EmptyLibrary(modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(R.string.library_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.library_empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}


/**
 * Selector "Leyendo | Leídos": una cápsula con relieve en la que una pastilla del color de acento
 * se desliza con un muelle hasta la pestaña elegida; el icono y el texto cambian de color con
 * ella, la pestaña pulsada se hunde un poco y cada una lleva su contador.
 */
@Composable
internal fun LibraryTabs(
    tab: com.readriffle.app.viewmodel.LibraryTab,
    readingCount: Int,
    readCount: Int,
    onSelect: (com.readriffle.app.viewmodel.LibraryTab) -> Unit
) {
    // Pestañas de texto (rediseño 2.7): la activa en negrita con un subrayado verde; sin píldora.
    val primary = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        listOf(
            Triple(com.readriffle.app.viewmodel.LibraryTab.READING, "Leyendo", readingCount),
            Triple(com.readriffle.app.viewmodel.LibraryTab.READ, "Leídos", readCount)
        ).forEach { (t, label, count) ->
            val sel = t == tab
            val underline by androidx.compose.animation.core.animateFloatAsState(if (sel) 1f else 0f, label = "subrayado")
            Column(
                Modifier.width(IntrinsicSize.Max)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(t) }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        label, fontSize = 16.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                        color = if (sel) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (count > 0) {
                        Text(
                            " $count", fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Box(
                    Modifier.padding(top = 5.dp).fillMaxWidth(underline).height(2.5.dp)
                        .clip(RoundedCornerShape(2.dp)).background(primary)
                )
            }
        }
    }
}

/**
 * Sección Leídos: cifras del año y tu media (contando hacia arriba) y, debajo, las portadas por
 * año, entrando una tras otra, cada una con sus estrellas rellenándose.
 */
@Composable
private fun ReadShelf(
    wide: Boolean = false,
    entries: List<com.readriffle.app.data.ratings.ReadEntry>,
    onOpen: (String) -> Unit,
    onAdd: () -> Unit
) {
    val full: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    val stats = remember(entries) { com.readriffle.app.ui.read.readShelfStats(entries) }
    val seen = remember { mutableSetOf<Any>() }
    val byYear = remember(entries) {
        entries.groupBy { com.readriffle.app.platform.dateParts(it.record.finishedAtMillis).year }.entries.sortedByDescending { it.key }.associate { it.key to it.value }
    }
    if (entries.isEmpty()) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 32.dp).padding(bottom = 80.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            com.readriffle.app.ui.read.StarRating(10, size = 30.dp, spacing = 6.dp, modifier = Modifier.appearIn(0), appearDelayMs = 200)
            Spacer(Modifier.height(18.dp))
            Text("Aún no hay libros leídos", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.appearIn(1))
            Spacer(Modifier.height(8.dp))
            Text(
                "Cuando termines un libro te preguntaré qué te ha parecido. También puedes apuntar libros que leíste fuera de la app.",
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.appearIn(2)
            )
            Text(
                "Apuntar un libro leído", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.appearIn(3).padding(top = 20.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary)
                    .clickable(onClick = onAdd).padding(horizontal = 24.dp, vertical = 13.dp)
            )
        }
        return
    }
    val sidePad = if (wide) 40.dp else 20.dp
    LazyVerticalGrid(
        columns = if (wide) GridCells.Adaptive(168.dp) else GridCells.Fixed(3),
        contentPadding = PaddingValues(start = sidePad, top = 8.dp, end = sidePad, bottom = if (wide) 48.dp else 120.dp),
        horizontalArrangement = Arrangement.spacedBy(if (wide) 26.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(if (wide) 28.dp else 18.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(span = full) {
            Row(Modifier.then(if (wide) Modifier.widthIn(max = 720.dp) else Modifier), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val year = com.readriffle.app.ui.read.animatedNumber(stats.thisYear.toFloat())
                val total = com.readriffle.app.ui.read.animatedNumber(stats.total.toFloat(), delayMs = 80)
                val avg = com.readriffle.app.ui.read.animatedNumber((stats.averageHalfStars ?: 0f) / 2f, delayMs = 160)
                StatCell("${kotlin.math.round(year).toInt()}", "este año", Modifier.weight(1f).appearIn(0, "s0", seen))
                StatCell("${kotlin.math.round(total).toInt()}", "en total", Modifier.weight(1f).appearIn(1, "s1", seen))
                StatCell(
                    if (stats.averageHalfStars == null) "—" else com.readriffle.app.ui.read.formatOneDecimal(avg) + " / 5", "tu media",
                    Modifier.weight(1f).appearIn(2, "s2", seen)
                )
            }
        }
        var index = 3
        byYear.forEach { (year, list) ->
            item(span = full, key = "y$year") {
                LibrarySectionLabel(text = "$year · ${list.size} ${if (list.size == 1) "libro" else "libros"}", modifier = Modifier.padding(top = 6.dp, start = 4.dp))
            }
            list.forEach { e ->
                val i = index++
                item(key = e.key) {
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val press by androidx.compose.animation.core.animateFloatAsState(if (pressed) 0.95f else 1f, label = "pulsar")
                    Column(
                        Modifier.appearIn(i, e.key, seen)
                            .graphicsLayer { scaleX = press; scaleY = press }
                            .clickable(interactionSource = interaction, indication = null) { onOpen(e.key) }
                    ) {
                        com.readriffle.app.ui.read.ReadCover(
                            e.title, e.coverPath,
                            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                                .hoverLift(RoundedCornerShape(10.dp))
                                .shadow(6.dp, RoundedCornerShape(10.dp))
                                .clip(RoundedCornerShape(10.dp))
                        )
                        com.readriffle.app.ui.read.StarRating(
                            e.record.rating, size = 13.dp, spacing = 2.dp,
                            animateOnAppear = e.key !in seen, appearDelayMs = 200 + (i * 45).coerceAtMost(420),
                            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)
                        )
                        Text(
                            e.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center, lineHeight = 16.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
