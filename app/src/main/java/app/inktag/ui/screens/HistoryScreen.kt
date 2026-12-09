package app.inktag.ui.screens

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.inktag.R
import app.inktag.data.StoredImage
import app.inktag.ui.AppViewModel
import app.inktag.ui.rememberFileImage

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HistoryScreen(vm: AppViewModel, onOpenEditor: () -> Unit, onUsed: () -> Unit) {
    val items by vm.history.collectAsState()
    var selection by remember { mutableStateOf(setOf<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf<StoredImage?>(null) }
    val selecting = selection.isNotEmpty()

    BackHandler(selecting) { selection = emptySet() }

    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            androidx.compose.material3.LargeTopAppBar(
                scrollBehavior = scroll,
                title = {
                    if (selecting) Text(pluralStringResource(R.plurals.history_selected, selection.size, selection.size))
                    else Text(stringResource(R.string.tab_history))
                },
                navigationIcon = {
                    if (selecting) IconButton(onClick = { selection = emptySet() }) { Icon(Icons.Outlined.Close, stringResource(R.string.action_close)) }
                },
                actions = {
                    if (selecting) {
                        IconButton(onClick = { selection = if (selection.size == items.size) emptySet() else items.map { it.key }.toSet() }) {
                            Icon(Icons.Outlined.SelectAll, stringResource(if (selection.size == items.size) R.string.history_deselect_all else R.string.history_select_all))
                        }
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, stringResource(R.string.action_delete)) }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background, scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        if (items.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(pad).padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.History, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(stringResource(R.string.history_empty_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 20.dp))
                Text(stringResource(R.string.history_empty_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(140.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items, key = { it.key }) { item ->
                    val selected = item.key in selection
                    val img = rememberFileImage(item.file, 320)
                    val whenText = relativeTime(item.time)
                    val desc = stringResource(R.string.cd_history_image, whenText)
                    val state = stringResource(if (selected) R.string.cd_selected else R.string.cd_not_selected)
                    val openLabel = stringResource(if (selecting) R.string.history_select else R.string.history_open)
                    val selectLabel = stringResource(R.string.history_select)
                    // Google Photos-style selection: the picture shrinks inside its cell and a
                    // filled check sits in the freed top-start corner, so it never covers the image.
                    val inset by androidx.compose.animation.core.animateDpAsState(if (selected) 12.dp else 0.dp, label = "inset")
                    Column {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.large)
                                .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .semantics {
                                    contentDescription = desc
                                    if (selecting) stateDescription = state
                                }
                                .combinedClickable(
                                    onClickLabel = openLabel,
                                    onLongClickLabel = selectLabel,
                                    onClick = { if (selecting) selection = selection.toggle(item.key) else focused = item },
                                    onLongClick = { selection = selection.toggle(item.key) },
                                ),
                        ) {
                            Box(
                                Modifier.fillMaxSize().padding(inset).clip(if (selected) MaterialTheme.shapes.medium else MaterialTheme.shapes.large)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            ) { if (img != null) Image(img, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                            if (selecting) {
                                Box(Modifier.align(Alignment.TopStart).padding(4.dp).size(26.dp), contentAlignment = Alignment.Center) {
                                    if (selected) {
                                        Box(Modifier.size(24.dp).background(MaterialTheme.colorScheme.primary, CircleShape).border(2.dp, MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                                        }
                                    } else {
                                        Box(Modifier.size(22.dp).background(Color.Black.copy(alpha = 0.18f), CircleShape).border(2.dp, Color.White, CircleShape))
                                    }
                                }
                            }
                        }
                        Text(
                            whenText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                        )
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        stringResource(R.string.history_footer, 20),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
            }
        }
    }

    focused?.let { item ->
        // Fully expanded from the start, so the last row never appears and then slides away.
        ModalBottomSheet(onDismissRequest = { focused = null }, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).navigationBarsPadding().padding(bottom = 12.dp)) {
                val img = rememberFileImage(item.file, 600)
                Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                    if (img != null) Image(img, null, Modifier.size(200.dp).clip(RoundedCornerShape(20.dp)))
                }
                Spacer(Modifier.height(12.dp))
                ListItem(
                    headlineContent = { Text(stringResource(R.string.history_use)) },
                    supportingContent = { Text(stringResource(R.string.history_use_body)) },
                    leadingContent = { Icon(Icons.Outlined.Nfc, null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.combinedClickable(onClick = { vm.openStored(item, editFirst = false); focused = null; onUsed() }),
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.history_edit)) },
                    leadingContent = { Icon(Icons.Outlined.Edit, null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.combinedClickable(onClick = { vm.openStored(item, editFirst = true); focused = null; onOpenEditor() }),
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) },
                    leadingContent = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.combinedClickable(onClick = { selection = setOf(item.key); focused = null; confirmDelete = true }),
                )
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(pluralStringResource(R.plurals.history_delete_title, selection.size, selection.size)) },
            text = { Text(stringResource(R.string.history_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteHistory(items.filter { it.key in selection })
                    selection = emptySet(); confirmDelete = false
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        )
    }
}

private fun Set<String>.toggle(k: String) = if (k in this) this - k else this + k

/** "Just now" for the first minute, then the platform's localized relative time ("5 min. ago"). */
@Composable
private fun relativeTime(time: Long): String {
    val now = System.currentTimeMillis()
    return if (now - time < DateUtils.MINUTE_IN_MILLIS) stringResource(R.string.time_just_now)
    else DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
}
