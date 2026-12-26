package com.readriffle.app.data.stats

import com.readriffle.app.platform.appFilesDir
import com.readriffle.app.platform.System
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import com.readriffle.app.platform.File
import com.readriffle.app.platform.LocalDate

/** Lo leído en un día concreto (día = días desde 1970 en la zona horaria del móvil). */
@Serializable
data class DayStat(val epochDay: Long, val seconds: Int = 0, val words: Int = 0)

@Serializable
private data class StatsFile(val days: List<DayStat> = emptyList())

/** Resumen ya calculado para pintar la pantalla de estadísticas y la tarjeta de "Hoy". */
data class StatsSummary(
    val days: Map<Long, DayStat> = emptyMap(),
    val todaySeconds: Int = 0,
    val todayWords: Int = 0,
    val weekSeconds: Int = 0,
    val weekWords: Int = 0,
    val totalSeconds: Int = 0,
    val totalWords: Int = 0,
    val streak: Int = 0,
    val bestStreak: Int = 0,
    /** Palabras por minuto medias de toda la historia (0 si aún no hay datos suficientes). */
    val averageWpm: Int = 0,
    val activeDays: Int = 0
)

/**
 * Estadísticas de OTRO aparato tal como están en Drive (`stats_<aparato>.json` en la carpeta
 * ReadRiffle). Mismo formato que escribe este navegador y que escribe el Kindle.
 */
@Serializable
data class DeviceStatsFile(
    val device: String = "",
    val name: String = "",
    val updatedAtMillis: Long = 0L,
    val days: List<DayStat> = emptyList()
)

/**
 * Registro de actividad de lectura: tiempo y palabras por día. Lo de este navegador se guarda en un
 * JSON propio (no en el índice de la biblioteca). Al sincronizar, cada aparato sube SOLO su
 * archivo `stats_<aparato>.json` a Drive y se baja los de los demás a `remote_stats/`: las cifras
 * de cada día se suman al mostrarlas, así nadie pisa lo de nadie.
 */
class StatsRepository {
    private val dir = appFilesDir
    private val file = File(dir, "reading_stats.json")
    private val remoteDir = File(dir, "remote_stats")
    private val idFile = File(dir, "stats_device_id")
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    private fun read(): StatsFile =
        if (!file.exists()) StatsFile() else runCatching { json.decodeFromString<StatsFile>(file.readText()) }.getOrDefault(StatsFile())

    /** Lo de este aparato más lo de los demás (Kindle, tablet...), sumado por día. */
    private fun readAll(): List<DayStat> {
        val all = read().days.toMutableList()
        remoteDir.listFiles().filter { f -> f.name.endsWith(".json") }.forEach { f ->
            runCatching { json.decodeFromString<DeviceStatsFile>(f.readText()) }.getOrNull()?.let { all += it.days }
        }
        return all.groupBy { it.epochDay }.map { (day, list) ->
            DayStat(day, list.sumOf { it.seconds }, list.sumOf { it.words })
        }
    }

    /** Identificador fijo de este aparato para su archivo de estadísticas en Drive. */
    private fun deviceId(): String {
        idFile.takeIf { it.exists() }?.readText()?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val id = "web-" + com.readriffle.app.platform.UUID.randomUUID().toString().replace("-", "").take(12)
        idFile.writeText(id)
        return id
    }

    /** Nombre del archivo de este aparato en Drive. */
    suspend fun ownFileName(): String = withContext(Dispatchers.Default) { mutex.withLock { "stats_${deviceId()}.json" } }

    /** Las estadísticas de ESTE aparato, listas para subir. */
    suspend fun exportOwn(): String = withContext(Dispatchers.Default) {
        mutex.withLock {
            json.encodeToString(
                DeviceStatsFile(deviceId(), com.readriffle.app.platform.deviceName(), System.currentTimeMillis(), read().days.sortedBy { it.epochDay })
            )
        }
    }

    /** Guarda las estadísticas de otro aparato bajadas de Drive. */
    suspend fun saveRemote(name: String, text: String) = withContext(Dispatchers.Default) {
        if (!name.matches(Regex("stats_[A-Za-z0-9_.-]+\\.json"))) return@withContext
        if (runCatching { json.decodeFromString<DeviceStatsFile>(text) }.isFailure) return@withContext
        mutex.withLock {
            remoteDir.mkdirs()
            File(remoteDir, name).writeText(text)
        }
    }

    /** Quita las de aparatos que ya no están en Drive. */
    suspend fun pruneRemote(keep: Set<String>) = withContext(Dispatchers.Default) {
        mutex.withLock { remoteDir.listFiles().filter { it.name !in keep }.forEach { it.delete() } }
    }

    suspend fun add(seconds: Int, words: Int) {
        if (seconds <= 0 && words <= 0) return
        withContext(NonCancellable + Dispatchers.Default) {
            mutex.withLock {
                val today = LocalDate.now().toEpochDay()
                val current = read().days
                val existing = current.find { it.epochDay == today } ?: DayStat(today)
                val updated = existing.copy(seconds = existing.seconds + seconds, words = existing.words + words)
                file.writeText(json.encodeToString(StatsFile(current.filterNot { it.epochDay == today } + updated)))
            }
        }
    }

    suspend fun summary(): StatsSummary = withContext(Dispatchers.Default) {
        mutex.withLock { summarize(readAll()) }
    }

    companion object {
        fun summarize(list: List<DayStat>, today: Long = LocalDate.now().toEpochDay()): StatsSummary {
            val map = list.associateBy { it.epochDay }
            fun active(d: Long) = (map[d]?.seconds ?: 0) >= 60 || (map[d]?.words ?: 0) >= 50
            // Racha: días seguidos con lectura hasta hoy; si hoy aún no has leído, cuenta desde ayer.
            var streak = 0
            var d = if (active(today)) today else today - 1
            while (active(d)) { streak++; d-- }
            var best = 0
            var run = 0
            var prev = Long.MIN_VALUE
            for (day in map.keys.filter { active(it) }.sorted()) {
                run = if (day == prev + 1) run + 1 else 1
                best = maxOf(best, run)
                prev = day
            }
            val week = (0..6).mapNotNull { map[today - it] }
            val totalSec = list.sumOf { it.seconds }
            val totalWords = list.sumOf { it.words }
            return StatsSummary(
                days = map,
                todaySeconds = map[today]?.seconds ?: 0,
                todayWords = map[today]?.words ?: 0,
                weekSeconds = week.sumOf { it.seconds },
                weekWords = week.sumOf { it.words },
                totalSeconds = totalSec,
                totalWords = totalWords,
                streak = streak,
                bestStreak = best,
                averageWpm = if (totalSec >= 300) (totalWords * 60f / totalSec).toInt() else 0,
                activeDays = map.keys.count { active(it) }
            )
        }
    }
}
