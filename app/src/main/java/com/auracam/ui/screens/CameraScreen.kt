package com.auracam.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.auracam.R
import com.auracam.domain.camera.CameraSession
import com.auracam.domain.camera.PtzPreset
import com.auracam.ui.AppTab
import com.auracam.ui.AuraViewModel
import com.auracam.ui.UiState
import com.auracam.ui.components.AuraIcon
import com.auracam.ui.components.HoldButton
import com.auracam.ui.components.IconKind
import com.auracam.ui.components.Joystick
import com.auracam.ui.components.Panel
import com.auracam.ui.components.Pill
import com.auracam.ui.components.PlayerStatus
import com.auracam.ui.components.RtspPlayer
import com.auracam.ui.theme.AuraColors

@Composable
fun CameraScreen(vm: AuraViewModel, state: UiState) {
    val session = state.session
    if (session == null) {
        NotConnected(onSetup = { vm.selectTab(AppTab.Setup) })
        return
    }

    var showSaveDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<PtzPreset?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Header(session) }
        item { VideoCard(vm, session) }
        if (session.profiles.size > 1) item { QualityRow(vm, session) }
        item { PtzCard(vm, session, onSave = { showSaveDialog = true }) }
        if (session.canPtz) {
            item { PresetsCard(vm, state.presets, onDelete = { deleteTarget = it }) }
        }
        item { MotionCard(vm, state, session) }
    }

    if (showSaveDialog) {
        SavePresetDialog(
            onConfirm = {
                vm.savePreset(it)
                showSaveDialog = false
            },
            onDismiss = { showSaveDialog = false },
        )
    }
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.preset_delete_title)) },
            text = { Text(stringResource(R.string.preset_delete_text, target.name)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deletePreset(target.token)
                    deleteTarget = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun NotConnected(onSetup: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AuraIcon(IconKind.Camera, AuraColors.TextLow, size = 64.dp)
        Spacer(Modifier.padding(8.dp))
        Text(stringResource(R.string.cam_not_connected), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.padding(6.dp))
        Button(onClick = onSetup) { Text(stringResource(R.string.cam_go_setup)) }
    }
}

@Composable
private fun Header(session: CameraSession) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(session.displayName, style = MaterialTheme.typography.titleLarge)
            Text(session.host, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            stringResource(R.string.status_online),
            color = AuraColors.Good,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun VideoCard(vm: AuraViewModel, session: CameraSession) {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.Black),
    ) {
        RtspPlayer(
            streamKey = session.streamUri,
            uriProvider = { vm.streamUri() },
            modifier = Modifier.fillMaxSize(),
        ) { status, retry ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when (status) {
                    PlayerStatus.Connecting -> CircularProgressIndicator(color = Color.White)
                    PlayerStatus.Failed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.stream_failed), color = Color.White)
                        Spacer(Modifier.padding(4.dp))
                        OutlinedButton(onClick = retry) { Text(stringResource(R.string.retry)) }
                    }
                    PlayerStatus.Playing -> Unit
                }
            }
        }
    }
}

@Composable
private fun QualityRow(vm: AuraViewModel, session: CameraSession) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.quality), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(session.profiles, key = { it.token }) { profile ->
                Pill(selected = profile.token == session.activeProfile.token, onClick = { vm.selectProfile(profile.token) }) {
                    Text("${profile.label} ${profile.encoding}", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun PtzCard(vm: AuraViewModel, session: CameraSession, onSave: () -> Unit) {
    Panel(title = stringResource(R.string.ptz_title)) {
        if (!session.canPtz) {
            Text(stringResource(R.string.ptz_unavailable), color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Panel
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Joystick(
                onMove = { pan, tilt -> vm.ptzMove(pan, tilt) },
                onRelease = { vm.ptzStop() },
                modifier = Modifier.weight(1f),
            )
            Column(Modifier.width(150.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    HoldButton(onPress = { vm.ptzMove(0f, 0f, 0.5f) }, onRelease = { vm.ptzStop() }) {
                        AuraIcon(IconKind.Plus, Color.White)
                    }
                    HoldButton(onPress = { vm.ptzMove(0f, 0f, -0.5f) }, onRelease = { vm.ptzStop() }) {
                        AuraIcon(IconKind.Minus, Color.White)
                    }
                }
                Text(stringResource(R.string.zoom), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = { vm.goHome() }, modifier = Modifier.fillMaxWidth()) {
                    AuraIcon(IconKind.Home, MaterialTheme.colorScheme.onSurface, size = 18.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.home_position))
                }
                Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
                    AuraIcon(IconKind.Pin, Color.White, size = 18.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.save_position))
                }
            }
        }
    }
}

@Composable
private fun PresetsCard(vm: AuraViewModel, presets: List<PtzPreset>, onDelete: (PtzPreset) -> Unit) {
    Panel(title = stringResource(R.string.presets_title)) {
        if (presets.isEmpty()) {
            Text(stringResource(R.string.presets_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(presets, key = { it.token }) { preset ->
                    Pill(selected = false, onClick = { vm.gotoPreset(preset.token) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(preset.name, style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.width(10.dp))
                            Box(Modifier.clickable { onDelete(preset) }) {
                                AuraIcon(IconKind.Trash, AuraColors.Bad, size = 18.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MotionCard(vm: AuraViewModel, state: UiState, session: CameraSession) {
    Panel(
        title = stringResource(R.string.motion_title),
        trailing = {
            Switch(
                checked = state.motionMonitoring,
                onCheckedChange = { vm.setMotionMonitoring(it) },
                enabled = session.canReceiveEvents,
            )
        },
    ) {
        when {
            !session.canReceiveEvents ->
                Text(stringResource(R.string.motion_unsupported), color = MaterialTheme.colorScheme.onSurfaceVariant)
            state.motionMarkers.isEmpty() ->
                Text(
                    stringResource(if (state.motionMonitoring) R.string.motion_waiting else R.string.motion_hint),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            else -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    state.motionMarkers.forEach { time ->
                        Text(stringResource(R.string.motion_at, time), color = AuraColors.Warn)
                    }
                }
                TextButton(onClick = { vm.clearMotionMarkers() }) { Text(stringResource(R.string.motion_clear)) }
            }
        }
    }
}

@Composable
private fun SavePresetDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.save_position)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(32) },
                label = { Text(stringResource(R.string.preset_name)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
