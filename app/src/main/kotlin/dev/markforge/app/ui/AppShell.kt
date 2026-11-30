package dev.markforge.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.chrisbanes.haze.hazeSource
import dev.markforge.app.MainViewModel
import dev.markforge.app.intent.IncomingAction
import dev.markforge.app.navigation.Routes
import dev.markforge.app.navigation.Tab
import dev.markforge.app.ui.screens.DocumentScreen
import dev.markforge.app.ui.screens.LatexHomeScreen
import dev.markforge.app.ui.screens.LibraryScreen
import dev.markforge.app.ui.screens.PasteScreen
import dev.markforge.app.ui.screens.PdfHomeScreen
import dev.markforge.app.ui.screens.SettingsScreen
import dev.markforge.core.designsystem.glass.GlassIconButton
import dev.markforge.core.designsystem.glass.GlassNavItem
import dev.markforge.core.designsystem.glass.LiquidGlassNavBar
import dev.markforge.core.designsystem.glass.LiquidGlassTopBar
import dev.markforge.core.designsystem.glass.MeshGradientBackdrop
import dev.markforge.core.designsystem.theme.LocalHazeState

private val navItems = listOf(
    GlassNavItem(Tab.LIBRARY.route, Tab.LIBRARY.label, Icons.Filled.Home),
    GlassNavItem(Tab.PASTE.route, Tab.PASTE.label, Icons.Filled.Create),
    GlassNavItem(Tab.LATEX.route, Tab.LATEX.label, Icons.Filled.Build),
    GlassNavItem(Tab.PDF.route, Tab.PDF.label, Icons.AutoMirrored.Filled.List),
    GlassNavItem(Tab.SETTINGS.route, Tab.SETTINGS.label, Icons.Filled.Settings),
)

@Composable
fun AppShell(mainViewModel: MainViewModel) {
    val nav = rememberNavController()
    val chrome = remember { ChromeState() }
    val haze = LocalHazeState.current
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val incoming by mainViewModel.incoming.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(incoming) {
        when (val a = incoming) {
            is IncomingAction.OpenDocument -> nav.navigate(Routes.document(a.uri))
            is IncomingAction.PasteText -> nav.navigateTab(Tab.PASTE)
            is IncomingAction.Unsupported -> Toast.makeText(context, a.reason, Toast.LENGTH_LONG).show()
            IncomingAction.None -> Unit
        }
        if (incoming !is IncomingAction.PasteText) mainViewModel.consumeIncoming()
    }

    CompositionLocalProvider(LocalChrome provides chrome) {
        Box(Modifier.fillMaxSize()) {
            // Everything in this box is what the glass bars blur.
            Box(Modifier.fillMaxSize().let { if (haze != null) it.hazeSource(haze) else it }) {
                MeshGradientBackdrop()
                NavHost(nav, startDestination = Tab.LIBRARY.route) {
                    composable(Tab.LIBRARY.route) {
                        LibraryScreen(onOpen = { nav.navigate(Routes.document(it)) })
                    }
                    composable(Tab.PASTE.route) {
                        val shared = (incoming as? IncomingAction.PasteText)?.text
                        PasteScreen(
                            sharedText = shared,
                            onSharedConsumed = mainViewModel::consumeIncoming,
                        )
                    }
                    composable(Tab.LATEX.route) { LatexHomeScreen() }
                    composable(Tab.PDF.route) {
                        PdfHomeScreen(onOpen = { nav.navigate(Routes.document(it)) })
                    }
                    composable(Tab.SETTINGS.route) { SettingsScreen() }
                    composable(
                        Routes.DOCUMENT,
                        arguments = listOf(navArgument(Routes.ARG_URI) { type = NavType.StringType }),
                    ) { entry ->
                        val uri = entry.arguments?.getString(Routes.ARG_URI).orEmpty()
                        DocumentScreen(uri = uri)
                    }
                }
            }

            LiquidGlassTopBar(
                title = chrome.title,
                subtitle = chrome.subtitle,
                modifier = Modifier.align(Alignment.TopCenter),
                navigation = if (chrome.showBack) {
                    { GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back") { nav.popBackStack() } }
                } else null,
                actions = chrome.actions,
            )

            if (!Routes.isDocument(route)) {
                LiquidGlassNavBar(
                    items = navItems,
                    selectedRoute = Tab.fromRoute(route)?.route,
                    onSelect = { item -> Tab.fromRoute(item.route)?.let { nav.navigateTab(it) } },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

private fun NavHostController.navigateTab(tab: Tab) {
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
