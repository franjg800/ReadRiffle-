package com.readriffle.app.ui.store

import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import com.readriffle.app.theme.TitleDisplayFontFamily
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.readriffle.app.R
import com.readriffle.app.data.store.SavedStore
import com.readriffle.app.data.store.StoreLinksRepository
import com.readriffle.app.data.store.SuggestedStore
import com.readriffle.app.ui.common.BookRoomDialog
import com.readriffle.app.ui.common.BookRoomDialogText
import com.readriffle.app.ui.common.BookRoomTextField
import com.readriffle.app.ui.common.LocalWide
import com.readriffle.app.ui.common.ScreenTitle
import com.readriffle.app.ui.common.desktopCentered
import com.readriffle.app.platform.openUrl
import com.readriffle.app.platform.rememberFilePicker
import kotlinx.coroutines.launch

/** Las dos vistas de la sección Tienda en la web: tarjetas y añadir enlace. */
private sealed interface StoreMode {
    data object Home : StoreMode
    data object Add : StoreMode
}

/**
 * Sección Tienda (versión web): las mismas fichas y sugerencias que en Android. Una web no puede
 * meter otra web dentro, así que las tiendas se abren en el navegador; si aún no está guardada, al
 * volver se ofrece guardarla. Lo que descargues queda en Archivos y entra en la Biblioteca con
 * «Importar EPUB descargado».
 *
 * @param onImportEpub guarda los bytes de un EPUB en la biblioteca.
 * @param dock la barra inferior (`MainDock` con Tienda activa).
 */
@Composable
fun WebStoreScreen(
    links: StoreLinksRepository,
    onImportEpub: suspend (ByteArray) -> Unit,
    dock: @Composable BoxScope.() -> Unit
) {
    var stores by remember { mutableStateOf(links.savedStores()) }
    var mode by remember { mutableStateOf<StoreMode>(StoreMode.Home) }
    var message by remember { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val importPicker = rememberFilePicker(".epub,application/epub+zip", multiple = true) { files ->
        scope.launch {
            var ok = 0
            var failed = 0
            for (f in files) runCatching { onImportEpub(f.bytes) }.onSuccess { ok++ }.onFailure { failed++ }
            message = when {
                failed == 0 && ok == 1 -> "Libro añadido a tu biblioteca"
                failed == 0 -> "$ok libros añadidos a tu biblioteca"
                ok == 0 -> "No se pudo importar: ¿es un EPUB?"
                else -> "$ok añadidos, $failed con error"
            }
        }
    }
    // Se abre en el mismo toque (si no, Safari bloquea la pestaña nueva).
    val open: (String) -> Unit = { url ->
        openUrl(url)
        if (stores.none { it.url == url }) naming = url
    }

    BackHandler(enabled = mode == StoreMode.Add) { mode = StoreMode.Home }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding).desktopCentered(900.dp)) {
            when (mode) {
                StoreMode.Home -> StoreHome(
                    stores = stores,
                    suggestions = StoreLinksRepository.pendingSuggestions(stores),
                    onOpen = open,
                    onAdd = { mode = StoreMode.Add },
                    onImport = importPicker,
                    onRemove = { links.remove(it.url); stores = links.savedStores() }
                )
                StoreMode.Add -> AddStoreContent(
                    canCancel = true,
                    onCancel = { mode = StoreMode.Home },
                    onSubmit = { url -> mode = StoreMode.Home; open(url) }
                )
            }
            dock()
        }
    }

    message?.let { text ->
        BookRoomDialog(title = text, onDismiss = { message = null }, confirmText = "Vale", onConfirm = { message = null }, dismissText = null) {}
    }

    naming?.let { url ->
        var name by remember(url) {
            mutableStateOf(StoreLinksRepository.SUGGESTED.firstOrNull { it.url == url }?.name ?: StoreLinksRepository.defaultName(url))
        }
        val save = { links.save(url, name); stores = links.savedStores(); naming = null }
        BookRoomDialog(
            title = stringResource(R.string.store_save_title),
            onDismiss = { naming = null },
            confirmText = stringResource(R.string.store_save_confirm),
            dismissText = stringResource(R.string.store_link_cancel),
            confirmEnabled = name.isNotBlank(),
            onConfirm = save
        ) {
            BookRoomTextField(
                value = name, onValueChange = { name = it },
                placeholder = stringResource(R.string.store_name_hint),
                onAction = { if (name.isNotBlank()) save() }
            )
        }
    }
}

@Composable
private fun StoreHeader(subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 8.dp)) {
        ScreenTitle(text = stringResource(R.string.store_title))
        Spacer(Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Colores del logo de BookRoom (casa verde + libros mostaza, teja y turquesa). Cada tienda se
 * pinta como la portada de un libro de la estantería, alternando estos tonos.
 */
private val ShelfColors = listOf(
    Color(0xFF0C3D35), // verde del tejado
    Color(0xFFC8932A), // mostaza
    Color(0xFFC55436), // teja
    Color(0xFF0F8C93)  // turquesa
)

/**
 * Inicio de la sección Tienda (rediseño 2.7, "fichas de biblioteca"): cada tienda es una ficha de
 * papel con una franja del color del logo arriba, su inicial en grande, el nombre y el dominio.
 * Dos por fila; la última es un hueco punteado para añadir otra. Mantén pulsada para quitarla.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StoreHome(
    stores: List<SavedStore>,
    suggestions: List<SuggestedStore>,
    onOpen: (String) -> Unit,
    onAdd: () -> Unit,
    onImport: () -> Unit,
    onRemove: (SavedStore) -> Unit
) {
    var toRemove by remember { mutableStateOf<SavedStore?>(null) }
    val columns = if (LocalWide.current) 4 else 2
    val slots: List<SavedStore?> = stores + listOf(null)
    val rows = slots.chunked(columns)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { StoreHeader(stringResource(R.string.store_home_subtitle)) }
        if (stores.isNotEmpty()) item { ShelfLabel(pluralStores(stores.size)) }
        itemsIndexed(rows) { rowIdx, row ->
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                for (i in 0 until columns) {
                    val slotIdx = rowIdx * columns + i
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        if (i < row.size) {
                            val store = row[i]
                            if (store == null) AddStoreCard(onAdd)
                            else StoreCard(
                                store = store,
                                color = ShelfColors[slotIdx % ShelfColors.size],
                                modifier = Modifier.combinedClickable(
                                    onClick = { onOpen(store.url) },
                                    onLongClick = { toRemove = store }
                                )
                            )
                        }
                    }
                }
            }
        }
        // Solo en la web: lo que se descarga en el navegador hay que elegirlo a mano.
        item {
            Box(Modifier.padding(top = 10.dp)) {
                RuledList(listOf(Triple("Importar EPUB descargado", "Elige en Archivos el libro que has bajado de una tienda", onImport)))
            }
        }
        if (suggestions.isNotEmpty()) {
            item { Box(Modifier.padding(top = 10.dp)) { ShelfLabel(stringResource(R.string.store_suggested_title)) } }
            item { SuggestedStores(suggestions, onOpen) }
        }
    }

    toRemove?.let { store ->
        BookRoomDialog(
            title = stringResource(R.string.store_remove_title, store.name),
            onDismiss = { toRemove = null },
            confirmText = stringResource(R.string.store_remove_confirm), destructive = true,
            dismissText = stringResource(R.string.store_link_cancel),
            onConfirm = { onRemove(store); toRemove = null }
        ) {}
    }
}

private fun pluralStores(n: Int) = if (n == 1) "1 tienda guardada" else "$n tiendas guardadas"

@Composable
private fun ShelfLabel(text: String) {
    Text(
        text = text.uppercase(),
        fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/**
 * Tiendas sugeridas: una lista con filetes, más discreta que las fichas para que se distinga de
 * las tiendas propias. Al tocar una se abre; si se guarda, pasa a ser una ficha y sale de aquí.
 */
@Composable
private fun SuggestedStores(suggestions: List<SuggestedStore>, onOpen: (String) -> Unit) {
    RuledList(suggestions.map { s -> Triple(s.name, s.note) { onOpen(s.url) } })
}

/** Lista de filas pulsables (nombre y una línea de detalle) separadas por filetes. */
@Composable
private fun RuledList(rows: List<Triple<String, String, () -> Unit>>) {
    val rule = MaterialTheme.colorScheme.outlineVariant
    Column(Modifier.fillMaxWidth()) {
        rows.forEach { (name, note, onClick) ->
            Box(Modifier.fillMaxWidth().height(1.dp).background(rule))
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        name, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        note, fontSize = 12.sp, lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text("›", fontSize = 22.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 12.dp))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(rule))
    }
}

/** Ficha de una tienda: papel claro, filete, franja de color arriba e inicial grande. */
@Composable
private fun StoreCard(store: SavedStore, color: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(6.dp)
    val rule = MaterialTheme.colorScheme.outlineVariant
    val bg = MaterialTheme.colorScheme.background
    // En claro, papel algo más blanco que el fondo; en oscuro, la superficie del tema.
    val paper = if (bg.luminance() > 0.5f) lerp(bg, Color.White, 0.45f) else MaterialTheme.colorScheme.surface
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(2.dp, shape, ambientColor = Color(0x203C2814), spotColor = Color(0x203C2814))
            .clip(shape)
            .background(paper)
            .border(1.dp, rule, shape)
    ) {
        Box(Modifier.padding(horizontal = 14.dp).fillMaxWidth().height(3.dp).background(color))
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 12.dp)) {
            Text(
                store.name.trim().firstOrNull()?.uppercase() ?: "?",
                fontFamily = TitleDisplayFontFamily, fontWeight = FontWeight.Bold,
                fontSize = 46.sp, lineHeight = 50.sp, color = color
            )
            Box(Modifier.padding(top = 6.dp, bottom = 8.dp).fillMaxWidth().height(1.dp).background(rule))
            Text(
                store.name, maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                StoreLinksRepository.host(store.url), maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Hueco para añadir otra tienda: una ficha vacía con borde punteado. */
@Composable
private fun AddStoreCard(onAdd: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val rule = MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .heightIn(min = 150.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onAdd)
            .drawBehind {
                drawRoundRect(
                    color = rule,
                    cornerRadius = CornerRadius(6.dp.toPx()),
                    style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("+", fontSize = 28.sp, color = accent, fontWeight = FontWeight.Medium)
            Text(
                stringResource(R.string.store_add_card), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                color = accent
            )
            Text(
                stringResource(R.string.store_add_card_hint), fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AddStoreContent(canCancel: Boolean, onCancel: () -> Unit, onSubmit: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val submit = {
        val url = StoreLinksRepository.normalize(text)
        if (url == null) error = true else onSubmit(url)
    }
    val accent = MaterialTheme.colorScheme.primary

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        StoreHeader(stringResource(R.string.store_link_subtitle))
        Spacer(Modifier.height(20.dp))
        StoreTextField(
            value = text, onValueChange = { text = it; error = false },
            placeholder = stringResource(R.string.store_link_placeholder),
            keyboardType = KeyboardType.Uri, onGo = { submit() }
        )
        if (error) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.store_link_invalid), fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.clip(RoundedCornerShape(24.dp)).background(accent).clickable { submit() }
                    .padding(horizontal = 26.dp, vertical = 12.dp)
            ) {
                Text(stringResource(R.string.store_link_open), color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Medium)
            }
            if (canCancel) TextButton(onClick = onCancel) { Text(stringResource(R.string.store_link_cancel)) }
        }
    }
}

@Composable
private fun StoreTextField(
    value: String, onValueChange: (String) -> Unit, placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Text, onGo: () -> Unit = {}
) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface).padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        if (value.isEmpty()) {
            Text(placeholder, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
        }
        BasicTextField(
            value = value, onValueChange = onValueChange, singleLine = true,
            textStyle = TextStyle(fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { onGo() }),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
