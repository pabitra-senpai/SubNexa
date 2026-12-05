package com.subnexa.core.command

import com.subnexa.core.model.Cue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandHistoryTest {
    private val cues = listOf(Cue(0, 1_000, "A"), Cue(2_000, 3_000, "B"))

    @Test
    fun `undo and redo restore state and labels`() {
        val history = CommandHistory()
        history.clear(cues)
        history.execute(CueCommands.editCue(cues, 0, cues[0].copy(text = "Changed")))
        assertEquals("Changed", history.state.cues[0].text)
        assertTrue(history.canUndo)
        assertTrue(history.undo())
        assertEquals("A", history.state.cues[0].text)
        assertTrue(history.canRedo)
        assertTrue(history.redo())
        assertEquals("Changed", history.state.cues[0].text)
    }

    @Test
    fun `new edit clears redo branch`() {
        val history = CommandHistory()
        history.clear(cues)
        history.execute(CueCommands.delete(cues, setOf(0)))
        history.undo()
        history.execute(CueCommands.shift(cues, emptySet(), 1_000))
        assertFalse(history.canRedo)
        assertEquals(1_000L, history.state.cues[0].startMs)
    }

    @Test
    fun `history depth is capped at 200`() {
        val history = CommandHistory(maxDepth = 200)
        history.clear(cues)
        repeat(250) { history.execute(CueCommands.shift(history.state.cues, emptySet(), 1)) }
        assertTrue(history.canUndo)
        repeat(250) { history.undo() }
        assertEquals(50L, history.state.cues[0].startMs)
    }

    @Test
    fun `split merge and scale preserve invariants`() {
        val history = CommandHistory()
        history.clear(cues)
        history.execute(CueCommands.split(cues, 0, 500))
        assertEquals(3, history.state.cues.size)
        history.execute(CueCommands.mergeNext(history.state.cues, 0))
        assertEquals(2, history.state.cues.size)
        assertEquals(1_000L, history.state.cues[0].endMs)
        history.execute(CueCommands.scale(history.state.cues, 2.0))
        assertEquals(2_000L, history.state.cues[0].endMs)
    }
}
