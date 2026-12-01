package dev.markforge.feature.pdf.reader

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import dev.markforge.core.designsystem.component.GlassPillButton
import dev.markforge.core.designsystem.component.LiquidGlassCard
import dev.markforge.core.designsystem.component.LiquidGlassSurface
import dev.markforge.core.designsystem.component.PdfThemeTile
import dev.markforge.core.designsystem.component.TintSwatchRow
import dev.markforge.core.designsystem.component.pdfColorFilter
import dev.markforge.core.designsystem.icon.MarkForgeIcons
import dev.markforge.core.designsystem.theme.LocalHazeState
import dev.markforge.core.model.PdfColorMatrices
import dev.markforge.core.model.PdfPagingMode
import dev.markforge.core.model.PdfReadingConfig
import dev.markforge.core.model.PdfThemeMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

private enum class PdfSheet { NONE, THEME, THUMBNAILS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfReaderScreen(
    uri: String,
    onBack: () -> Unit,
    viewModel: PdfReaderViewModel = koinViewModel(key = "pdf:$uri", parameters = { parametersOf(uri) }),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val session = state.session
    val config = state.config
    val matrix = remember(config) { PdfColorMatrices.forConfig(config) }
    val filter = remember(config) { pdfColorFilter(config) }
    val pageBase = Color(PdfColorMatrices.apply(matrix, 0xFFFFFFFFL))
    val backdrop = if (config.mode == PdfThemeMode.ORIGINAL || config.mode == PdfThemeMode.SEPIA) Color(0xFF3A3D45) else Color(0xFF0E0F12)

    var chrome by remember { mutableStateOf(true) }
    var current by remember { mutableIntStateOf(viewModel.currentPage) }
    var jumpTo by remember { mutableStateOf<Int?>(null) }
    var sheet by remember { mutableStateOf(PdfSheet.NONE) }
    var menu by remember { mutableStateOf(false) }
    var jumpDialog by remember { mutableStateOf(false) }
    val haze = remember { HazeState() }
    val context = LocalContext.current

    LaunchedEffect(current) { viewModel.currentPage = current }

    Box(Modifier.fillMaxSize().background(backdrop)) {
        Box(Modifier.fillMaxSize().haze(haze)) {
            when {
                session != null && session.pageCount > 0 -> {
                    if (config.paging == PdfPagingMode.VERTICAL) {
                        VerticalPages(session, filter, pageBase, current, jumpTo, onJumpHandled = { jumpTo = null }, onPage = { current = it }, onTap = { chrome = !chrome })
                    } else {
                        HorizontalPages(session, filter, pageBase, current, jumpTo, onJumpHandled = { jumpTo = null }, onPage = { current = it }, onTap = { chrome = !chrome })
                    }
                }
                state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
            }
        }
        state.error?.let { msg ->
            LiquidGlassCard(Modifier.align(Alignment.Center).padding(24.dp).fillMaxWidth(), contentPadding = PaddingValues(20.dp)) {
                Text("Can't open this PDF", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(msg, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(14.dp))
                GlassPillButton("Go back", onBack)
            }
        }

        val count = session?.pageCount ?: 0
        CompositionLocalProvider(LocalHazeState provides haze) {
            AnimatedVisibility(
                visible = chrome || state.error != null,
                modifier = Modifier.align(Alignment.TopCenter),
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut(),
            ) {
                LiquidGlassSurface(
                    modifier = Modifier.statusBarsPadding().padding(horizontal = 10.dp, vertical = 6.dp).fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(28.dp),
                    elevation = 8.dp,
                    role = null,
                ) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) { Icon(MarkForgeIcons.Back, contentDescription = "Back") }
                        Column(Modifier.weight(1f)) {
                            Text(state.title.ifBlank { "PDF" }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (count > 0) {
                                Text("Page ${PageJump.label(current, count)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconButton(onClick = { sheet = PdfSheet.THEME }) { Icon(MarkForgeIcons.Palette, contentDescription = "Reading theme") }
                        IconButton(onClick = { sheet = PdfSheet.THUMBNAILS }, enabled = count > 0) { Icon(MarkForgeIcons.Grid, contentDescription = "Page thumbnails") }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(MarkForgeIcons.More, contentDescription = "More options") }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                val vertical = config.paging == PdfPagingMode.VERTICAL
                                DropdownMenuItem(
                                    text = { Text(if (vertical) "Swipe pages sideways" else "Scroll continuously") },
                                    leadingIcon = { Icon(if (vertical) MarkForgeIcons.Swipe else MarkForgeIcons.Pages, null) },
                                    onClick = {
                                        menu = false
                                        viewModel.setPaging(if (vertical) PdfPagingMode.HORIZONTAL else PdfPagingMode.VERTICAL)
                                        jumpTo = current
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Go to page") },
                                    leadingIcon = { Icon(MarkForgeIcons.Search, null) },
                                    enabled = count > 0,
                                    onClick = {
                                        menu = false
                                        jumpDialog = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Share PDF") },
                                    leadingIcon = { Icon(MarkForgeIcons.Share, null) },
                                    onClick = {
                                        menu = false
                                        sharePdf(context, viewModel.uri, state.title)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = chrome && count > 1,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                Scrubber(current, count, onSeek = { jumpTo = it }, onLabelClick = { jumpDialog = true })
            }
        }
    }

    when (sheet) {
        PdfSheet.THEME -> ModalBottomSheet(onDismissRequest = { sheet = PdfSheet.NONE }) {
            PdfThemeSheet(config, viewModel::setMode, viewModel::setCustomColors)
        }
        PdfSheet.THUMBNAILS -> ModalBottomSheet(onDismissRequest = { sheet = PdfSheet.NONE }) {
            if (session != null) {
                ThumbnailStrip(session, filter, current) {
                    sheet = PdfSheet.NONE
                    jumpTo = it
                }
            }
        }
        PdfSheet.NONE -> Unit
    }

    if (jumpDialog && session != null) {
        var text by remember { mutableStateOf("") }
        val target = PageJump.parse(text, session.pageCount)
        AlertDialog(
            onDismissRequest = { jumpDialog = false },
            title = { Text("Go to page") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(7) },
                    label = { Text("Page (1 to ${session.pageCount})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = {
                TextButton(enabled = target != null, onClick = {
                    jumpDialog = false
                    jumpTo = target
                }) { Text("Go") }
            },
            dismissButton = { TextButton(onClick = { jumpDialog = false }) { Text("Cancel") } },
        )
    }
}

private fun sharePdf(context: android.content.Context, uri: String, title: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, Uri.parse(uri))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(Intent.createChooser(send, title.ifBlank { "Share PDF" }))
    } catch (_: ActivityNotFoundException) {
        // Nothing can receive a PDF; the menu item simply does nothing.
    }
}

/* ---------------------------- embeddable view ---------------------------- */

/**
 * A chrome-free, zoomable PDF view for embedding (e.g. next to the LaTeX editor). Pass a new
 * [reloadKey] to reopen the file after it changed; the reading position is kept.
 */
@Composable
fun PdfDocumentView(
    uri: String,
    reloadKey: Any?,
    modifier: Modifier = Modifier,
    settings: dev.markforge.core.data.repo.SettingsRepository = org.koin.compose.koinInject(),
) {
    val context = LocalContext.current
    val config by settings.pdfReading.collectAsStateWithLifecycle(PdfReadingConfig())
    val matrix = remember(config) { PdfColorMatrices.forConfig(config) }
    val filter = remember(config) { pdfColorFilter(config) }
    val pageBase = Color(PdfColorMatrices.apply(matrix, 0xFFFFFFFFL))
    var session by remember(uri, reloadKey) { mutableStateOf<PdfDocumentSession?>(null) }
    var error by remember(uri, reloadKey) { mutableStateOf<String?>(null) }
    var page by remember(uri) { mutableIntStateOf(0) }
    LaunchedEffect(uri, reloadKey) {
        runCatching { PdfDocumentSession.open(context, Uri.parse(uri)) }
            .onSuccess { session = it }
            .onFailure { error = it.message ?: "Couldn't open the PDF." }
    }
    androidx.compose.runtime.DisposableEffect(session) {
        val s = session
        onDispose { s?.close() }
    }
    Box(modifier.background(Color(0xFF3A3D45))) {
        val s = session
        when {
            s != null && s.pageCount > 0 -> VerticalPages(
                s, filter, pageBase, page.coerceAtMost(s.pageCount - 1), null, onJumpHandled = {}, onPage = { page = it }, onTap = {},
                insetTop = 8.dp, insetBottom = 24.dp,
            )
            error != null -> Text(error!!, color = Color.White, modifier = Modifier.align(Alignment.Center).padding(24.dp))
            else -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        }
    }
}

/* ---------------------------- vertical, zoomable ---------------------------- */

@Composable
private fun VerticalPages(
    session: PdfDocumentSession,
    filter: ColorFilter?,
    pageBase: Color,
    current: Int,
    jumpTo: Int?,
    onJumpHandled: () -> Unit,
    onPage: (Int) -> Unit,
    onTap: () -> Unit,
    insetTop: Dp? = null,
    insetBottom: Dp? = null,
) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = current.coerceIn(0, session.pageCount - 1))
    val hScroll = rememberScrollState()
    var zoom by remember { mutableFloatStateOf(1f) }
    var pinchScale by remember { mutableFloatStateOf(1f) }
    var pinchFocus by remember { mutableStateOf(Offset.Zero) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val top = insetTop ?: (WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 70.dp)
    val bottom = insetBottom ?: (WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 90.dp)

    val visiblePage by remember {
        derivedStateOf {
            val info = list.layoutInfo
            val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.firstOrNull { it.offset <= viewportCenter && it.offset + it.size >= viewportCenter }?.index
                ?: list.firstVisibleItemIndex
        }
    }
    LaunchedEffect(visiblePage) { onPage(visiblePage) }
    LaunchedEffect(jumpTo) {
        jumpTo?.let {
            list.scrollToItem(it)
            onJumpHandled()
        }
    }

    fun commitZoom(newZoom: Float, focus: Offset) {
        val old = zoom
        val target = ZoomMath.clamp(newZoom)
        if (target == old) return
        val index = list.firstVisibleItemIndex
        val offset = list.firstVisibleItemScrollOffset
        val newOffset = ZoomMath.anchoredScroll(offset.toFloat(), focus.y, old, target).toInt()
        val newX = ZoomMath.anchoredScroll(hScroll.value.toFloat(), focus.x, old, target).toInt()
        zoom = target
        scope.launch {
            list.scrollToItem(index, newOffset)
            snapshotFlow { hScroll.maxValue }.first { target == 1f || it > 0 }
            hScroll.scrollTo(newX.coerceIn(0, hScroll.maxValue))
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectPinch(
                    onPinch = { change, centroid ->
                        pinchFocus = centroid
                        pinchScale = (pinchScale * change).coerceIn(ZoomMath.MIN / zoom, ZoomMath.MAX / zoom)
                    },
                    onPinchEnd = {
                        val target = zoom * pinchScale
                        pinchScale = 1f
                        commitZoom(target, pinchFocus)
                    },
                )
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { commitZoom(ZoomMath.doubleTapTarget(zoom), it) },
                )
            },
    ) {

        val contentWidth: Dp = maxWidth * zoom
        val pageWidth: Dp = contentWidth - 16.dp
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = pinchScale
                    scaleY = pinchScale
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(
                        (pinchFocus.x / size.width).coerceIn(0f, 1f),
                        (pinchFocus.y / size.height).coerceIn(0f, 1f),
                    )
                }
                .horizontalScroll(hScroll, enabled = zoom > 1f),
        ) {
            LazyColumn(
                state = list,
                modifier = Modifier.width(contentWidth).fillMaxHeight(),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = top, bottom = bottom),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(session.pageCount, key = { it }) { index ->
                    val size = session.pageSizes[index]
                    val displayPx = with(density) { pageWidth.roundToPx() }
                    PdfPage(session, index, size, pageWidth, ZoomMath.renderWidthPx(displayPx, size), filter, pageBase)
                }
            }
        }
    }
}

@Composable
private fun PdfPage(
    session: PdfDocumentSession,
    index: Int,
    size: PageSize,
    width: Dp,
    renderWidthPx: Int,
    filter: ColorFilter?,
    pageBase: Color,
    modifier: Modifier = Modifier,
) {
    var image by remember(index) { mutableStateOf<ImageBitmap?>(session.cachedAnyWidth(index)?.asImageBitmap()) }
    LaunchedEffect(index, renderWidthPx) {
        session.render(index, renderWidthPx)?.let { image = it.asImageBitmap() }
    }
    Box(
        modifier
            .width(width)
            .height(width / size.aspect)
            .clip(RoundedCornerShape(3.dp))
            .background(pageBase),
    ) {
        image?.let {
            Image(
                it,
                contentDescription = "Page ${index + 1}",
                contentScale = ContentScale.FillBounds,
                colorFilter = filter,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/* ---------------------------- horizontal pager ---------------------------- */

@Composable
private fun HorizontalPages(
    session: PdfDocumentSession,
    filter: ColorFilter?,
    pageBase: Color,
    current: Int,
    jumpTo: Int?,
    onJumpHandled: () -> Unit,
    onPage: (Int) -> Unit,
    onTap: () -> Unit,
) {
    val pager = rememberPagerState(initialPage = current.coerceIn(0, session.pageCount - 1)) { session.pageCount }
    var zoomedPage by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(pager.currentPage) { onPage(pager.currentPage) }
    LaunchedEffect(jumpTo) {
        jumpTo?.let {
            pager.scrollToPage(it)
            onJumpHandled()
        }
    }
    val density = LocalDensity.current
    HorizontalPager(
        state = pager,
        userScrollEnabled = zoomedPage == null,
        beyondViewportPageCount = 1,
        modifier = Modifier.fillMaxSize(),
    ) { index ->
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val size = session.pageSizes[index]
            val fitWidth = minOf(maxWidth - 16.dp, (maxHeight - 32.dp) * size.aspect)
            var scale by remember(index) { mutableFloatStateOf(1f) }
            var pan by remember(index) { mutableStateOf(Offset.Zero) }
            val renderScale = if (scale > 1.5f) 2.5f else 1f
            val displayPx = with(density) { (fitWidth * renderScale).roundToPx() }
            val boxW = constraints.maxWidth.toFloat()
            val boxH = constraints.maxHeight.toFloat()
            PdfPage(
                session, index, size, fitWidth, ZoomMath.renderWidthPx(displayPx, size), filter, pageBase,
                modifier = Modifier
                    .pointerInput(index) {
                        detectPinch(
                            onPinch = { change, _ ->
                                scale = ZoomMath.clamp(scale * change)
                                zoomedPage = if (scale > 1.01f) index else null
                            },
                            onPinchEnd = {
                                if (scale <= 1.01f) {
                                    scale = 1f
                                    pan = Offset.Zero
                                    zoomedPage = null
                                }
                            },
                        )
                    }
                    .pointerInput(index, scale > 1f) {
                        if (scale > 1f) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                pan = Offset(
                                    ZoomMath.clampPan(pan.x + drag.x, scale, boxW),
                                    ZoomMath.clampPan(pan.y + drag.y, scale, boxH),
                                )
                            }
                        }
                    }
                    .pointerInput(index) {
                        detectTapGestures(
                            onTap = { onTap() },
                            onDoubleTap = {
                                scale = ZoomMath.doubleTapTarget(scale)
                                pan = Offset.Zero
                                zoomedPage = if (scale > 1f) index else null
                            },
                        )
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = pan.x
                        translationY = pan.y
                    },
            )
        }
    }
}

/* ---------------------------- chrome pieces ---------------------------- */

@Composable
private fun Scrubber(current: Int, count: Int, onSeek: (Int) -> Unit, onLabelClick: () -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    LiquidGlassSurface(
        modifier = Modifier.navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth().height(58.dp),
        shape = CircleShape,
        elevation = 12.dp,
        role = null,
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Slider(
                value = dragging ?: current.toFloat(),
                onValueChange = {
                    dragging = it
                    onSeek(it.toInt())
                },
                onValueChangeFinished = { dragging = null },
                valueRange = 0f..(count - 1).toFloat(),
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "${((dragging?.toInt() ?: current) + 1)} / $count",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.clip(CircleShape).clickable(onClickLabel = "Go to page", onClick = onLabelClick).padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun ThumbnailStrip(session: PdfDocumentSession, filter: ColorFilter?, current: Int, onPick: (Int) -> Unit) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (current - 2).coerceAtLeast(0))
    val density = LocalDensity.current
    Column(Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
        Text("Pages", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        LazyRow(state = state, contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(session.pageCount, key = { it }) { index ->
                val size = session.pageSizes[index]
                val w = 92.dp
                var thumb by remember(index) { mutableStateOf<ImageBitmap?>(null) }
                LaunchedEffect(index) {
                    session.render(index, ZoomMath.renderWidthPx(with(density) { w.roundToPx() }, size))?.let { thumb = it.asImageBitmap() }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClickLabel = "Go to page ${index + 1}") { onPick(index) }) {
                    Box(
                        Modifier.width(w).height(w / size.aspect).clip(RoundedCornerShape(6.dp)).background(Color.White)
                            .border(if (index == current) 2.5.dp else 1.dp, if (index == current) MaterialTheme.colorScheme.primary else Color(0x33808080), RoundedCornerShape(6.dp)),
                    ) {
                        thumb?.let { Image(it, null, contentScale = ContentScale.FillBounds, colorFilter = filter, modifier = Modifier.fillMaxSize()) }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("${index + 1}", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/** Custom-mode color presets (background to text). */
private val CUSTOM_PAIRS = listOf(
    0xFF1F2A24L to 0xFFE6EFE0L,
    0xFF1B2433L to 0xFFDCE6F5L,
    0xFF2B2118L to 0xFFF1DFC4L,
    0xFFEDF3E8L to 0xFF1F2A1CL,
    0xFFFFF7E6L to 0xFF3A2A12L,
    0xFF000000L to 0xFF9EF0A8L,
)

@Composable
fun PdfThemeSheet(
    config: PdfReadingConfig,
    onMode: (PdfThemeMode) -> Unit,
    onCustom: (background: Long, text: Long) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Reading theme", style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PdfThemeMode.entries.forEach { mode ->
                PdfThemeTile(config.copy(mode = mode), selected = config.mode == mode, onClick = { onMode(mode) }, modifier = Modifier.weight(1f))
            }
        }
        if (config.mode == PdfThemeMode.CUSTOM) {
            Text("Custom colors", style = MaterialTheme.typography.titleSmall)
            TintSwatchRow(
                swatches = CUSTOM_PAIRS.map { it.first },
                selected = config.customBackground,
                onSelect = { bg -> CUSTOM_PAIRS.firstOrNull { it.first == bg }?.let { onCustom(it.first, it.second) } },
            )
            Text(
                "Page white becomes the swatch color and black text becomes its pair. Pick any colors in Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                "Dark keeps figure colors recognizable; Night is maximum contrast for reading in bed.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
