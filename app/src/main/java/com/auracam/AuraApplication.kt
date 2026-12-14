package com.auracam

import android.app.Application
import com.auracam.data.onvif.OnvifCameraAdapter
import com.auracam.data.store.SettingsStore
import com.auracam.domain.camera.CameraAdapter
import com.auracam.patrol.PatrolRunner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Process-wide singletons (manual DI keeps the app dependency-free and easy to read). */
class AppContainer(application: Application) {
    val settings = SettingsStore(application)
    val camera: CameraAdapter = OnvifCameraAdapter(application)
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val patrol = PatrolRunner(camera, appScope)
}

class AuraApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
