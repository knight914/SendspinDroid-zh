package com.sendspindroid.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The lyric parser, as plain Kotlin: no Android types, so these run on the JVM
 * without Robolectric and without a queue to talk to.
 */
class LrcParserTest {

    @Test
    fun `timestamps become milliseconds in playback order`() {
        val lrc = """
            [00:12.34]second line
            [00:01.50]first line
            [01:00.00]third line
        """.trimIndent()

        val lines = LrcParser.parse(lrc)

        assertEquals(3, lines.size)
        assertEquals(1_500L, lines[0].timeMs)
        assertEquals("first line", lines[0].text)
        assertEquals(12_340L, lines[1].timeMs)
        assertEquals(60_000L, lines[2].timeMs)
    }

    @Test
    fun `one line with several timestamps becomes several lines`() {
        val lrc = "[00:10.00][00:40.00]chorus"

        val lines = LrcParser.parse(lrc)

        assertEquals(2, lines.size)
        assertEquals(listOf(10_000L, 40_000L), lines.map { it.timeMs })
        assertEquals(listOf("chorus", "chorus"), lines.map { it.text })
    }

    @Test
    fun `metadata tags are skipped rather than parsed as times`() {
        val lrc = """
            [ar:Some Artist]
            [ti:A Title]
            [length:03:21]
            [00:05.00]a line
        """.trimIndent()

        val lines = LrcParser.parse(lrc)

        assertEquals(1, lines.size)
        assertEquals("a line", lines[0].text)
    }

    @Test
    fun `fraction digits are scaled, and a whole second has none`() {
        assertEquals(listOf(1_000L), LrcParser.parse("[00:01]x").map { it.timeMs })
        assertEquals(listOf(1_500L), LrcParser.parse("[00:01.5]x").map { it.timeMs })
        assertEquals(listOf(1_050L), LrcParser.parse("[00:01.05]x").map { it.timeMs })
        assertEquals(listOf(1_234L), LrcParser.parse("[00:01.234]x").map { it.timeMs })
        // The colon as fraction separator, as some exporters write it.
        assertEquals(listOf(1_230L), LrcParser.parse("[00:01:23]x").map { it.timeMs })
    }

    @Test
    fun `minute field may be longer than two digits`() {
        assertEquals(listOf(3_723_000L), LrcParser.parse("[62:03.00]x").map { it.timeMs })
    }

    @Test
    fun `offset tag shifts every line`() {
        val lrc = """
            [offset:-500]
            [00:10.00]a line
        """.trimIndent()

        assertEquals(listOf(9_500L), LrcParser.parse(lrc).map { it.timeMs })
    }

    @Test
    fun `blank text and duplicate timestamps are dropped`() {
        val lrc = """
            [00:01.00]
            [00:02.00]kept
            [00:02.00]kept
        """.trimIndent()

        val lines = LrcParser.parse(lrc)

        assertEquals(1, lines.size)
        assertEquals("kept", lines[0].text)
    }

    @Test
    fun `nothing to parse yields no lines`() {
        assertTrue(LrcParser.parse(null).isEmpty())
        assertTrue(LrcParser.parse("").isEmpty())
        assertTrue(LrcParser.parse("just prose, no timestamps").isEmpty())
    }

    @Test
    fun `indexAt follows the position and holds the last line`() {
        val lines = LrcParser.parse(
            """
            [00:01.00]one
            [00:05.00]two
            [00:09.00]three
            """.trimIndent()
        )

        assertEquals(-1, LrcParser.indexAt(lines, 0L))
        assertEquals(-1, LrcParser.indexAt(lines, 999L))
        assertEquals(0, LrcParser.indexAt(lines, 1_000L))
        assertEquals(0, LrcParser.indexAt(lines, 4_999L))
        assertEquals(1, LrcParser.indexAt(lines, 5_000L))
        // The last line stays lit through the instrumental tail.
        assertEquals(2, LrcParser.indexAt(lines, 240_000L))
        assertEquals(-1, LrcParser.indexAt(emptyList(), 1_000L))
    }
}
