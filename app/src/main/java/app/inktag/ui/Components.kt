package app.inktag.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.material.icons.outlined.Check
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Check
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Preview of the panel image: just the picture with rounded corners, drawn nearest-neighbour when
 * [crisp] so the dither pattern reads like real e-paper.
 */
@Composable
fun PanelPreview(image: Bitmap?, modifier: Modifier = Modifier, crisp: Boolean = true, overlay: @Composable () -> Unit = {}) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), shape),
    ) {
        if (image != null) {
            Image(
                image.asImageBitmap(), androidx.compose.ui.res.stringResource(app.inktag.R.string.cd_tag_preview),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                filterQuality = if (crisp) FilterQuality.None else FilterQuality.Medium,
            )
        }
        overlay()
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
fun IconBadge(icon: ImageVector, tint: Color = MaterialTheme.colorScheme.onSecondaryContainer, background: Color = MaterialTheme.colorScheme.secondaryContainer, size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(background), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun Swatches(colors: List<Long>, dot: Dp = 10.dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        colors.forEach { c ->
            // A ring that contrasts with the surface keeps every ink the same visual size, so
            // black on a dark surface (or white on a light one) doesn't look smaller.
            Box(Modifier.size(dot).clip(CircleShape).background(Color(c)).border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f), CircleShape))
        }
    }
}

/** Numbered step used by the guides. */
@Composable
fun Step(number: Int, title: String, body: String? = null, content: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text("$number", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (body != null) {
                Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
            }
            content()
        }
    }
}

@Composable
fun rememberAssetImage(path: String): ImageBitmap? {
    val ctx = LocalContext.current
    val bmp by produceState<ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { loadAsset(ctx, path)?.asImageBitmap() }
    }
    return bmp
}

@Composable
fun rememberFileImage(file: File, maxSide: Int = 360): ImageBitmap? {
    val bmp by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, o)
            var s = 1
            while (o.outWidth / (s * 2) >= maxSide) s *= 2
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = s })?.asImageBitmap()
        }
    }
    return bmp
}

fun loadAsset(ctx: Context, path: String): Bitmap? = runCatching { ctx.assets.open(path).use(BitmapFactory::decodeStream) }.getOrNull()

/** The app's one primary-button style: M3 pill, at least 56dp tall, grows with font scale. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    androidx.compose.material3.Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 56.dp),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.material3.OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 56.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/**
 * A selectable colour dot: 48dp touch target, ring-with-gap when selected (as in Android's
 * wallpaper & style picker), check mark in whichever of black/white contrasts more.
 */
@Composable
fun ColorSwatch(color: Color, selected: Boolean, label: String, onClick: () -> Unit, dot: Dp = 36.dp) {
    val ring = MaterialTheme.colorScheme.primary
    Box(
        Modifier.size(maxOf(48.dp, dot + 12.dp))
            .clip(CircleShape)
            .selectable(selected = selected, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Box(Modifier.size(dot + 10.dp).border(2.5.dp, ring, CircleShape))
        Box(
            Modifier.size(dot).clip(CircleShape).background(color).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(androidx.compose.material.icons.Icons.Outlined.Check, null, tint = app.inktag.ui.theme.onColor(color), modifier = Modifier.size(dot * 0.5f))
        }
    }
}


/** The swatch that opens the custom colour picker; a hue wheel until a colour has been chosen. */
@Composable
fun CustomSwatch(color: Long?, selected: Boolean, label: String, onClick: () -> Unit, dot: Dp = 36.dp) {
    val ring = MaterialTheme.colorScheme.primary
    Box(
        Modifier.size(maxOf(48.dp, dot + 12.dp))
            .clip(CircleShape)
            .selectable(selected = selected, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Box(Modifier.size(dot + 10.dp).border(2.5.dp, ring, CircleShape))
        CustomSwatchFill(color, Modifier.size(dot))
        Icon(
            if (selected) androidx.compose.material.icons.Icons.Outlined.Check else androidx.compose.material.icons.Icons.Outlined.Edit, null,
            tint = if (color != null) app.inktag.ui.theme.onColor(Color(color)) else Color.White,
            modifier = Modifier.size(dot * if (selected) 0.5f else 0.42f),
        )
    }
}

/**
 * Material 3 slider without the stop dot and the gap around the thumb, which read as clutter on
 * short tracks. Same component and behaviour as the platform slider otherwise.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AppSlider(value: Float, onValueChange: (Float) -> Unit, valueRange: ClosedFloatingPointRange<Float>, modifier: Modifier = Modifier) {
    val state = androidx.compose.runtime.remember(valueRange) { androidx.compose.material3.SliderState(value, 0, valueRange) }
    val latest = androidx.compose.runtime.rememberUpdatedState(onValueChange)
    // Keep the slider in step when the value changes elsewhere (reset, undo).
    androidx.compose.runtime.LaunchedEffect(value) { if (state.value != value) state.value = value }
    androidx.compose.material3.Slider(
        state,
        onValueChange = { state.value = it; latest.value(it) },
        modifier = modifier,
        track = { androidx.compose.material3.SliderDefaults.Track(sliderState = it, drawStopIndicator = null, thumbTrackGapSize = 0.dp) },
    )
}
