package com.sendspindroid.ui.lyrics

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sendspindroid.R
import com.sendspindroid.lyrics.LyricsQueuePhase
import com.sendspindroid.lyrics.LyricsQueueUiState
import com.sendspindroid.lyrics.LyricsState
import com.sendspindroid.lyrics.QueueRow

/**
 * Lyrics and queue for the Music Assistant queue that is playing.
 *
 * Two tabs on one panel rather than two screens: both answer "what is playing
 * now", and the queue row that is playing is the same track whose lyrics the
 * other tab shows. The panel owns no state beyond the selected tab - the
 * polling lives in LyricsQueueViewModel, and every branch below has a visible
 * resting state, so a slow or unreachable Music Assistant leaves text on
 * screen rather than an empty sheet or a crash.
 *
 * TVs get the same content; the sheet is opened from the menu there and the
 * focus ring comes from the theme, so nothing here is touch-only except the
 * scrolling, which the D-pad drives through the focus system.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsQueueSheetContent(
    state: LyricsQueueUiState,
    onRetry: () -> Unit,
    onPlayIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var tab by remember { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 16.dp)
    ) {
        Text(
            text = stringResource(R.string.lyrics_sheet_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(8.dp))

        // The track both tabs are about. Shown even while a poll is failing, so
        // the panel still says what the queue is on.
        Text(
            text = state.trackTitle.ifBlank { stringResource(R.string.not_playing) },
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (state.trackArtist.isNotBlank()) {
            Text(
                text = state.trackArtist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (state.queueName.isNotBlank()) {
            Text(
                text = stringResource(R.string.lyrics_queue_label, state.queueName),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                onClick = { tab = 0 },
                selected = tab == 0
            ) {
                Text(stringResource(R.string.lyrics_tab_lyrics))
            }
            SegmentedButton(
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                onClick = { tab = 1 },
                selected = tab == 1
            ) {
                Text(stringResource(R.string.lyrics_tab_queue))
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // A play that Music Assistant refused is reported above the list, where
        // the row that was tapped is still in view.
        val actionError = state.actionError
        if (actionError != null) {
            InlineMessage(
                text = actionError,
                isError = true,
                action = null,
                onAction = null
            )
        }

        when (tab) {
            0 -> LyricsBlock(state = state, onRetry = onRetry)
            else -> QueueBlock(state = state, onRetry = onRetry, onPlayIndex = onPlayIndex)
        }
    }
}

/** The lyric lines, scrolled to the line being sung. */
@Composable
private fun LyricsBlock(
    state: LyricsQueueUiState,
    onRetry: () -> Unit
) {
    // The panel-level failure covers "no address", "no queue" and transport
    // errors; a lyric block has nothing better to add in those cases.
    if (state.phase != LyricsQueuePhase.READY) {
        PhaseMessage(state = state, onRetry = onRetry)
        return
    }

    // The title, artist and queue name are the sheet's header; repeating them
    // here only pushed the lyric column down. What the lyric tab adds is the
    // position in the track: a bar and its two times.
    Column(modifier = Modifier.fillMaxWidth()) {
        val frac = if (state.durationMs > 0L)
            (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
        LinearProgressIndicator(
            progress = { frac },
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatDuration(state.positionMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = formatDuration(state.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

    when (state.lyricsState) {
        LyricsState.LOADING -> LoadingRow(text = stringResource(R.string.lyrics_loading))
        LyricsState.ERROR -> InlineMessage(
            text = state.lyricsError ?: stringResource(R.string.lyrics_empty),
            isError = true,
            action = stringResource(R.string.lyrics_retry),
            onAction = onRetry
        )
        LyricsState.EMPTY, LyricsState.NONE -> Text(
            text = stringResource(R.string.lyrics_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 24.dp)
        )
        LyricsState.READY -> {
            if (state.lyrics.lines.isEmpty()) {
                // Plain lyrics: no timings, so nothing to highlight.
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        Text(
                            text = state.lyrics.plain,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                TimedLyrics(
                    lines = state.lyrics.lines.map { it.text },
                    currentLine = state.currentLine
                )
            }
        }
    }
    }
}

/** 歌词：当前句居中放大，点一下暂停/继续跟随。 */
@Composable
private fun TimedLyrics(
    lines: List<String>,
    currentLine: Int
) {
    val listState = rememberLazyListState()
    var follow by remember { mutableStateOf(true) }
    val density = LocalDensity.current
    // Pushes the singing line down from the top edge of the list to its middle:
    // `scrollToItem` alone would leave it a couple of rows from the top.
    val centreOffsetPx = with(density) { (-140).dp.roundToPx() }

    LaunchedEffect(currentLine, follow) {
        if (follow && currentLine in lines.indices) {
            runCatching {
                listState.animateScrollToItem(currentLine, scrollOffset = centreOffsetPx)
            }
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 240.dp, max = 420.dp)
                .clipToBounds()
                .clickable { follow = !follow }
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                // Half a screen of padding above and below, so the line being
                // sung can sit in the middle with its neighbours both sides.
                contentPadding = PaddingValues(top = 120.dp, bottom = 130.dp)
            ) {
                items(count = lines.size) { index ->
                    val isCurrent = index == currentLine
                    Text(
                        text = lines[index],
                        style = if (isCurrent) MaterialTheme.typography.titleLarge
                        else MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        color = if (isCurrent) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (follow) 0.5f else 0.85f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                    )
                }
            }
        }
        Text(
            text = if (follow) "跟随中 · 点歌词暂停" else "已暂停跟随 · 点歌词继续",
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        )
    }
}

/** The queue window, with the playing entry lit and tappable rows. */
@Composable
private fun QueueBlock(
    state: LyricsQueueUiState,
    onRetry: () -> Unit,
    onPlayIndex: (Int) -> Unit
) {
    if (state.phase != LyricsQueuePhase.READY && state.rows.isEmpty()) {
        PhaseMessage(state = state, onRetry = onRetry)
        return
    }

    val rowsError = state.rowsError
    when {
        state.rowsLoading && state.rows.isEmpty() ->
            LoadingRow(text = stringResource(R.string.queue_loading))

        rowsError != null -> InlineMessage(
            text = rowsError,
            isError = true,
            action = stringResource(R.string.lyrics_retry),
            onAction = onRetry
        )

        state.rows.isEmpty() -> Text(
            text = stringResource(R.string.queue_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 24.dp)
        )

        else -> LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
        ) {
            items(items = state.rows, key = { it.index }) { row ->
                QueueRowItem(
                    row = row,
                    enabled = !state.operationInFlight,
                    onClick = { onPlayIndex(row.index) }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    }
}

@Composable
private fun QueueRowItem(
    row: QueueRow,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val background = if (row.isCurrent) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(background, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (row.isCurrent) FontWeight.Bold else FontWeight.Normal,
                color = if (row.isCurrent) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (row.artist.isNotBlank()) {
                Text(
                    text = row.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (row.durationMs > 0) {
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = formatDuration(row.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Whole-panel states that both tabs show the same way. */
@Composable
private fun PhaseMessage(state: LyricsQueueUiState, onRetry: () -> Unit) {
    when (state.phase) {
        LyricsQueuePhase.LOADING -> LoadingRow(text = stringResource(R.string.lyrics_loading))
        LyricsQueuePhase.UNAVAILABLE -> InlineMessage(
            text = state.statusMessage ?: stringResource(R.string.lyrics_unavailable),
            isError = false,
            action = stringResource(R.string.lyrics_retry),
            onAction = onRetry
        )
        LyricsQueuePhase.ERROR -> InlineMessage(
            text = state.statusMessage ?: stringResource(R.string.lyrics_unavailable),
            isError = true,
            action = stringResource(R.string.lyrics_retry),
            onAction = onRetry
        )
        LyricsQueuePhase.READY -> Box(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun LoadingRow(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** An inline message with an optional retry, in place of a toast that the sheet would cover. */
@Composable
private fun InlineMessage(
    text: String,
    isError: Boolean,
    action: String?,
    onAction: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        if (action != null && onAction != null) {
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

/** `m:ss` for a track length; the queue rows are narrow, so no hours field. */
private fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "$minutes:${seconds.toString().padStart(2, '0')}"
}
