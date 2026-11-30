/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.dezzy.music.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.dezzy.music.BuildConfig
import com.dezzy.music.LocalPlayerAwareWindowInsets
import com.dezzy.music.R
import com.dezzy.music.ui.component.IconButton
import com.dezzy.music.ui.component.glass.DezzyFilledTonalButton
import com.dezzy.music.ui.component.glass.DezzyFilterChip
import com.dezzy.music.ui.theme.dezzyStyledSurface
import com.dezzy.music.ui.theme.isCustomStyledTheme
import com.dezzy.music.ui.utils.backToMain
import com.dezzy.music.utils.AppRestartHelper
import com.dezzy.music.utils.GlobalLog
import com.dezzy.music.utils.LogCategory
import com.dezzy.music.utils.LogEntry

private enum class LogsTab {
    ALL,
    PLAYBACK,
    ARTWORK,
    NOTIFICATION_ARTWORK,
    SYSTEM,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsScreen(
    navController: NavController,
) {
    val context = LocalContext.current
    val allLogs by GlobalLog.logs.collectAsState()
    var selectedTab by remember { mutableStateOf(LogsTab.ALL) }
    var errorsAndWarningsOnly by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showRestartConfirm by remember { mutableStateOf(false) }

    val playbackLogs = remember(allLogs) { allLogs.filter { it.category == LogCategory.PLAYBACK } }
    val artworkLogs = remember(allLogs) { allLogs.filter { it.category == LogCategory.ARTWORK } }
    val notifLogs = remember(allLogs) { allLogs.filter { it.category == LogCategory.NOTIFICATION_ARTWORK } }
    val systemLogs = remember(allLogs) { allLogs.filter { it.category == LogCategory.SYSTEM } }

    val activeCategory = when (selectedTab) {
        LogsTab.ALL -> null
        LogsTab.PLAYBACK -> LogCategory.PLAYBACK
        LogsTab.ARTWORK -> LogCategory.ARTWORK
        LogsTab.NOTIFICATION_ARTWORK -> LogCategory.NOTIFICATION_ARTWORK
        LogsTab.SYSTEM -> LogCategory.SYSTEM
    }

    val filteredLogs = remember(allLogs, selectedTab, errorsAndWarningsOnly, searchQuery) {
        val q = searchQuery.trim().lowercase()
        allLogs.filter { entry ->
            val catMatch = activeCategory == null || entry.category == activeCategory
            val levelMatch = !errorsAndWarningsOnly || entry.level >= GlobalLog.LEVEL_WARN
            val queryMatch = q.isEmpty() ||
                entry.message.lowercase().contains(q) ||
                entry.tag?.lowercase()?.contains(q) == true
            catMatch && levelMatch && queryMatch
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(filteredLogs.size, selectedTab) {
        if (filteredLogs.isNotEmpty()) {
            listState.scrollToItem(filteredLogs.size - 1)
        }
    }

    val isStyled = isCustomStyledTheme()
    val categoryTitle = when (selectedTab) {
        LogsTab.ALL -> stringResource(R.string.logs_tab_all)
        LogsTab.PLAYBACK -> stringResource(R.string.logs_tab_playback)
        LogsTab.ARTWORK -> stringResource(R.string.logs_tab_artwork)
        LogsTab.NOTIFICATION_ARTWORK -> stringResource(R.string.logs_tab_notifications)
        LogsTab.SYSTEM -> stringResource(R.string.logs_tab_system)
    }

    if (showRestartConfirm) {
        AlertDialog(
            onDismissRequest = { showRestartConfirm = false },
            icon = {
                Icon(
                    painter = painterResource(R.drawable.replay),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = { Text(stringResource(R.string.logs_restart_confirm_title)) },
            text = { Text(stringResource(R.string.logs_restart_confirm_desc)) },
            confirmButton = {
                Button(
                    onClick = {
                        showRestartConfirm = false
                        AppRestartHelper.restartApplication(context)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.logs_restart_now))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestartConfirm = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.logs_title),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(
                                R.string.logs_subtitle_summary,
                                allLogs.size,
                                allLogs.count { it.level >= GlobalLog.LEVEL_ERROR },
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = navController::navigateUp,
                        onLongClick = navController::backToMain,
                    ) {
                        Icon(
                            painterResource(R.drawable.arrow_back),
                            contentDescription = null,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (isStyled) Color.Transparent else MaterialTheme.colorScheme.surface,
                ),
            )
        },
        bottomBar = {
            LogsBottomActionBar(
                canActOnLogs = filteredLogs.isNotEmpty(),
                onCopy = {
                    val text = GlobalLog.exportText(filteredLogs, categoryTitle, BuildConfig.VERSION_NAME)
                    copyTextToClipboard(context, text)
                    Toast.makeText(context, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show()
                },
                onShare = {
                    val text = GlobalLog.exportText(filteredLogs, categoryTitle, BuildConfig.VERSION_NAME)
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(Intent.createChooser(send, context.getString(R.string.share_logs)))
                },
                onClear = {
                    GlobalLog.clear(activeCategory)
                },
                onRestartApp = { showRestartConfirm = true },
            )
        },
        containerColor = if (isStyled) Color.Transparent else MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(
                    LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
                )
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Monitor status summary cards per subsystem
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SubsystemStatusCard(
                    title = stringResource(R.string.logs_tab_playback),
                    iconRes = R.drawable.music_note,
                    entries = playbackLogs,
                    selected = selectedTab == LogsTab.PLAYBACK,
                    onClick = {
                        selectedTab = if (selectedTab == LogsTab.PLAYBACK) LogsTab.ALL else LogsTab.PLAYBACK
                    },
                    modifier = Modifier.weight(1f),
                )
                SubsystemStatusCard(
                    title = stringResource(R.string.logs_tab_artwork),
                    iconRes = R.drawable.image,
                    entries = artworkLogs,
                    selected = selectedTab == LogsTab.ARTWORK,
                    onClick = {
                        selectedTab = if (selectedTab == LogsTab.ARTWORK) LogsTab.ALL else LogsTab.ARTWORK
                    },
                    modifier = Modifier.weight(1f),
                )
                SubsystemStatusCard(
                    title = stringResource(R.string.logs_tab_notifications),
                    iconRes = R.drawable.notifications,
                    entries = notifLogs,
                    selected = selectedTab == LogsTab.NOTIFICATION_ARTWORK,
                    onClick = {
                        selectedTab = if (selectedTab == LogsTab.NOTIFICATION_ARTWORK) {
                            LogsTab.ALL
                        } else {
                            LogsTab.NOTIFICATION_ARTWORK
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            // Category filter tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DezzyFilterChip(
                    selected = selectedTab == LogsTab.ALL,
                    onClick = { selectedTab = LogsTab.ALL },
                    label = { Text("${stringResource(R.string.logs_tab_all)} (${allLogs.size})") },
                )
                DezzyFilterChip(
                    selected = selectedTab == LogsTab.PLAYBACK,
                    onClick = { selectedTab = LogsTab.PLAYBACK },
                    label = { Text("${stringResource(R.string.logs_tab_playback)} (${playbackLogs.size})") },
                )
                DezzyFilterChip(
                    selected = selectedTab == LogsTab.ARTWORK,
                    onClick = { selectedTab = LogsTab.ARTWORK },
                    label = { Text("${stringResource(R.string.logs_tab_artwork)} (${artworkLogs.size})") },
                )
                DezzyFilterChip(
                    selected = selectedTab == LogsTab.NOTIFICATION_ARTWORK,
                    onClick = { selectedTab = LogsTab.NOTIFICATION_ARTWORK },
                    label = { Text("${stringResource(R.string.logs_tab_notifications)} (${notifLogs.size})") },
                )
                DezzyFilterChip(
                    selected = selectedTab == LogsTab.SYSTEM,
                    onClick = { selectedTab = LogsTab.SYSTEM },
                    label = { Text("${stringResource(R.string.logs_tab_system)} (${systemLogs.size})") },
                )
            }

            // Search + Errors/Warnings filter
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.logs_search_hint), maxLines = 1) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f),
                )
                DezzyFilterChip(
                    selected = errorsAndWarningsOnly,
                    onClick = { errorsAndWarningsOnly = !errorsAndWarningsOnly },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.error),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = { Text(stringResource(R.string.logs_errors_only)) },
                )
            }

            // Monospace live log stream
            val panelShape = RoundedCornerShape(20.dp)
            Surface(
                shape = panelShape,
                color = if (isStyled) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .then(
                        if (isStyled) {
                            Modifier.dezzyStyledSurface(
                                shape = panelShape,
                                prominent = false,
                                useBackdrop = true,
                                enableShadow = false,
                            )
                        } else {
                            Modifier
                        },
                    ),
            ) {
                if (filteredLogs.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.manage_search),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(40.dp),
                            )
                            Text(
                                text = stringResource(R.string.no_logs),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = stringResource(R.string.logs_empty_filtered_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(
                            items = filteredLogs,
                            key = { index, item -> "${index}_${item.time}_${item.level}" },
                        ) { _, entry ->
                            CategorizedLogRow(
                                entry = entry,
                                onLongCopy = {
                                    copyTextToClipboard(context, GlobalLog.format(entry))
                                    Toast.makeText(context, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubsystemStatusCard(
    title: String,
    iconRes: Int,
    entries: List<LogEntry>,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val errors = remember(entries) { entries.count { it.level >= GlobalLog.LEVEL_ERROR } }
    val warnings = remember(entries) { entries.count { it.level == GlobalLog.LEVEL_WARN } }
    val shape = RoundedCornerShape(18.dp)
    val cs = MaterialTheme.colorScheme

    val containerColor = when {
        selected -> cs.primaryContainer
        errors > 0 -> cs.errorContainer.copy(alpha = 0.55f)
        else -> cs.surfaceContainerHigh
    }
    val statusColor = when {
        errors > 0 -> cs.error
        warnings > 0 -> cs.tertiary
        else -> cs.primary
    }
    val statusText = when {
        errors > 0 -> stringResource(R.string.logs_status_errors, errors)
        warnings > 0 -> stringResource(R.string.logs_status_warnings, warnings)
        else -> stringResource(R.string.logs_status_ok)
    }

    Surface(
        shape = shape,
        color = containerColor,
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = if (selected) cs.onPrimaryContainer else cs.onSurface,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusColor),
                )
                Text(
                    text = "${entries.size} · $statusText",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (errors > 0) cs.error else cs.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CategorizedLogRow(
    entry: LogEntry,
    onLongCopy: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val levelColor = when (entry.level) {
        GlobalLog.LEVEL_ERROR -> cs.error
        GlobalLog.LEVEL_WARN -> cs.tertiary
        GlobalLog.LEVEL_INFO -> cs.primary
        GlobalLog.LEVEL_DEBUG -> cs.secondary
        else -> cs.outline
    }
    val categoryBadge = when (entry.category) {
        LogCategory.PLAYBACK -> stringResource(R.string.logs_badge_playback)
        LogCategory.ARTWORK -> stringResource(R.string.logs_badge_artwork)
        LogCategory.NOTIFICATION_ARTWORK -> stringResource(R.string.logs_badge_notif)
        LogCategory.SYSTEM -> stringResource(R.string.logs_badge_system)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = levelColor.copy(alpha = 0.08f),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { expanded = !expanded },
                onLongClick = onLongCopy,
            ),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = levelColor,
                        modifier = Modifier.size(20.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = GlobalLog.levelChar(entry.level),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.surface,
                                fontSize = 10.sp,
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = cs.surfaceContainerHighest,
                    ) {
                        Text(
                            text = categoryBadge,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Text(
                        text = DateFormat.format("HH:mm:ss", entry.time).toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = cs.onSurfaceVariant,
                    )
                }
                if (!entry.tag.isNullOrBlank()) {
                    Text(
                        text = entry.tag,
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Text(
                text = if (expanded) entry.message else (entry.message.lines().firstOrNull() ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = if (entry.level >= GlobalLog.LEVEL_WARN) levelColor else cs.onSurface,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.5.sp,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LogsBottomActionBar(
    canActOnLogs: Boolean,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onClear: () -> Unit,
    onRestartApp: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    LocalPlayerAwareWindowInsets.current.only(
                        WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                    ),
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DezzyFilledTonalButton(
                    onClick = onCopy,
                    enabled = canActOnLogs,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.content_copy),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.logs_copy), maxLines = 1)
                }
                DezzyFilledTonalButton(
                    onClick = onShare,
                    enabled = canActOnLogs,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.share),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.share), maxLines = 1)
                }
                DezzyFilledTonalButton(
                    onClick = onClear,
                    enabled = canActOnLogs,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.clear_all),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.clear), maxLines = 1)
                }
            }

            Button(
                onClick = onRestartApp,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.replay),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.logs_restart_app),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private fun copyTextToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("Dezzy Logs", text))
}
