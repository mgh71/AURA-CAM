package com.auracam.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.auracam.R
import com.auracam.ui.AuraViewModel
import com.auracam.ui.UiState
import com.auracam.ui.components.Panel
import com.auracam.ui.components.Pill
import com.auracam.ui.theme.AuraColors

private val DWELL_OPTIONS = listOf(1, 5, 15, 30, 60)

@Composable
fun PatrolScreen(vm: AuraViewModel, state: UiState) {
    val context = LocalContext.current
    val running = state.patrol.running

    // Android 13+ needs a runtime permission to show the "patrol is running" notification.
    // The patrol works without it; the notification is only the visible indicator.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.togglePatrol()
    }
    val onToggle = {
        val needsPermission = !running &&
            Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.togglePatrol()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(stringResource(R.string.patrol_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.patrol_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            Panel(title = stringResource(R.string.patrol_dwell)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DWELL_OPTIONS) { minutes ->
                        Pill(
                            selected = state.dwellMinutes == minutes,
                            onClick = { if (!running) vm.setDwellMinutes(minutes) },
                        ) { Text(stringResource(R.string.minutes_short, minutes)) }
                    }
                }
            }
        }
        item {
            Panel(title = stringResource(R.string.patrol_stops)) {
                if (state.presets.isEmpty()) {
                    Text(stringResource(R.string.patrol_no_presets), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                state.presets.forEach { preset ->
                    val checked = preset.token in state.patrolSelection
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !running) { vm.togglePatrolPreset(preset.token) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null, enabled = !running)
                        Spacer(Modifier.width(8.dp))
                        Text(preset.name)
                    }
                }
            }
        }
        item {
            Button(
                onClick = onToggle,
                modifier = Modifier.fillMaxWidth(),
                colors = if (running) ButtonDefaults.buttonColors(containerColor = AuraColors.Bad) else ButtonDefaults.buttonColors(),
            ) {
                Text(stringResource(if (running) R.string.patrol_stop else R.string.patrol_start))
            }
        }
        item {
            val patrol = state.patrol
            when {
                patrol.gaveUp -> Text(stringResource(R.string.patrol_gave_up), color = AuraColors.Bad)
                patrol.running && patrol.failing -> Text(stringResource(R.string.patrol_failing), color = AuraColors.Warn)
                patrol.running -> Text(
                    stringResource(R.string.patrol_now_at, patrol.currentName ?: "…"),
                    color = AuraColors.Good,
                )
            }
            Text(
                stringResource(R.string.patrol_battery_note),
                modifier = Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
