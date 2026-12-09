package app.inktag.ui.screens

import android.content.Context
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import app.inktag.BuildConfig
import app.inktag.R
import app.inktag.data.ScreenTypes
import app.inktag.ui.AppViewModel
import app.inktag.ui.SectionHeader

/** Languages offered in-app; tags follow BCP 47. The first entry means "follow the system". */
private val Languages = listOf(
    "" to R.string.lang_system,
    "en" to R.string.lang_en,
    "zh-TW" to R.string.lang_zh_tw,
    "zh-CN" to R.string.lang_zh_cn,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel, onGuide: () -> Unit, onAppearance: () -> Unit, onDiagnostics: () -> Unit) {
    val ctx = LocalContext.current
    val res = androidx.compose.ui.platform.LocalResources.current
    val screen by vm.transfer.screenType.collectAsState()
    val nfc = rememberNfcStatus()
    var showModel by remember { mutableStateOf(false) }
    var showLanguage by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            androidx.compose.material3.LargeTopAppBar(
                title = { Text(stringResource(R.string.tab_settings)) },
                scrollBehavior = scroll,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background, scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).wrapContentWidth(androidx.compose.ui.Alignment.CenterHorizontally).widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            SectionHeader(stringResource(R.string.settings_tag))
            Group {
                Row(Icons.Outlined.Sell, stringResource(R.string.model_title), ScreenTypes.label(ctx, screen)) { showModel = true }
                Row(Icons.Outlined.RestartAlt, stringResource(R.string.settings_reset_tuning), stringResource(R.string.settings_reset_tuning_body)) {
                    val before = vm.tuning.value
                    vm.resetTuning()
                    scope.launch {
                        val r = snackbar.showSnackbar(res.getString(R.string.notice_tuning_reset), res.getString(R.string.action_undo), duration = SnackbarDuration.Short)
                        if (r == SnackbarResult.ActionPerformed) vm.setTuning(before)
                    }
                }
            }

            SectionHeader(stringResource(R.string.settings_nfc))
            Group {
                Row(
                    Icons.Outlined.Nfc, stringResource(R.string.settings_nfc_status),
                    stringResource(when (nfc) { NfcStatus.On -> R.string.nfc_status_on; NfcStatus.Off -> R.string.nfc_status_off; NfcStatus.Unsupported -> R.string.nfc_unsupported }),
                    onClick = if (nfc == NfcStatus.Unsupported) null else ({ openNfcSettings(ctx) }))
                Row(Icons.AutoMirrored.Outlined.HelpOutline, stringResource(R.string.guide_title), stringResource(R.string.settings_guide_body), onClick = onGuide)
                Row(Icons.Outlined.BugReport, stringResource(R.string.diag_title), stringResource(R.string.diag_row_body), onClick = onDiagnostics)
            }

            SectionHeader(stringResource(R.string.settings_app))
            Group {
                Row(Icons.Outlined.Language, stringResource(R.string.settings_language), stringResource(currentLanguageLabel())) { showLanguage = true }
                Row(Icons.Outlined.Palette, stringResource(R.string.appearance_title), stringResource(R.string.appearance_body), onClick = onAppearance)
                Row(Icons.Outlined.DeleteOutline, stringResource(R.string.settings_clear_history), stringResource(R.string.settings_clear_history_body)) { confirmClear = true }
            }

            SectionHeader(stringResource(R.string.settings_about))
            Group {
                Row(Icons.Outlined.Info, stringResource(R.string.app_name), stringResource(R.string.settings_version, BuildConfig.VERSION_NAME)) {
                    ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/SeanChangX/InkTag")))
                }
            }
            Text(
                stringResource(R.string.settings_about_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
        }
    }

    if (showModel) ModelSheet(vm, onDismiss = { showModel = false })
    if (showLanguage) {
        AlertDialog(
            onDismissRequest = { showLanguage = false },
            title = { Text(stringResource(R.string.settings_language)) },
            text = {
                Column {
                    val current = AppCompatDelegate.getApplicationLocales().toLanguageTags()
                    Languages.forEach { (tag, label) ->
                        val selected = if (tag.isEmpty()) current.isEmpty() else current.startsWith(tag)
                        ListItem(
                            headlineContent = { Text(stringResource(label)) },
                            leadingContent = { Icon(if (selected) Icons.Outlined.RadioButtonChecked else Icons.Outlined.RadioButtonUnchecked, null) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.selectable(selected, role = androidx.compose.ui.semantics.Role.RadioButton) {
                                showLanguage = false
                                AppCompatDelegate.setApplicationLocales(if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag))
                            },
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showLanguage = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.settings_clear_history)) },
            text = { Text(stringResource(R.string.history_delete_body)) },
            confirmButton = { TextButton(onClick = { vm.clearHistory(); confirmClear = false }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        )
    }
}

private fun currentLanguageLabel(): Int {
    val tags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
    return Languages.drop(1).firstOrNull { tags.startsWith(it.first) }?.second
        ?: if (tags.startsWith("zh-Hant") || tags.startsWith("zh-HK")) R.string.lang_zh_tw
        else if (tags.startsWith("zh")) R.string.lang_zh_cn
        else R.string.lang_system
}


@Composable
private fun Group(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    ) { Column { content() } } // no inner padding: pressed rows fill the card edge to edge
}

@Composable
private fun Row(icon: ImageVector, title: String, subtitle: String?, onClick: (() -> Unit)?) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { Icon(icon, null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    )
}
