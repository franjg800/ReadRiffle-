package com.readriffle.app

import com.readriffle.app.audio.NarrationPlayer
import com.readriffle.app.data.ai.GeminiImageClient
import com.readriffle.app.data.lock.CoverLockController
import com.readriffle.app.data.preferences.UserPreferencesRepository
import com.readriffle.app.data.repository.LibraryRepository
import com.readriffle.app.data.stats.StatsRepository
import com.readriffle.app.data.store.StoreLinksRepository
import com.readriffle.app.data.sync.DriveAuthManager
import com.readriffle.app.data.sync.DriveSyncManager
import com.readriffle.app.data.sync.SyncResult
import com.readriffle.app.data.synopsis.SynopsisFiller
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Contenedor manual de dependencias (sin framework de DI): una única instancia de cada
 * repositorio para toda la app, creada al arrancar (ver Main.kt).
 */
class AppContainer {
    val libraryRepository: LibraryRepository = LibraryRepository()
    val userPreferencesRepository: UserPreferencesRepository = UserPreferencesRepository()
    val geminiImageClient: GeminiImageClient = GeminiImageClient()
    val driveAuthManager: DriveAuthManager = DriveAuthManager()
    val statsRepository: StatsRepository = StatsRepository()
    val driveSyncManager: DriveSyncManager = DriveSyncManager(libraryRepository, statsRepository) { driveAuthManager.getAccessToken() }
    val storeLinksRepository: StoreLinksRepository = StoreLinksRepository()
    val coverLock: CoverLockController = CoverLockController()
    val narration: NarrationPlayer = NarrationPlayer(libraryRepository, userPreferencesRepository)

    /** Trabajo que debe seguir aunque se cierre la pantalla (subir la posición al salir de la app). */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Al ocultar la web se sube lo leído, para que el móvil y el Kindle lo encuentren. */
    fun syncInBackground() {
        if (driveAuthManager.lastSignedInAccount() == null || !driveAuthManager.hasValidToken()) return
        appScope.launch {
            val result = driveSyncManager.syncAll()
            if (result is SyncResult.Success) {
                userPreferencesRepository.setLastSyncedAtMillis(result.syncedAtMillis)
                synopsisFiller.fillMissingAsync()
            }
        }
    }
    /** Sección Leídos: fichas de libros terminados y nota de los lectores. */
    val readingLog: com.readriffle.app.data.ratings.ReadingLog = com.readriffle.app.data.ratings.ReadingLog(libraryRepository)

    /** Sinopsis de cada libro: se busca sola al añadirlo. */
    val synopsisFiller: SynopsisFiller = SynopsisFiller(libraryRepository)

    init {
        libraryRepository.onBookImported = { synopsisFiller.fillAsync(it.id) }
    }
}
