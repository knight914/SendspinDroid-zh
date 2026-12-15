package com.sendspindroid.lyrics

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.sendspindroid.R
import com.sendspindroid.ui.adaptive.ProvideTvFormFactor
import com.sendspindroid.ui.lyrics.LyricsQueueSheetContent
import com.sendspindroid.ui.theme.SendSpinTheme

/**
 * Lyrics and queue for the Music Assistant queue that is playing.
 *
 * A BottomSheetDialogFragment like [com.sendspindroid.StatsBottomSheet], so it
 * opens over Now Playing without leaving it and the drag handle and Back both
 * dismiss it. The polling is the ViewModel's, and its lifetime is this
 * fragment's visible one: [onStart] starts it and [onStop] / [onDestroyView]
 * stop it, so a dismissed panel makes no requests.
 *
 * ## Usage
 * ```kotlin
 * LyricsQueueBottomSheet().show(supportFragmentManager, "lyrics")
 * ```
 */
class LyricsQueueBottomSheet : BottomSheetDialogFragment() {

    private val viewModel: LyricsQueueViewModel by viewModels()

    override fun getTheme(): Int = R.style.Theme_SendSpinDroid_BottomSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val state by viewModel.state.collectAsStateWithLifecycle()

                SendSpinTheme {
                    ProvideTvFormFactor {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ) {
                            LyricsQueueSheetContent(
                                state = state,
                                onRetry = viewModel::retry,
                                onPlayIndex = viewModel::playIndex
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Open at full height: the lyric column and the queue both scroll, and
        // a half-expanded sheet leaves a strip a few rows tall.
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
            // BottomSheetBehavior caps a sheet at 640dp by default, which on a
            // wide screen leaves a phone-sized column in the middle. A lyric
            // panel wants the full width.
            maxWidth = ViewGroup.LayoutParams.MATCH_PARENT
        }
        // A BottomSheetDialog caps its width on a large screen; the lyric column
        // wants the whole width so the singing line is centred on the device,
        // not in a phone-sized column in the middle of it.
        dialog?.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        viewModel.start()
    }

    override fun onStop() {
        // Closing the panel is what stops the 2 s poll.
        viewModel.stop()
        super.onStop()
    }

    override fun onDestroyView() {
        viewModel.stop()
        super.onDestroyView()
    }
}
