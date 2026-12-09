package app.inktag.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PhotoFilter
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PhotoFilter
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.inktag.R
import app.inktag.data.TransferState
import app.inktag.ui.screens.EditorScreen
import app.inktag.ui.screens.GuideScreen
import app.inktag.ui.screens.HistoryScreen
import app.inktag.ui.screens.HomeScreen
import app.inktag.ui.screens.OnboardingScreen
import app.inktag.ui.screens.SettingsScreen
import app.inktag.ui.screens.TransferSheet
import kotlinx.coroutines.launch

object Routes {
    const val Home = "home"
    const val History = "history"
    const val Settings = "settings"
    const val Editor = "editor"
    const val Guide = "guide"
    const val Appearance = "appearance"
    const val Diagnostics = "diagnostics"
}

private data class Tab(val route: String, val label: Int, val icon: ImageVector, val selected: ImageVector)

private val tabRoutes = setOf(Routes.Home, Routes.History, Routes.Settings)

private val tabs = listOf(
    Tab(Routes.Home, R.string.tab_studio, Icons.Outlined.PhotoFilter, Icons.Filled.PhotoFilter),
    Tab(Routes.History, R.string.tab_history, Icons.Outlined.History, Icons.Filled.History),
    Tab(Routes.Settings, R.string.tab_settings, Icons.Outlined.Settings, Icons.Filled.Settings),
)

@Composable
fun InkTagRoot(vm: AppViewModel = viewModel()) {
    var onboarded by rememberSaveable { mutableStateOf(vm.prefs.onboarded) }
    AnimatedContent(onboarded, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "onboarding") { done ->
        if (!done) OnboardingScreen(onFinish = { vm.prefs.onboarded = true; onboarded = true })
        else MainShell(vm)
    }
}

@Composable
private fun MainShell(vm: AppViewModel) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val transferState by vm.transfer.state.collectAsState()
    val notice by vm.transfer.notice.collectAsState()
    var sheetOpen by remember { mutableStateOf(false) }

    // A tag tapped while no sheet is open starts a transfer straight away (as the original does);
    // make that visible.
    LaunchedEffect(Unit) { vm.transfer.onTagWhileIdle = { sheetOpen = true } }
    LaunchedEffect(notice) {
        notice?.let { scope.launch { snackbar.showSnackbar(it) }; vm.transfer.consumeNotice() }
    }

    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showBar = route in tabs.map { it.route }
    val wide = isWide()

    Scaffold(
        snackbarHost = {
            // Keep snackbars above the pinned "Send to tag" bar on the studio screen.
            SnackbarHost(snackbar, Modifier.padding(bottom = if (route == Routes.Home && !wide) 84.dp else 0.dp))
        },
        bottomBar = {
            if (showBar && !wide) NavigationBar {
                tabs.forEach { tab ->
                    val selected = route == tab.route
                    NavigationBarItem(
                        selected = selected,
                        onClick = { nav.navigateTab(tab.route) },
                        icon = { Icon(if (selected) tab.selected else tab.icon, null) },
                        label = { Text(stringResource(tab.label)) },
                    )
                }
            }
        },
    ) { pad ->
        androidx.compose.foundation.layout.Row(Modifier.fillMaxSize().padding(bottom = if (showBar && !wide) pad.calculateBottomPadding() else androidx.compose.ui.unit.Dp(0f))) {
            if (showBar && wide) {
                androidx.compose.material3.NavigationRail(Modifier.fillMaxHeight().statusBarsPadding()) {
                    androidx.compose.foundation.layout.Spacer(Modifier.height(72.dp))
                    tabs.forEach { tab ->
                        val selected = route == tab.route
                        androidx.compose.material3.NavigationRailItem(
                            selected = selected,
                            onClick = { nav.navigateTab(tab.route) },
                            icon = { Icon(if (selected) tab.selected else tab.icon, null) },
                            label = { Text(stringResource(tab.label)) },
                        )
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxSize()) {
            NavHost(
                nav, startDestination = Routes.Home,
                // Material shared-axis X for pushed screens; tabs cross-fade; the editor rises from below.
                // Short and direct (same values as Badgeek): the new screen is there almost at once,
                // with just enough motion to show where it came from. Tabs switch instantly.
                enterTransition = {
                    when {
                        targetState.destination.route == Routes.Editor -> slideInVertically(tween(240)) { it / 10 } + fadeIn(tween(140))
                        targetState.destination.route in tabRoutes && initialState.destination.route in tabRoutes -> EnterTransition.None
                        else -> slideInHorizontally(tween(240)) { it / 10 } + fadeIn(tween(140))
                    }
                },
                exitTransition = { if (targetState.destination.route in tabRoutes && initialState.destination.route in tabRoutes) ExitTransition.None else fadeOut(tween(90)) },
                popEnterTransition = { fadeIn(tween(140)) },
                popExitTransition = {
                    if (initialState.destination.route == Routes.Editor) slideOutVertically(tween(200)) { it / 10 } + fadeOut(tween(140))
                    else slideOutHorizontally(tween(200)) { it / 10 } + fadeOut(tween(140))
                },
                // Back gesture: the page follows the finger off to the side instead of the
                // library's default shrinking card, which then vanished at the end.
                // The page follows the finger: swiped from the left edge it leaves to the right, from the
                // right edge to the left, and the screen below eases in from the other side.
                predictivePopEnterTransition = { edge -> slideInHorizontally { if (edge == androidx.activity.BackEventCompat.EDGE_RIGHT) it / 8 else -it / 8 } },
                predictivePopExitTransition = { edge -> slideOutHorizontally { if (edge == androidx.activity.BackEventCompat.EDGE_RIGHT) -it else it } },
            ) {
                composable(Routes.Home) {
                    HomeScreen(
                        vm = vm,
                        snackbar = snackbar,
                        onEdit = { nav.navigate(Routes.Editor) },
                        onSend = {
                            vm.transfer.arm(); sheetOpen = true
                            if (app.inktag.ScreenshotMode.simulateTransfer) vm.transfer.simulateForDebug()
                        },
                        onGuide = { nav.navigate(Routes.Guide) },
                    )
                }
                composable(Routes.History) {
                    HistoryScreen(vm, onOpenEditor = { nav.navigate(Routes.Editor) }, onUsed = { nav.navigateTab(Routes.Home) })
                }
                composable(Routes.Settings) {
                    SettingsScreen(vm, onGuide = { nav.navigate(Routes.Guide) }, onAppearance = { nav.navigate(Routes.Appearance) }, onDiagnostics = { nav.navigate(Routes.Diagnostics) })
                }
                composable(Routes.Editor) { EditorScreen(vm, onClose = { nav.popBackStack() }) }
                composable(Routes.Guide) { GuideScreen(onBack = { nav.popBackStack() }) }
                composable(Routes.Diagnostics) { app.inktag.ui.screens.DiagnosticsScreen(onBack = { nav.popBackStack() }) }
                composable(Routes.Appearance) { app.inktag.ui.screens.AppearanceScreen(onBack = { nav.popBackStack() }) }
            }
            }
        }
    }

    if (sheetOpen) {
        TransferSheet(
            vm = vm,
            state = transferState,
            onRetry = { vm.transfer.arm() },
            onDismiss = {
                if (transferState !is TransferState.Running) vm.transfer.disarm()
                sheetOpen = false
            },
        )
    }
}

private fun NavHostController.navigateTab(route: String) = navigate(route) {
    popUpTo(Routes.Home) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
