package com.subnexa.core.command

import com.subnexa.core.model.Cue

/** Immutable editor state shared with the UI. */
data class CueState(val cues: List<Cue> = emptyList(), val selection: Set<Int> = emptySet())

/** A reversible edit. Implementations must not mutate their inputs. */
interface EditCommand {
    /** Human-readable label used in the Undo/Redo tooltip. */
    val label: String

    /** Applies the edit, returning the new state. */
    fun apply(state: CueState): CueState

    /** Restores the previous state. */
    fun undo(state: CueState): CueState
}

/** Snapshot-based command; suitable for cue lists of any size. */
class SnapshotCommand(
    override val label: String,
    private val before: List<Cue>,
    private val after: List<Cue>,
    private val beforeSelection: Set<Int> = emptySet(),
    private val afterSelection: Set<Int> = emptySet()
) : EditCommand {
    override fun apply(state: CueState): CueState = CueState(after, afterSelection)
    override fun undo(state: CueState): CueState = CueState(before, beforeSelection)
}

/** Unlimited-in-practice undo/redo, capped at 200 steps (F-5). */
class CommandHistory(private val maxDepth: Int = 200) {
    private val undoStack = ArrayDeque<EditCommand>()
    private val redoStack = ArrayDeque<EditCommand>()

    /** Current editor state. */
    var state: CueState = CueState()
        private set

    /** True when an edit can be undone. */
    val canUndo: Boolean get() = undoStack.isNotEmpty()

    /** True when an edit can be redone. */
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    /** Executes a command and clears the redo branch. */
    fun execute(command: EditCommand) {
        state = command.apply(state)
        undoStack.addLast(command)
        while (undoStack.size > maxDepth) undoStack.removeFirst()
        redoStack.clear()
    }

    /** Undoes the most recent command; returns false when nothing is available. */
    fun undo(): Boolean {
        val command = undoStack.removeLastOrNull() ?: return false
        state = command.undo(state)
        redoStack.addLast(command)
        return true
    }

    /** Redoes the most recently undone command; returns false when unavailable. */
    fun redo(): Boolean {
        val command = redoStack.removeLastOrNull() ?: return false
        state = command.apply(state)
        undoStack.addLast(command)
        return true
    }

    /** Resets history (used when a different project is opened). */
    fun clear(before: List<Cue> = emptyList()) {
        undoStack.clear()
        redoStack.clear()
        state = CueState(before)
    }
}
