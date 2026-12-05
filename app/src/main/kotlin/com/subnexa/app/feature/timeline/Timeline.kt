package com.subnexa.app.feature.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subnexa.app.core.designsystem.SubNexaDarkColors
import com.subnexa.app.feature.editor.TimingEdge
import com.subnexa.core.format.formatEditorTime
import com.subnexa.core.model.Cue
import kotlin.math.abs

/** Drag session: which cue and which boundary is being manipulated. */
private data class DragSession(val index: Int, val edge: TimelineMath.Edge?)

/** Complete timeline: ruler, blocks, waveform, fixed playhead, zoom, drag, trim and snapping. */
@Composable
fun Timeline(
    cues: List<Cue>,
    durationMs: Long,
    positionMs: Long,
    selection: Set<Int>,
    waveform: FloatArray = FloatArray(0),
    snapping: Boolean = true,
    onScrub: (Long) -> Unit,
    onSelect: (Int) -> Unit,
    onToggleSelect: (Int) -> Unit,
    onClearSelection: () -> Unit,
    onMove: (Int, Long) -> Unit,
    onTrim: (Int, TimingEdge, Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var pxPerSecond by remember { mutableFloatStateOf(12f) }
    val textMeasurer = rememberTextMeasurer()
    val haptic = LocalHapticFeedback.current
    val playhead = SubNexaDarkColors.Playhead

    val semanticsText = "Timeline, ${cues.size} cues, playhead ${formatEditorTime(positionMs)}"
    val actions = cues.take(50).flatMapIndexed { index, cue ->
        listOf(
            CustomAccessibilityAction("Move cue ${index + 1} later by 0.1 seconds") {
                onMove(index, cue.startMs + 100); true
            },
            CustomAccessibilityAction("Trim end of cue ${index + 1} by 0.1 seconds") {
                onTrim(index, TimingEdge.END, cue.endMs + 100); true
            }
        )
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(180.dp)
            .semantics {
                contentDescription = semanticsText
                customActions = actions
            }
            .pointerInput(cues, snapping, durationMs) {
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitFirstDown()
                        val downX = down.position.x
                        val downY = down.position.y
                        val downTime = System.currentTimeMillis()
                        var moved = false
                        var session: DragSession? = null
                        var pinchDistance: Float? = null
                        var pinchPps = pxPerSecond
                        var pinchCenterTime = positionMs
                        var lastSnap: Long? = null

                        while (true) {
                            val event = awaitPointerEvent()
                            val active = event.changes.filter { it.pressed }
                            if (active.isEmpty()) break

                            if (active.size >= 2) {
                                val first = active[0].position
                                val second = active[1].position
                                val distance = kotlin.math.hypot(
                                    first.x - second.x, first.y - second.y
                                )
                                if (pinchDistance == null) {
                                    pinchDistance = distance.coerceAtLeast(1f)
                                    pinchPps = pxPerSecond
                                }
                                pxPerSecond = (pinchPps * distance / pinchDistance!!).coerceIn(2f, 120f)
                                val centerX = (first.x + second.x) / 2f
                                val origin = positionMs - size.width / 2f / pxPerSecond * 1000f
                                pinchCenterTime = (origin + centerX / pxPerSecond * 1000f).toLong()
                                onScrub(pinchCenterTime.coerceIn(0, durationMs))
                                active.forEach { it.consume() }
                                continue
                            }

                            val change = active.first()
                            val x = change.position.x
                            if (abs(x - downX) > 6f || abs(change.position.y - downY) > 6f) moved = true
                            if (moved && session == null) {
                                val origin = positionMs - size.width / 2f / pxPerSecond * 1000f
                                val time = origin + downX / pxPerSecond * 1000f
                                val index = TimelineMath.hitTestBlock(cues, time.toLong(), downY, 48f, 48f)
                                if (index != null) {
                                    val cue = cues[index]
                                    val startX = size.width / 2f + (cue.startMs - positionMs) / 1000f * pxPerSecond
                                    val endX = size.width / 2f + (cue.endMs - positionMs) / 1000f * pxPerSecond
                                    val edge = TimelineMath.hitTestEdge(downX, startX, endX, 48f)
                                    session = DragSession(index, edge)
                                }
                            }

                            if (session != null) {
                                val origin = positionMs - size.width / 2f / pxPerSecond * 1000f
                                val raw = (origin + x / pxPerSecond * 1000f).toLong()
                                val targets = buildList {
                                    add(positionMs)
                                    add(raw)
                                    add((raw / 100L) * 100L)
                                    cues.getOrNull(session!!.index - 1)?.let { add(it.endMs) }
                                    cues.getOrNull(session!!.index + 1)?.let { add(it.startMs) }
                                }
                                val snapped = TimelineMath.snapTime(raw, targets, 100L, 250L, snapping)
                                if (snapped != lastSnap) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    lastSnap = snapped
                                }
                                val cue = cues[session!!.index]
                                when (session!!.edge) {
                                    null -> {
                                        val previousEnd = cues.getOrNull(session!!.index - 1)?.endMs ?: 0L
                                        val nextStart = cues.getOrNull(session!!.index + 1)?.startMs
                                        val (start, _) = TimelineMath.clampMove(
                                            cue.startMs, cue.endMs, snapped - cue.startMs,
                                            previousEnd, nextStart, durationMs
                                        )
                                        onMove(session!!.index, start)
                                    }
                                    TimelineMath.Edge.START -> onTrim(
                                        session!!.index, TimingEdge.START,
                                        snapped.coerceIn(0, cue.endMs - 1)
                                    )
                                    TimelineMath.Edge.END -> onTrim(
                                        session!!.index, TimingEdge.END,
                                        maxOf(cue.startMs + 1, snapped)
                                    )
                                }
                            } else {
                                val origin = positionMs - size.width / 2f / pxPerSecond * 1000f
                                val target = (origin + x / pxPerSecond * 1000f).toLong()
                                    .coerceIn(0, durationMs)
                                onScrub(target)
                            }
                            change.consume()
                        }

                        if (!moved) {
                            if (System.currentTimeMillis() - downTime >= 400L) {
                                val origin = positionMs - size.width / 2f / pxPerSecond * 1000f
                                val time = (origin + downX / pxPerSecond * 1000f).toLong()
                                TimelineMath.hitTestBlock(cues, time, downY, 48f, 48f)
                                    ?.let { onToggleSelect(it) } ?: onClearSelection()
                            } else {
                                val origin = positionMs - size.width / 2f / pxPerSecond * 1000f
                                val time = (origin + downX / pxPerSecond * 1000f).toLong()
                                val index = TimelineMath.hitTestBlock(cues, time, downY, 48f, 48f)
                                if (index != null) onSelect(index)
                                onScrub(time.coerceIn(0, durationMs))
                            }
                        }
                    }
                }
            }
    ) {
        val width = size.width
        val centerX = width / 2f

        drawRect(color = Color(0xFF1E2036), topLeft = Offset(0f, 0f), size = Size(width, 30f))
        for (second in 0..(durationMs / 1000).coerceAtMost(3_600)) {
            val x = centerX + (second * 1000L - positionMs) / 1000f * pxPerSecond
            if (x < -40f || x > width + 40f) continue
            val longTick = second % 10 == 0
            drawLine(
                color = Color(0xFF9AA0C8), start = Offset(x, 30f),
                end = Offset(x, if (longTick) 42f else 36f), strokeWidth = 1f
            )
            if (longTick) {
                drawText(
                    textMeasurer, formatEditorTime(second * 1000L),
                    topLeft = Offset(x + 2f, 2f),
                    style = TextStyle(color = Color(0xFF9AA0C8), fontSize = 10.sp)
                )
            }
        }

        cues.forEachIndexed { index, cue ->
            val startX = centerX + (cue.startMs - positionMs) / 1000f * pxPerSecond
            val endX = centerX + (cue.endMs - positionMs) / 1000f * pxPerSecond
            if (endX < 0f || startX > width) return@forEachIndexed
            val left = startX.coerceAtLeast(0f)
            val right = endX.coerceAtMost(width)
            if (right <= left) return@forEachIndexed
            drawRoundRect(
                color = if (index in selection) SubNexaDarkColors.Accent else Color(0xFF6C7BFF),
                topLeft = Offset(left, 48f), size = Size(right - left, 44f),
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            )
            val textLayout = textMeasurer.measure(
                cue.text.replace('\n', ' '),
                style = TextStyle(color = Color.White, fontSize = 10.sp)
            )
            drawText(textLayout, topLeft = Offset(left + 4f, 52f))
        }

        if (waveform.isNotEmpty()) {
            val step = maxOf(1, (1000f / pxPerSecond / 10f).toInt())
            var bucket = (positionMs / 10L).toInt() - (width / 2f / pxPerSecond * 100f).toInt()
            var x = 0f
            while (x < width && bucket < waveform.size) {
                if (bucket >= 0) {
                    val amplitude = waveform[bucket] * 30f
                    drawLine(
                        color = Color(0xFF8E99FF), start = Offset(x, 126f - amplitude),
                        end = Offset(x, 126f + amplitude), strokeWidth = 1f
                    )
                }
                x += step.toFloat()
                bucket += step
            }
        }

        drawLine(color = Color(0xFF8E99FF), start = Offset(0f, 122f), end = Offset(width, 122f), strokeWidth = 1f)
        drawLine(color = playhead, start = Offset(centerX, 0f), end = Offset(centerX, size.height), strokeWidth = 3f)
        drawCircle(color = playhead, radius = 6f, center = Offset(centerX, 4f))
    }
}
