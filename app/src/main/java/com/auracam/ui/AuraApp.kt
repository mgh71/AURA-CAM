package com.auracam.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.auracam.R
import com.auracam.ui.components.AuraIcon
import com.auracam.ui.components.IconKind
import com.auracam.ui.screens.CameraScreen
import com.auracam.ui.screens.PatrolScreen
import com.auracam.ui.screens.SettingsScreen
import com.auracam.ui.screens.SetupScreen

@Composable
fun AuraApp(vm: AuraViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(vm) {
        vm.messages.collect { snackbar.showSnackbar(it.resolve(context)) }
    }

    // Back returns to the live view instead of closing the app.
    BackHandler(enabled = state.tab != AppTab.Camera && state.session != null) {
        vm.selectTab(AppTab.Camera)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                TabItem(AppTab.Camera, IconKind.Camera, R.string.nav_camera, state.tab, vm)
                TabItem(AppTab.Patrol, IconKind.Route, R.string.nav_patrol, state.tab, vm)
                TabItem(AppTab.Setup, IconKind.Plug, R.string.nav_setup, state.tab, vm)
                TabItem(AppTab.Settings, IconKind.Settings, R.string.nav_settings, state.tab, vm)
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            when (state.tab) {
                AppTab.Camera -> CameraScreen(vm, state)
                AppTab.Patrol -> PatrolScreen(vm, state)
                AppTab.Setup -> SetupScreen(vm, state)
                AppTab.Settings -> SettingsScreen(vm, state)
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TabItem(
    tab: AppTab,
    icon: IconKind,
    label: Int,
    current: AppTab,
    vm: AuraViewModel,
) {
    NavigationBarItem(
        selected = current == tab,
        onClick = { vm.selectTab(tab) },
        icon = {
            AuraIcon(
                icon,
                if (current == tab) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        label = { Text(stringResource(label)) },
    )
}
