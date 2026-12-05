package com.subnexa.app.feature.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.awaitFirstDown
import androidx.compose.ui.input.pointer.awaitPointerEvent
import androidx.compose.ui.input.pointer.awaitPointerEventScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.subnexa.app.R
import com.subnexa.app.core.designsystem.SubNexaIcons
import com.subnexa.app.core.designsystem.TimecodeText
import com.subnexa.core.format.formatEditorTime
import com.subnexa.core.model.Cue
import com.subnexa.core.quality.QualityChecker
import kotlinx.coroutines.delay

/** Edit card below the timeline: text, timing steppers, navigation and quality badge. */
@Composable
fun EditCard(
    cues: List<Cue>,
    selection: Set<Int>,
    onTextChange: (String) -> Unit,
    onNudge: (TimingEdge, Long) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onQualityClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val index = selection.firstOrNull()
    val cue = index?.let { cues.getOrNull(it) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = cue?.text ?: "",
            onValueChange = onTextChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.editor_cue_text)) },
            minLines = 2,
            maxLines = 4,
            enabled = cue != null
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TimingStepper(
                label = stringResource(R.string.editor_start),
                timeMs = cue?.startMs ?: 0,
                onStep = { onNudge(TimingEdge.START, it) }
            )
            TimingStepper(
                label = stringResource(R.string.editor_end),
                timeMs = cue?.endMs ?: 0,
                onStep = { onNudge(TimingEdge.END, it) }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onPrevious, enabled = index != null && index > 0) {
                Icon(SubNexaIcons.Back, contentDescription = stringResource(R.string.editor_previous))
            }
            Text(
                text = stringResource(R.string.editor_cue_number, (index ?: -1) + 1),
                style = MaterialTheme.typography.labelMedium
            )
            val charsPerSecond = cue?.let {
                val seconds = it.durationMs / 1000.0
                if (seconds > 0) it.text.length / seconds else 0.0
            } ?: 0.0
            TextButton(onClick = onQualityClick) {
                Text(stringResource(R.string.editor_reading_speed, charsPerSecond.toInt()))
            }
            IconButton(onClick = onNext, enabled = index != null && index + 1 < cues.size) {
                Icon(SubNexaIcons.Next, contentDescription = stringResource(R.string.editor_next))
            }
        }
        val issueCount = QualityChecker.check(cues, 42).count { it.position == index }
        if (issueCount > 0) {
            Text(
                text = stringResource(R.string.editor_issues, issueCount),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

/** Tap steps 100 ms; holding repeats every 100 ms after a short delay. */
@Composable
private fun TimingStepper(label: String, timeMs: Long, onStep: (Long) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        RepeatButton(icon = SubNexaIcons.Back, label = "Subtract $label", direction = -1, onStep = onStep)
        TimecodeText(formatEditorTime(timeMs))
        RepeatButton(icon = SubNexaIcons.Next, label = "Add $label", direction = 1, onStep = onStep)
    }
}

@Composable
private fun RepeatButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    direction: Int,
    onStep: (Long) -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        onStep(100L * direction)
        delay(300)
        while (pressed) {
            onStep(100L * direction)
            delay(100)
        }
    }
    Box(
        modifier = Modifier
            .size(48.dp)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitFirstDown()
                        pressed = true
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.none { it.pressed }) break
                        }
                        pressed = false
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = label, modifier = Modifier.size(24.dp)) }
}
