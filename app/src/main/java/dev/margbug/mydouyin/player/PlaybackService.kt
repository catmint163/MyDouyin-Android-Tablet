package dev.margbug.mydouyin.player

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.ListeningExecutorService
import com.google.common.util.concurrent.MoreExecutors
import dev.margbug.mydouyin.MainActivity
import dev.margbug.mydouyin.R
import dev.margbug.mydouyin.core.CoreManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var exoPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bitmapExecutor: ListeningExecutorService =
        MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

    override fun onCreate() {
        super.onCreate()
        serviceScope.launch {
            CoreManager.ensureStarted(applicationContext)
        }

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DouyinPlaybackCache.playbackFactory(this)))
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        exoPlayer = player

        val forwarding = FluidCloudForwardingPlayer(player)

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(CHANNEL_ID)
            .setChannelName(R.string.playback_channel_name)
            .build()
            .apply {
                setSmallIcon(R.drawable.ic_notification_play)
            }
        setMediaNotificationProvider(notificationProvider)

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        val sessionActivity = PendingIntent.getActivity(this, 0, launchIntent, piFlags)

        val session = MediaSession.Builder(this, forwarding)
            .setSessionActivity(sessionActivity)
            .setBitmapLoader(LocalArtworkBitmapLoader(bitmapExecutor))
            .build()
        mediaSession = session

        PlaybackManager.commandListener = {
            forwarding.notifySkipCommandsChanged()
        }
        PlaybackManager.isServiceRunning = true
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = exoPlayer
        val keepAlive = PlaybackManager.backgroundPlayEnabled &&
            player != null &&
            player.playWhenReady &&
            player.mediaItemCount > 0 &&
            player.playbackState != Player.STATE_ENDED &&
            player.playbackState != Player.STATE_IDLE
        if (!keepAlive) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        PlaybackManager.commandListener = null
        PlaybackManager.isServiceRunning = false
        serviceScope.cancel()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        exoPlayer = null
        bitmapExecutor.shutdownNow()
        super.onDestroy()
    }

    private inner class FluidCloudForwardingPlayer(
        delegate: ExoPlayer
    ) : ForwardingPlayer(delegate) {
        private val listeners = LinkedHashSet<Player.Listener>()

        init {
            delegate.addListener(object : Player.Listener {
                override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                    val enriched = buildCommands(availableCommands)
                    listeners.toList().forEach { it.onAvailableCommandsChanged(enriched) }
                }
            })
        }

        override fun addListener(listener: Player.Listener) {
            listeners.add(listener)
            super.addListener(listener)
        }

        override fun removeListener(listener: Player.Listener) {
            listeners.remove(listener)
            super.removeListener(listener)
        }

        fun notifySkipCommandsChanged() {
            val enriched = availableCommands
            listeners.toList().forEach { it.onAvailableCommandsChanged(enriched) }
        }

        private fun buildCommands(base: Player.Commands): Player.Commands {
            val builder = base.buildUpon()
            if (PlaybackManager.hasSkipNext()) {
                builder.add(COMMAND_SEEK_TO_NEXT)
                builder.add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            }
            if (PlaybackManager.hasSkipPrevious()) {
                builder.add(COMMAND_SEEK_TO_PREVIOUS)
                builder.add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            }
            return builder.build()
        }

        override fun getAvailableCommands(): Player.Commands {
            return buildCommands(super.getAvailableCommands())
        }

        override fun isCommandAvailable(command: Int): Boolean {
            return when (command) {
                COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM ->
                    PlaybackManager.hasSkipNext() || super.isCommandAvailable(command)
                COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM ->
                    PlaybackManager.hasSkipPrevious() || super.isCommandAvailable(command)
                else -> super.isCommandAvailable(command)
            }
        }

        override fun hasNextMediaItem(): Boolean {
            return PlaybackManager.hasSkipNext() || super.hasNextMediaItem()
        }

        override fun hasPreviousMediaItem(): Boolean {
            return PlaybackManager.hasSkipPrevious() || super.hasPreviousMediaItem()
        }

        override fun seekToNext() {
            if (PlaybackManager.hasSkipNext()) {
                PlaybackManager.dispatchSkipNext()
            } else {
                super.seekToNext()
            }
        }

        override fun seekToNextMediaItem() {
            if (PlaybackManager.hasSkipNext()) {
                PlaybackManager.dispatchSkipNext()
            } else {
                super.seekToNextMediaItem()
            }
        }

        override fun seekToPrevious() {
            if (PlaybackManager.hasSkipPrevious()) {
                PlaybackManager.dispatchSkipPrevious()
            } else {
                super.seekToPrevious()
            }
        }

        override fun seekToPreviousMediaItem() {
            if (PlaybackManager.hasSkipPrevious()) {
                PlaybackManager.dispatchSkipPrevious()
            } else {
                super.seekToPreviousMediaItem()
            }
        }
    }

    private class LocalArtworkBitmapLoader(
        private val executor: ListeningExecutorService
    ) : BitmapLoader {
        private val client = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()

        override fun supportsMimeType(mimeType: String): Boolean {
            return mimeType.startsWith("image/")
        }

        override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
            return executor.submit<Bitmap> {
                BitmapFactory.decodeByteArray(data, 0, data.size)
                    ?: throw IllegalArgumentException("Failed to decode artwork bytes")
            }
        }

        override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
            return executor.submit<Bitmap> {
                val req = Request.Builder().url(uri.toString()).get().build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Artwork HTTP ${resp.code}")
                    }
                    val bytes = resp.body?.bytes()
                        ?: throw IllegalStateException("Empty artwork body")
                    val opts = BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                        ?: throw IllegalArgumentException("Invalid artwork bitmap")
                    scaleDownIfNeeded(raw, 512)
                }
            }
        }

        private fun scaleDownIfNeeded(bmp: Bitmap, maxDim: Int): Bitmap {
            val w = bmp.width
            val h = bmp.height
            if (w <= maxDim && h <= maxDim) return bmp
            val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
            val nw = (w * ratio).toInt().coerceAtLeast(1)
            val nh = (h * ratio).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(bmp, nw, nh, true)
            if (scaled !== bmp) bmp.recycle()
            return scaled
        }
    }

    companion object {
        const val CHANNEL_ID = "mydouyin_playback"
    }
}
