package dev.markforge.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.markforge.app.AppEvent
import dev.markforge.app.AppViewModel
import dev.markforge.app.navigation.Routes
import dev.markforge.app.navigation.TopLevelDestination
import dev.markforge.core.designsystem.component.GlassNavItem
import dev.markforge.core.designsystem.component.LiquidGlassNavBar
import dev.markforge.core.designsystem.component.MeshGradientBackdrop
import dev.markforge.core.designsystem.glass.LocalGlassBackdrop
import dev.markforge.core.designsystem.glass.glassBackdropSource
import dev.markforge.core.designsystem.glass.rememberGlassBackdrop
import dev.markforge.core.designsystem.theme.MarkForgeTheme
import dev.markforge.core.model.DocumentType
import android.net.Uri
import dev.markforge.feature.latex.ui.LatexHomeScreen
import dev.markforge.feature.latex.ui.LatexProjectScreen
import dev.markforge.feature.pdf.reader.PdfDocumentView
import java.io.File
import dev.markforge.feature.markdown.paste.PasteScreen
import dev.markforge.feature.markdown.reader.ReaderScreen
import dev.markforge.feature.markdown.reader.ReaderSource
import dev.markforge.feature.pdf.PdfHomeScreen
import dev.markforge.feature.pdf.reader.PdfReaderScreen
import dev.markforge.feature.settings.SettingsScreen
import dev.markforge.feature.settings.studio.ThemeStudioScreen

private val OPENABLE_TYPES = arrayOf(
    "text/markdown", "text/x-markdown", "text/plain", "application/x-tex", "text/x-tex",
    "application/x-latex", "application/pdf", "application/octet-stream",
)

/** Space content leaves at the bottom so the floating tab bar never covers it. */
private val TabBarClearance = PaddingValues(bottom = 104.dp)

@Composable
fun MarkForgeRoot(appViewModel: AppViewModel) {
    val config by appViewModel.glassConfig.collectAsStateWithLifecycle()
    MarkForgeTheme(config) {
        val nav = rememberNavController()
        val snackbar = remember { SnackbarHostState() }
        val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let(appViewModel::openPicked)
        }

        LaunchedEffect(appViewModel) {
            appViewModel.events.collect { event ->
                when (event) {
                    is AppEvent.OpenPreview -> nav.navigate(Routes.forDocument(event.ref.uri, event.ref.type))
                    AppEvent.GoToPaste -> nav.navigateToTab(TopLevelDestination.PASTE)
                    is AppEvent.Message -> snackbar.showSnackbar(event.text)
                }
            }
        }

        CrashReportDialog()

        val backStack by nav.currentBackStackEntryAsState()
        val route = backStack?.destination?.route
        val current = TopLevelDestination.fromRoute(route) ?: TopLevelDestination.LIBRARY
        val chromeBackdrop = rememberGlassBackdrop()
        val meshBackdrop = rememberGlassBackdrop()

        Box(Modifier.fillMaxSize()) {
            // Everything in this box is what the floating tab bar refracts.
            Box(Modifier.fillMaxSize().glassBackdropSource(chromeBackdrop)) {
                // In-content glass (cards, pills) refracts the mesh that sits behind it.
                MeshGradientBackdrop(Modifier.fillMaxSize().glassBackdropSource(meshBackdrop))
                CompositionLocalProvider(LocalGlassBackdrop provides meshBackdrop) {
                    NavHost(nav, startDestination = TopLevelDestination.LIBRARY.route) {
                        composable(TopLevelDestination.LIBRARY.route) {
                            LibraryScreen(
                                contentPadding = TabBarClearance,
                                onOpenFile = { pickFile.launch(OPENABLE_TYPES) },
                                onOpenPaste = { nav.navigateToTab(TopLevelDestination.PASTE) },
                                onOpenRecent = { nav.navigate(Routes.forDocument(it.uri, it.type)) },
                            )
                        }
                        composable(TopLevelDestination.PASTE.route) {
                            PasteScreen(TabBarClearance, onPreview = { nav.navigate(Routes.PASTE_PREVIEW) })
                        }
                        composable(Routes.PASTE_PREVIEW) {
                            ReaderScreen(ReaderSource.PasteDraft, onBack = { nav.popBackStack() })
                        }
                        composable(
                            Routes.READER_PATTERN,
                            arguments = listOf(navArgument(Routes.ARG_URI) { type = NavType.StringType; defaultValue = "" }),
                        ) { entry ->
                            ReaderScreen(
                                ReaderSource.Document(entry.arguments?.getString(Routes.ARG_URI).orEmpty()),
                                onBack = { nav.popBackStack() },
                            )
                        }
                        composable(TopLevelDestination.LATEX.route) {
                            LatexHomeScreen(TabBarClearance, onOpenProject = { nav.navigate(Routes.latexProject(it)) })
                        }
                        composable(
                            Routes.LATEX_PROJECT_PATTERN,
                            arguments = listOf(navArgument(Routes.ARG_NAME) { type = NavType.StringType; defaultValue = "" }),
                        ) { entry ->
                            LatexProjectScreen(
                                projectName = entry.arguments?.getString(Routes.ARG_NAME).orEmpty(),
                                onBack = { nav.popBackStack() },
                                onOpenPdf = { path -> nav.navigate(Routes.pdf(Uri.fromFile(File(path)).toString())) },
                                pdfPreview = { path, version, modifier ->
                                    PdfDocumentView(Uri.fromFile(File(path)).toString(), version, modifier)
                                },
                            )
                        }
                        composable(TopLevelDestination.PDF.route) {
                            PdfHomeScreen(
                                TabBarClearance,
                                onOpenPdf = { pickFile.launch(arrayOf("application/pdf")) },
                                onOpenRecent = { nav.navigate(Routes.pdf(it.uri)) },
                            )
                        }
                        composable(TopLevelDestination.SETTINGS.route) {
                            SettingsScreen(TabBarClearance, onOpenThemeStudio = { nav.navigate(Routes.THEME_STUDIO) })
                        }
                        composable(Routes.THEME_STUDIO) { ThemeStudioScreen(onBack = { nav.popBackStack() }) }
                        composable(
                            Routes.PDF_READER_PATTERN,
                            arguments = listOf(navArgument(Routes.ARG_URI) { type = NavType.StringType; defaultValue = "" }),
                        ) { entry ->
                            PdfReaderScreen(entry.arguments?.getString(Routes.ARG_URI).orEmpty(), onBack = { nav.popBackStack() })
                        }
                        composable(
                            Routes.PREVIEW_PATTERN,
                            arguments = listOf(
                                navArgument(Routes.ARG_TYPE) { type = NavType.StringType },
                                navArgument(Routes.ARG_URI) { type = NavType.StringType; defaultValue = "" },
                            ),
                        ) { entry ->
                            val type = runCatching {
                                DocumentType.valueOf(entry.arguments?.getString(Routes.ARG_TYPE).orEmpty())
                            }.getOrDefault(DocumentType.TEXT)
                            DocumentPreviewScreen(
                                uri = entry.arguments?.getString(Routes.ARG_URI).orEmpty(),
                                type = type,
                                onBack = { nav.popBackStack() },
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = Routes.showsTabBar(route),
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                CompositionLocalProvider(LocalGlassBackdrop provides chromeBackdrop) {
                    LiquidGlassNavBar(
                        items = TopLevelDestination.entries.map { GlassNavItem(it.label, it.icon) },
                        selectedIndex = current.ordinal,
                        onSelect = { nav.navigateToTab(TopLevelDestination.entries[it]) },
                    )
                }
            }
            SnackbarHost(
                snackbar,
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp),
            )
        }
    }
}

private fun NavHostController.navigateToTab(tab: TopLevelDestination) {
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** After a crash, the next launch shows what happened and offers to share it. */
@Composable
private fun CrashReportDialog() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var report by remember { androidx.compose.runtime.mutableStateOf(dev.markforge.app.CrashReporter.pending(context)) }
    val text = report ?: return
    androidx.compose.material3.AlertDialog(
        onDismissRequest = {
            dev.markforge.app.CrashReporter.clear(context)
            report = null
        },
        title = { androidx.compose.material3.Text("MarkForge closed unexpectedly") },
        text = {
            androidx.compose.foundation.layout.Column {
                androidx.compose.material3.Text("The details below help fix it. Nothing has been sent; share them if you like.")
                androidx.compose.foundation.layout.Spacer(Modifier.padding(4.dp))
                androidx.compose.foundation.text.selection.SelectionContainer {
                    androidx.compose.material3.Text(
                        text.lines().take(14).joinToString("\n"),
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall.copy(fontFamily = dev.markforge.core.designsystem.theme.MarkForgeFonts.Mono),
                    )
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_SUBJECT, "MarkForge crash report")
                    putExtra(android.content.Intent.EXTRA_TEXT, text)
                }
                context.startActivity(android.content.Intent.createChooser(send, "Share crash report"))
                dev.markforge.app.CrashReporter.clear(context)
                report = null
            }) { androidx.compose.material3.Text("Share report") }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = {
                dev.markforge.app.CrashReporter.clear(context)
                report = null
            }) { androidx.compose.material3.Text("Dismiss") }
        },
    )
}

