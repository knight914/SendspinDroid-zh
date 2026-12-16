package com.sendspindroid.ui.main

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sendspindroid.R
import com.sendspindroid.ui.main.components.AdmissionNotice
import com.sendspindroid.sendspin.pairing.PairedServers
import com.sendspindroid.sendspin.pairing.PairingCodeFormat
import com.sendspindroid.sendspin.protocol.AdmissionState
import com.sendspindroid.ui.settings.unfinishedMessage
import com.sendspindroid.model.AppConnectionState
import com.sendspindroid.ui.adaptive.AdaptiveDefaults
import com.sendspindroid.ui.adaptive.FormFactor
import com.sendspindroid.ui.adaptive.LocalFormFactor
import com.sendspindroid.ui.adaptive.TvInitialFocus
import com.sendspindroid.ui.adaptive.TvOverscanHorizontal
import com.sendspindroid.ui.adaptive.TvOverscanVertical
import com.sendspindroid.ui.adaptive.overscanSafe
import com.sendspindroid.ui.adaptive.rememberFocusReturn
import com.sendspindroid.ui.adaptive.rememberFocusFallback
import com.sendspindroid.ui.adaptive.tvFocusRing
import com.sendspindroid.ui.main.components.AlbumArtCard
import com.sendspindroid.ui.main.components.ConnectionProgress
import com.sendspindroid.ui.main.components.PlaybackControls
import com.sendspindroid.ui.main.components.ReconnectingBanner
import com.sendspindroid.ui.main.components.TrackProgressBar
import com.sendspindroid.ui.main.components.TvTrackProgressBar
import com.sendspindroid.ui.main.components.VolumeSlider
import com.sendspindroid.ui.preview.AllDevicePreviews
import com.sendspindroid.ui.preview.TabletPreviews
import com.sendspindroid.ui.theme.SendSpinTheme
import com.sendspindroid.ui.tv.LocalTvMenuOpen
import com.sendspindroid.lyrics.LyricsState
import com.sendspindroid.lyrics.LyricsQueueViewModel
import com.sendspindroid.lyrics.LyricsQueueUiState
import com.sendspindroid.lyrics.PlayMode
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.PaddingValues

/**
 * Now Playing screen showing album art, track info, and playback controls.
 * Adapts layout based on form factor and the shape of the space it has:
 * - Taller than wide: Album art at top, controls below
 * - Wider than tall: Album art on left, controls on right
 */
@Composable
fun NowPlayingScreen(
    viewModel: MainActivityViewModel,
    onPreviousClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onSwitchGroupClick: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onMuteToggle: () -> Unit,
    onSeek: (Long) -> Unit,
    onOpenPairingClick: () -> Unit,
    onAllowPairingClick: () -> Unit,
    modifier: Modifier = Modifier,
    // Opens the lyrics and queue sheet. Optional so previews and the TV shell,
    // which has its own menu, do not have to pass it.
    onLyricsClick: () -> Unit = {}
) {
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val metadata by viewModel.metadata.collectAsStateWithLifecycle()
    val groupName by viewModel.groupName.collectAsStateWithLifecycle()
    val artworkSource by viewModel.artworkSource.collectAsStateWithLifecycle()
    val volume by viewModel.volume.collectAsStateWithLifecycle()
    val muted by viewModel.muted.collectAsStateWithLifecycle()
    val reconnectingState by viewModel.reconnectingState.collectAsStateWithLifecycle()
    val playerColors by viewModel.playerColors.collectAsStateWithLifecycle()
    val positionMs by viewModel.positionMs.collectAsStateWithLifecycle()
    val durationMs by viewModel.durationMs.collectAsStateWithLifecycle()
    val positionUpdatedAt by viewModel.positionUpdatedAt.collectAsStateWithLifecycle()
    val playbackSpeed by viewModel.playbackSpeed.collectAsStateWithLifecycle()
    val seekable by viewModel.seekable.collectAsStateWithLifecycle()
    val admissionState by viewModel.admissionState.collectAsStateWithLifecycle()
    val pairingCode by viewModel.pairingCode.collectAsStateWithLifecycle()
    val pairingGestureRequested by viewModel.pairingGestureRequested.collectAsStateWithLifecycle()
    val lastPairingOutcome by PairedServers.lastOutcome.collectAsStateWithLifecycle()

    // The lyric column is part of the main screen now, not of a sheet: the
    // view model polls while this screen is on top and stops when it leaves.
    val lyricsViewModel: LyricsQueueViewModel = viewModel()
    val lyricsState by lyricsViewModel.state.collectAsStateWithLifecycle()
    // After the queue has been handed to another player this screen is that
    // player's remote: the track it is playing comes from Music Assistant, and
    // the buttons below address it instead of this device.
    val remoteMode = lyricsState.remotePlayerId != null
    val shownMetadata = if (remoteMode) {
        metadata.copy(
            title = lyricsState.trackTitle.ifBlank { metadata.title },
            artist = lyricsState.trackArtist.ifBlank { metadata.artist }
        )
    } else {
        metadata
    }
    // The stream may carry no artwork at all (some providers send none), while
    // the Music Assistant queue entry has one; use either, in that order.
    val shownArtwork = when {
        artworkSource != null -> artworkSource
        lyricsState.coverUrl.isNotBlank() -> ArtworkSource.Url(lyricsState.coverUrl)
        else -> null
    }
    val shownPositionMs = if (remoteMode) lyricsState.positionMs else positionMs
    val shownDurationMs = if (remoteMode) lyricsState.durationMs else durationMs
    val shownIsPlaying = if (remoteMode) lyricsState.isPlaying else isPlaying

    LaunchedEffect(Unit) { lyricsViewModel.start() }
    // What the speaker is playing decides which queue the words come from.
    LaunchedEffect(metadata.title) {
        if (metadata.title.isNotBlank()) lyricsViewModel.syncPlayingTitle(metadata.title)
    }
    DisposableEffect(Unit) { onDispose { lyricsViewModel.stop() } }

    // Don't show buffering spinner when paused -- SendSpin's audio stream stops on
    // pause, so Media3 reports STATE_BUFFERING even though the user intentionally paused.
    val isBuffering = playbackState == PlaybackState.BUFFERING && !metadata.isEmpty && isPlaying
    val controlsEnabled = playbackState == PlaybackState.READY || playbackState == PlaybackState.BUFFERING

    // Get server name from connection state
    val serverName = when (val state = connectionState) {
        is AppConnectionState.Connecting -> state.serverName
        is AppConnectionState.Connected -> state.serverName
        is AppConnectionState.Reconnecting -> state.serverName
        else -> ""
    }

    // Show connection loading overlay if connecting
    if (connectionState is AppConnectionState.Connecting) {
        ConnectionProgress(
            serverName = serverName,
            modifier = modifier
        )
        return
    }

    // A connection with no roles has nothing for the transport controls to
    // act on, so replace them with what the operator has to do instead. Only
    // while actually connected: the reconnect and error states have their own
    // messaging, and a stale notice on top of those would contradict them.
    //
    // A pairing code or the Allow pairing prompt replaces them too, with
    // roles live. "Pairing can run alongside playback": a pairing
    // server/activate "does not by itself affect active_roles", so a player
    // with roles keeps them, and stays READY, all through the attempt. The
    // code goes out on the display, and "the display showing artwork" is an
    // output the client "suspends ... locally for the duration of the
    // attempt" (pairing.md, Entering and leaving pairing). The audio plays
    // on: only the display is advertised as an out-channel. Now Playing
    // returns whenever both are clear: at the attempt's end, and for the
    // round trip from the Allow pairing tap, which clears the prompt, to the
    // code.
    val pairingPrompt = pairingCode != null || pairingGestureRequested
    if (connectionState is AppConnectionState.Connected &&
        (admissionState != AdmissionState.READY || pairingPrompt)
    ) {
        AdmissionNotice(
            // READY gets here only with a prompt, which is PAIRING's to show
            state = if (admissionState == AdmissionState.READY) AdmissionState.PAIRING else admissionState,
            serverName = serverName,
            pairingCode = pairingCode?.code,
            pairingCodeFormat = pairingCode?.format ?: PairingCodeFormat.DIGITS,
            gestureRequested = pairingGestureRequested,
            onOpenPairingClick = onOpenPairingClick,
            onAllowPairingClick = onAllowPairingClick,
            lastFailure = lastPairingOutcome?.unfinishedMessage(LocalContext.current.resources),
            modifier = modifier
        )
        return
    }

    // Determine accent color from player colors
    val accentColor = playerColors?.let { Color(it.accentColor) }

    val configuration = LocalConfiguration.current
    val formFactor = LocalFormFactor.current

    // A line of its own, so only where there is the height for it
    val albumArtist = albumArtistToShow(metadata)
        ?.takeIf { showsAlbumArtist(formFactor, configuration.screenHeightDp) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // Goes by the space this screen has, not the device's orientation: a
        // floating or split window can be any shape.
        val isLandscape = maxWidth > maxHeight
        val compactHeight = maxHeight < COMPACT_HEIGHT
        val controlsFormFactor = controlsFormFactor(formFactor, compactHeight)
        when {
            // Head unit: portrait layout with large touch targets
            formFactor == FormFactor.HEADUNIT -> {
                NowPlayingHeadUnit(
                    metadata = metadata,
                    groupName = groupName,
                    artworkSource = artworkSource,
                    isBuffering = isBuffering,
                    isPlaying = isPlaying,
                    controlsEnabled = controlsEnabled,
                    accentColor = accentColor,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    positionUpdatedAt = positionUpdatedAt,
                    playbackSpeed = playbackSpeed,
                    onPreviousClick = onPreviousClick,
                    onPlayPauseClick = onPlayPauseClick,
                    onNextClick = onNextClick,
                    onSwitchGroupClick = onSwitchGroupClick
                )
            }
            // TV: cinematic layout
            formFactor == FormFactor.TV -> {
                NowPlayingTv(
                    metadata = metadata,
                    albumArtist = albumArtist,
                    groupName = groupName,
                    artworkSource = artworkSource,
                    isBuffering = isBuffering,
                    isPlaying = isPlaying,
                    controlsEnabled = controlsEnabled,
                    accentColor = accentColor,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    positionUpdatedAt = positionUpdatedAt,
                    playbackSpeed = playbackSpeed,
                    onPreviousClick = onPreviousClick,
                    onPlayPauseClick = onPlayPauseClick,
                    onNextClick = onNextClick,
                    onSwitchGroupClick = onSwitchGroupClick,
                    seekable = seekable && controlsEnabled,
                    onSeek = onSeek
                )
            }
            isLandscape -> {
                NowPlayingLandscape(
                    onLyricsClick = onLyricsClick,
                    lyricsState = lyricsState,
                    onToggleFavorite = lyricsViewModel::toggleFavorite,
                    onPlayIndex = lyricsViewModel::playIndex,
                    onCyclePlayMode = lyricsViewModel::cyclePlayMode,
                    onOpenPlayerPicker = lyricsViewModel::openPlayerPicker,
                    remotePlayerName = lyricsState.remotePlayerName,
                    onReclaim = lyricsViewModel::reclaimToThisDevice,
                    metadata = shownMetadata,
                    albumArtist = albumArtist,
                    groupName = if (remoteMode) "" else groupName,
                    artworkSource = shownArtwork,
                    isBuffering = isBuffering && !remoteMode,
                    isPlaying = shownIsPlaying,
                    controlsEnabled = controlsEnabled || remoteMode,
                    volume = volume,
                    accentColor = accentColor,
                    positionMs = shownPositionMs,
                    durationMs = shownDurationMs,
                    positionUpdatedAt = positionUpdatedAt,
                    playbackSpeed = playbackSpeed,
                    // In remote mode the transport goes to the other player.
                    onPreviousClick = {
                        if (remoteMode) lyricsViewModel.skipPrevious() else onPreviousClick()
                    },
                    onPlayPauseClick = {
                        if (remoteMode) lyricsViewModel.togglePlayPause() else onPlayPauseClick()
                    },
                    onNextClick = {
                        if (remoteMode) lyricsViewModel.skipNext() else onNextClick()
                    },
                    onSwitchGroupClick = onSwitchGroupClick,
                    onVolumeChange = onVolumeChange,
                    muted = muted,
                    onMuteToggle = onMuteToggle,
                    seekable = remoteMode || (seekable && controlsEnabled),
                    onSeek = { position ->
                        if (remoteMode) lyricsViewModel.seekTo(position) else onSeek(position)
                    },
                    controlsFormFactor = controlsFormFactor,
                    compactHeight = compactHeight
                )
            }
            else -> {
                NowPlayingPortrait(
                    onLyricsClick = onLyricsClick,
                    metadata = metadata,
                    albumArtist = albumArtist,
                    groupName = groupName,
                    artworkSource = artworkSource,
                    isBuffering = isBuffering,
                    isPlaying = isPlaying,
                    controlsEnabled = controlsEnabled,
                    volume = volume,
                    accentColor = accentColor,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    positionUpdatedAt = positionUpdatedAt,
                    playbackSpeed = playbackSpeed,
                    onPreviousClick = onPreviousClick,
                    onPlayPauseClick = onPlayPauseClick,
                    onNextClick = onNextClick,
                    onSwitchGroupClick = onSwitchGroupClick,
                    onVolumeChange = onVolumeChange,
                    muted = muted,
                    onMuteToggle = onMuteToggle,
                    seekable = seekable && controlsEnabled,
                    onSeek = onSeek,
                    controlsFormFactor = controlsFormFactor
                )
            }
        }

        // Which player to hand the queue to. A list beats guessing: the tap used
        // to send the music to whichever player came back first.
        if (lyricsState.playerPickerOpen) {
            // Two different intentions, two different modes: "play it over
            // there" leaves this device silent, "play it there too" keeps both
            // going. Mixing them behind one ambiguous list is what made the
            // first version of this dialog hard to use.
            var pickerMode by remember { mutableStateOf(0) }

            AlertDialog(
                onDismissRequest = lyricsViewModel::dismissPlayerPicker,
                // The dialog's own theme is the app's light scheme even while
                // the screen is dark, so the colours are given outright rather
                // than borrowed from the theme.
                containerColor = Color(0xFF23282A),
                titleContentColor = Color(0xFFF2F5F4),
                textContentColor = Color(0xFFB9C2BE),
                title = {
                    Text(if (pickerMode == 0) "把音乐转到…" else "和哪台一起响…", fontSize = 22.sp)
                },
                text = {
                    Column {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                onClick = { pickerMode = 0 },
                                selected = pickerMode == 0
                            ) { Text("转到这台", fontSize = 15.sp) }
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                onClick = { pickerMode = 1 },
                                selected = pickerMode == 1
                            ) { Text("并组同响", fontSize = 15.sp) }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = if (pickerMode == 0) "音乐只在这台响，当前设备停"
                            else "两台同时响，音量各自独立",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        if (lyricsState.players.isEmpty()) {
                            Text("没有其它可用的播放器", fontSize = 18.sp)
                        }
                        lyricsState.players.forEach { player ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (pickerMode == 0) lyricsViewModel.transferTo(player.id)
                                        else lyricsViewModel.groupWith(player.id)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = player.name,
                                    fontSize = 20.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = if (pickerMode == 0) "转过去 ›" else "＋ 加入",
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = lyricsViewModel::dismissPlayerPicker) {
                        Text("关闭")
                    }
                },
                dismissButton = if (pickerMode == 1) {
                    {
                        TextButton(onClick = lyricsViewModel::ungroupCurrent) {
                            Text("解散当前组", fontSize = 15.sp)
                        }
                    }
                } else null
            )
        }

        // Reconnecting banner overlay at top
        reconnectingState?.let { state ->
            ReconnectingBanner(
                state = state,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .then(
                        // Inside the part of the picture every TV shows
                        if (formFactor == FormFactor.TV) {
                            Modifier.padding(
                                start = TvOverscanHorizontal,
                                top = TvOverscanVertical,
                                end = TvOverscanHorizontal
                            )
                        } else {
                            Modifier.padding(16.dp)
                        }
                    )
            )
        }
    }
}

/**
 * Portrait layout: Album art at top, controls below. The art gives up height
 * first, so the controls stay on screen; once it has none left to give, the
 * screen scrolls.
 */
@Composable
private fun NowPlayingPortrait(
    metadata: TrackMetadata,
    albumArtist: String? = null,
    groupName: String,
    artworkSource: ArtworkSource?,
    isBuffering: Boolean,
    isPlaying: Boolean,
    controlsEnabled: Boolean,
    volume: Float,
    accentColor: Color?,
    positionMs: Long,
    durationMs: Long,
    positionUpdatedAt: Long = 0L,
    playbackSpeed: Int = 1000,
    onPreviousClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onSwitchGroupClick: () -> Unit,
    onLyricsClick: () -> Unit = {},
    onVolumeChange: (Float) -> Unit,
    muted: Boolean = false,
    onMuteToggle: () -> Unit = {},
    seekable: Boolean = false,
    onSeek: (Long) -> Unit = {},
    controlsFormFactor: FormFactor = LocalFormFactor.current,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // At least the screen's height, so the art's weight has that height to
        // share out even though a scrolling column has no maximum.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            // Album Art: the height the rest leaves, up to 70% of the width
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth(0.7f),
                contentAlignment = Alignment.Center
            ) {
                AlbumArtCard(
                    artworkSource = artworkSource,
                    isBuffering = isBuffering
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Track Title
            Text(
                text = metadata.title.ifEmpty { stringResource(R.string.not_playing) },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                letterSpacing = (-0.02).sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )

            Spacer(modifier = Modifier.height(4.dp))

            // Artist / Album
            val metadataText = buildMetadataString(metadata.artist, metadata.album, metadata.year)
            if (metadataText.isNotEmpty()) {
                Text(
                    text = metadataText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite }
                )
            }

            // Album Artist
            if (albumArtist != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.album_artist_label, albumArtist),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Group Name
            if (groupName.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.group_label, groupName),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Track Progress + Speed Control
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                TrackProgressBar(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    playbackSpeed = playbackSpeed,
                    accentColor = accentColor,
                    positionUpdatedAt = positionUpdatedAt,
                    seekable = seekable,
                    onSeek = onSeek
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Playback Controls
            PlaybackControls(
                isPlaying = isPlaying,
                isEnabled = controlsEnabled,
                onPreviousClick = onPreviousClick,
                onPlayPauseClick = onPlayPauseClick,
                onNextClick = onNextClick,
                showSecondaryRow = true,
                isSwitchGroupEnabled = controlsEnabled,
                onSwitchGroupClick = onSwitchGroupClick,
                showLyricsButton = true,
                onLyricsClick = onLyricsClick,
                playButtonSize = AdaptiveDefaults.playButtonSize(controlsFormFactor),
                controlButtonSize = AdaptiveDefaults.controlButtonSize(controlsFormFactor)
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Volume Slider
            VolumeSlider(
                muted = muted,
                onMuteToggle = onMuteToggle,
                volume = volume,
                onVolumeChange = onVolumeChange,
                enabled = controlsEnabled,
                accentColor = accentColor
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

/**
 * Landscape layout: Album art on left, controls on right.
 */
@Composable
private fun NowPlayingLandscape(
    metadata: TrackMetadata,
    albumArtist: String? = null,
    groupName: String,
    artworkSource: ArtworkSource?,
    isBuffering: Boolean,
    isPlaying: Boolean,
    controlsEnabled: Boolean,
    volume: Float,
    accentColor: Color?,
    positionMs: Long,
    durationMs: Long,
    positionUpdatedAt: Long = 0L,
    playbackSpeed: Int = 1000,
    onPreviousClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onSwitchGroupClick: () -> Unit,
    onLyricsClick: () -> Unit = {},
    onVolumeChange: (Float) -> Unit,
    muted: Boolean = false,
    onMuteToggle: () -> Unit = {},
    seekable: Boolean = false,
    onSeek: (Long) -> Unit = {},
    controlsFormFactor: FormFactor = LocalFormFactor.current,
    compactHeight: Boolean = false,
    lyricsState: LyricsQueueUiState? = null,
    onToggleFavorite: () -> Unit = {},
    onPlayIndex: (Int) -> Unit = {},
    onCyclePlayMode: () -> Unit = {},
    onOpenPlayerPicker: () -> Unit = {},
    remotePlayerName: String = "",
    onReclaim: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // The player on this device tints the whole screen with the artwork's colour,
    // strongest at the top. The same wash here keeps the two halves from
    // reading as separate panels.
    val wash = accentColor ?: MaterialTheme.colorScheme.primary
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to wash.copy(alpha = 0.45f),
                    0.45f to wash.copy(alpha = 0.18f),
                    1f to Color.Transparent
                )
            )
            .padding(horizontal = 24.dp, vertical = if (compactHeight) 12.dp else 16.dp)
    ) {
        val width = maxWidth

        Row(modifier = Modifier.fillMaxSize()) {
            // Left: artwork, then what it is, then the transport - the stack the
            // player on this device draws, with nothing else competing for the
            // eye between them.
            Column(
                modifier = Modifier
                    .weight(0.44f)
                    .fillMaxHeight()
                    // Measured off the player this imitates: artwork starts a
                    // fifth of the way down, the transport stops short of the
                    // bottom edge rather than sitting on it.
                    .padding(top = 86.dp, bottom = 34.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AlbumArtCard(
                        artworkSource = artworkSource,
                        isBuffering = isBuffering,
                        modifier = Modifier.width(minOf(360.dp, width * 0.38f)),
                        maxWidth = minOf(360.dp, width * 0.38f)
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = metadata.title.ifEmpty { stringResource(R.string.not_playing) },
                        fontSize = 34.sp,
                        lineHeight = 44.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Polite }
                    )

                    if (metadata.artist.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = metadata.artist,
                            fontSize = 21.sp,
                            lineHeight = 28.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Volume for this device. It was dropped when matching the
                    // reference layout, which has no slider - but a speaker with
                    // no volume control is not usable from here.
                    VolumeSlider(
                        muted = muted,
                        onMuteToggle = onMuteToggle,
                        volume = volume,
                        onVolumeChange = onVolumeChange,
                        enabled = controlsEnabled,
                        accentColor = accentColor
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }

                // Bare icons, at the foot of the column: the transport the
                // device's own player shows under the artwork. Discs behind them
                // would read as buttons rather than as playback.
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onPreviousClick,
                        enabled = controlsEnabled,
                        modifier = Modifier.size(88.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_skip_previous_round),
                            contentDescription = stringResource(R.string.accessibility_previous_button),
                            modifier = Modifier.size(54.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(22.dp))
                    IconButton(
                        onClick = onPlayPauseClick,
                        enabled = controlsEnabled,
                        modifier = Modifier.size(112.dp)
                    ) {
                        Icon(
                            painter = painterResource(
                                if (isPlaying) R.drawable.ic_pause_round else R.drawable.ic_play_round
                            ),
                            contentDescription = stringResource(
                                if (isPlaying) R.string.accessibility_pause_button
                                else R.string.accessibility_play_button
                            ),
                            modifier = Modifier.size(74.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(22.dp))
                    IconButton(
                        onClick = onNextClick,
                        enabled = controlsEnabled,
                        modifier = Modifier.size(88.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_skip_next_round),
                            contentDescription = stringResource(R.string.accessibility_next_button),
                            modifier = Modifier.size(54.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(56.dp))

            // Right: the words, the position of the track, and the secondary
            // actions in one row under them.
            // The right half holds one of two views, switched by the list icon in
            // the row below: the words, or the queue that produced them. Same
            // column, same width - no sheet covering the artwork.
            var showQueue by remember { mutableStateOf(false) }

            Column(
                modifier = Modifier
                    .weight(0.56f)
                    .fillMaxHeight()
                    // The words keep a wide margin on the right: on the device
                    // the column stops well short of the edge, which is what
                    // keeps the block from looking stretched.
                    .padding(top = 64.dp, end = 160.dp, bottom = 34.dp)
            ) {
                // Say plainly when this screen is driving another player, and
                // give a way back: otherwise the buttons look broken because
                // nothing happens on this device.
                if (remotePlayerName.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "遥控中：$remotePlayerName",
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "收回本机",
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable(onClick = onReclaim)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                // "Title - Artist", the line above the words on this device.
                val notPlaying = stringResource(R.string.not_playing)
                val titleLine = metadata.title.ifEmpty { notPlaying } +
                    if (metadata.artist.isNotEmpty()) " - ${metadata.artist}" else ""
                Text(
                    text = titleLine,
                    fontSize = 21.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(58.dp))

                if (showQueue && lyricsState != null) {
                    InlineQueue(
                        state = lyricsState,
                        onPlayIndex = onPlayIndex,
                        modifier = Modifier.weight(1f)
                    )
                } else if (lyricsState != null) {
                    InlineLyrics(
                        state = lyricsState,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                Spacer(modifier = Modifier.height(14.dp))

                ThinProgress(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    accentColor = accentColor,
                    enabled = seekable,
                    onSeek = onSeek
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { showQueue = !showQueue },
                        modifier = Modifier.size(76.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.List,
                            contentDescription = stringResource(R.string.lyrics_button),
                            modifier = Modifier.size(40.dp),
                            tint = if (showQueue) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    // Repeat / shuffle: one button that steps through the three
                    // ways a queue continues, labelled so the state is readable
                    // without decoding the icon.
                    val mode = lyricsState?.playMode ?: PlayMode.SEQUENCE
                    val modeIcon = when (mode) {
                        PlayMode.SHUFFLE -> R.drawable.ic_shuffle
                        PlayMode.REPEAT_ONE -> R.drawable.ic_repeat_one
                        else -> R.drawable.ic_swap_horiz
                    }
                    val modeLabel = when (mode) {
                        PlayMode.SHUFFLE -> "随机"
                        PlayMode.REPEAT_ONE -> "单曲"
                        else -> "顺序"
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onCyclePlayMode)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            painter = painterResource(modeIcon),
                            contentDescription = modeLabel,
                            modifier = Modifier.size(36.dp),
                            tint = if (mode == PlayMode.SEQUENCE) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = modeLabel,
                            fontSize = 12.sp,
                            color = if (mode == PlayMode.SEQUENCE) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.primary
                        )
                    }

                    // Hands the queue to the next player Music Assistant can
                    // reach; the App's own group command never leaves this device.
                    IconButton(
                        onClick = onOpenPlayerPicker,
                        enabled = controlsEnabled,
                        modifier = Modifier.size(76.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_speaker_group),
                            contentDescription = stringResource(R.string.accessibility_switch_group_button),
                            modifier = Modifier.size(40.dp)
                        )
                    }
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.size(76.dp)
                    ) {
                        Icon(
                            painter = painterResource(
                                if (lyricsState?.isFavorite == true) R.drawable.ic_favorite
                                else R.drawable.ic_favorite_border
                            ),
                            contentDescription = stringResource(R.string.lyrics_favorite),
                            modifier = Modifier.size(40.dp),
                            tint = if (lyricsState?.isFavorite == true) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/**
 * A hairline progress bar with a dot where the track is.
 *
 * The player on this device draws the position as one line under the words
 * rather than as a bar with a time either side, so this is the only part of the
 * old progress row that survives here. Tapping it seeks when the stream allows.
 */
@Composable
private fun ThinProgress(
    positionMs: Long,
    durationMs: Long,
    accentColor: Color?,
    enabled: Boolean,
    onSeek: (Long) -> Unit
) {
    val frac = if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val track = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
    val fill = accentColor ?: MaterialTheme.colorScheme.primary

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(20.dp)
            .pointerInput(enabled, durationMs) {
                if (!enabled || durationMs <= 0L) return@pointerInput
                detectTapGestures { offset ->
                    val ratio = (offset.x / size.width).coerceIn(0f, 1f)
                    onSeek((ratio * durationMs).toLong())
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val width = maxWidth
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(track, RoundedCornerShape(1.dp))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(frac)
                .height(2.dp)
                .background(fill, RoundedCornerShape(1.dp))
        )
        Box(
            modifier = Modifier
                .offset(x = (width * frac) - 4.dp)
                .size(8.dp)
                .background(fill, CircleShape)
        )
    }
}

/**
 * The queue, in place of the words.
 *
 * Same column, same width as the lyrics: tapping the list icon swaps one for the
 * other rather than covering the artwork with a sheet. Tapping a row asks Music
 * Assistant to play that entry.
 */
@Composable
private fun InlineQueue(
    state: LyricsQueueUiState,
    onPlayIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (state.rows.isEmpty()) {
        Text(
            text = if (state.rowsLoading) stringResource(R.string.queue_loading)
            else "队列是空的 · 去 Music Assistant 里选几首歌",
            fontSize = 22.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier
        )
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        contentPadding = PaddingValues(bottom = 12.dp)
    ) {
        items(items = state.rows, key = { it.index }) { row ->
            val current = row.isCurrent
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (current) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        else Color.Transparent,
                        RoundedCornerShape(8.dp)
                    )
                    .clickable(enabled = !state.operationInFlight) { onPlayIndex(row.index) }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Artwork first: a queue is recognised by its covers before its
                // titles, and the list is how a listener picks what plays next.
                AsyncImage(
                    model = row.coverUrl.ifBlank { null },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = row.title,
                        fontSize = 22.sp,
                        fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                        color = if (current) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (row.artist.isNotBlank()) {
                        Text(
                            text = row.artist,
                            fontSize = 17.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (row.durationMs > 0) {
                    Text(
                        text = queueTime(row.durationMs),
                        fontSize = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** `m:ss`, for the queue rows. */
private fun queueTime(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(total / 60L, total % 60L)
}

/**
 * The lyric column for the now-playing screen.
 *
 * Left aligned and scrolled so the line being sung sits in the middle, with the
 * neighbouring lines dimmed: the same shape as the panel, minus the sheet.
 */
@Composable
private fun InlineLyrics(
    state: LyricsQueueUiState,
    modifier: Modifier = Modifier
) {
    // Reading the whole state here would re-run this column on every poll (every
    // position tick); the lyrics and the current line are what actually change.
    val lines = remember(state.lyrics) { state.lyrics.lines.map { it.text } }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val centreOffsetPx = with(density) { (-120).dp.roundToPx() }

    LaunchedEffect(state.currentLine) {
        if (state.currentLine in lines.indices) {
            runCatching { listState.scrollToItem(state.currentLine, scrollOffset = centreOffsetPx) }
        }
    }

    Box(modifier = modifier.fillMaxWidth().clipToBounds()) {
        when {
            state.phase == com.sendspindroid.lyrics.LyricsQueuePhase.ERROR ||
                state.lyricsState == LyricsState.ERROR -> Text(
                text = state.lyricsError
                    ?: state.statusMessage
                    ?: stringResource(R.string.lyrics_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            state.lyricsState == LyricsState.LOADING -> Text(
                text = stringResource(R.string.lyrics_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            lines.isEmpty() -> Text(
                text = if (state.lyrics.plain.isNotBlank()) state.lyrics.plain
                else stringResource(R.string.lyrics_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(28.dp),
                contentPadding = PaddingValues(top = 90.dp, bottom = 80.dp)
            ) {
                items(count = lines.size, key = { it }) { index ->
                    val isCurrent = index == state.currentLine
                    Text(
                        text = lines[index],
                        fontSize = if (isCurrent) 33.sp else 27.sp,
                        lineHeight = if (isCurrent) 46.sp else 38.sp,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                        // White when sung, like the player: the artwork's wash
                        // behind it already carries the colour.
                        color = if (isCurrent) MaterialTheme.colorScheme.onBackground
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

/**
 * TV cinematic layout: Large album art left, metadata + controls right.
 * No volume slider (TV remote handles volume). Visual progress bar, which
 * Left and Right step through when [seekable].
 * D-pad focus management with focus rings on all interactive elements.
 */
@Composable
private fun NowPlayingTv(
    metadata: TrackMetadata,
    albumArtist: String? = null,
    groupName: String,
    artworkSource: ArtworkSource?,
    isBuffering: Boolean,
    isPlaying: Boolean,
    controlsEnabled: Boolean,
    accentColor: Color?,
    positionMs: Long,
    durationMs: Long,
    positionUpdatedAt: Long = 0L,
    playbackSpeed: Int = 1000,
    onPreviousClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onSwitchGroupClick: () -> Unit,
    seekable: Boolean = false,
    onSeek: (Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val formFactor = LocalFormFactor.current
    val playFocusRequester = remember { FocusRequester() }

    // Auto-focus Play button on first composition, or when the controls are
    // enabled: just connected, the player has no state yet. Not while the
    // user has the side menu open.
    TvInitialFocus(playFocusRequester, canFocus = controlsEnabled && !LocalTvMenuOpen.current)

    Row(
        modifier = modifier
            .fillMaxSize()
            .overscanSafe(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Main content area
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Album Art
            AlbumArtCard(
                artworkSource = artworkSource,
                isBuffering = isBuffering,
                maxWidth = AdaptiveDefaults.albumArtMaxSize(formFactor),
                modifier = Modifier.fillMaxHeight(),
                focusFallback = playFocusRequester
            )

            Spacer(modifier = Modifier.width(32.dp))

            // Right: Metadata + Controls
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    // The controls are disabled while nothing plays, and lose focus
                    .then(rememberFocusReturn(controlsEnabled, playFocusRequester)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Track Title. The line height has to grow with the size, or
                // the two lines of a long title overlap.
                val titleSize = AdaptiveDefaults.titleTextSize(formFactor)
                Text(
                    text = metadata.title.ifEmpty { stringResource(R.string.not_playing) },
                    fontSize = titleSize,
                    lineHeight = titleSize * 1.2f,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    letterSpacing = (-0.02).sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite }
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Artist / Album
                val metadataText = buildMetadataString(metadata.artist, metadata.album, metadata.year)
                if (metadataText.isNotEmpty()) {
                    Text(
                        text = metadataText,
                        fontSize = AdaptiveDefaults.bodyTextSize(formFactor),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Album Artist
                if (albumArtist != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.album_artist_label, albumArtist),
                        fontSize = AdaptiveDefaults.captionTextSize(formFactor),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Group Name
                if (groupName.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.group_label, groupName),
                        fontSize = AdaptiveDefaults.captionTextSize(formFactor),
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                // TV Progress Bar (visual bar + timestamps)
                TvTrackProgressBar(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    playbackSpeed = playbackSpeed,
                    accentColor = accentColor,
                    positionUpdatedAt = positionUpdatedAt,
                    seekable = seekable,
                    onSeek = onSeek,
                    modifier = rememberFocusFallback(
                        canFocus = seekable && durationMs > 0,
                        fallback = playFocusRequester
                    )
                )

                Spacer(modifier = Modifier.height(24.dp))

                // Transport Controls (TV-sized)
                PlaybackControls(
                    isPlaying = isPlaying,
                    isEnabled = controlsEnabled,
                    onPreviousClick = onPreviousClick,
                    onPlayPauseClick = onPlayPauseClick,
                    onNextClick = onNextClick,
                    showSecondaryRow = false,
                    playButtonSize = AdaptiveDefaults.playButtonSize(formFactor),
                    controlButtonSize = AdaptiveDefaults.controlButtonSize(formFactor),
                    buttonGap = 24.dp,
                    playFocusRequester = playFocusRequester,
                    isSwitchGroupEnabled = controlsEnabled,
                    onSwitchGroupClick = onSwitchGroupClick
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Secondary Controls Row: Switch Group
                val secondarySize = AdaptiveDefaults.secondaryButtonSize(formFactor)
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Switch Group
                    FilledTonalIconButton(
                        onClick = onSwitchGroupClick,
                        enabled = controlsEnabled,
                        modifier = Modifier
                            .size(secondarySize)
                            .tvFocusRing(shape = CircleShape)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_swap_horiz),
                            contentDescription = stringResource(R.string.accessibility_switch_group_button),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Builds the metadata string from artist, album and year: the artist and the
 * album with a bullet between them, and the year after the album as " (1975)",
 * or as a segment of its own without an album. An empty part is left out, so
 * without a year the line is just artist and album.
 *
 * The year is "`year?`: integer - release year in YYYY format"
 * (roles/metadata/v1.md, Server -> Client: server/state metadata object).
 * aiosendspin accepts 0, which is no year, so 0 or less is left out.
 */
internal fun buildMetadataString(artist: String, album: String, year: Int?): String {
    val shownYear = year?.takeIf { it > 0 }
    return buildString {
        if (artist.isNotEmpty()) append(artist)
        if (album.isNotEmpty()) {
            if (isNotEmpty()) append(" \u2022 ") // bullet separator
            append(album)
            if (shownYear != null) append(" ($shownYear)")
        } else if (shownYear != null) {
            if (isNotEmpty()) append(" \u2022 ")
            append(shownYear)
        }
    }
}

/**
 * The album artist to show under the artist and album, or null. It is left
 * out when it is the track artist, case and surrounding space ignored: the
 * Media3 feed reports the track artist as the album artist when the server
 * sends none.
 */
internal fun albumArtistToShow(metadata: TrackMetadata): String? =
    metadata.albumArtist?.trim()
        ?.takeIf { it.isNotEmpty() && !it.equals(metadata.artist.trim(), ignoreCase = true) }

/**
 * Whether Now Playing has the height for the album-artist line: on a TV, and
 * on a tablet at least 600dp tall. [FormFactor] goes by width, so a phone on
 * its side reads as a tablet, but is too short for another line.
 */
internal fun showsAlbumArtist(formFactor: FormFactor, screenHeightDp: Int): Boolean =
    formFactor == FormFactor.TV ||
        ((formFactor == FormFactor.TABLET_7 || formFactor == FormFactor.TABLET_10) && screenHeightDp >= 600)

/**
 * The form factor to size the transport controls for. [FormFactor] goes by
 * width, so a phone on its side or a short floating window reads as a tablet;
 * when Now Playing is [compactHeight] (under [COMPACT_HEIGHT]) it gets the
 * phone's buttons, which leave room for the rest of the screen.
 */
internal fun controlsFormFactor(formFactor: FormFactor, compactHeight: Boolean): FormFactor =
    if ((formFactor == FormFactor.TABLET_7 || formFactor == FormFactor.TABLET_10) && compactHeight) {
        FormFactor.PHONE
    } else {
        formFactor
    }

private val COMPACT_HEIGHT = 480.dp

// ============================================================================
// Previews
// ============================================================================

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun NowPlayingPortraitPreview() {
    SendSpinTheme {
        NowPlayingPortrait(
            metadata = TrackMetadata(
                title = "Bohemian Rhapsody",
                artist = "Queen",
                album = "A Night at the Opera"
            ),
            groupName = "Living Room",
            artworkSource = null,
            isBuffering = false,
            isPlaying = true,
            controlsEnabled = true,
            volume = 0.75f,
            accentColor = null,
            positionMs = 45000,
            durationMs = 354000,
            onPreviousClick = {},
            onPlayPauseClick = {},
            onNextClick = {},
            onSwitchGroupClick = {},
            onVolumeChange = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 640, heightDp = 360)
@Composable
private fun NowPlayingLandscapePreview() {
    SendSpinTheme {
        NowPlayingLandscape(
            metadata = TrackMetadata(
                title = "Stairway to Heaven",
                artist = "Led Zeppelin",
                album = "Led Zeppelin IV"
            ),
            groupName = "",
            artworkSource = null,
            isBuffering = false,
            isPlaying = false,
            controlsEnabled = true,
            volume = 0.5f,
            accentColor = null,
            positionMs = 120000,
            durationMs = 482000,
            onPreviousClick = {},
            onPlayPauseClick = {},
            onNextClick = {},
            onSwitchGroupClick = {},
            onVolumeChange = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun NowPlayingBufferingPreview() {
    SendSpinTheme {
        NowPlayingPortrait(
            metadata = TrackMetadata.EMPTY,
            groupName = "",
            artworkSource = null,
            isBuffering = true,
            isPlaying = false,
            controlsEnabled = false,
            volume = 0.75f,
            accentColor = null,
            positionMs = 0,
            durationMs = 0,
            onPreviousClick = {},
            onPlayPauseClick = {},
            onNextClick = {},
            onSwitchGroupClick = {},
            onVolumeChange = {}
        )
    }
}

// -- Multi-Device Previews --

private val previewMetadata = TrackMetadata(
    title = "Bohemian Rhapsody",
    artist = "Queen",
    album = "A Night at the Opera"
)

@AllDevicePreviews
@Composable
private fun NowPlayingAllDevicesPortraitPreview() {
    SendSpinTheme {
        NowPlayingPortrait(
            metadata = previewMetadata,
            groupName = "Living Room",
            artworkSource = null,
            isBuffering = false,
            isPlaying = true,
            controlsEnabled = true,
            volume = 0.75f,
            accentColor = null,
            positionMs = 45000,
            durationMs = 354000,
            onPreviousClick = {},
            onPlayPauseClick = {},
            onNextClick = {},
            onSwitchGroupClick = {},
            onVolumeChange = {}
        )
    }
}

@AllDevicePreviews
@Composable
private fun NowPlayingAllDevicesLandscapePreview() {
    SendSpinTheme {
        NowPlayingLandscape(
            metadata = previewMetadata,
            groupName = "Living Room",
            artworkSource = null,
            isBuffering = false,
            isPlaying = true,
            controlsEnabled = true,
            volume = 0.75f,
            accentColor = null,
            positionMs = 45000,
            durationMs = 354000,
            onPreviousClick = {},
            onPlayPauseClick = {},
            onNextClick = {},
            onSwitchGroupClick = {},
            onVolumeChange = {}
        )
    }
}
