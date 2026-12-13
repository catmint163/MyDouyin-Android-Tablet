package dev.margbug.mydouyin.ui.components

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaController
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import dev.margbug.mydouyin.R
import dev.margbug.mydouyin.player.MediaTrackMeta
import dev.margbug.mydouyin.player.PlaybackManager
import kotlinx.coroutines.delay
import java.util.UUID

internal val LocalStretchVideoToFill = compositionLocalOf { false }

@SuppressLint("InflateParams")
@OptIn(UnstableApi::class)
@Composable
fun ExoVideoPlayer(
    url: String?,
    isActive: Boolean = true,
    isPlayingRequested: Boolean = true,
    speed: Float = 1.0f,
    repeatMode: Int = Player.REPEAT_MODE_ONE,
    resizeMode: Int? = null,
    seekToMs: Long? = null,
    initialPositionMs: Long = 0L,
    playbackClock: PlaybackClock? = null,
    mediaMeta: MediaTrackMeta? = null,
    useBackgroundService: Boolean = true,
    volume: Float = 1f,
    requestHeaders: Map<String, String> = emptyMap(),
    streamMimeType: String? = null,
    subtitle: MediaItem.SubtitleConfiguration? = null,
    localDataSource: DataSource.Factory? = null,
    audioOnly: Boolean = false,
    onPositionUpdate: (posMs: Long, durMs: Long) -> Unit = { _, _ -> },
    onSeekConsumed: () -> Unit = {},
    onVideoSizeChanged: ((width: Int, height: Int) -> Unit)? = null,
    onIsPlayingChanged: ((Boolean) -> Unit)? = null,
    onSkipNext: (() -> Unit)? = null,
    onSkipPrevious: (() -> Unit)? = null,
    onEnded: () -> Unit = {},
    onError: (String) -> Unit = {},
    backgroundColor: Color = Color.Black,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val displayMode = resizeMode ?: if (LocalStretchVideoToFill.current) {
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    } else AspectRatioFrameLayout.RESIZE_MODE_FIT
    var isBuffering by remember { mutableStateOf(false) }

    val latestOnVideoSizeChanged by rememberUpdatedState(onVideoSizeChanged)
    val latestOnIsPlayingChanged by rememberUpdatedState(onIsPlayingChanged)
    val latestOnEnded by rememberUpdatedState(onEnded)
    val latestOnError by rememberUpdatedState(onError)

    val ownerId = remember(url) { UUID.randomUUID().toString() }

    val localPlayer = remember(context, useBackgroundService, requestHeaders, localDataSource) {
        if (useBackgroundService) null else {
            val factory = localDataSource ?: DefaultDataSource.Factory(
                context, DefaultHttpDataSource.Factory().setDefaultRequestProperties(requestHeaders)
            )
            ExoPlayer.Builder(context).setMediaSourceFactory(DefaultMediaSourceFactory(factory)).build()
        }
    }
    var serviceController by remember(useBackgroundService) {
        mutableStateOf(if (useBackgroundService) PlaybackManager.controllerFlow.value else null)
    }

    LaunchedEffect(useBackgroundService, isActive) {
        if (useBackgroundService && isActive && serviceController == null) {
            serviceController = PlaybackManager.getController(context)
        }
    }

    val activePlayer: Player? = if (useBackgroundService) serviceController else localPlayer

    LaunchedEffect(localPlayer, audioOnly) {
        localPlayer?.let {
            it.trackSelectionParameters = it.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, audioOnly).build()
        }
    }

    LaunchedEffect(activePlayer, isActive, volume) {
        if (isActive) activePlayer?.volume = volume.coerceIn(0f, 1f)
    }

    DisposableEffect(localPlayer) {
        onDispose {
            localPlayer?.release()
        }
    }

    DisposableEffect(ownerId, useBackgroundService) {
        onDispose {
            if (useBackgroundService) {
                val isForeground = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                PlaybackManager.onOwnerDisposed(ownerId, isForeground)
            }
        }
    }

    DisposableEffect(activePlayer, isActive, ownerId) {
        val player = activePlayer
        if (player == null || !isActive) {
            isBuffering = false
            onDispose { }
        } else {
            isBuffering = player.playbackState == Player.STATE_BUFFERING
            val currentSize = player.videoSize
            if (currentSize.width > 0 && currentSize.height > 0) {
                latestOnVideoSizeChanged?.invoke(currentSize.width, currentSize.height)
            }
            val listener = object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    isBuffering = state == Player.STATE_BUFFERING
                    playbackClock?.sync(player.currentPosition, player.isPlaying, player.playbackParameters.speed)
                    if (state == Player.STATE_ENDED) {
                        latestOnEnded()
                    }
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    playbackClock?.sync(player.currentPosition, isPlaying, player.playbackParameters.speed)
                }

                override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                    playbackClock?.sync(player.currentPosition, player.isPlaying, playbackParameters.speed)
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (!useBackgroundService || PlaybackManager.activeOwnerId == ownerId) {
                        latestOnIsPlayingChanged?.invoke(playWhenReady)
                    }
                }

                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (videoSize.width > 0 && videoSize.height > 0) {
                        latestOnVideoSizeChanged?.invoke(videoSize.width, videoSize.height)
                    }
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int
                ) {
                    val resetTimeline = reason == Player.DISCONTINUITY_REASON_SEEK ||
                        oldPosition.mediaItemIndex != newPosition.mediaItemIndex ||
                        kotlin.math.abs(newPosition.positionMs - oldPosition.positionMs) > 750L
                    playbackClock?.sync(newPosition.positionMs, player.isPlaying, player.playbackParameters.speed,
                        discontinuity = resetTimeline)
                }

                override fun onPlayerError(error: PlaybackException) {
                    isBuffering = false
                    playbackClock?.sync(player.currentPosition, false, player.playbackParameters.speed)
                    latestOnError(error.localizedMessage ?: "Playback error (${error.errorCodeName})")
                }
            }
            player.addListener(listener)
            onDispose {
                player.removeListener(listener)
            }
        }
    }

    LaunchedEffect(activePlayer, isActive, repeatMode) {
        if (isActive && activePlayer != null) {
            activePlayer.repeatMode = repeatMode
        }
    }

    LaunchedEffect(activePlayer, isActive, speed) {
        if (isActive && activePlayer != null) {
            activePlayer.setPlaybackSpeed(speed)
        }
    }

    LaunchedEffect(activePlayer, isActive, url, mediaMeta, streamMimeType, subtitle) {
        val player = activePlayer ?: return@LaunchedEffect
        if (!isActive) return@LaunchedEffect

        if (url.isNullOrBlank()) {
            isBuffering = false
            if (!useBackgroundService || PlaybackManager.activeOwnerId == ownerId) {
                player.stop()
                player.clearMediaItems()
            }
            playbackClock?.sync(0L, false, speed, discontinuity = true)
        } else {
            if (useBackgroundService && player is MediaController) {
                val same = PlaybackManager.isSameTrack(ownerId, url, player)
                isBuffering = if (same) player.playbackState == Player.STATE_BUFFERING else true
                val meta = mediaMeta ?: MediaTrackMeta(
                    id = url,
                    title = "MyDouyin",
                    artist = "媒体播放",
                    sourceLabel = "MyDouyin"
                )
                PlaybackManager.playTrack(
                    controller = player,
                    ownerId = ownerId,
                    url = url,
                    meta = meta,
                    repeatMode = repeatMode,
                    speed = speed,
                    playWhenReady = isPlayingRequested,
                    initialPositionMs = initialPositionMs
                )
                PlaybackManager.setSkipHandlers(ownerId, onSkipNext, onSkipPrevious)
            } else {
                isBuffering = true
                player.repeatMode = repeatMode
                player.setPlaybackSpeed(speed)
                val itemBuilder = MediaItem.Builder().setUri(url)
                if (subtitle != null) itemBuilder.setSubtitleConfigurations(listOf(subtitle))
                if (streamMimeType != null) {
                    itemBuilder.setMimeType(streamMimeType)
                } else if (url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)) {
                    itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
                }
                val item = itemBuilder.build()
                if (initialPositionMs > 0L) {
                    player.setMediaItem(item, initialPositionMs)
                } else {
                    player.setMediaItem(item)
                }
                player.prepare()
                player.playWhenReady = isPlayingRequested
                if (isPlayingRequested) {
                    player.play()
                }
            }
        }
    }

    LaunchedEffect(activePlayer, isActive, onSkipNext, onSkipPrevious) {
        if (useBackgroundService && isActive) {
            PlaybackManager.setSkipHandlers(ownerId, onSkipNext, onSkipPrevious)
        }
    }

    LaunchedEffect(activePlayer, isActive, isPlayingRequested) {
        val player = activePlayer ?: return@LaunchedEffect
        if (!isActive) return@LaunchedEffect
        if (useBackgroundService && PlaybackManager.activeOwnerId != ownerId) return@LaunchedEffect

        if (isPlayingRequested) {
            player.playWhenReady = true
            player.play()
        } else {
            player.pause()
        }
        playbackClock?.sync(player.currentPosition, isPlayingRequested && player.isPlaying, player.playbackParameters.speed)
    }

    LaunchedEffect(activePlayer, isActive, seekToMs) {
        val player = activePlayer ?: return@LaunchedEffect
        if (isActive && seekToMs != null && seekToMs >= 0L) {
            player.seekTo(seekToMs)
            onSeekConsumed()
        }
    }

    LaunchedEffect(activePlayer, isActive, url) {
        val player = activePlayer ?: return@LaunchedEffect
        while (isActive && !url.isNullOrBlank()) {
            val pos = player.currentPosition.coerceAtLeast(0L)
            val dur = player.duration.coerceAtLeast(0L)
            playbackClock?.sync(pos, player.isPlaying, player.playbackParameters.speed)
            onPositionUpdate(pos, dur)
            delay(250L)
        }
    }

    Box(modifier = modifier.clipToBounds().background(backgroundColor)) {
        AndroidView(
            factory = { ctx ->
                val view = LayoutInflater.from(ctx).inflate(R.layout.view_texture_player, null) as PlayerView
                view.useController = false
                view.resizeMode = displayMode
                view.keepScreenOn = true
                view.layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                view.player = if (isActive) activePlayer else null
                view
            },
            update = { view ->
                view.resizeMode = displayMode
                val desired = if (isActive) activePlayer else null
                if (view.player !== desired) {
                    view.player = desired
                }
            },
            onRelease = { view ->
                view.player = null
            },
            modifier = Modifier.fillMaxSize()
        )
        if (isBuffering && isActive && !url.isNullOrBlank()) {
            CircularProgressIndicator(
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}
