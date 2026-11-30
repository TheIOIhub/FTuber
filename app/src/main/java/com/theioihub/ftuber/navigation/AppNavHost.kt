@file:Suppress("FunctionName")

package com.theioihub.ftuber.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.theioihub.ftuber.R
import com.theioihub.ftuber.ui.account.LoginScreen
import com.theioihub.ftuber.ui.account.ProfileScreen
import com.theioihub.ftuber.ui.channel.ChannelScreen
import com.theioihub.ftuber.ui.history.HistoryScreen
import com.theioihub.ftuber.ui.home.HomeScreen
import com.theioihub.ftuber.ui.notifications.NotificationsScreen
import com.theioihub.ftuber.ui.search.SearchScreen
import com.theioihub.ftuber.ui.settings.DataSafetyScreen
import com.theioihub.ftuber.ui.settings.SettingsHomeScreen
import com.theioihub.ftuber.ui.settings.SettingsSectionScreen
import com.theioihub.ftuber.ui.shorts.ShortsScreen
import com.theioihub.ftuber.ui.subscriptions.SubscriptionsScreen
import com.theioihub.ftuber.ui.theme.FTuberGreen
import com.theioihub.ftuber.ui.theme.MotionSpec
import com.theioihub.ftuber.ui.watch.WatchScreen
import com.theioihub.ftuber.util.shouldUseWideLayout

private const val ROUTE_HOME = "home"
private const val ROUTE_SEARCH = "search"
private const val ROUTE_SHORTS = "shorts?videoId={videoId}"
private const val ROUTE_WATCH = "watch/{videoId}"
private const val ROUTE_CHANNEL = "channel/{channelId}"
private const val ROUTE_MUSIC = "music"
private const val ROUTE_SUBSCRIPTIONS = "subscriptions"
private const val ROUTE_PROFILE = "profile"
private const val ROUTE_HISTORY = "history"
private const val ROUTE_NOTIFICATIONS = "notifications"
private const val ROUTE_LOGIN = "login"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_SETTINGS_SECTION = "settings/{section}"
private const val ROUTE_DATA_SAFETY = "data_safety"

private val tabRoutes =
    setOf(ROUTE_HOME, ROUTE_SHORTS, ROUTE_MUSIC, ROUTE_SUBSCRIPTIONS, ROUTE_PROFILE)

/** Material expanded-width breakpoint: below this a bottom bar is the compact shell. */
private const val WIDE_SCREEN_WIDTH_DP = 600

@Composable
private fun tabColors() =
    NavigationBarItemDefaults.colors(
        selectedIconColor = FTuberGreen,
        selectedTextColor = FTuberGreen,
        indicatorColor = FTuberGreen.copy(alpha = 0.16f),
    )

@Composable
private fun railColors() =
    NavigationRailItemDefaults.colors(
        selectedIconColor = FTuberGreen,
        selectedTextColor = FTuberGreen,
        indicatorColor = FTuberGreen.copy(alpha = 0.16f),
    )

@Composable
@Suppress("FunctionName")
fun AppNavHost(tabletMode: String = "AUTO") {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route
    val wide = shouldUseWideLayout(tabletMode, LocalConfiguration.current.screenWidthDp >= WIDE_SCREEN_WIDTH_DP)

    val content: @Composable (PaddingValues) -> Unit = { padding ->
        NavHost(
            navController = navController,
            startDestination = ROUTE_HOME,
            // Watch owns its own insets so fullscreen can cover the system bars.
            modifier = if (route == ROUTE_WATCH) Modifier else Modifier.padding(padding),
            enterTransition = { fadeIn(animationSpec = tween(MotionSpec.TAB_TRANSITION_MS)) },
            exitTransition = { fadeOut(animationSpec = tween(MotionSpec.TAB_TRANSITION_MS)) },
            popEnterTransition = { fadeIn(animationSpec = tween(MotionSpec.TAB_TRANSITION_MS)) },
            popExitTransition = { fadeOut(animationSpec = tween(MotionSpec.TAB_TRANSITION_MS)) },
        ) {
            composable(ROUTE_HOME) {
                HomeScreen(
                    onVideoClick = { videoId -> navController.navigate("watch/$videoId") },
                    onShortClick = { videoId -> navController.navigate("shorts?videoId=$videoId") },
                    onNotifications = { navController.navigate(ROUTE_NOTIFICATIONS) },
                    onSearch = { navController.navigate(ROUTE_SEARCH) },
                )
            }
            composable(ROUTE_SEARCH) {
                SearchScreen(
                    onBack = { navController.popBackStack() },
                    onVideoClick = { videoId -> navController.navigate("watch/$videoId") },
                )
            }
            composable(
                route = ROUTE_SHORTS,
                arguments =
                    listOf(
                        navArgument("videoId") {
                            type = NavType.StringType
                            nullable = true
                        },
                    ),
            ) { entry ->
                ShortsScreen(
                    initialVideoId = entry.arguments?.getString("videoId"),
                    onBack = { navController.popBackStack() },
                    onChannelClick = { channelId -> navController.navigate("channel/$channelId") },
                    onSignIn = { navController.navigate(ROUTE_LOGIN) },
                )
            }
            composable(
                route = ROUTE_WATCH,
                arguments = listOf(navArgument("videoId") { type = NavType.StringType }),
            ) { entry ->
                WatchScreen(
                    videoId = entry.arguments?.getString("videoId").orEmpty(),
                    onBack = { navController.popBackStack() },
                    onRelatedClick = { videoId -> navController.navigate("watch/$videoId") },
                    onChannelClick = { channelId -> navController.navigate("channel/$channelId") },
                )
            }
            composable(
                route = ROUTE_CHANNEL,
                arguments = listOf(navArgument("channelId") { type = NavType.StringType }),
            ) { entry ->
                ChannelScreen(
                    channelId = entry.arguments?.getString("channelId").orEmpty(),
                    onBack = { navController.popBackStack() },
                    onVideoClick = { videoId -> navController.navigate("watch/$videoId") },
                )
            }
            composable(ROUTE_MUSIC) {
                UnavailableScreen(stringResource(R.string.tab_music))
            }
            composable(ROUTE_SUBSCRIPTIONS) {
                SubscriptionsScreen(
                    onSignIn = { navController.navigate(ROUTE_LOGIN) },
                    onVideoClick = { videoId -> navController.navigate("watch/$videoId") },
                )
            }
            composable(ROUTE_PROFILE) {
                ProfileScreen(
                    onSignIn = { navController.navigate(ROUTE_LOGIN) },
                    onHistory = { navController.navigate(ROUTE_HISTORY) },
                    onNotifications = { navController.navigate(ROUTE_NOTIFICATIONS) },
                    onSettings = { navController.navigate(ROUTE_SETTINGS) },
                    onDataSafety = { navController.navigate(ROUTE_DATA_SAFETY) },
                )
            }
            composable(ROUTE_HISTORY) {
                HistoryScreen(
                    onSignIn = { navController.navigate(ROUTE_LOGIN) },
                    onVideoClick = { videoId -> navController.navigate("watch/$videoId") },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(ROUTE_NOTIFICATIONS) {
                NotificationsScreen(
                    onSignIn = { navController.navigate(ROUTE_LOGIN) },
                    onVideoClick = { videoId -> navController.navigate("watch/$videoId") },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(ROUTE_LOGIN) {
                LoginScreen(onBack = { navController.popBackStack() })
            }
            composable(ROUTE_SETTINGS) {
                SettingsHomeScreen(
                    onSection = { section -> navController.navigate("settings/$section") },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = ROUTE_SETTINGS_SECTION,
                arguments = listOf(navArgument("section") { type = NavType.StringType }),
            ) { entry ->
                SettingsSectionScreen(
                    section = entry.arguments?.getString("section").orEmpty(),
                    onBack = { navController.popBackStack() },
                )
            }
            composable(ROUTE_DATA_SAFETY) {
                DataSafetyScreen(onBack = { navController.popBackStack() })
            }
        }
    }
    if (wide) {
        Row(Modifier.fillMaxSize()) {
            if (route in tabRoutes) {
                FTuberRail(route, navController)
            }
            Scaffold(modifier = Modifier.weight(1f), content = content)
        }
    } else {
        Scaffold(
            bottomBar = {
                if (route in tabRoutes) {
                    FTuberBottomBar(route, navController)
                }
            },
            content = content,
        )
    }
}

@Composable
private fun FTuberRail(
    route: String?,
    navController: NavController,
) {
    NavigationRail {
        NavigationRailItem(
            selected = route == ROUTE_HOME,
            onClick = { navController.navigate(ROUTE_HOME) { launchSingleTop = true } },
            icon = { Icon(Icons.Filled.Home, contentDescription = null) },
            label = { TabLabel(stringResource(R.string.tab_home)) },
            colors = railColors(),
        )
        NavigationRailItem(
            selected = route == ROUTE_SHORTS,
            onClick = { navController.navigate("shorts") { launchSingleTop = true } },
            icon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
            label = { TabLabel(stringResource(R.string.tab_shorts)) },
            colors = railColors(),
        )
        NavigationRailItem(
            selected = route == ROUTE_MUSIC,
            onClick = { navController.navigate(ROUTE_MUSIC) { launchSingleTop = true } },
            icon = { Icon(Icons.Filled.MusicNote, contentDescription = null) },
            label = { TabLabel(stringResource(R.string.tab_music)) },
            colors = railColors(),
        )
        NavigationRailItem(
            selected = route == ROUTE_SUBSCRIPTIONS,
            onClick = { navController.navigate(ROUTE_SUBSCRIPTIONS) { launchSingleTop = true } },
            icon = { Icon(Icons.Filled.Subscriptions, contentDescription = null) },
            label = { TabLabel(stringResource(R.string.tab_subscriptions)) },
            colors = railColors(),
        )
        NavigationRailItem(
            selected = route == ROUTE_PROFILE,
            onClick = { navController.navigate(ROUTE_PROFILE) { launchSingleTop = true } },
            icon = { Icon(Icons.Filled.Person, contentDescription = null) },
            label = { TabLabel(stringResource(R.string.tab_profile)) },
            colors = railColors(),
        )
    }
}

@Composable
private fun FTuberBottomBar(
    route: String?,
    navController: NavController,
) {
    NavigationBar {
        NavigationBarItem(
            selected = route == ROUTE_HOME,
            onClick = { navController.navigate(ROUTE_HOME) { launchSingleTop = true } },
            icon = { Icon(Icons.Filled.Home, contentDescription = null) },
            label = { TabLabel(stringResource(R.string.tab_home)) },
            alwaysShowLabel = true,
            colors = tabColors(),
        )
        NavigationBarItem(
            selected = route == ROUTE_SHORTS,
            onClick = {
                navController.navigate("shorts") { launchSingleTop = true }
            },
            icon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
            label = { TabLabel(stringResource(R.string.tab_shorts)) },
            alwaysShowLabel = true,
            colors = tabColors(),
        )
        NavigationBarItem(
            selected = route == ROUTE_MUSIC,
            onClick = { navController.navigate(ROUTE_MUSIC) { launchSingleTop = true } },
            icon = { Icon(Icons.Filled.MusicNote, contentDescription = null) },
            label = { TabLabel(stringResource(R.string.tab_music)) },
            alwaysShowLabel = true,
            colors = tabColors(),
        )
        NavigationBarItem(
            selected = route == ROUTE_SUBSCRIPTIONS,
            onClick = { navController.navigate(ROUTE_SUBSCRIPTIONS) { launchSingleTop = true } },
            icon = { Icon(Icons.Filled.Subscriptions, contentDescription = null) },
            label = { TabLabel(stringResource(R.string.tab_subscriptions)) },
            alwaysShowLabel = true,
            colors = tabColors(),
        )
        NavigationBarItem(
            selected = route == ROUTE_PROFILE,
            onClick = { navController.navigate(ROUTE_PROFILE) { launchSingleTop = true } },
            icon = { Icon(Icons.Filled.Person, contentDescription = null) },
            label = { TabLabel(stringResource(R.string.tab_profile)) },
            alwaysShowLabel = true,
            colors = tabColors(),
        )
    }
}

@Composable
private fun TabLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontSize = 11.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun UnavailableScreen(label: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = label, style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.unavailable),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
