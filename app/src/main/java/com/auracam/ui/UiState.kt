package com.auracam.ui

import android.content.Context
import androidx.annotation.StringRes
import com.auracam.domain.camera.CameraSession
import com.auracam.domain.camera.DiscoveredCamera
import com.auracam.domain.camera.PtzPreset
import com.auracam.patrol.PatrolRunner
import com.auracam.patrol.PatrolStep

sealed interface UiText {
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText
    data class Raw(val value: String) : UiText

    fun resolve(context: Context): String = when (this) {
        is Res -> context.getString(id, *args.toTypedArray())
        is Raw -> value
    }
}

enum class AppTab { Camera, Patrol, Setup, Settings }

data class UiState(
    val tab: AppTab = AppTab.Setup,
    val connecting: Boolean = false,
    val discovering: Boolean = false,
    val discovered: List<DiscoveredCamera> = emptyList(),
    val discoveryDone: Boolean = false,
    val host: String = "",
    val username: String = "",
    val password: String = "",
    val rememberPassword: Boolean = false,
    val session: CameraSession? = null,
    val presets: List<PtzPreset> = emptyList(),
    val motionMonitoring: Boolean = false,
    val motionMarkers: List<String> = emptyList(),
    val patrolSteps: List<PatrolStep> = emptyList(),
    val degreesPerSecond: Float = 10f,
    val calibrating: Boolean = false,
    val patrol: PatrolRunner.State = PatrolRunner.State(),
)
