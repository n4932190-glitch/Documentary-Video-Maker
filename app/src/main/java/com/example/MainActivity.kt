package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.prefs.UserSettings
import com.example.ui.create.NewProjectScreen
import com.example.ui.export.ExportScreen
import com.example.ui.export.ExportViewModel
import com.example.ui.home.HomeDashboardScreen
import com.example.ui.home.HomeViewModel
import com.example.ui.library.ExportedVideosScreen
import com.example.ui.library.ExportedVideosViewModel
import com.example.ui.navigation.ExportConfigRoute
import com.example.ui.navigation.ExportedVideosRoute
import com.example.ui.navigation.HomeRoute
import com.example.ui.navigation.NewProjectRoute
import com.example.ui.navigation.SettingsRoute
import com.example.ui.navigation.StudioRoute
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel
import com.example.ui.studio.StudioScreen
import com.example.ui.studio.StudioViewModel
import com.example.ui.theme.DocuMakerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as DocuMakerApplication

        setContent {
            val userSettings by app.preferences.settingsFlow
                .collectAsStateWithLifecycle(initialValue = UserSettings())

            DocuMakerTheme(themeMode = userSettings.themeMode) {
                val navController = rememberNavController()
                val homeViewModel: HomeViewModel = viewModel()

                NavHost(
                    navController = navController,
                    startDestination = HomeRoute
                ) {
                    composable<HomeRoute> {
                        HomeDashboardScreen(
                            viewModel = homeViewModel,
                            onNewProjectClick = { navController.navigate(NewProjectRoute) },
                            onOpenProject = { id -> navController.navigate(StudioRoute(id)) },
                            onExportProject = { id -> navController.navigate(ExportConfigRoute(id)) },
                            onOpenExportedVideos = { navController.navigate(ExportedVideosRoute) },
                            onOpenSettings = { navController.navigate(SettingsRoute) }
                        )
                    }

                    composable<NewProjectRoute> {
                        NewProjectScreen(
                            defaultSettings = userSettings,
                            onBack = { navController.popBackStack() },
                            onCreateProject = { name, aspect, res, fps, fit, autoTrans, transDurMs ->
                                homeViewModel.createProject(
                                    name = name,
                                    aspectRatio = aspect,
                                    resolution = res,
                                    fps = fps,
                                    fitMode = fit,
                                    autoTransitionEnabled = autoTrans,
                                    transitionDurationMs = transDurMs
                                ) { createdId ->
                                    navController.navigate(StudioRoute(createdId)) {
                                        popUpTo(HomeRoute)
                                    }
                                }
                            }
                        )
                    }

                    composable<StudioRoute> { backStackEntry ->
                        val route: StudioRoute = backStackEntry.toRoute()
                        val studioViewModel: StudioViewModel = viewModel()
                        StudioScreen(
                            projectId = route.projectId,
                            viewModel = studioViewModel,
                            onBack = { navController.popBackStack() },
                            onExportClick = { id -> navController.navigate(ExportConfigRoute(id)) }
                        )
                    }

                    composable<ExportConfigRoute> { backStackEntry ->
                        val route: ExportConfigRoute = backStackEntry.toRoute()
                        val exportViewModel: ExportViewModel = viewModel()
                        ExportScreen(
                            projectId = route.projectId,
                            viewModel = exportViewModel,
                            onBack = { navController.popBackStack() },
                            onOpenExportedLibrary = {
                                navController.navigate(ExportedVideosRoute) {
                                    popUpTo(HomeRoute)
                                }
                            }
                        )
                    }

                    composable<ExportedVideosRoute> {
                        val libViewModel: ExportedVideosViewModel = viewModel()
                        ExportedVideosScreen(
                            viewModel = libViewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<SettingsRoute> {
                        val settingsViewModel: SettingsViewModel = viewModel()
                        SettingsScreen(
                            viewModel = settingsViewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
