package com.subnexa.core.command

import com.subnexa.core.model.Cue
import com.subnexa.core.text.Normalizer

/** Factories producing reversible commands from the current cue list. */
object CueCommands {
    /** Replaces one cue identified by its zero-based index. */
    fun editCue(cues: List<Cue>, position: Int, updated: Cue): SnapshotCommand {
        val after = cues.mapIndexed { index, cue -> if (index == position) updated else cue }
        return SnapshotCommand("Edit cue", cues, after)
    }

    /** Inserts a cue, keeping the list sorted by start time. */
    fun insert(cues: List<Cue>, cue: Cue): SnapshotCommand {
        val after = (cues + cue).sortedBy { it.startMs }.mapIndexed { i, item -> item.copy(position = i) }
        return SnapshotCommand("Add cue", cues, after, afterSelection = setOf(cue.position.coerceAtMost(after.lastIndex)))
    }

    /** Deletes cues at the given indices. */
    fun delete(cues: List<Cue>, positions: Set<Int>): SnapshotCommand {
        val after = cues.filterIndexed { index, _ -> index !in positions }
            .mapIndexed { i, cue -> cue.copy(position = i) }
        return SnapshotCommand("Delete cue", cues, after)
    }

    /** Splits a cue at [atMs], producing two adjacent cues. */
    fun split(cues: List<Cue>, position: Int, atMs: Long): SnapshotCommand {
        val original = cues.getOrNull(position) ?: return SnapshotCommand("Split cue", cues, cues)
        if (atMs <= original.startMs || atMs >= original.endMs) {
            return SnapshotCommand("Split cue", cues, cues)
        }
        val first = original.copy(endMs = atMs)
        val second = original.copy(startMs = atMs, position = position + 1)
        val after = cues.flatMapIndexed { index, cue ->
            if (index == position) listOf(first, second) else listOf(cue)
        }.mapIndexed { i, cue -> cue.copy(position = i) }
        return SnapshotCommand("Split cue", cues, after)
    }

    /** Merges a cue with its successor using the combined text. */
    fun mergeNext(cues: List<Cue>, position: Int): SnapshotCommand {
        val current = cues.getOrNull(position) ?: return SnapshotCommand("Merge cue", cues, cues)
        val next = cues.getOrNull(position + 1) ?: return SnapshotCommand("Merge cue", cues, cues)
        val merged = current.copy(
            endMs = next.endMs,
            text = listOf(current.text, next.text).filter { it.isNotBlank() }.joinToString("\n")
        )
        val after = cues.filterIndexed { index, _ -> index != position && index != position + 1 }
            .mapIndexed { i, cue -> cue.copy(position = i) }
            .toMutableList()
        val insertAt = after.indexOfFirst { it.startMs > merged.startMs }
        after.add(if (insertAt < 0) after.size else insertAt, merged.copy(position = 0))
        return SnapshotCommand("Merge cue", cues, after.mapIndexed { i, cue -> cue.copy(position = i) })
    }

    /** Shifts selected cues (or all cues when the set is empty). */
    fun shift(cues: List<Cue>, positions: Set<Int>, offsetMs: Long): SnapshotCommand {
        val after = cues.mapIndexed { index, cue ->
            if (positions.isEmpty() || index in positions) {
                val start = (cue.startMs + offsetMs).coerceAtLeast(0)
                cue.copy(startMs = start, endMs = start + cue.durationMs)
            } else cue
        }
        return SnapshotCommand("Shift time", cues, after)
    }

    /** Scales every cue time by [factor] around zero. */
    fun scale(cues: List<Cue>, factor: Double): SnapshotCommand =
        SnapshotCommand("Scale timing", cues, Normalizer.scale(cues, factor))

    /** Replaces all cues, e.g. after import or a bulk fix. */
    fun replaceAll(before: List<Cue>, after: List<Cue>, label: String): SnapshotCommand =
        SnapshotCommand(label, before, after)
}
