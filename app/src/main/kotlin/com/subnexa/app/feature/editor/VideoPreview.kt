package com.subnexa.app.feature.editor

import android.content.Context
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.subnexa.app.data.model.SubtitleAlignment
import com.subnexa.app.data.model.SubtitlePosition
import com.subnexa.app.data.model.SubtitleStyle
import com.subnexa.app.feature.timeline.TimelineMath
import com.subnexa.core.model.Cue
import com.subnexa.core.text.normalizeText

/** Controls the Media3 player from Compose without the built-in controller UI. */
interface PreviewController {
    fun play()
    fun pause()
    fun seekTo(ms: Long)
    fun currentPosition(): Long
    fun isPlaying(): Boolean
    fun release()
}

/** Media3 implementation; the player owns the surface, the app owns subtitles. */
class ExoPlayerController(context: Context, uri: String, private val onPosition: (Long) -> Unit) : PreviewController {
    val player: ExoPlayer = ExoPlayer.Builder(context).build().apply {
        setMediaItem(MediaItem.fromUri(uri))
        prepare()
        addListener(object : Player.Listener {
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                onPosition(newPosition.positionMs)
            }
        })
    }

    override fun play() { player.playWhenReady = true }
    override fun pause() { player.playWhenReady = false }
    override fun seekTo(ms: Long) { player.seekTo(ms.coerceAtLeast(0)) }
    override fun currentPosition(): Long = player.currentPosition
    override fun isPlaying(): Boolean = player.isPlaying
    override fun release() { player.release() }
}

/** Creates and disposes one player per video URI. */
@Composable
fun rememberPreviewController(uri: String?, onPosition: (Long) -> Unit): PreviewController? {
    val controller = remember(uri) {
        if (uri.isNullOrBlank()) null else ExoPlayerController(LocalContext.current, uri, onPosition)
    }
    DisposableEffect(controller) {
        onDispose { controller?.release() }
    }
    return controller
}

/** Player surface plus the app-owned subtitle overlay (C7). */
@Composable
fun VideoPreview(
    controller: PreviewController?,
    cues: List<Cue>,
    positionMs: Long,
    style: SubtitleStyle,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        if (controller is ExoPlayerController) {
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { context ->
                    PlayerView(context).apply {
                        keepScreenOn = true
                        useController = false
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        player = controller.player
                    }
                },
                update = { view -> view.player = controller.player },
                modifier = Modifier.fillMaxSize()
            )
        }
        SubtitleOverlay(cues, positionMs, style, Modifier.fillMaxSize())
    }
}

/** Draws the active cue using project style; WYSIWYG with the export style. */
@Composable
fun SubtitleOverlay(
    cues: List<Cue>,
    positionMs: Long,
    style: SubtitleStyle,
    modifier: Modifier = Modifier
) {
    val index = TimelineMath.findActiveCueIndex(cues, positionMs)
    val cue = index?.let { cues.getOrNull(it) }
    Box(
        modifier = modifier.padding(16.dp),
        contentAlignment = when (style.position) {
            SubtitlePosition.TOP -> Alignment.TopCenter
            SubtitlePosition.CENTER -> Alignment.Center
            SubtitlePosition.BOTTOM -> Alignment.BottomCenter
        }
    ) {
        if (cue != null && cue.text.isNotBlank()) {
            val textColor = Color(style.colorArgb)
            Surface(
                color = if (style.backgroundBox) Color(style.backgroundColorArgb) else Color.Transparent,
                shape = MaterialThemeShapes.small
            ) {
                androidx.compose.material3.Text(
                    text = normalizeText(cue.text),
                    color = textColor,
                    fontSize = style.fontSizeSp.sp,
                    textAlign = when (style.alignment) {
                        SubtitleAlignment.START -> TextAlign.Start
                        SubtitleAlignment.CENTER -> TextAlign.Center
                        SubtitleAlignment.END -> TextAlign.End
                    },
                    style = androidx.compose.ui.text.TextStyle(
                        textDirection = androidx.compose.ui.text.style.TextDirection.Content
                    ),
                    modifier = Modifier.padding(horizontal = if (style.backgroundBox) 8.dp else 0.dp)
                )
            }
        }
    }
}

/** Local alias keeps the overlay independent of the global theme object. */
private object MaterialThemeShapes {
    val small = androidx.compose.foundation.shape.RoundedCornerShape(6.dp)
}
