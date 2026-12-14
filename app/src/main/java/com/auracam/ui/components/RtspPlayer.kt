package com.auracam.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

enum class PlayerStatus { Connecting, Playing, Failed }

/**
 * Live RTSP view. RTP is forced over TCP: it is far more reliable than UDP over Wi-Fi/VPN, and the
 * small buffer keeps latency low. The player is released when the composable leaves the screen and
 * is paused while the app is in the background.
 *
 * @param uriProvider returns the RTSP address including credentials; evaluated only when a player is created.
 */
@OptIn(UnstableApi::class)
@Composable
fun RtspPlayer(
    streamKey: String,
    uriProvider: () -> String?,
    modifier: Modifier = Modifier,
    content: @Composable (status: PlayerStatus, retry: () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    var status by remember(streamKey, attempt) { mutableStateOf(PlayerStatus.Connecting) }

    val player = remember(streamKey, attempt) {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(1_000, 3_000, 500, 1_000)
            .build()
        val exo = ExoPlayer.Builder(context).setLoadControl(loadControl).build()
        val uri = uriProvider()
        if (uri != null) {
            val source = RtspMediaSource.Factory()
                .setForceUseRtpTcp(true)
                .setTimeoutMs(10_000L)
                .createMediaSource(MediaItem.fromUri(uri))
            exo.setMediaSource(source)
            exo.prepare()
            exo.playWhenReady = true
        } else {
            status = PlayerStatus.Failed
        }
        exo
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) status = PlayerStatus.Playing
            }

            override fun onPlayerError(error: PlaybackException) {
                status = PlayerStatus.Failed
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (player.playbackState != Player.STATE_IDLE) {
            player.seekToDefaultPosition()
            player.play()
        }
    }

    Box(modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    keepScreenOn = true
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            },
            update = { view -> view.player = player },
        )
        content(status) { attempt++ }
    }
}
