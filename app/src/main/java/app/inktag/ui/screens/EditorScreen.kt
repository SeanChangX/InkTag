package app.inktag.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.inktag.R
import app.inktag.data.ScreenTypes
import app.inktag.data.Tuning
import app.inktag.ui.AppViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/** A stroke in normalised [0,1] square coordinates, so it's resolution-independent. */
private data class InkStroke(val points: List<Offset>, val color: Color, val width: Float, val eraser: Boolean)

private const val OUTPUT = 1024


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(vm: AppViewModel, onClose: () -> Unit) {
    val draft by vm.draft.collectAsState()
    val src = draft
    // Closing clears the draft, which recomposes into the "no draft" branch below; the guard makes
    // sure we navigate back exactly once (a second pop would leave the app).
    var closed by remember { mutableStateOf(false) }
    val close = { if (!closed) { closed = true; onClose() } }
    if (src == null) {
        LaunchedEffect(Unit) { close() }
        return
    }
    val scope = rememberCoroutineScope()
    val screen by vm.transfer.screenType.collectAsState()
    val savedTuning by vm.tuning.collectAsState()

    // ---- state ---------------------------------------------------------------------------
    var rotation by remember(src) { mutableIntStateOf(0) }
    val rotated = remember(src, rotation) { rotate(src, rotation) }
    var scale by remember(rotated) { mutableFloatStateOf(1f) }        // >= 1, relative to "cover"
    var offset by remember(rotated) { mutableStateOf(Offset.Zero) }   // in viewport px
    var viewport by remember { mutableFloatStateOf(1f) }

    val strokes = remember(src) { mutableStateListOf<InkStroke>() }
    val redo = remember(src) { mutableStateListOf<InkStroke>() }
    // The brush only offers inks the panel can actually show.
    val inks = remember(screen) { ScreenTypes.inks(screen).map { Color(it) } }
    var brushColor by remember { mutableStateOf(Color(0xFF000000)) }
    var brushWidth by remember { mutableFloatStateOf(0.02f) }
    var eraser by remember { mutableStateOf(false) }

    var tuning by remember { mutableStateOf(savedTuning) }
    var tab by remember { mutableIntStateOf(0) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    val dirty = rotation != 0 || scale != 1f || offset != Offset.Zero || strokes.isNotEmpty()

    fun cropSquare(size: Int = OUTPUT): Bitmap = crop(rotated, viewport, scale, offset, size)

    BackHandler { if (dirty) confirmDiscard = true else { vm.cancelDraft(); close() } }

    // Live dithered preview for the Adjust tab
    var adjustBase by remember { mutableStateOf<Bitmap?>(null) }
    var adjusted by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(tab) {
        if (tab == 2) adjustBase = withContext(Dispatchers.Default) { compose(cropSquare(512), strokes.toList()) }
    }
    LaunchedEffect(adjustBase, tuning, screen) {
        val b = adjustBase ?: return@LaunchedEffect
        delay(40)
        adjusted = vm.renderPreview(b, tuning)
    }

    androidx.compose.material3.Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.editor_title)) },
                navigationIcon = {
                    IconButton(onClick = { if (dirty) confirmDiscard = true else { vm.cancelDraft(); close() } }) {
                        Icon(Icons.Outlined.Close, stringResource(R.string.action_close))
                    }
                },
                actions = {
                    TextButton(
                        enabled = !saving,
                        onClick = {
                            saving = true
                            scope.launch {
                                val out = withContext(Dispatchers.Default) { compose(cropSquare(), strokes.toList()) }
                                vm.commitDraft(rotated, out)
                                close()
                            }
                        },
                    ) { Text(stringResource(R.string.action_apply)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        val canvasBox: @Composable (Modifier) -> Unit = { m ->
            // ---- canvas ----
            BoxWithConstraints(
                m.aspectRatio(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                val px = with(LocalDensity.current) { maxWidth.toPx() }
                LaunchedEffect(px) { viewport = px }
                if (tab == 2 && adjusted != null) {
                    Image(adjusted!!.asImageBitmap(), null, Modifier.fillMaxSize(), filterQuality = FilterQuality.None)
                } else {
                    CropLayer(
                        bitmap = rotated, viewport = px, scale = scale, offset = offset,
                        enabled = tab == 0,
                        onTransform = { s, o -> scale = s; offset = o },
                    )
                    DrawLayer(
                        strokes = strokes, viewport = px, enabled = tab == 1,
                        color = brushColor, width = brushWidth, eraser = eraser,
                        onStroke = { strokes += it; redo.clear() },
                    )
                    if (tab == 0) GridOverlay()
                }
            }

        }
        val panel: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
            PrimaryTabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
                listOf(
                    Triple(R.string.editor_crop, Icons.Outlined.Crop, 0),
                    Triple(R.string.editor_draw, Icons.Outlined.Brush, 1),
                ).forEach { (label, icon, i) ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(label)) }, icon = { Icon(icon, null) }, selectedContentColor = MaterialTheme.colorScheme.primary, unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp).navigationBarsPadding()) {
                when (tab) {
                    0 -> {
                        Text(stringResource(R.string.editor_crop_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FilledTonalButton(onClick = { rotation = (rotation + 90) % 360 }) {
                                Icon(Icons.Outlined.RotateRight, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.editor_rotate))
                            }
                            TextButton(onClick = { rotation = 0; scale = 1f; offset = Offset.Zero }) {
                                Icon(Icons.Outlined.RestartAlt, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.editor_reset))
                            }
                        }
                    }
                    1 -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FilledIconToggleButton(checked = !eraser, onCheckedChange = { eraser = false }) { Icon(Icons.Outlined.Brush, stringResource(R.string.editor_pen)) }
                            FilledIconToggleButton(checked = eraser, onCheckedChange = { eraser = true }) { Icon(app.inktag.ui.InkIcons.Eraser, stringResource(R.string.editor_eraser)) }
                            Spacer(Modifier.weight(1f))
                            IconButton(enabled = strokes.isNotEmpty(), onClick = { redo += strokes.removeAt(strokes.lastIndex) }) { Icon(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.editor_undo)) }
                            IconButton(enabled = redo.isNotEmpty(), onClick = { strokes += redo.removeAt(redo.lastIndex) }) { Icon(Icons.AutoMirrored.Outlined.Redo, stringResource(R.string.editor_redo)) }
                            IconButton(enabled = strokes.isNotEmpty(), onClick = { strokes.clear(); redo.clear() }) { Icon(Icons.Outlined.DeleteSweep, stringResource(R.string.editor_clear)) }
                        }
                        Text(stringResource(R.string.editor_color), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
                        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            inks.forEach { c ->
                                app.inktag.ui.ColorSwatch(
                                    c, selected = c == brushColor && !eraser,
                                    label = stringResource(R.string.cd_color, "#%06X".format(c.toArgb() and 0xFFFFFF)),
                                    onClick = { brushColor = c; eraser = false },
                                    dot = 32.dp,
                                )
                            }
                        }
                        Text(stringResource(R.string.editor_thickness), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 16.dp))
                        app.inktag.ui.AppSlider(brushWidth, { brushWidth = it }, 0.005f..0.08f, Modifier.fillMaxWidth())
                    }
                    2 -> TuningControls(tuning, screen, onChange = { tuning = it }, onReset = { tuning = Tuning() })
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(pad)) {
            val W = maxWidth; val H = maxHeight
            if (W >= 600.dp) {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1.2f).fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopCenter) {
                        canvasBox(Modifier.size(minOf(H - 48.dp, W * 0.55f - 48.dp)))
                    }
                    Column(Modifier.weight(1f).fillMaxSize()) { panel() }
                }
            } else {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    canvasBox(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).size(minOf(W - 40.dp, H * 0.55f)))
                    panel()
                }
            }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.editor_discard_title)) },
            text = { Text(stringResource(R.string.editor_discard_body)) },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; vm.cancelDraft(); close() }) { Text(stringResource(R.string.action_discard), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.action_keep_editing), color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        )
    }
}

// ---- crop --------------------------------------------------------------------------------

/** Base scale so the image covers the square viewport. */
private fun coverScale(b: Bitmap, viewport: Float) = viewport / min(b.width, b.height).toFloat()

private fun clampOffset(b: Bitmap, viewport: Float, scale: Float, o: Offset): Offset {
    val s = coverScale(b, viewport) * scale
    val maxX = max(0f, (b.width * s - viewport) / 2f)
    val maxY = max(0f, (b.height * s - viewport) / 2f)
    return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
}

@Composable
private fun CropLayer(bitmap: Bitmap, viewport: Float, scale: Float, offset: Offset, enabled: Boolean, onTransform: (Float, Offset) -> Unit) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    var s by remember(bitmap) { mutableFloatStateOf(scale) }
    var o by remember(bitmap) { mutableStateOf(offset) }
    LaunchedEffect(scale, offset) { s = scale; o = offset }
    Box(
        Modifier.fillMaxSize().clipToBounds().then(
            if (enabled) Modifier.pointerInput(bitmap, viewport) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val ns = (s * zoom).coerceIn(1f, 6f)
                    val no = clampOffset(bitmap, viewport, ns, o + pan)
                    s = ns; o = no
                    onTransform(ns, no)
                }
            } else Modifier,
        ),
    ) {
        val base = coverScale(bitmap, viewport) * s
        Canvas(Modifier.fillMaxSize()) {
            val w = bitmap.width * base
            val h = bitmap.height * base
            val left = (size.width - w) / 2f + o.x
            val top = (size.height - h) / 2f + o.y
            drawImage(
                image,
                dstOffset = androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()),
                dstSize = androidx.compose.ui.unit.IntSize(w.toInt(), h.toInt()),
                filterQuality = FilterQuality.Medium,
            )
        }
    }
}

@Composable
private fun GridOverlay() {
    Canvas(Modifier.fillMaxSize()) {
        val c = Color.White.copy(alpha = 0.35f)
        for (i in 1..2) {
            drawLine(c, Offset(size.width * i / 3f, 0f), Offset(size.width * i / 3f, size.height), 1.dp.toPx())
            drawLine(c, Offset(0f, size.height * i / 3f), Offset(size.width, size.height * i / 3f), 1.dp.toPx())
        }
    }
}

/** Crop the visible square of [b] into a [size]×[size] bitmap. */
private fun crop(b: Bitmap, viewport: Float, scale: Float, offset: Offset, size: Int): Bitmap {
    val s = coverScale(b, viewport) * scale
    val left = (viewport - b.width * s) / 2f + offset.x
    val top = (viewport - b.height * s) / 2f + offset.y
    val k = size / viewport
    val m = Matrix().apply { postScale(s * k, s * k); postTranslate(left * k, top * k) }
    val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    // Transparency is kept; it becomes the white paper only when the panel image is rendered.
    AndroidCanvas(out).drawBitmap(b, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
    return out
}

private fun rotate(b: Bitmap, deg: Int): Bitmap =
    if (deg == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg.toFloat()) }, true)

// ---- draw --------------------------------------------------------------------------------

@Composable
private fun DrawLayer(
    strokes: List<InkStroke>, viewport: Float, enabled: Boolean,
    color: Color, width: Float, eraser: Boolean, onStroke: (InkStroke) -> Unit,
) {
    val current = remember { mutableStateListOf<Offset>() }
    Canvas(
        Modifier.fillMaxSize()
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .then(
                if (enabled) Modifier.pointerInput(color, width, eraser, viewport) {
                    detectDragGestures(
                        onDragStart = { current.clear(); current += it / viewport },
                        onDrag = { change, _ -> current += change.position / viewport },
                        onDragEnd = {
                            if (current.isNotEmpty()) onStroke(InkStroke(current.toList(), color, width, eraser))
                            current.clear()
                        },
                        onDragCancel = { current.clear() },
                    )
                } else Modifier,
            ),
    ) {
        fun draw(points: List<Offset>, c: Color, w: Float, erase: Boolean) {
            if (points.isEmpty()) return
            val p = Path().apply {
                moveTo(points[0].x * size.width, points[0].y * size.height)
                if (points.size == 1) lineTo(points[0].x * size.width + 0.1f, points[0].y * size.height)
                points.drop(1).forEach { lineTo(it.x * size.width, it.y * size.height) }
            }
            drawPath(
                p, if (erase) Color.Transparent else c,
                style = Stroke(w * size.width, cap = StrokeCap.Round, join = StrokeJoin.Round),
                blendMode = if (erase) BlendMode.Clear else BlendMode.SrcOver,
            )
        }
        strokes.forEach { draw(it.points, it.color, it.width, it.eraser) }
        draw(current, color, width, eraser)
    }
}

/** Flatten strokes onto the cropped square. Eraser strokes remove ink only, never the photo. */
private fun compose(base: Bitmap, strokes: List<InkStroke>): Bitmap {
    if (strokes.isEmpty()) return base
    val n = base.width.toFloat()
    val ink = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(ink)
    strokes.forEach { s ->
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            strokeWidth = s.width * n
            if (s.eraser) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) else color = s.color.toArgb()
        }
        val path = android.graphics.Path().apply {
            moveTo(s.points[0].x * n, s.points[0].y * n)
            if (s.points.size == 1) lineTo(s.points[0].x * n + 0.1f, s.points[0].y * n)
            s.points.drop(1).forEach { lineTo(it.x * n, it.y * n) }
        }
        c.drawPath(path, paint)
    }
    val out = base.copy(Bitmap.Config.ARGB_8888, true)
    AndroidCanvas(out).drawBitmap(ink, 0f, 0f, null)
    return out
}
