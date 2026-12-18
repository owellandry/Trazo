package com.trazo

import android.app.Application
import com.trazo.data.db.TrazoDatabase
import com.trazo.data.storage.ArtworkRepository
import com.trazo.engine.PressureCalibration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Opens the database and seeds built-in brushes before the first frame asks for them.
 */
class TrazoApplication : Application() {
    private val warmupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        PressureCalibration.load(this)
        val appContext = applicationContext
        warmupScope.launch {
            val database = TrazoDatabase.getInstance(appContext)
            ArtworkRepository(
                context = appContext,
                artworkDao = database.artworkDao(),
                brushDao = database.brushDao()
            ).ensureBuiltInBrushesSeeded()
        }
    }
}
