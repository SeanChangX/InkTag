package app.inktag.ui.screens

import android.content.Intent
import android.net.Uri
import android.nfc.NfcAdapter
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.inktag.R
import app.inktag.data.ImageSource
import app.inktag.data.ScreenTypes
import app.inktag.ui.AppViewModel
import app.inktag.ui.Swatches
import app.inktag.ui.PanelPreview
import app.inktag.ui.rememberFileImage
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import kotlinx.coroutines.launch

enum class NfcStatus { On, Off, Unsupported }

@Composable
fun rememberNfcStatus(): NfcStatus {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var status by remember { mutableStateOf(readNfc(ctx)) }
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) status = readNfc(ctx) }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return status
}

private fun readNfc(ctx: android.content.Context): NfcStatus {
    if (app.inktag.ScreenshotMode.on) return NfcStatus.On
    val a = NfcAdapter.getDefaultAdapter(ctx) ?: return NfcStatus.Unsupported
    return if (a.isEnabled) NfcStatus.On else NfcStatus.Off
}

fun openNfcSettings(ctx: android.content.Context) {
    runCatching { ctx.startActivity(Intent(Settings.ACTION_NFC_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    vm: AppViewModel,
    snackbar: SnackbarHostState,
    onEdit: () -> Unit,
    onSend: () -> Unit,
    onGuide: () -> Unit,
) {
    val ctx = LocalContext.current
    val res = androidx.compose.ui.platform.LocalResources.current
    val scope = rememberCoroutineScope()
    val work by vm.work.collectAsState()
    val preview by vm.preview.collectAsState()
    val screen by vm.transfer.screenType.collectAsState()
    val recent by vm.recent.collectAsState()
    val busy by vm.busy.collectAsState()
    val nfc = rememberNfcStatus()

    var showSource by remember { mutableStateOf(false) }
    var showAdjust by remember { mutableStateOf(false) }
    var showModel by remember { mutableStateOf(false) }
    var compare by rememberSaveable { mutableIntStateOf(0) } // 0 = on tag, 1 = original

    val failedText = stringResource(R.string.err_image_open)
    fun open(uri: Uri?, src: ImageSource) {
        if (uri == null) return
        scope.launch { if (vm.openPicked(uri, src)) onEdit() else snackbar.showSnackbar(failedText) }
    }

    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { open(it, ImageSource.Gallery) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { open(it, ImageSource.File) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) open(cameraUri, ImageSource.Camera) }

    val wide = app.inktag.ui.isWide()
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val canSend = preview != null && (nfc != NfcStatus.Unsupported || app.inktag.BuildConfig.DEBUG)

    val sendButton: @Composable (Modifier) -> Unit = { m ->
        app.inktag.ui.PrimaryButton(stringResource(R.string.action_send), onSend, m, icon = Icons.Outlined.Nfc, enabled = canSend)
    }

    val modelChip: @Composable () -> Unit = {
        Surface(onClick = { showModel = true }, shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(Modifier.height(36.dp).padding(start = 12.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Swatches(ScreenTypes.inks(screen), dot = 9.dp)
                Spacer(Modifier.width(8.dp))
                // Trim the font's built-in padding so the text's optical centre lines up with the dots.
                Text(
                    ScreenTypes.label(ctx, screen),
                    style = MaterialTheme.typography.labelLarge.copy(
                        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                        lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                            androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                            androidx.compose.ui.text.style.LineHeightStyle.Trim.Both,
                        ),
                    ),
                )
                Spacer(Modifier.width(2.dp))
                Icon(Icons.Outlined.ExpandMore, null, Modifier.size(18.dp))
            }
        }
    }

    // The tag mock-up scales with the smaller screen dimension so it never crowds out the controls.
    val heroWidth = if (wide) (minOf(cfg.screenHeightDp * 0.52f, cfg.screenWidthDp * 0.36f)).dp.coerceAtMost(480.dp)
        else (minOf(cfg.screenHeightDp * 0.30f / cfg.fontScale.coerceAtLeast(1f), cfg.screenWidthDp * 0.70f)).dp.coerceAtMost(340.dp)

    val previewBlock: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            PanelPreview(image = if (compare == 0) preview else work?.composed, crisp = compare == 0, modifier = Modifier.width(heroWidth)) {
                if (busy || preview == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            SingleChoiceSegmentedButtonRow(Modifier.padding(top = 16.dp)) {
                listOf(R.string.view_on_tag, R.string.view_original).forEachIndexed { i, label ->
                    SegmentedButton(selected = compare == i, onClick = { compare = i }, shape = SegmentedButtonDefaults.itemShape(i, 2), icon = {}, modifier = Modifier.widthIn(min = 112.dp)) { Text(stringResource(label), maxLines = 1) }
                }
            }
            if (work?.isDefault == true) {
                Text(
                    stringResource(R.string.home_sample_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp, start = 20.dp, end = 20.dp),
                )
            }
        }
    }

    val controlsBlock: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile(Icons.Outlined.AddPhotoAlternate, stringResource(R.string.action_choose), Modifier.weight(1f)) { showSource = true }
                ActionTile(Icons.Outlined.Edit, stringResource(R.string.action_edit), Modifier.weight(1f)) { vm.editCurrent(); onEdit() }
                ActionTile(Icons.Outlined.Tune, stringResource(R.string.action_adjust), Modifier.weight(1f)) { showAdjust = true }
            }
            if (recent.isNotEmpty()) {
                app.inktag.ui.SectionHeader(stringResource(R.string.home_recent))
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(recent, key = { it.key }) { item ->
                        val img = rememberFileImage(item.file, 240)
                        var menu by remember { mutableStateOf(false) }
                        Box {
                            Box(
                                Modifier.size(84.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .combinedClickable(
                                        onClickLabel = stringResource(R.string.action_edit),
                                        onLongClickLabel = stringResource(R.string.recent_remove),
                                        onLongClick = { menu = true },
                                        onClick = { if (vm.openStored(item, editFirst = true)) onEdit() },
                                    ),
                            ) {
                                if (img != null) Image(img, stringResource(R.string.cd_recent_image), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                            androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(stringResource(R.string.recent_remove)) },
                                    leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                                    onClick = { menu = false; vm.deleteHistory(listOf(item)) },
                                )
                            }
                        }
                    }
                }
            } else {
                Text(
                    stringResource(R.string.home_recent_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }
    }

    androidx.compose.material3.Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = onGuide) { Icon(Icons.AutoMirrored.Outlined.HelpOutline, stringResource(R.string.guide_title)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (!wide) Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column {
                    androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    sendButton(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp))
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        if (wide) {
            Row(Modifier.fillMaxSize().padding(pad)) {
                // Both panes are top-aligned under the app bar so they share one baseline.
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)) {
                    modelChip()
                    Spacer(Modifier.height(24.dp))
                    previewBlock()
                }
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopStart) {
                    Column(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
                        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                            AnimatedVisibility(nfc != NfcStatus.On) { NfcBanner(nfc) { openNfcSettings(ctx) } }
                            controlsBlock()
                        }
                        sendButton(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp))
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())) {
                AnimatedVisibility(nfc != NfcStatus.On) { NfcBanner(nfc) { openNfcSettings(ctx) } }
                Box(Modifier.padding(horizontal = 16.dp)) { modelChip() }
                Spacer(Modifier.height(16.dp))
                previewBlock()
                controlsBlock()
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showSource) {
        ImageSourceSheet(
            onDismiss = { showSource = false },
            onGallery = { showSource = false; pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onCamera = {
                showSource = false
                val f = vm.cameraFile()
                val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                cameraUri = uri
                runCatching { takePicture.launch(uri) }.onFailure { scope.launch { snackbar.showSnackbar(res.getString(R.string.err_camera)) } }
            },
            onFiles = { showSource = false; pickFile.launch(arrayOf("image/*")) },
        )
    }
    if (showAdjust) AdjustSheet(vm, onDismiss = { showAdjust = false })
    if (showModel) ModelSheet(vm, onDismiss = { showModel = false })
}

@Composable
private fun ActionTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier) {
        Column(Modifier.padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null)
            Spacer(Modifier.height(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun NfcBanner(status: NfcStatus, onOpen: () -> Unit) {
    // Unsupported is an error; "off" is a recoverable warning. Neither borrows the brand accent.
    val unsupported = status == NfcStatus.Unsupported
    val bg = if (unsupported) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
    val fg = if (unsupported) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
    Surface(
        color = bg,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (unsupported) Icons.Outlined.ErrorOutline else Icons.Outlined.WarningAmber, null, tint = fg)
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(if (unsupported) R.string.nfc_unsupported else R.string.nfc_off),
                style = MaterialTheme.typography.bodyMedium,
                color = fg,
                modifier = Modifier.weight(1f).padding(vertical = 10.dp),
            )
            if (!unsupported) TextButton(onClick = onOpen) { Text(stringResource(R.string.nfc_turn_on)) }
        }
    }
}
