package com.example.scoresapp.ui

import com.example.scoresapp.match
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchFormattingTest {

    @Test
    fun `score label is vs before the match is played`() {
        val item = match(homeScore = null, awayScore = null)

        assertEquals("vs", item.scoreLabel())
        assertFalse(item.isPlayed())
    }

    @Test
    fun `score label shows the result once both scores exist`() {
        val item = match(homeScore = 2, awayScore = 1)

        assertEquals("2 - 1", item.scoreLabel())
        assertTrue(item.isPlayed())
    }

    @Test
    fun `a half entered score is still treated as upcoming`() {
        val item = match(homeScore = 1, awayScore = null)

        assertEquals("vs", item.scoreLabel())
        assertFalse(item.isPlayed())
    }

    @Test
    fun `kickoff formatting uses the app date pattern`() {
        val kickoff = 1_700_000_000_000L
        val expected = SimpleDateFormat("EEE d MMM · HH:mm", Locale.getDefault())
            .format(Date(kickoff))

        assertEquals(expected, formatKickoff(kickoff))
    }
}
