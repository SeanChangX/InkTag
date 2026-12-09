package app.inktag.ui.screens

import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inktag.BuildConfig
import app.inktag.R
import app.inktag.data.Diagnostics

/**
 * Transfer log in logcat's layout (time, level, tag, message), monospaced, newest at the bottom.
 * "Details" shows the driver's debug lines too; the default view keeps the steps that matter.
 * Same screen as Badgeek's.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val all by Diagnostics.entries.collectAsState()
    var details by rememberSaveable { mutableStateOf(false) }
    val entries = if (details) all else all.filter { it.level >= Diagnostics.Level.Info }
    val list = rememberLazyListState()
    LaunchedEffect(entries.size) { if (entries.isNotEmpty()) list.scrollToItem(entries.size) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.diag_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back)) } },
                actions = {
                    IconButton(onClick = {
                        val text = Diagnostics.export("InkTag ${BuildConfig.VERSION_NAME} · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                    }, enabled = all.isNotEmpty()) { Icon(Icons.Outlined.Share, stringResource(R.string.diag_share)) }
                    IconButton(onClick = { Diagnostics.clear() }, enabled = all.isNotEmpty()) { Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.diag_clear)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            item {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.diag_explain), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.End) {
                    FilterChip(selected = details, onClick = { details = !details }, label = { Text(stringResource(R.string.diag_details)) })
                }
            }
            if (entries.isEmpty()) item {
                Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.diag_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(entries) { e -> LogLine(e) }
        }
    }
}

@Composable
private fun LogLine(e: Diagnostics.Entry) {
    val scheme = MaterialTheme.colorScheme
    val levelColor = when (e.level) {
        Diagnostics.Level.Error -> scheme.error
        Diagnostics.Level.Warn -> Color(0xFFE0A100)
        Diagnostics.Level.Info -> scheme.primary
        else -> scheme.onSurfaceVariant
    }
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = scheme.onSurfaceVariant)) { append(Diagnostics.time(e.at).substring(6)) }
            append(' ')
            withStyle(SpanStyle(color = levelColor, fontWeight = FontWeight.Bold)) { append(e.level.letter) }
            append(' ')
            withStyle(SpanStyle(color = levelColor)) { append(e.tag) }
            append(": ")
            withStyle(SpanStyle(color = if (e.level == Diagnostics.Level.Error) scheme.error else scheme.onSurface)) { append(e.text) }
        },
        fontFamily = FontFamily.Monospace,
        fontSize = 11.5.sp,
        lineHeight = 16.sp,
        modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
    )
}
