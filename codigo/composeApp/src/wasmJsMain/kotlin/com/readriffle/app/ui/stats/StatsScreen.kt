package com.readriffle.app.ui.stats

import com.readriffle.app.ui.common.pagesForWords
import com.readriffle.app.ui.common.formatThousands
import com.readriffle.app.theme.TitleDisplayFontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.readriffle.app.R
import com.readriffle.app.data.stats.StatsRepository
import com.readriffle.app.data.stats.StatsSummary
import com.readriffle.app.ui.common.ScreenTitle
import com.readriffle.app.ui.library.formatMinutes
import com.readriffle.app.platform.LocalDate

/**
 * Estadísticas de lectura (rediseño 2.8): menos texto y más gráficos. Arriba tres cifras (hoy,
 * racha, semana); después barras de los últimos 7 días y de las últimas 12 semanas (en páginas o
 * en minutos), los totales en una tabla con filetes y el calendario de actividad.
 * Páginas = palabras / [WORDS_PER_PAGE] (ver ReadingTimeFormat.kt).
 */
@Composable
fun StatsScreen(repository: StatsRepository, onBack: () -> Unit) {
    val stats by produceState(StatsSummary()) { value = repository.summary() }
    BackHandler(onBack = onBack)
    StatsContent(stats, onBack)
}

@Composable
internal fun StatsContent(stats: StatsSummary, onBack: () -> Unit, today: LocalDate = LocalDate.now()) {
    var inPages by remember { mutableStateOf(true) }
    val todayEpoch = today.toEpochDay()
    val value: (Long) -> Int = { d ->
        val ds = stats.days[d]
        if (inPages) pagesForWords(ds?.words ?: 0) else (ds?.seconds ?: 0) / 60
    }
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp).padding(bottom = 40.dp)
        ) {
            Box(
                modifier = Modifier.padding(top = 8.dp).offset(x = (-12).dp).size(48.dp).clip(CircleShape).clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(painterResource(R.drawable.ic_arrow_back), "Volver", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            }
            ScreenTitle("Estadísticas")

            // Tres cifras grandes
            Row(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                BigNumber(formatMinutes(stats.todaySeconds), "hoy", Modifier.weight(1f))
                BigNumber(if (stats.streak == 1) "1 día" else "${stats.streak} días", "racha", Modifier.weight(1f))
                BigNumber("${formatThousands(pagesForWords(stats.weekWords))}", "págs esta semana", Modifier.weight(1f))
            }

            // Páginas | Minutos
            Row(Modifier.padding(top = 26.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToggleChip("Páginas", inPages) { inPages = true }
                ToggleChip("Minutos", !inPages) { inPages = false }
            }

            SectionLabel("Últimos 7 días")
            val letters = listOf("L", "M", "X", "J", "V", "S", "D")
            val week = (6 downTo 0).map { todayEpoch - it }
            BarChart(
                values = week.map(value),
                labels = week.map { letters[LocalDate.ofEpochDay(it).dayOfWeek.value - 1] },
                highlightLast = true,
                height = 150.dp
            )

            SectionLabel("Últimas 12 semanas")
            val mondayThis = todayEpoch - (today.dayOfWeek.value - 1)
            val weeks = (11 downTo 0).map { mondayThis - it * 7L }
            BarChart(
                values = weeks.map { start -> (0..6).sumOf { value(start + it) } },
                labels = weeks.mapIndexed { i, start -> if (i % 3 == 0 || i == 11) LocalDate.ofEpochDay(start).dayOfMonth.toString() else "" },
                highlightLast = true,
                height = 120.dp,
                showValues = false
            )

            SectionLabel("En total")
            val rule = MaterialTheme.colorScheme.outlineVariant
            val totals = listOf(
                formatThousands(pagesForWords(stats.totalWords)) to "páginas leídas",
                formatMinutes(stats.totalSeconds) to "tiempo leyendo",
                (if (stats.averageWpm > 0) "${stats.averageWpm} ppm" else "—") to "ritmo medio",
                (if (stats.bestStreak == 1) "1 día" else "${stats.bestStreak} días") to "mejor racha",
                "${stats.activeDays}" to "días leyendo",
                formatThousands(stats.totalWords) to "palabras"
            )
            Box(Modifier.fillMaxWidth().height(1.dp).background(rule))
            totals.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    row.forEachIndexed { i, (v, l) ->
                        if (i == 1) Box(Modifier.width(1.dp).fillMaxHeight().background(rule))
                        Column(Modifier.weight(1f).padding(start = if (i == 1) 16.dp else 0.dp, top = 11.dp, bottom = 11.dp)) {
                            Text(v, fontFamily = TitleDisplayFontFamily, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = MaterialTheme.colorScheme.onBackground, maxLines = 1)
                            Text(l, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(rule))
            }

            SectionLabel("Calendario")
            Heatmap(stats)
            Text(
                "Cada cuadrito es un día: cuanto más oscuro, más has leído. Una página son 250 palabras, así cuenta igual en el móvil y en el Kindle.",
                fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
    }
}

private fun number(n: Int): String = com.readriffle.app.platform.formatInt(n)
@Composable
private fun BigNumber(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, fontFamily = TitleDisplayFontFamily, fontWeight = FontWeight.Bold, fontSize = 26.sp, color = MaterialTheme.colorScheme.primary, maxLines = 1)
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun ToggleChip(label: String, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Text(
        label, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
        color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clip(shape)
            .background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
            .border(1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 26.dp, bottom = 10.dp)
    )
}

/**
 * Gráfico de barras sencillo: una barra por valor, con la cifra encima y la etiqueta debajo.
 * La última (hoy / esta semana) en ocre; las demás en verde. Línea base fina.
 */
@Composable
private fun BarChart(values: List<Int>, labels: List<String>, highlightLast: Boolean, height: androidx.compose.ui.unit.Dp, showValues: Boolean = true) {
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    val primary = MaterialTheme.colorScheme.primary
    val highlight = MaterialTheme.colorScheme.secondary
    val rule = MaterialTheme.colorScheme.outlineVariant
    Column {
        Row(
            Modifier.fillMaxWidth().height(height),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            values.forEachIndexed { i, v ->
                val last = highlightLast && i == values.lastIndex
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    if (showValues && v > 0) Text(
                        formatThousands(v), fontSize = 11.sp, maxLines = 1,
                        fontWeight = if (last) FontWeight.Bold else FontWeight.Normal,
                        color = if (last) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val frac = v.toFloat() / max
                    Box(
                        Modifier.padding(top = 3.dp).fillMaxWidth()
                            .fillMaxHeight(if (v > 0) (frac * (if (showValues) 0.82f else 1f)).coerceAtLeast(0.02f) else 0.02f)
                            .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                            .background(if (v <= 0) rule else if (last) highlight else primary)
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(rule))
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            labels.forEach { l ->
                Text(l, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.weight(1f), maxLines = 1)
            }
        }
    }
}

/** Calendario de 18 semanas (columnas) × 7 días (filas); la última columna es la semana actual. */
@Composable
private fun Heatmap(stats: StatsSummary) {
    val weeks = 18
    val accent = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f)
    val today = LocalDate.now()
    val todayEpoch = today.toEpochDay()
    // Lunes de la semana actual
    val mondayThis = todayEpoch - (today.dayOfWeek.value - 1)
    val maxSeconds = (stats.days.values.maxOfOrNull { it.seconds } ?: 0).coerceAtLeast(600)
    Box(modifier = Modifier.fillMaxWidth()) {
        Canvas(modifier = Modifier.fillMaxWidth().height(130.dp)) {
            val gap = 4.dp.toPx()
            val cell = ((size.width - gap * (weeks - 1)) / weeks).coerceAtMost((size.height - gap * 6) / 7)
            val totalW = cell * weeks + gap * (weeks - 1)
            val startX = (size.width - totalW) / 2f
            for (w in 0 until weeks) {
                for (d in 0 until 7) {
                    val day = mondayThis - (weeks - 1 - w) * 7L + d
                    if (day > todayEpoch) continue
                    val secs = stats.days[day]?.seconds ?: 0
                    val color = if (secs <= 0) empty else {
                        val t = (secs.toFloat() / maxSeconds).coerceIn(0f, 1f)
                        accent.copy(alpha = 0.25f + 0.75f * t)
                    }
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(startX + w * (cell + gap), d * (cell + gap)),
                        size = Size(cell, cell),
                        cornerRadius = CornerRadius(cell * 0.28f)
                    )
                }
            }
        }
    }
}
