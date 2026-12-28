package com.localvault.pangolock.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.localvault.pangolock.data.VaultItem
import com.localvault.pangolock.data.VaultMediaType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class PlaybackUiState(
    val activeItem: VaultItem? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1f,
    val errorMessage: String? = null,
    val isAudioMode: Boolean = false
)

/**
 * Manages the integrated Media3 ExoPlayer instance backed strictly by [EncryptedVaultDataSource].
 * No temporary plaintext files are ever written to disk.
 */
@OptIn(UnstableApi::class)
class VaultPlayerController(
    context: Context,
    blobsDir: File,
    keyProvider: () -> ByteArray?,
    private val scope: CoroutineScope
) {
    val player: ExoPlayer

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private var positionJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) startPositionPoller() else stopPositionPoller()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val duration = player.duration.takeIf { it > 0L } ?: _state.value.durationMs
            _state.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    durationMs = duration,
                    positionMs = player.currentPosition.coerceAtLeast(0L)
                )
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = "Impossibile riprodurre il file: ${error.errorCodeName}"
                )
            }
        }
    }

    init {
        val dataSourceFactory = EncryptedVaultDataSource.Factory(blobsDir, keyProvider)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setAllowedCapturePolicy(C.ALLOW_CAPTURE_BY_NONE)
            .build()

        player = ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        player.addListener(listener)
    }

    fun playItem(item: VaultItem, startPositionMs: Long = 0L, autoPlay: Boolean = true) {
        val safeStart = startPositionMs.coerceAtLeast(0L)
        val mediaItem = MediaItem.Builder()
            .setUri(EncryptedVaultDataSource.buildUri(item.blobFileName))
            .setMimeType(item.mimeType)
            .build()

        _state.value = PlaybackUiState(
            activeItem = item,
            isPlaying = false,
            isBuffering = true,
            positionMs = safeStart,
            durationMs = item.durationMs ?: 0L,
            playbackSpeed = 1f,
            errorMessage = null,
            isAudioMode = item.mediaType == VaultMediaType.AUDIO
        )

        player.setPlaybackSpeed(1f)
        player.setMediaItem(mediaItem)
        if (safeStart > 0L) {
            player.seekTo(safeStart)
        }
        player.prepare()
        player.playWhenReady = autoPlay
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        player.setPlaybackSpeed(clamped)
        _state.update { it.copy(playbackSpeed = clamped) }
    }

    fun updateActiveItemMetadata(updated: VaultItem) {
        _state.update { current ->
            if (current.activeItem?.id == updated.id) current.copy(activeItem = updated) else current
        }
    }

    fun togglePlayPause() {
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
            }
            player.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val duration = player.duration.takeIf { it > 0L } ?: _state.value.durationMs
        val clamped = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        player.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    fun seekBy(deltaMs: Long) {
        seekTo(player.currentPosition + deltaMs)
    }

    fun stopAndClear() {
        stopPositionPoller()
        player.setPlaybackSpeed(1f)
        player.stop()
        player.clearMediaItems()
        _state.value = PlaybackUiState()
    }

    fun release() {
        stopPositionPoller()
        player.removeListener(listener)
        player.release()
    }

    private fun startPositionPoller() {
        if (positionJob?.isActive == true) return
        positionJob = scope.launch {
            while (isActive) {
                val duration = player.duration.takeIf { it > 0L } ?: _state.value.durationMs
                _state.update {
                    it.copy(
                        positionMs = player.currentPosition.coerceAtLeast(0L),
                        durationMs = duration
                    )
                }
                delay(250L)
            }
        }
    }

    private fun stopPositionPoller() {
        positionJob?.cancel()
        positionJob = null
    }
}
