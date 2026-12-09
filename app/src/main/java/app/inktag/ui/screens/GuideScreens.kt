package app.inktag.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Contactless
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.inktag.R
import app.inktag.ui.Readable
import app.inktag.ui.Step
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BackScaffold(title: Int, onBack: () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        content = content,
    )
}

/** How-to: five short steps, text only. Where the NFC area is differs per phone, so it is described, not drawn. */
@Composable
fun GuideScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    BackScaffold(R.string.guide_title, onBack) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
            Readable {
                Column {
                    Step(1, stringResource(R.string.guide_step1_title), stringResource(R.string.guide_step1_body)) {
                        TextButton(onClick = { openNfcSettings(ctx) }, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.guide_open_nfc)) }
                    }
                    Step(2, stringResource(R.string.guide_step2_title), stringResource(R.string.guide_step2_body))
                    Step(3, stringResource(R.string.guide_step3_title), stringResource(R.string.guide_step3_body))
                    Step(4, stringResource(R.string.guide_step4_title), stringResource(R.string.guide_step4_body))
                    Step(5, stringResource(R.string.guide_step5_title), stringResource(R.string.guide_step5_body))
                }
            }
        }
    }
}

/** Large Material symbol on a tonal disc, the same treatment on every page. */
@Composable
private fun HeroIcon(icon: ImageVector) {
    Box(Modifier.size(120.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val ctx = LocalContext.current
    val appIcon = androidx.compose.runtime.remember { app.inktag.ui.AppIcon.current(ctx) }
    val pages = listOf(
        Triple(null, R.string.onb1_title, R.string.onb1_body),
        Triple(Icons.Outlined.Contactless, R.string.onb3_title, R.string.onb3_body),
    )
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    // Surface (not a plain background) so text gets onBackground in both light and dark themes.
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onFinish) { Text(stringResource(R.string.action_skip)) }
            }
            HorizontalPager(pager, Modifier.weight(1f)) { page ->
                val (icon, title, body) = pages[page]
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // The first page shows the app's own icon; later pages use Material symbols.
                        if (icon == null) app.inktag.ui.LauncherIconImage(appIcon, Modifier.size(120.dp), corner = 28.dp) else HeroIcon(icon)
                        Spacer(Modifier.height(28.dp))
                        Text(stringResource(title), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                        Text(
                            stringResource(body),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                val pageDesc = stringResource(R.string.cd_page, pager.currentPage + 1, pages.size)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f).clearAndSetSemantics { contentDescription = pageDesc }) {
                    repeat(pages.size) { i ->
                        Box(
                            Modifier.size(if (pager.currentPage == i) 22.dp else 8.dp, 8.dp).clip(CircleShape)
                                .background(if (pager.currentPage == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                        )
                    }
                }
                val last = pager.currentPage == pages.lastIndex
                app.inktag.ui.PrimaryButton(
                    stringResource(if (last) R.string.action_get_started else R.string.action_next),
                    { if (last) onFinish() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                )
            }
        }
    }
}
