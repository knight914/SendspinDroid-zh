package com.sendspindroid.lyrics

/**
 * One line of a timed (LRC) lyric, in playback order.
 *
 * @param timeMs Offset from the start of the track at which [text] is sung.
 * @param text   The line as it should be shown. May be empty for a gap line.
 */
data class LyricLine(val timeMs: Long, val text: String)

/**
 * Parses the LRC that Music Assistant returns from `metadata/get_track_lyrics`
 * (the second element of its `[plain, lrc]` result) into timed lines.
 *
 * The format is `[mm:ss.xx]text`, with `mm` possibly longer than two digits
 * and the fractional part one to three digits. A single line may carry several
 * timestamps (the same text sung twice), and a file may carry metadata tags
 * such as `[ar:Artist]` or `[offset:+500]`; both are handled here rather than
 * in the UI so the sheet only ever sees sorted, non-empty lines.
 *
 * Everything is pure Kotlin: no Android types, so it runs in plain JVM unit
 * tests.
 */
object LrcParser {

    /**
     * `[` minute `:` second, optionally `.` or `:` plus 1-3 fraction digits, `]`.
     *
     * Both `.` and `:` appear as the fraction separator in the wild; LRC
     * players accept either, and a file that mixes them is still readable.
     * `[00:12]` with no fraction is a whole second.
     */
    private val TIME_TAG = Regex("""\[(\d{1,4}):(\d{1,2})(?:[.:](\d{1,3}))?]""")

    /** `[offset:-500]`, in milliseconds, as written by some taggers. */
    private val OFFSET_TAG = Regex("""^\[offset:\s*([+-]?\d+)\s*]$""", RegexOption.IGNORE_CASE)

    /**
     * Parses [lrc] into lines sorted by time.
     *
     * A line whose text is empty or whose text is whitespace only is dropped:
     * it would render as a blank row, and an LRC that uses them as section
     * markers would otherwise look broken.
     *
     * Identical (time, text) pairs are collapsed, because a track that repeats
     * a timestamp is common in files exported by hand.
     */
    fun parse(lrc: String?): List<LyricLine> {
        if (lrc.isNullOrBlank()) return emptyList()

        var offsetMs = 0L
        val draft = ArrayList<LyricLine>()

        for (rawLine in lrc.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            val offsetMatch = OFFSET_TAG.matchEntire(line)
            if (offsetMatch != null) {
                offsetMs = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
                continue
            }

            // Some exporters put the timestamps after the text (`text[00:12]`),
            // and some put a comment between them; the tags are found anywhere
            // in the line, and what is left once they are removed is the text.
            val times = ArrayList<Long>(1)
            for (match in TIME_TAG.findAll(line)) {
                val minutes = match.groupValues[1].toLongOrNull() ?: continue
                val seconds = match.groupValues[2].toLongOrNull() ?: continue
                if (seconds > 59) continue
                val fraction = match.groupValues[3]
                val fractionMs = when (fraction.length) {
                    0 -> 0L
                    1 -> fraction.toLong() * 100L
                    2 -> fraction.toLong() * 10L
                    else -> fraction.toLong()
                }
                times.add(minutes * 60_000L + seconds * 1_000L + fractionMs)
            }
            if (times.isEmpty()) continue

            val text = TIME_TAG.replace(line, "").trim()
            if (text.isEmpty()) continue

            for (time in times) {
                draft.add(LyricLine(timeMs = (time + offsetMs).coerceAtLeast(0L), text = text))
            }
        }

        if (draft.isEmpty()) return emptyList()

        val sorted = draft.sortedBy { it.timeMs }
        val deduped = ArrayList<LyricLine>(sorted.size)
        var previous: LyricLine? = null
        for (candidate in sorted) {
            if (candidate != previous) deduped.add(candidate)
            previous = candidate
        }
        return deduped
    }

    /**
     * Index of the line being sung at [positionMs], or -1 before the first
     * line.
     *
     * The last line whose timestamp is at or before the position wins, which
     * is what a lyric view needs: the line stays lit until the next one
     * arrives, gaps included. Binary search, since this runs on every tick of
     * the 2 s refresh and on every recomposition.
     */
    fun indexAt(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty() || positionMs < lines.first().timeMs) return -1
        var low = 0
        var high = lines.size - 1
        var answer = 0
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                answer = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return answer
    }
}

/**
 * The lyrics of one track, as Music Assistant returned them.
 *
 * @param lines Timed lines, empty when the track has only plain lyrics.
 * @param plain The unsynchronised text, empty when there is none.
 */
data class Lyrics(
    val lines: List<LyricLine> = emptyList(),
    val plain: String = ""
) {
    /** Nothing to show: the track has no lyrics at all. */
    val isEmpty: Boolean get() = lines.isEmpty() && plain.isBlank()
}
