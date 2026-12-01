package com.example.ui.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.DroidCamViewModel
import com.example.ui.screens.ConnectScreen
import com.example.ui.screens.GuideScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.QrScannerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StudioScreen
import kotlinx.serialization.Serializable

@Serializable data object StudioRoute
@Serializable data object ConnectRoute
@Serializable data object HistoryRoute
@Serializable data object SettingsRoute
@Serializable data object QrScannerRoute
@Serializable data class GuideRoute(val firstTime: Boolean = false)

private data class TopLevelNavItem(
    val route: Any,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
fun DroidCamNavHost(
    viewModel: DroidCamViewModel,
    modifier: Modifier = Modifier
) {
    val navController = rememberNavController()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = navBackStackEntry?.destination

    val topItems = listOf(
        TopLevelNavItem(StudioRoute, "Studio", Icons.Rounded.Videocam, Icons.Outlined.Videocam, "nav_studio"),
        TopLevelNavItem(ConnectRoute, "Connect", Icons.Rounded.Link, Icons.Outlined.Link, "nav_connect"),
        TopLevelNavItem(HistoryRoute, "History", Icons.Rounded.History, Icons.Outlined.History, "nav_history"),
        TopLevelNavItem(SettingsRoute, "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
    )

    val showChrome = currentDest?.hasRoute(QrScannerRoute::class) != true &&
        currentDest?.hasRoute(GuideRoute::class) != true

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isExpandedWidth = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (showChrome && !isExpandedWidth) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        topItems.forEach { item ->
                            val selected = currentDest?.hasRoute(item.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(item.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showChrome && isExpandedWidth) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        topItems.forEach { item ->
                            val selected = currentDest?.hasRoute(item.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(item.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = StudioRoute,
                    modifier = Modifier.weight(1f)
                ) {
                    composable<StudioRoute> {
                        StudioScreen(
                            viewModel = viewModel,
                            isExpandedWidth = isExpandedWidth,
                            onNavigateConnect = { navController.navigate(ConnectRoute) },
                            onNavigateSettings = { navController.navigate(SettingsRoute) },
                            onNavigateQr = { navController.navigate(QrScannerRoute) }
                        )
                    }
                    composable<ConnectRoute> {
                        ConnectScreen(
                            viewModel = viewModel,
                            onOpenQrScanner = { navController.navigate(QrScannerRoute) },
                            onConnectedNavigateStudio = {
                                navController.navigate(StudioRoute) {
                                    popUpTo(StudioRoute) { inclusive = false }
                                    launchSingleTop = true
                                }
                            }
                        )
                    }
                    composable<HistoryRoute> {
                        HistoryScreen(
                            viewModel = viewModel,
                            onReconnectStudio = {
                                navController.navigate(StudioRoute) {
                                    popUpTo(StudioRoute) { inclusive = false }
                                    launchSingleTop = true
                                }
                            }
                        )
                    }
                    composable<SettingsRoute> {
                        SettingsScreen(
                            viewModel = viewModel,
                            onOpenGuide = {
                                navController.navigate(GuideRoute(firstTime = !settings.onboardingCompleted))
                            }
                        )
                    }
                    composable<QrScannerRoute> {
                        QrScannerScreen(
                            onQrScanned = { payload ->
                                viewModel.connectWithQr(payload)
                                navController.navigate(StudioRoute) {
                                    popUpTo(StudioRoute) { inclusive = false }
                                    launchSingleTop = true
                                }
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable<GuideRoute> { backStackEntry ->
                        val isFirst = backStackEntry.arguments?.getBoolean("firstTime") ?: false
                        GuideScreen(
                            isFirstTimeSetup = isFirst,
                            onDone = {
                                if (isFirst) viewModel.completeOnboarding()
                                navController.popBackStack()
                            }
                        )
                    }
                }
            }
        }
    }
}
