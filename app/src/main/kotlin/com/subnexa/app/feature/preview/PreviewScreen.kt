package com.subnexa.app.feature.preview

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.subnexa.app.R
import com.subnexa.app.core.designsystem.SubNexaIcons
import com.subnexa.app.data.model.SubtitleStyle
import com.subnexa.app.feature.editor.PreviewController
import com.subnexa.app.feature.editor.VideoPreview
import com.subnexa.core.model.Cue

/** Full-screen preview: video and subtitles only, with minimal tap controls. */
@Composable
fun PreviewScreen(
    controller: PreviewController?,
    cues: List<Cue>,
    positionMs: Long,
    style: SubtitleStyle,
    onPosition: (Long) -> Unit,
    onClose: () -> Unit
) {
    var controls by remember { mutableStateOf(true) }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            VideoPreview(controller, cues, positionMs, style, Modifier.fillMaxSize())
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { controls = !controls },
                            onDoubleTap = {
                                val target = (controller?.currentPosition() ?: 0L) + 10_000L
                                controller?.seekTo(target)
                                onPosition(target)
                            }
                        )
                    }
            ) {
                if (controls) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                    ) {
                        Icon(SubNexaIcons.Back, contentDescription = stringResource(R.string.action_cancel))
                    }
                    IconButton(
                        onClick = {
                            if (controller?.isPlaying() == true) controller.pause() else controller?.play()
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(16.dp)
                    ) {
                        Icon(
                            if (controller?.isPlaying() == true) SubNexaIcons.Pause else SubNexaIcons.Play,
                            contentDescription = stringResource(R.string.editor_play_pause)
                        )
                    }
                }
            }
        }
    }
}
