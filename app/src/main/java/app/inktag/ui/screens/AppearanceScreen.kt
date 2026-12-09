package app.inktag.ui.screens

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import app.inktag.R
import app.inktag.ui.AppIcon
import app.inktag.ui.SectionHeader
import app.inktag.ui.theme.Accent
import app.inktag.ui.theme.Appearance
import app.inktag.ui.theme.ThemeMode
import app.inktag.ui.theme.isAppInDarkTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var icon by remember { mutableStateOf(AppIcon.current(ctx)) }
    fun save() = Appearance.save(ctx)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.appearance_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).wrapContentWidth(androidx.compose.ui.Alignment.CenterHorizontally).widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
            Preview()

            SectionHeader(stringResource(R.string.appearance_mode))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                val modes = listOf(ThemeMode.System to R.string.appearance_mode_system, ThemeMode.Light to R.string.appearance_mode_light, ThemeMode.Dark to R.string.appearance_mode_dark)
                modes.forEachIndexed { i, (m, label) ->
                    SegmentedButton(selected = Appearance.mode == m, onClick = { Appearance.mode = m; save() }, shape = SegmentedButtonDefaults.itemShape(i, modes.size), icon = {}) {
                        Text(stringResource(label))
                    }
                }
            }

            SectionHeader(stringResource(R.string.appearance_accent))
            val dark = isAppInDarkTheme()
            val current = Appearance.accent
            var picking by remember { mutableStateOf(false) }
            Text(
                when {
                    Appearance.dynamicColor -> stringResource(R.string.settings_dynamic_color)
                    Appearance.useCustom -> "${stringResource(R.string.accent_custom)} · ${app.inktag.ui.hexOf(Appearance.base)}"
                    else -> "${stringResource(accentLabel(current))} · ${app.inktag.ui.hexOf(current.color)}"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
            )
            // Nine presets plus "custom": two full rows of five.
            val choices: List<Accent?> = Accent.entries + null
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.chunked(5).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        row.forEach { a ->
                            if (a != null) app.inktag.ui.ColorSwatch(
                                Color(if (dark) a.dark else a.color),
                                selected = Appearance.accent == a && !Appearance.useCustom && !Appearance.dynamicColor,
                                label = stringResource(accentLabel(a)),
                                onClick = { Appearance.accent = a; Appearance.useCustom = false; Appearance.dynamicColor = false; save() },
                                dot = 40.dp,
                            ) else app.inktag.ui.CustomSwatch(
                                Appearance.custom,
                                selected = Appearance.useCustom && !Appearance.dynamicColor,
                                label = stringResource(R.string.accent_custom),
                                onClick = { picking = true },
                                dot = 40.dp,
                            )
                        }
                    }
                }
            }
            if (picking) app.inktag.ui.ColorPickerDialog(
                initial = Appearance.base,
                onDismiss = { picking = false },
                onPick = { c -> Appearance.custom = c; Appearance.useCustom = true; Appearance.dynamicColor = false; save(); picking = false },
            )
            if (Build.VERSION.SDK_INT >= 31) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_dynamic_color)) },
                    supportingContent = { Text(stringResource(R.string.settings_dynamic_color_body)) },
                    trailingContent = { Switch(Appearance.dynamicColor, onCheckedChange = { Appearance.dynamicColor = it; save() }) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.padding(top = 12.dp),
                )
            }

            SectionHeader(stringResource(R.string.appearance_icon))
            // Telegram-style: a horizontally scrolling row of fixed-width tiles, so labels never wrap.
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AppIcon.entries.forEach { variant ->
                    val selected = icon == variant
                    val label = stringResource(iconLabel(variant))
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(84.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .selectable(selected = selected, role = Role.RadioButton) { AppIcon.set(ctx, variant); icon = variant }
                            .padding(vertical = 8.dp),
                    ) {
                        Box(
                            Modifier.size(68.dp)
                                .border(2.5.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(20.dp))
                                .padding(5.dp),
                            contentAlignment = Alignment.Center,
                        ) { app.inktag.ui.LauncherIconImage(variant, Modifier.fillMaxSize()) }
                        Text(
                            label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
            Text(
                stringResource(R.string.appearance_icon_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
    }
}

private fun iconLabel(i: AppIcon) = when (i) {
    AppIcon.Paper -> R.string.icon_paper
    AppIcon.Ink -> R.string.icon_ink
    AppIcon.Crimson -> R.string.icon_crimson
    AppIcon.Ocean -> R.string.icon_ocean
}

/** Small live mock of the studio so changes are visible immediately. */
@Composable
private fun Preview() {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(20.dp)) {
            Text(stringResource(R.string.appearance_preview_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.appearance_preview_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            app.inktag.ui.PrimaryButton(stringResource(R.string.action_send), {}, Modifier.fillMaxWidth().padding(top = 16.dp), icon = Icons.Outlined.Nfc)
        }
    }
}


private fun accentLabel(a: Accent) = when (a) {
    Accent.Red -> R.string.accent_red
    Accent.Sunset -> R.string.accent_sunset
    Accent.Amber -> R.string.accent_amber
    Accent.Emerald -> R.string.accent_emerald
    Accent.Teal -> R.string.accent_teal
    Accent.Ocean -> R.string.accent_ocean
    Accent.Violet -> R.string.accent_violet
    Accent.Pink -> R.string.accent_pink
    Accent.Graphite -> R.string.accent_graphite
}
