package com.sendspindroid.ui.lyrics

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.sendspindroid.R
import com.sendspindroid.lyrics.LyricsQueuePhase
import com.sendspindroid.lyrics.LyricsQueueUiState
import com.sendspindroid.lyrics.LyricsState
import com.sendspindroid.lyrics.QueueRow

/**
 * Lyrics and queue for the Music Assistant queue that is playing.
 *
 * Laid out like the player this device ships with: artwork and transport on the
 * left, the lyric column on the right, so a glance from across the room lands
 * on either "what is this" or "what is it singing" without moving.
 *
 * The panel owns no state beyond the selected tab and the follow toggle - the
 * polling lives in [com.sendspindroid.lyrics.LyricsQueueViewModel] - and every
 * branch below has a visible resting state, so a slow or unreachable Music
 * Assistant leaves text on screen rather than an empty sheet or a crash.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsQueueSheetContent(
    state: LyricsQueueUiState,
    onRetry: () -> Unit,
    onPlayIndex: (Int) -> Unit,
    onPlayPause: () -> Unit = {},
    onNext: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onToggleFavorite: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var tab by remember { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .padding(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = state.trackTitle.ifBlank { stringResource(R.string.not_playing) },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (state.queueName.isNotBlank()) {
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.lyrics_queue_label, state.queueName),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxSize()) {
            NowPlayingPane(
                state = state,
                onPlayPause = onPlayPause,
                onNext = onNext,
                onPrevious = onPrevious,
                onToggleFavorite = onToggleFavorite
            )

            Spacer(modifier = Modifier.width(28.dp))

            Column(modifier = Modifier.weight(1f)) {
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

                Spacer(modifier = Modifier.height(6.dp))

                // A refused play or favourite is reported above the list, where
                // the thing that was tapped is still in view.
                state.actionError?.let {
                    InlineMessage(text = it, isError = true, action = null, onAction = null)
                }

                when (tab) {
                    0 -> LyricsBlock(state = state, onRetry = onRetry)
                    else -> QueueBlock(state = state, onRetry = onRetry, onPlayIndex = onPlayIndex)
                }
            }
        }
    }
}

/** Artwork, title, progress and transport: everything but the words. */
@Composable
private fun NowPlayingPane(
    state: LyricsQueueUiState,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(340.dp)
            .fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
        // Artwork at the top, transport at the bottom: the middle stays empty
        // rather than the controls floating halfway up a tall screen.
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (state.coverUrl.isNotBlank()) {
                    AsyncImage(
                        model = state.coverUrl,
                        contentDescription = stringResource(R.string.lyrics_cover),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.ic_music_note),
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = state.trackTitle.ifBlank { stringResource(R.string.not_playing) },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            if (state.trackArtist.isNotBlank()) {
                Text(
                    text = state.trackArtist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val frac = if (state.durationMs > 0L)
                (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
            LinearProgressIndicator(
                progress = { frac },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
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

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TransportButton(
                    icon = R.drawable.ic_skip_previous,
                    description = stringResource(R.string.lyrics_prev),
                    onClick = onPrevious
                )
                Spacer(modifier = Modifier.width(10.dp))
                // The play/pause button is the one thing a finger goes to without
                // looking, so it is filled and larger than its neighbours.
                IconButton(
                    onClick = onPlayPause,
                    modifier = Modifier.size(64.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(
                        painter = painterResource(
                            if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play
                        ),
                        contentDescription = stringResource(
                            if (state.isPlaying) R.string.lyrics_pause else R.string.lyrics_play
                        ),
                        modifier = Modifier.size(34.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                TransportButton(
                    icon = R.drawable.ic_skip_next,
                    description = stringResource(R.string.lyrics_next),
                    onClick = onNext
                )
                Spacer(modifier = Modifier.width(10.dp))
                // A plain `clickable` box rather than an IconButton: the icon
                // button at the end of this row swallowed its taps on the device
                // (no ripple, no callback), and the touch target is the same
                // either way.
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .clickable(onClick = onToggleFavorite),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(
                            if (state.isFavorite) R.drawable.ic_favorite
                            else R.drawable.ic_favorite_border
                        ),
                        contentDescription = stringResource(
                            if (state.isFavorite) R.string.lyrics_unfavorite
                            else R.string.lyrics_favorite
                        ),
                        modifier = Modifier.size(28.dp),
                        tint = if (state.isFavorite) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // A little air under the transport, the way the stock player leaves
            // its controls above the edge rather than against it.
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun TransportButton(
    @androidx.annotation.DrawableRes icon: Int,
    description: String,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = description,
            modifier = Modifier.size(28.dp),
            tint = tint
        )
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
            // The list is clipped by its box, so a line on the boundary would be
            // cut through the glyphs. A fade of the surface colour hides the cut
            // the way a player normally does.
            val surface = MaterialTheme.colorScheme.surface
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(28.dp)
                    .background(
                        Brush.verticalGradient(listOf(surface, surface.copy(alpha = 0f)))
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(36.dp)
                    .background(
                        Brush.verticalGradient(listOf(surface.copy(alpha = 0f), surface))
                    )
            )
        }
        Text(
            text = stringResource(
                if (follow) R.string.lyrics_following else R.string.lyrics_follow_paused
            ),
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
