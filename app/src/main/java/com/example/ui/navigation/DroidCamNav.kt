package com.example.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.navigation.toRoute
import com.example.ui.DroidCamViewModel
import com.example.ui.components.AmbientGlassBackground
import com.example.ui.components.AppOpeningReveal
import com.example.ui.screens.ConnectScreen
import com.example.ui.screens.GuideScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.QrScannerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.theme.LocalDroidCamTokens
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
    val tokens = LocalDroidCamTokens.current

    val topItems = listOf(
        TopLevelNavItem(StudioRoute, "Studio", Icons.Rounded.Videocam, Icons.Outlined.Videocam, "nav_studio"),
        TopLevelNavItem(ConnectRoute, "Connect", Icons.Rounded.Link, Icons.Outlined.Link, "nav_connect"),
        TopLevelNavItem(HistoryRoute, "History", Icons.Rounded.History, Icons.Outlined.History, "nav_history"),
        TopLevelNavItem(SettingsRoute, "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
    )

    val showChrome = currentDest?.hasRoute(QrScannerRoute::class) != true &&
        currentDest?.hasRoute(GuideRoute::class) != true

    val navigateTopLevel: (Any) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    AmbientGlassBackground(modifier = modifier) {
        AppOpeningReveal {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isExpandedWidth = maxWidth >= 600.dp

                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    containerColor = Color.Transparent,
                    bottomBar = {
                        if (showChrome && !isExpandedWidth) {
                            GlassyBottomBar(
                                items = topItems,
                                currentDest = currentDest,
                                onSelect = navigateTopLevel
                            )
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (showChrome && isExpandedWidth) {
                            NavigationRail(
                                containerColor = tokens.glassElevatedFill,
                                modifier = Modifier.border(
                                    width = 1.dp,
                                    brush = Brush.verticalGradient(listOf(tokens.glassBorderTop, tokens.glassBorderBottom)),
                                    shape = RectangleShape
                                )
                            ) {
                                topItems.forEach { item ->
                                    val selected = currentDest?.hasRoute(item.route::class) == true
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateTopLevel(item.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = item.label
                                            )
                                        },
                                        label = { Text(item.label) },
                                        colors = NavigationRailItemDefaults.colors(
                                            selectedIconColor = tokens.accentStart,
                                            selectedTextColor = tokens.accentStart,
                                            indicatorColor = tokens.accentStart.copy(alpha = 0.16f)
                                        ),
                                        modifier = Modifier.testTag(item.testTag)
                                    )
                                }
                            }
                        }

                        NavHost(
                            navController = navController,
                            startDestination = StudioRoute,
                            enterTransition = {
                                fadeIn(tween(180)) + scaleIn(initialScale = 0.985f, animationSpec = tween(180))
                            },
                            exitTransition = { fadeOut(tween(140)) },
                            popEnterTransition = { fadeIn(tween(180)) },
                            popExitTransition = { fadeOut(tween(140)) },
                            modifier = Modifier.weight(1f)
                        ) {
                            composable<StudioRoute> {
                                StudioScreen(
                                    viewModel = viewModel,
                                    isExpandedWidth = isExpandedWidth,
                                    onNavigateConnect = { navigateTopLevel(ConnectRoute) },
                                    onNavigateSettings = { navigateTopLevel(SettingsRoute) },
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
                                val args = backStackEntry.toRoute<GuideRoute>()
                                GuideScreen(
                                    isFirstTimeSetup = args.firstTime,
                                    onDone = {
                                        if (args.firstTime) viewModel.completeOnboarding()
                                        navController.popBackStack()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassyBottomBar(
    items: List<TopLevelNavItem>,
    currentDest: androidx.navigation.NavDestination?,
    onSelect: (Any) -> Unit
) {
    val tokens = LocalDroidCamTokens.current
    val pillShape = RoundedCornerShape(26.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(pillShape)
                .background(
                    Brush.verticalGradient(listOf(tokens.glassHighlight, tokens.glassElevatedFill)),
                    pillShape
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(listOf(tokens.glassBorderTop, tokens.glassBorderBottom)),
                    shape = pillShape
                )
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                val selected = currentDest?.hasRoute(item.route::class) == true
                val itemShape = RoundedCornerShape(20.dp)
                val bgTint by androidx.compose.animation.animateColorAsState(
                    targetValue = if (selected) tokens.accentStart.copy(alpha = 0.16f) else Color.Transparent,
                    animationSpec = tween(200),
                    label = "nav_bg_${item.label}"
                )
                val fgTint by androidx.compose.animation.animateColorAsState(
                    targetValue = if (selected) tokens.accentStart else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(200),
                    label = "nav_fg_${item.label}"
                )
                val iconScale by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (selected) 1.08f else 1f,
                    animationSpec = androidx.compose.animation.core.spring(),
                    label = "nav_scale_${item.label}"
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(itemShape)
                        .background(bgTint, itemShape)
                        .clickable { onSelect(item.route) }
                        .testTag(item.testTag)
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                        contentDescription = item.label,
                        tint = fgTint,
                        modifier = Modifier
                            .size(21.dp)
                            .graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            }
                    )
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = fgTint
                    )
                }
            }
        }
    }
}
