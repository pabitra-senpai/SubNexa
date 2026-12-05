package com.subnexa.app.feature.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subnexa.app.core.designsystem.SubNexaDarkColors
import com.subnexa.core.format.formatEditorTime
import com.subnexa.core.model.Cue

/** Basic timeline: ruler, subtitle blocks, fixed centered playhead and scrubbing. */
@Composable
fun Timeline(
    cues: List<Cue>,
    durationMs: Long,
    positionMs: Long,
    selection: Set<Int>,
    onScrub: (Long) -> Unit,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val pxPerSecond = 12f
    val textMeasurer = rememberTextMeasurer()
    val playhead = SubNexaDarkColors.Playhead

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(140.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val origin = positionMs - size.width / 2f / pxPerSecond * 1000f
                    val time = TimelineMath.xToTime(offset.x, origin, pxPerSecond)
                    val index = TimelineMath.hitTestBlock(cues, time, offset.y, 32f, 64f)
                    if (index != null) onSelect(index)
                    onScrub(time.coerceIn(0, durationMs))
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    val origin = positionMs - size.width / 2f / pxPerSecond * 1000f
                    val time = TimelineMath.xToTime(change.position.x, origin, pxPerSecond)
                    onScrub(time.coerceIn(0, durationMs))
                }
            }
    ) {
        val width = size.width
        val centerX = width / 2f
        drawRect(color = Color(0xFF1E2036), topLeft = Offset(0f, 0f), size = Size(width, 32f))
        drawLine(color = Color(0xFF2A2D45), start = Offset(0f, 32f), end = Offset(width, 32f), strokeWidth = 1f)

        for (second in 0..(durationMs / 1000).coerceAtMost(3_600)) {
            val x = centerX + (second * 1000L - positionMs) / 1000f * pxPerSecond
            if (x < -40f || x > width + 40f) continue
            val longTick = second % 10 == 0
            drawLine(
                color = Color(0xFF9AA0C8),
                start = Offset(x, 32f),
                end = Offset(x, if (longTick) 44f else 38f),
                strokeWidth = 1f
            )
            if (longTick) {
                drawText(
                    textMeasurer,
                    formatEditorTime(second * 1000L),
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
                topLeft = Offset(left, 48f),
                size = Size(right - left, 44f),
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            )
        }

        drawLine(color = Color(0xFF8E99FF), start = Offset(0f, 104f), end = Offset(width, 104f), strokeWidth = 1f)
        drawLine(color = playhead, start = Offset(centerX, 0f), end = Offset(centerX, size.height), strokeWidth = 3f)
        drawCircle(color = playhead, radius = 6f, center = Offset(centerX, 4f))
    }
}
