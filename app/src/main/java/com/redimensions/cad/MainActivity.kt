package com.redimensions.cad

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.redimensions.cad.model.AppLanguage
import com.redimensions.cad.ui.components.UpdateAvailableDialog
import com.redimensions.cad.ui.home.HomeScreen
import com.redimensions.cad.ui.settings.SettingsScreen
import com.redimensions.cad.ui.theme.ReDimensionsTheme
import com.redimensions.cad.ui.workspace.WorkspaceScreen
import com.redimensions.cad.ui.workspace.WorkspaceViewModel
import com.redimensions.cad.util.AppStrings
import com.redimensions.cad.util.GitHubUpdateManager
import com.redimensions.cad.util.UpdateCheckResult
import com.redimensions.cad.util.UpdateInfo

private sealed interface AppScreen {
    data object Home : AppScreen
    data class Workspace(val projectId: String) : AppScreen
    data class Settings(val returnTo: AppScreen) : AppScreen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as ReDimensionsApp

        setContent {
            val settings by app.settingsStore.settings.collectAsState()
            val layoutDir = if (settings.language == AppLanguage.ARABIC) {
                LayoutDirection.Rtl
            } else {
                LayoutDirection.Ltr
            }

            var currentScreen by remember { mutableStateOf<AppScreen>(AppScreen.Home) }
            var availableUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
            val strings = remember(settings.language) { AppStrings(settings.language) }

            // Automatic silent update check against GitHub Releases on app launch
            LaunchedEffect(Unit) {
                val res = GitHubUpdateManager.checkForUpdate()
                if (res is UpdateCheckResult.Available) {
                    availableUpdate = res.info
                }
            }

            val workspaceVm = remember {
                WorkspaceViewModel(
                    appContext = applicationContext,
                    repository = app.repository,
                    settingsStore = app.settingsStore
                )
            }

            CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
                ReDimensionsTheme(darkTheme = settings.darkTheme) {
                    availableUpdate?.let { info ->
                        UpdateAvailableDialog(
                            strings = strings,
                            info = info,
                            onDismiss = { availableUpdate = null }
                        )
                    }
                    when (val screen = currentScreen) {
                        is AppScreen.Home -> {
                            HomeScreen(
                                repository = app.repository,
                                settingsStore = app.settingsStore,
                                onOpenProject = { projectId ->
                                    workspaceVm.openProject(projectId)
                                    currentScreen = AppScreen.Workspace(projectId)
                                },
                                onOpenSettings = {
                                    currentScreen = AppScreen.Settings(returnTo = AppScreen.Home)
                                }
                            )
                        }
                        is AppScreen.Workspace -> {
                            WorkspaceScreen(
                                viewModel = workspaceVm,
                                settingsStore = app.settingsStore,
                                onBack = { currentScreen = AppScreen.Home },
                                onOpenSettings = {
                                    currentScreen = AppScreen.Settings(returnTo = screen)
                                }
                            )
                        }
                        is AppScreen.Settings -> {
                            SettingsScreen(
                                settingsStore = app.settingsStore,
                                onBack = { currentScreen = screen.returnTo }
                            )
                        }
                    }
                }
            }
        }
    }
}
