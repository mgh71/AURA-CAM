package com.auracam.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.auracam.R
import com.auracam.ui.AuraViewModel
import com.auracam.ui.UiState
import com.auracam.ui.components.Panel

@Composable
fun SetupScreen(vm: AuraViewModel, state: UiState) {
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.titleLarge)

        Panel(title = stringResource(R.string.discover_title)) {
            Text(
                stringResource(R.string.discover_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = { vm.discover() }, enabled = !state.discovering, modifier = Modifier.fillMaxWidth()) {
                if (state.discovering) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.discovering))
                } else {
                    Text(stringResource(R.string.discover_button))
                }
            }
            if (state.discoveryDone && state.discovered.isEmpty()) {
                Text(stringResource(R.string.discover_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            state.discovered.forEach { camera ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { vm.useDiscovered(camera.serviceUrl) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(camera.name, style = MaterialTheme.typography.titleSmall)
                        Text(camera.host, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(stringResource(R.string.use), color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        Panel(title = stringResource(R.string.connect_title)) {
            OutlinedTextField(
                value = state.host,
                onValueChange = vm::onHostChange,
                label = { Text(stringResource(R.string.host_label)) },
                supportingText = { Text(stringResource(R.string.host_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.username,
                onValueChange = vm::onUsernameChange,
                label = { Text(stringResource(R.string.username)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.password,
                onValueChange = vm::onPasswordChange,
                label = { Text(stringResource(R.string.password)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.remember_password))
                    Text(
                        stringResource(R.string.remember_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = state.rememberPassword, onCheckedChange = vm::onRememberChange)
            }
            Button(onClick = { vm.connect() }, enabled = !state.connecting, modifier = Modifier.fillMaxWidth()) {
                if (state.connecting) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.connecting))
                } else {
                    Text(stringResource(R.string.connect))
                }
            }
        }

        DiagnosticsPanel(vm)

        Text(
            stringResource(R.string.private_only_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DiagnosticsPanel(vm: AuraViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var text by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    Panel(title = stringResource(R.string.diag_title)) {
        Text(
            stringResource(R.string.diag_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (text.isNotEmpty()) {
            Text(text, style = MaterialTheme.typography.bodySmall)
        }
        androidx.compose.material3.OutlinedButton(
            onClick = {
                text = vm.diagnosticsText()
                val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("AuraCam log", text))
                android.widget.Toast.makeText(context, context.getString(R.string.diag_copied), android.widget.Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.diag_copy)) }
    }
}
