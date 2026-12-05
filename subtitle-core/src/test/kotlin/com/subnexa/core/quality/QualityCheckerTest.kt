package com.subnexa.core.quality

import com.subnexa.core.model.Cue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QualityCheckerTest {
    @Test
    fun `reports all issue types`() {
        val cues = listOf(
            Cue(0, 200, ""),
            Cue(100, 8_000, "This line is definitely much longer than forty two characters in total length"),
            Cue(7_900, 8_100, "Short"),
            Cue(8_000, 9_000, "line1\nline2\nline3")
        )
        val issues = QualityChecker.check(cues)
        val types = issues.map { it.type }.toSet()
        assertTrue(IssueType.EMPTY in types)
        assertTrue(IssueType.LONG_LINE in types)
        assertTrue(IssueType.TOO_SHORT in types)
        assertTrue(IssueType.TOO_MANY_LINES in types)
        assertTrue(IssueType.OVERLAP in types)
    }

    @Test
    fun `fix safe issues removes empties and overlaps`() {
        val cues = listOf(Cue(0, 1_000, "A"), Cue(500, 2_000, "B"), Cue(3_000, 3_100, "  "))
        val result = QualityChecker.fixSafeIssues(cues)
        assertEquals(2, result.cues.size)
        assertTrue(result.cues[1].startMs >= result.cues[0].endMs)
        assertTrue(IssueType.EMPTY in result.fixed)
        assertTrue(IssueType.OVERLAP in result.fixed)
    }

    @Test
    fun `reading speed uses characters per second`() {
        val fast = listOf(Cue(0, 1_000, "abcdefghijklmnopqrstuvwxyz"))
        assertTrue(QualityChecker.check(fast).any { it.type == IssueType.READING_SPEED })
    }
}
