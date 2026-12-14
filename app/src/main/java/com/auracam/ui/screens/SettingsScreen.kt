package com.auracam.ui.screens

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.auracam.R
import com.auracam.data.store.SettingsStore
import com.auracam.ui.AuraViewModel
import com.auracam.ui.UiState
import com.auracam.ui.components.Panel
import com.auracam.ui.components.Pill

@Composable
fun SettingsScreen(vm: AuraViewModel, state: UiState) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val currentLanguage = remember(context) { SettingsStore.readLanguage(context) }
    val version = remember(context) {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.titleLarge)

        Panel(title = stringResource(R.string.language)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(selected = currentLanguage == "fa", onClick = { changeLanguage(vm, "fa", currentLanguage) { activity?.recreate() } }) {
                    Text(stringResource(R.string.language_fa))
                }
                Pill(selected = currentLanguage == "en", onClick = { changeLanguage(vm, "en", currentLanguage) { activity?.recreate() } }) {
                    Text(stringResource(R.string.language_en))
                }
            }
        }

        Panel(title = stringResource(R.string.privacy_title)) {
            Text(stringResource(R.string.privacy_text), color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { vm.forgetSavedCredentials() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.forget_credentials))
            }
        }

        if (state.session != null) {
            Panel(title = stringResource(R.string.connection_title)) {
                Text("${state.session.displayName} — ${state.session.host}")
                OutlinedButton(onClick = { vm.disconnect() }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.disconnect))
                }
            }
        }

        Panel(title = stringResource(R.string.about_title)) {
            Text(stringResource(R.string.about_text, version), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun changeLanguage(vm: AuraViewModel, code: String, current: String, recreate: () -> Unit) {
    if (code == current) return
    vm.setLanguage(code)
    recreate()
}
