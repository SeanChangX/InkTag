package app.inktag.ui.screens

import androidx.compose.foundation.selection.toggleable

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Contactless
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.inktag.R
import app.inktag.data.ScreenTypes
import app.inktag.data.Tuning
import app.inktag.data.TransferState
import app.inktag.ui.AppViewModel
import app.inktag.ui.Swatches
import app.inktag.ui.PanelPreview
import app.inktag.ui.theme.MonoNumber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageSourceSheet(onDismiss: () -> Unit, onGallery: () -> Unit, onCamera: () -> Unit, onFiles: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(stringResource(R.string.source_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            SourceRow(Icons.Outlined.PhotoLibrary, R.string.source_gallery, onGallery)
            SourceRow(Icons.Outlined.CameraAlt, R.string.source_camera, onCamera)
            SourceRow(Icons.Outlined.Folder, R.string.source_files, onFiles)
        }
    }
}

@Composable
private fun SourceRow(icon: ImageVector, label: Int, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(label)) },
        leadingContent = { app.inktag.ui.IconBadge(icon) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.padding(horizontal = 8.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick),
    )
}


// ---------------------------------------------------------------------------------------------

@Composable
fun TuningControls(t: Tuning, screen: app.inktag.driver.ScreenType, onChange: (Tuning) -> Unit, onReset: (() -> Unit)? = null) {
    val paletteCount = ScreenTypes.paletteCount(screen)
    Column(Modifier.fillMaxWidth()) {
        LabeledSlider(stringResource(R.string.tune_brightness), t.brightness) { onChange(t.copy(brightness = it)) }
        LabeledSlider(stringResource(R.string.tune_dither), t.dither) { onChange(t.copy(dither = it)) }
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp)
                .toggleable(t.invert, role = androidx.compose.ui.semantics.Role.Switch) { onChange(t.copy(invert = it)) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.tune_invert), style = MaterialTheme.typography.labelLarge)
                Text(stringResource(R.string.tune_invert_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.Switch(checked = t.invert, onCheckedChange = null)
        }
        if (paletteCount > 1) {
            Text(stringResource(R.string.tune_mode), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                repeat(paletteCount) { i ->
                    SegmentedButton(
                        selected = t.style == i,
                        onClick = { onChange(t.copy(style = i)) },
                        shape = SegmentedButtonDefaults.itemShape(i, paletteCount),
                        icon = {},
                    ) {
                        val colors = ScreenTypes.paletteColors(screen, i)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Swatches(colors, 9.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(androidx.compose.ui.res.pluralStringResource(R.plurals.tune_colors, colors.size, colors.size), maxLines = 1)
                        }
                    }
                }
            }
        }
        if (onReset != null) {
            TextButton(onClick = onReset, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.tune_reset)) }
        }
    }
}


@Composable
private fun LabeledSlider(label: String, value: Int, onChange: (Int) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text("$value", style = MaterialTheme.typography.labelLarge.merge(MonoNumber), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        app.inktag.ui.AppSlider(value.toFloat(), { onChange(it.toInt()) }, 0f..100f, Modifier.fillMaxWidth())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdjustSheet(vm: AppViewModel, onDismiss: () -> Unit) {
    val t by vm.tuning.collectAsState()
    val preview by vm.preview.collectAsState()
    val screen by vm.transfer.screenType.collectAsState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 16.dp)) {
            Text(stringResource(R.string.adjust_title), style = MaterialTheme.typography.titleLarge)
            Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                PanelPreview(preview, Modifier.width(180.dp))
            }
            TuningControls(t, screen, onChange = { vm.setTuning(it) }, onReset = { vm.resetTuning() })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelSheet(vm: AppViewModel, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val current by vm.transfer.screenType.collectAsState()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 12.dp).selectableGroup()) {
            Text(stringResource(R.string.model_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp))
            Text(
                stringResource(R.string.model_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 8.dp),
            )
            ScreenTypes.supported.forEach { type ->
                val selected = type == current
                val size = ScreenTypes.targetSize(type)
                ListItem(
                    headlineContent = { Text(ScreenTypes.label(ctx, type)) },
                    supportingContent = { Text("$size × $size · ${type.name}", style = MaterialTheme.typography.bodySmall.merge(MonoNumber)) },
                    leadingContent = { androidx.compose.material3.RadioButton(selected = selected, onClick = null) },
                    trailingContent = { Swatches(ScreenTypes.inks(type), 10.dp) },
                    colors = ListItemDefaults.colors(containerColor = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent),
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .selectable(selected, role = androidx.compose.ui.semantics.Role.RadioButton) { vm.setScreenType(type); onDismiss() },
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferSheet(vm: AppViewModel, state: TransferState, onRetry: () -> Unit, onDismiss: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val preview by vm.preview.collectAsState()
    // The platform tap sound is off in reader mode, so confirm "tag found" with a tick instead.
    LaunchedEffect(state is TransferState.Running) {
        if (state is TransferState.Running) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }
    LaunchedEffect(state is TransferState.Success, state is TransferState.Failed) {
        when (state) {
            is TransferState.Success -> haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            is TransferState.Failed -> haptics.performHapticFeedback(HapticFeedbackType.Reject)
            else -> {}
        }
    }
    // The sheet state must be created once. A confirmValueChange lambda that captures [state]
    // is a new object on every state change, and Material uses it as a remember key: the sheet
    // was rebuilt hidden and slid in again each time (the "popping"), and while Running the new
    // sheet was not allowed to show at all. Read the latest state through rememberUpdatedState.
    val running by rememberUpdatedState(state is TransferState.Running)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = remember { { value: SheetValue -> value != SheetValue.Hidden || !running } },
    )
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        // One fixed height for every phase and no size animation: the sheet must not grow and shrink
        // while the tag connects, drops and reconnects, which made it look like it kept popping up.
        Column(
            Modifier.fillMaxWidth().heightIn(min = 420.dp).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedContent(
                targetState = state.phase(),
                transitionSpec = { (fadeIn(tween(220)) togetherWith fadeOut(tween(160))).using(SizeTransform(clip = false) { _, _ -> snap() }) },
                contentAlignment = Alignment.TopCenter,
                label = "transfer",
            ) { phase ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    when (phase) {
                        Phase.Waiting -> Waiting()
                        Phase.Running -> Running(state as? TransferState.Running ?: TransferState.Running(0, null, false))
                        Phase.Success -> Done(preview?.asImageBitmap(), onDismiss)
                        Phase.Failed -> Failed((state as? TransferState.Failed)?.message.orEmpty(), onRetry, onDismiss)
                    }
                }
            }
        }
    }
}

private enum class Phase { Waiting, Running, Success, Failed }

private fun TransferState.phase() = when (this) {
    TransferState.Idle, TransferState.Waiting -> Phase.Waiting
    is TransferState.Running -> Phase.Running
    TransferState.Success -> Phase.Success
    is TransferState.Failed -> Phase.Failed
}

@Composable
private fun Waiting() {
    // Same pulsing disc Android uses for contactless prompts; no per-phone drawing to keep up to date.
    val pulse = rememberInfiniteTransition(label = "pulse")
    val s by pulse.animateFloat(1f, 1.08f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "s")
    Box(Modifier.padding(vertical = 20.dp).size(148.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(132.dp).scale(s).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer))
        Icon(Icons.Outlined.Contactless, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(60.dp))
    }
    Text(stringResource(R.string.transfer_wait_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Text(
        stringResource(R.string.transfer_wait_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 8.dp),
    )
    Text(
        stringResource(R.string.transfer_tip_still),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 12.dp),
    )
}

@Composable
private fun Running(s: TransferState.Running) {
    val p by animateFloatAsState(s.progress / 100f, label = "p")
    Box(Modifier.padding(vertical = 20.dp).size(148.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { p },
            modifier = Modifier.size(148.dp),
            strokeWidth = 10.dp,
            strokeCap = StrokeCap.Round,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            color = MaterialTheme.colorScheme.primary,
        )
        Text("${s.progress}%", style = MaterialTheme.typography.headlineMedium.merge(MonoNumber), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    Text(
        stringResource(if (s.refreshing) R.string.transfer_refreshing_title else R.string.transfer_running_title),
        style = MaterialTheme.typography.headlineSmall,
        textAlign = TextAlign.Center,
    )
    Text(
        if (s.signal != null && s.progress == 0) stringResource(R.string.transfer_signal, s.signal) else "",
        style = MaterialTheme.typography.labelLarge.merge(MonoNumber),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 6.dp),
    )
    Text(
        s.status ?: stringResource(R.string.transfer_running_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        minLines = 2,
        modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
    )
}

@Composable
private fun Done(image: androidx.compose.ui.graphics.ImageBitmap?, onClose: () -> Unit) {
    Box(Modifier.padding(vertical = 20.dp), contentAlignment = Alignment.BottomEnd) {
        Box(Modifier.size(140.dp).clip(RoundedCornerShape(20.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))) {
            if (image != null) Image(image, null, filterQuality = FilterQuality.None, modifier = Modifier.size(140.dp))
        }
        Icon(Icons.Outlined.CheckCircle, null, tint = if (app.inktag.ui.theme.isAppInDarkTheme()) Color(0xFF81C995) else Color(0xFF1E8E3E), modifier = Modifier.size(40.dp).padding(2.dp).background(MaterialTheme.colorScheme.surface, CircleShape))
    }
    Text(stringResource(R.string.transfer_done_title), style = MaterialTheme.typography.headlineSmall)
    Text(stringResource(R.string.transfer_done_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
    app.inktag.ui.PrimaryButton(stringResource(R.string.action_done), onClose, Modifier.fillMaxWidth().padding(top = 24.dp))
}

@Composable
private fun Failed(message: String, onRetry: () -> Unit, onClose: () -> Unit) {
    Box(Modifier.padding(vertical = 20.dp).size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.errorContainer), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.ErrorOutline, null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(44.dp))
    }
    val title = stringResource(R.string.transfer_failed_title)
    Text(title, style = MaterialTheme.typography.headlineSmall)
    // The driver's generic failure text says the same as the title; show only specific reasons.
    if (message.isNotBlank() && message != title && message != stringResource(R.string.err_transfer_generic)) Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
    Text(stringResource(R.string.transfer_failed_hint), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
    Row(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        app.inktag.ui.SecondaryButton(stringResource(R.string.action_close), onClose, Modifier.weight(1f))
        app.inktag.ui.PrimaryButton(stringResource(R.string.action_try_again), onRetry, Modifier.weight(1f))
    }
}
