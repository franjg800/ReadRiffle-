package com.readriffle.app.ui.player

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.readriffle.app.R
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.widthIn
import com.readriffle.app.audio.NarrationPlayer
import com.readriffle.app.data.tts.NarrationVoiceOption
import com.readriffle.app.ui.common.squircleShape
import com.readriffle.app.platform.File
import kotlin.math.roundToInt

/**
 * Pantalla del audiolibro, igual que la de Android: portada, título/autor y controles grandes, sin
 * el texto del libro. El estado vive en [NarrationPlayer], que usa las voces del navegador.
 *
 * Al reanudar siempre se pasa por [NarrationPlayer.start]: recupera la posición más reciente por si
 * se ha seguido leyendo en RSVP o en modo normal. En la web la narración se para al salir de esta
 * pantalla, porque un navegador no tiene un servicio que siga sonando por detrás.
 */
@Composable
fun PlayerScreen(bookId: String, narration: NarrationPlayer, onExit: () -> Unit) {
    val state by narration.state.collectAsState()

    DisposableEffect(bookId) {
        narration.start(bookId)
        com.readriffle.app.platform.keepScreenOn(true)
        onDispose {
            narration.pause()
            com.readriffle.app.platform.keepScreenOn(false)
        }
    }

    BackHandler(onBack = onExit)

    val s = state
    var voiceMenuOpen by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (s == null || s.bookId != bookId || s.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.player_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .widthIn(max = 560.dp).align(Alignment.Center)
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    PlayerIconButton(
                        iconRes = R.drawable.ic_close,
                        contentDescription = stringResource(R.string.player_exit),
                        onClick = onExit
                    )
                    Box {
                        PlayerIconButton(
                            iconRes = R.drawable.ic_settings,
                            contentDescription = stringResource(R.string.player_voice_picker),
                            onClick = { voiceMenuOpen = true },
                            tinted = false
                        )
                        VoicePickerMenu(
                            expanded = voiceMenuOpen,
                            onDismiss = { voiceMenuOpen = false },
                            voices = s.availableVoices,
                            selectedVoiceId = s.selectedVoiceId,
                            onSelect = { voiceId ->
                                narration.setVoice(voiceId)
                                voiceMenuOpen = false
                            }
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                CoverArt(
                    coverPath = s.coverPath,
                    title = s.bookTitle,
                    modifier = Modifier.weight(6f, fill = false).aspectRatio(2f / 3f)
                )

                Spacer(Modifier.height(36.dp))

                Text(
                    text = s.bookTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = s.author,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.player_chapter_of, s.chapterIndex + 1, s.totalChapters) +
                        " · " + s.chapterTitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(20.dp))

                NarrationSeekBar(
                    fraction = s.chapterProgressFraction,
                    elapsedSeconds = s.elapsedSeconds,
                    totalSeconds = s.totalSeconds,
                    onSeek = { frac -> narration.seekToFraction(frac) }
                )

                Spacer(Modifier.height(28.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    PlayerIconButton(
                        iconRes = R.drawable.ic_skip_previous,
                        contentDescription = stringResource(R.string.player_previous_chapter),
                        onClick = { narration.skipPrevious() },
                        size = 40.dp
                    )
                    SkipSecondsButton(
                        label = stringResource(R.string.player_skip_back_label),
                        description = stringResource(R.string.player_skip_back),
                        onClick = { narration.skipSeconds(-10) }
                    )
                    PlayPauseButton(
                        isPlaying = s.isPlaying,
                        onClick = {
                            narration.unlock()
                            if (s.isPlaying) narration.pause() else narration.start(bookId)
                        }
                    )
                    SkipSecondsButton(
                        label = stringResource(R.string.player_skip_forward_label),
                        description = stringResource(R.string.player_skip_forward),
                        onClick = { narration.skipSeconds(10) }
                    )
                    PlayerIconButton(
                        iconRes = R.drawable.ic_skip_next,
                        contentDescription = stringResource(R.string.player_next_chapter),
                        onClick = { narration.skipNext() },
                        size = 40.dp
                    )
                }

                Spacer(Modifier.height(32.dp))

                SpeedControl(
                    speed = s.speechRate,
                    onSpeedChange = { narration.setSpeed(it) }
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    text = if (s.availableVoices.isEmpty()) "No he encontrado voces en español en este dispositivo"
                        else stringResource(R.string.player_free_voice_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                )

                Spacer(Modifier.weight(1f))
            }
        }
    }
}

/**
 * Menú desplegable con hasta tres voces (ver [NarrationService]); si el dispositivo solo ofrece
 * una, se explica en vez de mostrar un menú vacío -- pedido explícito: "no sé si puedes añadir
 * más voces... si hay más tipos, añádele dos más, que haya tres".
 */
@Composable
private fun VoicePickerMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    voices: List<NarrationVoiceOption>,
    selectedVoiceId: String,
    onSelect: (String) -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        Text(
            text = stringResource(R.string.player_voice_picker_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        if (voices.size <= 1) {
            Text(
                text = stringResource(R.string.player_voice_only_one),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp).fillMaxWidth()
            )
        } else {
            voices.forEach { voice ->
                val selected = voice.id == selectedVoiceId
                DropdownMenuItem(
                    text = {
                        Text(
                            text = voice.label,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    },
                    onClick = { onSelect(voice.id) }
                )
            }
        }
    }
}

@Composable
private fun CoverArt(coverPath: String?, title: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        if (coverPath != null) {
            AsyncImage(
                model = File(coverPath),
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Box(modifier = Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PlayPauseButton(isPlaying: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(76.dp)
            .clip(squircleShape(76.dp))
            .background(MaterialTheme.colorScheme.primary)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
            contentDescription = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(30.dp)
        )
    }
}

@Composable
private fun PlayerIconButton(
    iconRes: Int,
    contentDescription: String?,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 44.dp,
    tinted: Boolean = true
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(squircleShape(size))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (tinted) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(size * 0.42f)
            )
        } else {
            // Icono a color (el engranaje de ajustes) -- sin tinte, para no perder sus colores.
            androidx.compose.foundation.Image(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                modifier = Modifier.size(size * 0.5f)
            )
        }
    }
}

/**
 * Botón "±10 segundos": pedido explícito ("las típicas flechitas de 10 segundos más o menos").
 * En vez de un icono con una cifra incrustada (frágil de dibujar a mano en vectorial), el texto
 * "−10"/"+10" hace de icono -- legible, sin ambigüedad y a juego con la estética tipográfica de
 * la app.
 */
@Composable
private fun SkipSecondsButton(label: String, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(squircleShape(44.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Barra de progreso del capítulo, ahora arrastrable (antes era un simple [androidx.compose.material3.LinearProgressIndicator]
 * de solo lectura) -- pedido explícito: "que la barra de progreso del audio sea interactiva y
 * podamos colocar el sitio donde queramos oír... no solo que marque el progreso, sino que
 * podamos adelantar o atrasar con esa misma barra". Muestra además el tiempo transcurrido y el
 * total estimados, como un reproductor de podcasts.
 */
@Composable
private fun NarrationSeekBar(
    fraction: Float,
    elapsedSeconds: Int,
    totalSeconds: Int,
    onSeek: (Float) -> Unit
) {
    var draggingFraction by remember { mutableStateOf<Float?>(null) }
    val displayedFraction = (draggingFraction ?: fraction).coerceIn(0f, 1f)
    val displayedElapsed = draggingFraction?.let { (it * totalSeconds).roundToInt() } ?: elapsedSeconds
    val description = stringResource(R.string.player_seek_bar)

    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Slider(
            value = displayedFraction,
            onValueChange = { draggingFraction = it },
            onValueChangeFinished = {
                val finalFraction = draggingFraction
                draggingFraction = null
                if (finalFraction != null) onSeek(finalFraction)
            },
            valueRange = 0f..1f,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = description },
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
            )
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Text(
                text = stringResource(
                    R.string.player_time_format,
                    formatMmSs(displayedElapsed),
                    formatMmSs(totalSeconds)
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatMmSs(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val minutes = safe / 60
    val seconds = safe % 60
    return "$minutes:${seconds.toString().padStart(2, '0')}"
}

/** Control de velocidad de la voz (0,5x a 2x) -- mismo lenguaje visual que el resto de sliders de la app. */
@Composable
private fun SpeedControl(speed: Float, onSpeedChange: (Float) -> Unit) {
    var localSpeed by remember(speed) { mutableFloatStateOf(speed) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.player_speed_format, localSpeed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = localSpeed,
            onValueChange = { localSpeed = it },
            onValueChangeFinished = { onSpeedChange(localSpeed) },
            valueRange = 0.5f..2.0f,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier.fillMaxWidth(0.7f)
        )
    }
}
