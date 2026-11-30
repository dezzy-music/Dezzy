/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */



package com.dezzy.music.ui.menu

import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.*
import com.dezzy.music.ui.component.glass.DezzyTextButton as TextButton
import com.dezzy.music.ui.component.glass.DezzyIconButton as IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import me.bush.translator.Translator
import me.bush.translator.Language
import com.dezzy.music.utils.TranslatorLanguages
import com.dezzy.music.utils.TranslatorLang
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.dezzy.music.LocalDatabase
import com.dezzy.music.R
import com.dezzy.music.constants.AppleMusicLyricsBlurKey
import com.dezzy.music.constants.LyricsRomanizeJapaneseKey
import com.dezzy.music.constants.LyricsRomanizeKoreanKey
import com.dezzy.music.constants.LyricsStandardBlurKey
import com.dezzy.music.constants.LyricsSyncOffsetKey
import com.dezzy.music.constants.LyricsTextPositionKey
import com.dezzy.music.constants.LyricsTextSizeKey
import com.dezzy.music.constants.PreferredLyricsProvider
import com.dezzy.music.constants.PreferredLyricsProviderKey
import com.dezzy.music.constants.TranslateLanguageKey
import com.dezzy.music.db.entities.LyricsEntity
import com.dezzy.music.lyrics.LyricsSelectionState
import com.dezzy.music.lyrics.LyricsUtils.isTtml
import com.dezzy.music.lyrics.LyricsUtils.parseLyrics
import com.dezzy.music.lyrics.LyricsUtils.parseTtml
import com.dezzy.music.models.MediaMetadata
import com.dezzy.music.ui.component.DefaultDialog
import com.dezzy.music.ui.component.ListDialog
import com.dezzy.music.ui.component.TextFieldDialog
import com.dezzy.music.ui.screens.settings.LyricsPosition
import com.dezzy.music.utils.rememberEnumPreference
import com.dezzy.music.utils.rememberPreference
import com.dezzy.music.viewmodels.LyricsMenuViewModel
import java.util.Locale
import java.util.UUID
import kotlin.math.abs


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsMenu(
    lyricsProvider: () -> LyricsEntity?,
    mediaMetadataProvider: () -> MediaMetadata,
    onDismiss: () -> Unit,
    viewModel: LyricsMenuViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val database = LocalDatabase.current

    var showEditDialog by rememberSaveable {
        mutableStateOf(false)
    }

    var showTranslateDialog by rememberSaveable { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    if (showEditDialog) {
        TextFieldDialog(
            onDismiss = { showEditDialog = false },
            icon = { Icon(painter = painterResource(R.drawable.edit), contentDescription = null) },
            title = { Text(text = mediaMetadataProvider().title) },
            initialTextFieldValue = TextFieldValue(lyricsProvider()?.lyrics.orEmpty()),
            singleLine = false,
            onDone = {
                viewModel.updateLyrics(mediaMetadataProvider(), it)
            },
        )
    }

    var showSearchDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var showSearchResultDialog by rememberSaveable {
        mutableStateOf(false)
    }

    val searchMediaMetadata =
        remember(showSearchDialog) {
            mediaMetadataProvider()
        }
    val (titleField, onTitleFieldChange) =
        rememberSaveable(showSearchDialog, stateSaver = TextFieldValue.Saver) {
            mutableStateOf(
                TextFieldValue(
                    text = mediaMetadataProvider().title,
                ),
            )
        }
    val (artistField, onArtistFieldChange) =
        rememberSaveable(showSearchDialog, stateSaver = TextFieldValue.Saver) {
            mutableStateOf(
                TextFieldValue(
                    text = mediaMetadataProvider().artists.joinToString { it.name },
                ),
            )
        }

    val isNetworkAvailable by viewModel.isNetworkAvailable.collectAsState()

    if (showSearchDialog) {
        DefaultDialog(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            onDismiss = { showSearchDialog = false },
            icon = {
                Icon(
                    painter = painterResource(R.drawable.search),
                    contentDescription = null
                )
            },
            title = { Text(stringResource(R.string.search_lyrics)) },
            buttons = {
                TextButton(
                    onClick = { showSearchDialog = false },
                ) {
                    Text(stringResource(android.R.string.cancel))
                }

                Spacer(Modifier.width(8.dp))

                TextButton(
                    onClick = {
                        showSearchDialog = false
                        onDismiss()
                        try {
                            context.startActivity(
                                Intent(Intent.ACTION_WEB_SEARCH).apply {
                                    putExtra(
                                        SearchManager.QUERY,
                                        "${artistField.text} ${titleField.text} lyrics"
                                    )
                                },
                            )
                        } catch (_: Exception) {
                        }
                    },
                ) {
                    Text(stringResource(R.string.search_online))
                }

                Spacer(Modifier.width(8.dp))

                TextButton(
                    onClick = {
                        // Try search regardless of network status indicator
                        // as it might be a false negative
                        viewModel.search(
                            searchMediaMetadata.id,
                            titleField.text,
                            artistField.text,
                            searchMediaMetadata.duration
                        )
                        showSearchResultDialog = true
                        
                        // Show warning only if network is definitely unavailable
                        if (!isNetworkAvailable) {
                            Toast.makeText(context, context.getString(R.string.error_no_internet), Toast.LENGTH_SHORT).show()
                        }
                    },
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        ) {
            OutlinedTextField(
                value = titleField,
                onValueChange = onTitleFieldChange,
                singleLine = true,
                label = { Text(stringResource(R.string.song_title)) },
            )

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = artistField,
                onValueChange = onArtistFieldChange,
                singleLine = true,
                label = { Text(stringResource(R.string.song_artists)) },
            )
        }
    }

    if (showSearchResultDialog) {
        val results by viewModel.results.collectAsState()
        val isLoading by viewModel.isLoading.collectAsState()

        var expandedItemIndex by rememberSaveable {
            mutableStateOf(-1)
        }

        ListDialog(
            onDismiss = { showSearchResultDialog = false },
        ) {
            itemsIndexed(results) { index, result ->
                Row(
                    modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            onDismiss()
                            viewModel.cancelSearch()
                            viewModel.updateLyrics(searchMediaMetadata, result.lyrics)
                        }
                        .padding(12.dp)
                        .animateContentSize(),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                    ) {
                        val displayLyrics = remember(result.lyrics) {
                            val raw = result.lyrics.trim()
                            when {
                                isTtml(raw) -> parseTtml(raw).joinToString("\n") { it.text }.trim()
                                raw.startsWith("[") -> parseLyrics(raw).joinToString("\n") { it.text }.trim()
                                else -> raw
                            }
                        }

                        Text(
                            text = displayLyrics,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = if (index == expandedItemIndex) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = result.providerName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                                maxLines = 1,
                            )
                            if (result.lyrics.startsWith("[") || isTtml(result.lyrics)) {
                                Icon(
                                    painter = painterResource(R.drawable.sync),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier =
                                    Modifier
                                        .padding(start = 4.dp)
                                        .size(18.dp),
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            expandedItemIndex = if (expandedItemIndex == index) -1 else index
                        },
                    ) {
                        Icon(
                            painter = painterResource(if (index == expandedItemIndex) R.drawable.expand_less else R.drawable.expand_more),
                            contentDescription = null,
                        )
                    }
                }
            }

            if (isLoading) {
                item {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            if (!isLoading && results.isEmpty()) {
                item {
                    Text(
                        text = context.getString(R.string.lyrics_not_found),
                        textAlign = TextAlign.Center,
                        modifier =
                        Modifier
                            .fillMaxWidth(),
                    )
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(12.dp))

    val configuration = LocalConfiguration.current
    val isPortrait = configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    // Translate dialog moved outside of action list
        if (showTranslateDialog) {
            val initialText = lyricsProvider()?.lyrics.orEmpty()
            val (textFieldValue, setTextFieldValue) =
                rememberSaveable(stateSaver = TextFieldValue.Saver) {
                    mutableStateOf(TextFieldValue(text = initialText))
                }

            val languages by produceState(initialValue = emptyList<TranslatorLang>()) {
                withContext(Dispatchers.IO) {
                    value = TranslatorLanguages.load(context)
                }
            }
            var expanded by remember { mutableStateOf(false) }
            var selectedLanguageCode by rememberSaveable { mutableStateOf("ENGLISH") }
            var isTranslating by remember { mutableStateOf(false) }
            val selectedLanguageName =
                languages.firstOrNull { it.code == selectedLanguageCode }?.name ?: selectedLanguageCode

            DefaultDialog(
                onDismiss = { showTranslateDialog = false },
                icon = {
                    Icon(painter = painterResource(R.drawable.translate), contentDescription = null)
                },
                title = { Text(stringResource(R.string.translate)) },
                buttons = {
                    TextButton(onClick = { showTranslateDialog = false }) {
                        Text(stringResource(android.R.string.cancel))
                    }
                    Spacer(Modifier.width(8.dp))
                    if (isTranslating) {
                        CircularProgressIndicator(
                        modifier = Modifier
                        .size(20.dp)
                        .align(Alignment.CenterVertically),
                        strokeWidth = 2.dp
                        )
                    } else {
                        TextButton(onClick = {
                            isTranslating = true
                            val inputText = textFieldValue.text
                            val languageCode = selectedLanguageCode
                            val languageName = selectedLanguageName
                            coroutineScope.launch {
                                try {
                                    val lang = try {
                                        Language(languageCode)
                                    } catch (e: Exception) {
                                        try { Language(languageName) } catch (_: Exception) { null }
                                    }

                                    if (lang == null) {
                                        Toast.makeText(
                                            context,
                                            "Unsupported language: $languageName",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        return@launch
                                    }

                                    val translatedLyrics = withContext(Dispatchers.IO) {
                                        val translator = Translator()

                                        val lines = inputText.split("\n")
                                        val tsRegex =
                                            Regex("^((?:\\[[0-9]{2}:[0-9]{2}(?:\\.[0-9]+)?\\])+)")
                                        val contents = mutableListOf<String?>()
                                        val stampsFor = mutableListOf<String?>()

                                        for (line in lines) {
                                            val trimmed = line.trimEnd()
                                            val m = tsRegex.find(trimmed)
                                            if (m != null) {
                                                val stamps = m.groupValues[1]
                                                val content =
                                                    trimmed.substring(m.range.last + 1).trimStart()
                                                stampsFor.add(stamps)
                                                contents.add(if (content.isBlank()) null else content)
                                            } else {
                                                stampsFor.add(null)
                                                contents.add(if (trimmed.isBlank()) null else trimmed)
                                            }
                                        }

                                        val translatableIndices =
                                            contents.mapIndexedNotNull { idx, c -> if (c != null) idx else null }
                                        val translatedMap = mutableMapOf<Int, String>()

                                        if (translatableIndices.isNotEmpty()) {
                                            var sep = "<<<SEP-${UUID.randomUUID()}>>>"
                                            while (contents.any { it?.contains(sep) == true }) {
                                                sep = "<<<SEP-${UUID.randomUUID()}>>>"
                                            }

                                            val maxCharsPerRequest = 4000
                                            val maxItemsPerBatch = 50

                                            var cursor = 0
                                            while (cursor < translatableIndices.size) {
                                                var currentChars = 0
                                                val batchIndices = mutableListOf<Int>()
                                                while (cursor < translatableIndices.size && batchIndices.size < maxItemsPerBatch) {
                                                    val idx = translatableIndices[cursor]
                                                    val pieceLen = contents[idx]!!.length
                                                    if (batchIndices.isEmpty() || currentChars + pieceLen + sep.length <= maxCharsPerRequest) {
                                                        batchIndices.add(idx)
                                                        currentChars += pieceLen + sep.length
                                                        cursor++
                                                    } else break
                                                }

                                                val batchTexts = batchIndices.map { contents[it]!! }
                                                val joined = batchTexts.joinToString(separator = sep)
                                                val translatedJoined =
                                                    translator.translateBlocking(joined, lang).translatedText

                                                val parts = translatedJoined.split(sep)
                                                if (parts.size == batchTexts.size) {
                                                    for (i in batchIndices.indices) {
                                                        translatedMap[batchIndices[i]] = parts[i]
                                                    }
                                                } else {
                                                    for (idx in batchIndices) {
                                                        val original = contents[idx]!!
                                                        val singleTranslated = runCatching {
                                                            translator.translateBlocking(original, lang).translatedText
                                                        }.getOrNull() ?: original
                                                        translatedMap[idx] = singleTranslated
                                                    }
                                                }
                                            }
                                        }

                                        val out = mutableListOf<String>()
                                        for (i in contents.indices) {
                                            val stamp = stampsFor[i]
                                            val c = contents[i]
                                            if (c == null) {
                                                if (stamp != null) out.add(stamp) else out.add("")
                                            } else {
                                                val translatedText = translatedMap[i] ?: c
                                                if (stamp != null) out.add("$stamp $translatedText") else out.add(translatedText)
                                            }
                                        }

                                        out.joinToString("\n")
                                    }
                                    viewModel.updateLyrics(mediaMetadataProvider(), translatedLyrics)
                                    showTranslateDialog = false
                                } catch (e: Exception) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.translation_failed) + ": " + (e.localizedMessage ?: e.toString()),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } finally {
                                    isTranslating = false
                                }
                            }
                        }) {
                            Text(stringResource(R.string.translate))
                        }
                    }
                }
            ) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = textFieldValue,
                        onValueChange = setTextFieldValue,
                        singleLine = false,
                        label = { Text(stringResource(R.string.lyrics)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 80.dp, max = 220.dp)
                    )

                    Spacer(Modifier.height(12.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.language_label),
                            modifier = Modifier.width(96.dp)
                        )

                        ExposedDropdownMenuBox(
                            expanded = expanded,
                            onExpandedChange = { expanded = it },
                            modifier = Modifier.weight(1f),
                        ) {
                            OutlinedTextField(
                                value = selectedLanguageName,
                                onValueChange = {},
                                readOnly = true,
                                singleLine = true,
                                trailingIcon = {
                                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                                },
                                modifier = Modifier
                                    .menuAnchor()
                                    .fillMaxWidth()
                            )

                            ExposedDropdownMenu(
                                expanded = expanded,
                                onDismissRequest = { expanded = false }
                            ) {
                                languages.forEach { lang ->
                                    DropdownMenuItem(
                                        text = { Text(lang.name) },
                                        onClick = {
                                            selectedLanguageCode = lang.code
                                            expanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }


    val (preferredProvider, onPreferredProviderChange) = rememberEnumPreference(
        key = PreferredLyricsProviderKey,
        defaultValue = PreferredLyricsProvider.LRCLIB,
    )
    var lyricsSyncOffset by rememberPreference(LyricsSyncOffsetKey, defaultValue = 0)
    var lyricsTextSize by rememberPreference(LyricsTextSizeKey, defaultValue = 26f)
    var lyricsTextPosition by rememberEnumPreference(LyricsTextPositionKey, LyricsPosition.CENTER)
    var appleBlur by rememberPreference(AppleMusicLyricsBlurKey, defaultValue = true)
    var standardBlur by rememberPreference(LyricsStandardBlurKey, defaultValue = true)
    var romanizeJp by rememberPreference(LyricsRomanizeJapaneseKey, defaultValue = true)
    var romanizeKr by rememberPreference(LyricsRomanizeKoreanKey, defaultValue = true)
    val (translateLang) = rememberPreference(TranslateLanguageKey, defaultValue = "es")

    val currentLyrics = lyricsProvider()
    val hasLyrics = !currentLyrics?.lyrics.isNullOrBlank()
    val isSyncedLyrics = remember(currentLyrics?.lyrics) {
        val raw = currentLyrics?.lyrics.orEmpty()
        raw.contains(Regex("\\[\\d+:\\d+")) || isTtml(raw)
    }

    LazyColumn(
        userScrollEnabled = true,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(
            start = 14.dp,
            top = 6.dp,
            end = 14.dp,
            bottom = 12.dp + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding(),
        ),
    ) {
        item {
            LyricsStudioHeaderRow(
                preferredProvider = preferredProvider,
                hasLyrics = hasLyrics,
                isSyncedLyrics = isSyncedLyrics,
                onSelectProvider = { provider ->
                    onPreferredProviderChange(provider)
                    viewModel.refetchLyrics(mediaMetadataProvider(), currentLyrics)
                    Toast.makeText(
                        context,
                        "Buscando letra en ${provider.displayLabel()}…",
                        Toast.LENGTH_SHORT,
                    ).show()
                },
                onOpenShareCard = {
                    if (hasLyrics) {
                        LyricsSelectionState.isSelectingForShare = true
                        onDismiss()
                    } else {
                        Toast.makeText(context, "No hay letra disponible para compartir", Toast.LENGTH_SHORT).show()
                    }
                },
            )
        }

        item {
            LyricsStudioPrimaryGrid(
                translateLang = translateLang,
                onEdit = { showEditDialog = true },
                onRefetch = {
                    viewModel.refetchLyrics(mediaMetadataProvider(), currentLyrics)
                    onDismiss()
                },
                onSearchManual = { showSearchDialog = true },
                onAiTranslate = {
                    com.dezzy.music.lyrics.LyricsTranslationHelper.triggerManualTranslation()
                    onDismiss()
                },
            )
        }

        item {
            LyricsStudioSyncBar(
                offsetMs = lyricsSyncOffset,
                onOffsetChange = { lyricsSyncOffset = it },
            )
        }

        item {
            LyricsStudioViewControls(
                textSize = lyricsTextSize,
                textPosition = lyricsTextPosition,
                onTextSizeChange = { lyricsTextSize = it },
                onTextPositionChange = { lyricsTextPosition = it },
            )
        }

        item {
            val blurEnabled = appleBlur || standardBlur
            val romanizeEnabled = romanizeJp || romanizeKr
            LyricsStudioQuickChips(
                blurEnabled = blurEnabled,
                romanizeEnabled = romanizeEnabled,
                hasLyrics = hasLyrics,
                onOfflineTranslate = { showTranslateDialog = true },
                onToggleBlur = {
                    val next = !blurEnabled
                    appleBlur = next
                    standardBlur = next
                },
                onToggleRomanize = {
                    val next = !romanizeEnabled
                    romanizeJp = next
                    romanizeKr = next
                },
                onCopyLyrics = {
                    val raw = currentLyrics?.lyrics.orEmpty()
                    val clean = when {
                        isTtml(raw) -> parseTtml(raw).joinToString("\n") { it.text }.trim()
                        raw.trim().startsWith("[") -> parseLyrics(raw).joinToString("\n") { it.text }.trim()
                        else -> raw.trim()
                    }
                    if (clean.isNotBlank()) {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText(mediaMetadataProvider().title, clean))
                        Toast.makeText(context, "Letra copiada", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
                },
                onClearCache = {
                    viewModel.clearAndRefetchLyrics(mediaMetadataProvider(), currentLyrics)
                    Toast.makeText(context, "Caché de letra limpiado", Toast.LENGTH_SHORT).show()
                    onDismiss()
                },
            )
        }
    }
}

private fun PreferredLyricsProvider.displayLabel(): String = when (this) {
    PreferredLyricsProvider.LRCLIB -> "LRCLIB"
    PreferredLyricsProvider.KUGOU -> "KuGou"
    PreferredLyricsProvider.BETTER_LYRICS -> "BetterLyrics"
    PreferredLyricsProvider.SIMPMUSIC -> "SimpMusic"
}

private fun formatSyncOffset(offsetMs: Int): String {
    val sec = offsetMs / 1000f
    val sign = if (offsetMs >= 0) "+" else "-"
    return String.format(Locale.US, "%s%.1f s", sign, abs(sec))
}

@Composable
private fun LyricsStudioSectionLabel(text: String) {
    Text(
        text = text.uppercase(Locale.getDefault()),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
        modifier = Modifier.padding(start = 2.dp, bottom = 6.dp),
    )
}

@Composable
private fun LyricsStudioPill(
    @DrawableRes iconRes: Int,
    text: String,
    active: Boolean = false,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val containerColor = when {
        destructive -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.88f)
        active -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
    }
    val contentColor = when {
        destructive -> MaterialTheme.colorScheme.onErrorContainer
        active -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val borderColor = when {
        destructive -> MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
        active -> MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(containerColor)
            .border(1.dp, borderColor, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LyricsStudioHeaderRow(
    preferredProvider: PreferredLyricsProvider,
    hasLyrics: Boolean,
    isSyncedLyrics: Boolean,
    onSelectProvider: (PreferredLyricsProvider) -> Unit,
    onOpenShareCard: () -> Unit,
) {
    var providerMenuExpanded by remember { mutableStateOf(false) }
    val statusText = when {
        !hasLyrics -> "${preferredProvider.displayLabel()} · Sin letra"
        isSyncedLyrics -> "${preferredProvider.displayLabel()} · Sincronizada"
        else -> "${preferredProvider.displayLabel()} · Plana"
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box {
            LyricsStudioPill(
                iconRes = R.drawable.lyrics,
                text = statusText,
                active = hasLyrics,
                onClick = { providerMenuExpanded = true },
            )
            DropdownMenu(
                expanded = providerMenuExpanded,
                onDismissRequest = { providerMenuExpanded = false },
            ) {
                PreferredLyricsProvider.entries.forEach { provider ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = provider.displayLabel(),
                                fontWeight = if (provider == preferredProvider) FontWeight.Bold else FontWeight.Normal,
                            )
                        },
                        onClick = {
                            providerMenuExpanded = false
                            onSelectProvider(provider)
                        },
                    )
                }
            }
        }

        LyricsStudioPill(
            iconRes = R.drawable.style,
            text = "Tarjeta de letra",
            onClick = onOpenShareCard,
        )
    }
}

@Composable
private fun LyricsStudioActionTile(
    @DrawableRes iconRes: Int,
    title: String,
    subtitle: String,
    accented: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val baseBg = if (accented) {
        Brush.linearGradient(
            listOf(
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
            )
        )
    }
    val borderColor = if (accented) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
    }
    val fgColor = if (accented) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .clip(shape)
            .background(baseBg)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(fgColor.copy(alpha = 0.11f)),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = fgColor.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LyricsStudioPrimaryGrid(
    translateLang: String,
    onEdit: () -> Unit,
    onRefetch: () -> Unit,
    onSearchManual: () -> Unit,
    onAiTranslate: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            LyricsStudioActionTile(
                iconRes = R.drawable.edit,
                title = "Editar letra",
                subtitle = "Texto y tiempos",
                modifier = Modifier.weight(1f),
                onClick = onEdit,
            )
            LyricsStudioActionTile(
                iconRes = R.drawable.cached,
                title = "Rebuscar letra",
                subtitle = "Nueva descarga",
                modifier = Modifier.weight(1f),
                onClick = onRefetch,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            LyricsStudioActionTile(
                iconRes = R.drawable.search,
                title = "Buscar manual",
                subtitle = "Título o artista",
                modifier = Modifier.weight(1f),
                onClick = onSearchManual,
            )
            LyricsStudioActionTile(
                iconRes = R.drawable.auto_awesome,
                title = "Traducir con IA",
                subtitle = "Automática · ${translateLang.uppercase(Locale.US)}",
                accented = true,
                modifier = Modifier.weight(1f),
                onClick = onAiTranslate,
            )
        }
    }
}

@Composable
private fun LyricsStudioSyncBar(
    offsetMs: Int,
    onOffsetChange: (Int) -> Unit,
) {
    Column {
        LyricsStudioSectionLabel("Sincronía en vivo")
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.8f))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            val steps = listOf(-500 to "-0.5s", -100 to "-0.1s")
            steps.forEach { (delta, label) ->
                SyncStepButton(label = label) { onOffsetChange((offsetMs + delta).coerceIn(-10_000, 10_000)) }
            }
            Text(
                text = formatSyncOffset(offsetMs),
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .clickable { onOffsetChange(0) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
            listOf(100 to "+0.1s", 500 to "+0.5s").forEach { (delta, label) ->
                SyncStepButton(label = label) { onOffsetChange((offsetMs + delta).coerceIn(-10_000, 10_000)) }
            }
        }
    }
}

@Composable
private fun SyncStepButton(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.9f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
private fun LyricsStudioViewControls(
    textSize: Float,
    textPosition: LyricsPosition,
    onTextSizeChange: (Float) -> Unit,
    onTextPositionChange: (LyricsPosition) -> Unit,
) {
    Column {
        LyricsStudioSectionLabel("Vista y lectura")
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            LyricsSegmentedGroup(modifier = Modifier.weight(1f)) {
                SegmentedChip(
                    label = "A-",
                    selected = false,
                    modifier = Modifier.weight(1f),
                    onClick = { onTextSizeChange((textSize - 2f).coerceAtLeast(14f)) },
                )
                SegmentedChip(
                    label = "${textSize.toInt()}sp",
                    selected = true,
                    modifier = Modifier.weight(1.1f),
                    onClick = { onTextSizeChange(26f) },
                )
                SegmentedChip(
                    label = "A+",
                    selected = false,
                    modifier = Modifier.weight(1f),
                    onClick = { onTextSizeChange((textSize + 2f).coerceAtMost(38f)) },
                )
            }

            LyricsSegmentedGroup(modifier = Modifier.weight(1.1f)) {
                val positions = listOf(
                    LyricsPosition.LEFT to "Izq",
                    LyricsPosition.CENTER to "Centro",
                    LyricsPosition.RIGHT to "Der",
                )
                positions.forEach { (pos, label) ->
                    SegmentedChip(
                        label = label,
                        selected = textPosition == pos,
                        modifier = Modifier.weight(1f),
                        onClick = { onTextPositionChange(pos) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricsSegmentedGroup(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.8f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(3.dp),
        content = content,
    )
}

@Composable
private fun SegmentedChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        fontSize = 11.5.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        textAlign = TextAlign.Center,
        maxLines = 1,
        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f)
                else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
    )
}

@Composable
private fun LyricsStudioQuickChips(
    blurEnabled: Boolean,
    romanizeEnabled: Boolean,
    hasLyrics: Boolean,
    onOfflineTranslate: () -> Unit,
    onToggleBlur: () -> Unit,
    onToggleRomanize: () -> Unit,
    onCopyLyrics: () -> Unit,
    onClearCache: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
    ) {
        LyricsStudioPill(
            iconRes = R.drawable.translate,
            text = "Traducción offline",
            onClick = onOfflineTranslate,
        )
        LyricsStudioPill(
            iconRes = R.drawable.tune,
            text = "Desenfoque",
            active = blurEnabled,
            onClick = onToggleBlur,
        )
        LyricsStudioPill(
            iconRes = R.drawable.language,
            text = "Romanizar",
            active = romanizeEnabled,
            onClick = onToggleRomanize,
        )
        if (hasLyrics) {
            LyricsStudioPill(
                iconRes = R.drawable.content_copy,
                text = "Copiar",
                onClick = onCopyLyrics,
            )
        }
        LyricsStudioPill(
            iconRes = R.drawable.delete,
            text = "Limpiar caché",
            destructive = true,
            onClick = onClearCache,
        )
    }
}
