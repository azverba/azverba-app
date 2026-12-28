package com.qenglish.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Voice playback: what the phone is asked to say, split into the pieces a speech engine can take.
 * The split must never cut a word, and it must keep every word he asked to hear.
 */
class SpeechChunksTest {

    @Test
    fun aShortLineIsSpokenInOnePiece() {
        val line = "Tell me about the supplier you had to push hardest."
        assertEquals(listOf(line), speechChunks(line))
    }

    @Test
    fun aLongAnswerIsSplitAtSpacesAndKeepsEveryWord() {
        val line = (1..60).joinToString(" ") { "word$it" }
        val chunks = speechChunks(line)
        assertTrue("a long line should be split, got ${chunks.size}", chunks.size >= 2)
        chunks.forEach { assertTrue("chunk too long: ${it.length}", it.length <= 200) }
        chunks.forEach { chunk ->
            assertTrue("a chunk must not start or end with a space: '$chunk'", !chunk.startsWith(" ") && !chunk.endsWith(" "))
            assertTrue("a chunk must not cut a word: '$chunk'", chunk.split(" ").all { it.startsWith("word") })
        }
        assertEquals("every word must survive the split", line.split(" "), chunks.joinToString(" ").split(" "))
    }

    @Test
    fun aWordLongerThanTheLimitIsStillSpoken() {
        val word = "a".repeat(250)
        val chunks = speechChunks(word)
        assertEquals(2, chunks.size)
        assertEquals(word, chunks.joinToString(""))
    }

    @Test
    fun nothingIsSaidForAnEmptyLine() {
        assertEquals(emptyList<String>(), speechChunks(""))
        assertEquals(emptyList<String>(), speechChunks("   "))
    }
}
