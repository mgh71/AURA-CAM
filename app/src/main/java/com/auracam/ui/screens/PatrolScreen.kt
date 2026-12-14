package com.auracam.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.auracam.R
import com.auracam.patrol.PatrolStep
import com.auracam.ui.AuraViewModel
import com.auracam.ui.UiState
import com.auracam.ui.components.AuraIcon
import com.auracam.ui.components.IconKind
import com.auracam.ui.components.Panel
import com.auracam.ui.components.Pill
import com.auracam.ui.theme.AuraColors

private val DWELL_STEPS = listOf(1, 5, 10, 15, 20, 30, 45, 60, 90, 120, 180, 240)

@Composable
fun PatrolScreen(vm: AuraViewModel, state: UiState) {
    val context = LocalContext.current
    val running = state.patrol.running
    var showPresetPicker by remember { mutableStateOf(false) }
    var showRotateDialog by remember { mutableStateOf(false) }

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
            Button(
                onClick = onToggle,
                modifier = Modifier.fillMaxWidth(),
                colors = if (running) ButtonDefaults.buttonColors(containerColor = AuraColors.Bad) else ButtonDefaults.buttonColors(),
            ) {
                Text(stringResource(if (running) R.string.patrol_stop else R.string.patrol_start))
            }
            val patrol = state.patrol
            when {
                patrol.gaveUp -> Text(stringResource(R.string.patrol_gave_up), color = AuraColors.Bad)
                patrol.running && patrol.failing -> Text(stringResource(R.string.patrol_failing), color = AuraColors.Warn)
                patrol.running -> Text(
                    stringResource(R.string.patrol_now_at, patrol.currentName ?: "…"),
                    color = AuraColors.Good,
                )
            }
        }

        item {
            Panel(title = stringResource(R.string.patrol_templates)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { vm.applyQuarterTurnTemplate(30) },
                        enabled = !running,
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.tpl_quarter)) }
                    OutlinedButton(
                        onClick = { vm.applyPresetTourTemplate(15) },
                        enabled = !running && state.presets.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.tpl_tour)) }
                }
            }
        }

        item {
            Panel(
                title = stringResource(R.string.patrol_steps_title),
                trailing = {
                    if (state.patrolSteps.isNotEmpty() && !running) {
                        TextButton(onClick = { vm.clearSteps() }) { Text(stringResource(R.string.patrol_clear)) }
                    }
                },
            ) {
                if (state.patrolSteps.isEmpty()) {
                    Text(stringResource(R.string.patrol_plan_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(
                        stringResource(R.string.patrol_loop_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        itemsIndexed(state.patrolSteps) { index, step ->
            StepCard(
                index = index,
                step = step,
                active = running && state.patrol.stepIndex == index,
                locked = running,
                last = index == state.patrolSteps.lastIndex,
                onDwell = { vm.setStepDwell(index, it) },
                onMove = { vm.moveStep(index, it) },
                onDelete = { vm.removeStep(index) },
            )
        }

        item {
            Panel(title = stringResource(R.string.patrol_add_title)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Pill(selected = false, onClick = { if (!running) showPresetPicker = true }) {
                            Text(stringResource(R.string.add_preset))
                        }
                    }
                    item {
                        Pill(selected = false, onClick = { if (!running) showRotateDialog = true }) {
                            Text(stringResource(R.string.add_rotate))
                        }
                    }
                    item {
                        Pill(selected = false, onClick = { if (!running) vm.addHomeStep() }) {
                            Text(stringResource(R.string.add_home))
                        }
                    }
                }
            }
        }

        item { CalibrationCard(vm, state) }

        item {
            Text(
                stringResource(R.string.patrol_battery_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showPresetPicker) {
        AlertDialog(
            onDismissRequest = { showPresetPicker = false },
            title = { Text(stringResource(R.string.patrol_pick_preset)) },
            text = {
                if (state.presets.isEmpty()) {
                    Text(stringResource(R.string.patrol_no_presets))
                } else {
                    Column {
                        state.presets.forEach { preset ->
                            TextButton(onClick = {
                                vm.addPresetStep(preset)
                                showPresetPicker = false
                            }, modifier = Modifier.fillMaxWidth()) { Text(preset.name) }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showPresetPicker = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (showRotateDialog) {
        RotateDialog(
            onAdd = {
                vm.addRotateStep(it)
                showRotateDialog = false
            },
            onDismiss = { showRotateDialog = false },
        )
    }
}

@Composable
private fun StepCard(
    index: Int,
    step: PatrolStep,
    active: Boolean,
    locked: Boolean,
    last: Boolean,
    onDwell: (Int) -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("${index + 1}", style = MaterialTheme.typography.titleMedium, color = if (active) AuraColors.Good else AuraColors.TextLow)
            Column(Modifier.weight(1f)) {
                Text(
                    when (step.kind) {
                        PatrolStep.Kind.Preset -> step.label
                        PatrolStep.Kind.Rotate -> stringResource(
                            if (step.degrees >= 0) R.string.step_rotate_right else R.string.step_rotate_left,
                            kotlin.math.abs(step.degrees),
                        )
                        PatrolStep.Kind.Home -> stringResource(R.string.step_home)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (active) AuraColors.Good else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    stringResource(R.string.step_stay, stringResource(R.string.minutes_short, step.dwellMinutes)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!locked) {
                TextButton(onClick = { onDwell(prevDwell(step.dwellMinutes)) }) { Text("−") }
                TextButton(onClick = { onDwell(nextDwell(step.dwellMinutes)) }) { Text("+") }
                Column {
                    if (index > 0) {
                        AuraIconButton(IconKind.Chevron, 0f) { onMove(-1) }
                    }
                    if (!last) {
                        AuraIconButton(IconKind.Chevron, 180f) { onMove(1) }
                    }
                }
                AuraIconButton(IconKind.Trash, 0f, tint = AuraColors.Bad, onClick = onDelete)
            }
        }
    }
}

@Composable
private fun AuraIconButton(kind: IconKind, rotation: Float, tint: androidx.compose.ui.graphics.Color = AuraColors.TextHigh, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.size(44.dp), contentPadding = PaddingValues(0.dp)) {
        AuraIcon(kind, tint, size = 20.dp, rotation = rotation)
    }
}

private fun nextDwell(current: Int): Int = DWELL_STEPS.firstOrNull { it > current } ?: current
private fun prevDwell(current: Int): Int = DWELL_STEPS.lastOrNull { it < current } ?: current

@Composable
private fun CalibrationCard(vm: AuraViewModel, state: UiState) {
    var observed by remember { mutableStateOf("") }
    Panel(title = stringResource(R.string.calib_title)) {
        Text(
            stringResource(R.string.calib_text, state.degreesPerSecond),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
            onClick = { vm.testRotation() },
            enabled = !state.calibrating && !state.patrol.running && state.session?.canPtz == true,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(if (state.calibrating) R.string.calib_testing else R.string.calib_test)) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = observed,
                onValueChange = { observed = it.filter { c -> c.isDigit() || c == '.' }.take(6) },
                label = { Text(stringResource(R.string.calib_observed)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    observed.toFloatOrNull()?.let { vm.applyCalibration(it) }
                    observed = ""
                },
                enabled = observed.toFloatOrNull() != null,
            ) { Text(stringResource(R.string.calib_apply)) }
        }
    }
}

@Composable
private fun RotateDialog(onAdd: (Int) -> Unit, onDismiss: () -> Unit) {
    var degrees by remember { mutableStateOf("90") }
    var right by remember { mutableStateOf(true) }
    val value = degrees.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rotate_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = degrees,
                    onValueChange = { degrees = it.filter(Char::isDigit).take(3) },
                    label = { Text(stringResource(R.string.rotate_degrees)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(selected = !right, onClick = { right = false }) { Text(stringResource(R.string.rotate_left)) }
                    Pill(selected = right, onClick = { right = true }) { Text(stringResource(R.string.rotate_right)) }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (value != null) onAdd(if (right) value else -value) },
                enabled = value != null && value in 1..360,
            ) { Text(stringResource(R.string.rotate_add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
