package com.localvault.pangolock.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.media.AudioManager
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.Build
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewParent
import android.view.Window
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.BrightnessMedium
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.localvault.pangolock.R
import com.localvault.pangolock.crypto.ChunkedVaultCrypto
import com.localvault.pangolock.data.VaultItem
import com.localvault.pangolock.player.PlaybackUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.Arrays
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun DockedAudioMiniPlayer(
    state: PlaybackUiState,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val item = state.activeItem ?: return
    val progress = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onExpand),
        color = VaultColors.SurfaceElevated,
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            LinearProgressIndicator(
                progress = { progress },
                color = VaultColors.AudioBadge,
                trackColor = VaultColors.Border,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(VaultColors.AudioBadge.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AudioFile,
                        contentDescription = null,
                        tint = VaultColors.AudioBadge,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = VaultColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${formatDuration(state.positionMs)} / ${formatDuration(state.durationMs)} • ${stringResource(R.string.player_streaming_ram)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.TextSecondary,
                        maxLines = 1
                    )
                }
                if (state.isBuffering) {
                    CircularProgressIndicator(
                        color = VaultColors.AudioBadge,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                } else {
                    IconButton(onClick = onTogglePlayPause) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = stringResource(if (state.isPlaying) R.string.common_pause else R.string.common_play),
                            tint = VaultColors.TextPrimary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.player_close_audio),
                        tint = VaultColors.TextSecondary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioPlayerSheet(
    state: PlaybackUiState,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onStop: () -> Unit
) {
    val item = state.activeItem ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isDragging by remember { mutableStateOf(false) }
    var dragPosition by remember { mutableFloatStateOf(0f) }

    val durationFloat = state.durationMs.coerceAtLeast(1L).toFloat()
    val sliderValue = if (isDragging) dragPosition else state.positionMs.toFloat().coerceIn(0f, durationFloat)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = VaultColors.Surface
    ) {
        HardenDialogWindow()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(VaultColors.AudioBadge.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.AudioFile,
                    contentDescription = null,
                    tint = VaultColors.AudioBadge,
                    modifier = Modifier.size(56.dp)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = item.name,
                style = MaterialTheme.typography.titleLarge,
                color = VaultColors.TextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = VaultColors.Primary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "${stringResource(R.string.player_audio_badge)} • ${formatFileSize(item.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary
                )
            }

            if (state.errorMessage != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = state.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.Danger,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Slider(
                value = sliderValue,
                onValueChange = {
                    isDragging = true
                    dragPosition = it
                },
                onValueChangeFinished = {
                    onSeekTo(dragPosition.toLong())
                    isDragging = false
                },
                valueRange = 0f..durationFloat,
                colors = SliderDefaults.colors(
                    thumbColor = VaultColors.AudioBadge,
                    activeTrackColor = VaultColors.AudioBadge,
                    inactiveTrackColor = VaultColors.Border
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatDuration(sliderValue.toLong()),
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary
                )
                Text(
                    text = formatDuration(state.durationMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                IconButton(
                    onClick = { onSeekBy(-10_000L) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Replay10,
                        contentDescription = stringResource(R.string.player_seek_back_desc),
                        tint = VaultColors.TextPrimary,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(VaultColors.AudioBadge)
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center
                ) {
                    if (state.isBuffering) {
                        CircularProgressIndicator(
                            color = Color.Black,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(26.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = stringResource(if (state.isPlaying) R.string.common_pause else R.string.common_play),
                            tint = Color.Black,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                IconButton(
                    onClick = { onSeekBy(10_000L) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Forward10,
                        contentDescription = stringResource(R.string.player_seek_fwd_desc),
                        tint = VaultColors.TextPrimary,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            IconButton(onClick = {
                onStop()
                onDismiss()
            }) {
                Icon(
                    imageVector = Icons.Outlined.Stop,
                    contentDescription = stringResource(R.string.common_stop),
                    tint = VaultColors.TextSecondary
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@SuppressLint("ClickableViewAccessibility", "InflateParams")
private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

private fun findDialogWindow(view: View): Window? {
    var parent: ViewParent? = view.parent
    while (parent != null) {
        if (parent is DialogWindowProvider) return parent.window
        parent = parent.parent
    }
    return null
}

private fun decodeViewerBitmapOffMain(bytes: ByteArray, maxDim: Int = 4096): Bitmap? {
    if (bytes.isEmpty()) return null
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val longest = max(w, h)
                if (longest > maxDim && w > 0 && h > 0) {
                    val ratio = maxDim.toFloat() / longest.toFloat()
                    decoder.setTargetSize(
                        (w * ratio).roundToInt().coerceAtLeast(1),
                        (h * ratio).roundToInt().coerceAtLeast(1)
                    )
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            val longest = max(bounds.outWidth, bounds.outHeight)
            while (longest / sample > maxDim) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }
    }.getOrNull()
}

@Composable
internal fun FileInfoDialog(
    item: VaultItem,
    folderPath: String,
    resolution: String? = null,
    onDismiss: () -> Unit
) {
    val dateText = remember(item.createdAt) {
        runCatching { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.createdAt)) }
            .getOrDefault("-")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceElevated,
        title = {
            HardenDialogWindow()
            Text(stringResource(R.string.info_dialog_title), color = VaultColors.TextPrimary)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoRow(stringResource(R.string.info_name), item.name)
                InfoRow(stringResource(R.string.info_folder), folderPath)
                InfoRow(stringResource(R.string.info_type), item.mimeType)
                InfoRow(stringResource(R.string.info_size), formatFileSize(item.sizeBytes))
                item.durationMs?.takeIf { it > 0L }?.let {
                    InfoRow(stringResource(R.string.info_duration), formatDuration(it))
                }
                if (!resolution.isNullOrBlank()) {
                    InfoRow(stringResource(R.string.info_resolution), resolution)
                }
                InfoRow(stringResource(R.string.info_added), dateText)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_ok), color = VaultColors.Primary)
            }
        }
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = VaultColors.TextSecondary)
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = VaultColors.TextPrimary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun ConfirmViewerDeleteDialog(
    itemName: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceElevated,
        title = {
            HardenDialogWindow()
            Text(stringResource(R.string.home_delete_file), color = VaultColors.TextPrimary)
        },
        text = {
            Text(stringResource(R.string.home_delete_file_msg, itemName), color = VaultColors.TextSecondary)
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.common_delete), color = VaultColors.Danger)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel), color = VaultColors.TextSecondary)
            }
        }
    )
}

private val PDF_NIGHT_COLOR_FILTER = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -0.86f, 0f, 0f, 0f, 232f,
            0f, -0.86f, 0f, 0f, 232f,
            0f, 0f, -0.86f, 0f, 232f,
            0f, 0f, 0f, 1f, 0f
        )
    )
)

@Composable
fun VideoPlayerDialog(
    item: VaultItem,
    player: ExoPlayer,
    playbackState: PlaybackUiState,
    items: List<VaultItem>,
    currentIndex: Int,
    folderPath: String,
    onNavigate: (Int) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val hostActivity = context.findActivity()
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val dismissThresholdPx = with(LocalDensity.current) { 120.dp.toPx() }
    var activeDialogWindow by remember { mutableStateOf<Window?>(null) }
    var isLandscapeLocked by remember { mutableStateOf(false) }
    var isTouchLocked by remember { mutableStateOf(false) }
    var showUnlockPill by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var zoomScale by remember(item.id) { mutableFloatStateOf(1f) }
    var isFillMode by remember(item.id) { mutableStateOf(false) }
    var resetSignal by remember(item.id) { mutableIntStateOf(0) }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    var isScrubbing by remember(item.id) { mutableStateOf(false) }
    var scrubPosition by remember(item.id) { mutableFloatStateOf(0f) }

    // Brief visual feedback pulse when tapping/double-tapping -10s / +10s.
    var seekPulseSide by remember { mutableIntStateOf(0) } // -1 left, +1 right, 0 none
    var seekPulseTick by remember { mutableIntStateOf(0) }

    // Live horizontal swipe hint when changing videos.
    var swipeHintText by remember { mutableStateOf<String?>(null) }

    // Flagship gestures: pull-down-to-dismiss, vertical brightness/volume HUD, press-and-hold 2x.
    var dismissOffsetY by remember(item.id) { mutableFloatStateOf(0f) }
    var hudKind by remember { mutableIntStateOf(0) } // 0 none, 1 brightness, 2 volume
    var hudValue by remember { mutableFloatStateOf(0f) }
    var hudTick by remember { mutableIntStateOf(0) }
    var isTemp2x by remember { mutableStateOf(false) }
    var preTempSpeed by remember { mutableFloatStateOf(1f) }

    val latestIndex by rememberUpdatedState(currentIndex)
    val latestCount by rememberUpdatedState(items.size)
    val latestTouchLocked by rememberUpdatedState(isTouchLocked)
    val latestIsPlaying by rememberUpdatedState(playbackState.isPlaying)
    val latestPlaybackSpeed by rememberUpdatedState(playbackState.playbackSpeed)
    val latestOnNavigate by rememberUpdatedState(onNavigate)
    val latestOnSeekBy by rememberUpdatedState(onSeekBy)
    val latestOnTogglePlayPause by rememberUpdatedState(onTogglePlayPause)
    val latestOnSetPlaybackSpeed by rememberUpdatedState(onSetPlaybackSpeed)
    val latestOnClose by rememberUpdatedState(onClose)

    // Keep screen awake strictly while video is actively playing; clear on pause/end/dispose.
    LaunchedEffect(playbackState.isPlaying, playerViewRef) {
        playerViewRef?.keepScreenOn = playbackState.isPlaying
    }
    DisposableEffect(Unit) {
        onDispose {
            playerViewRef?.keepScreenOn = false
            activeDialogWindow?.let { win ->
                val attrs = win.attributes
                attrs.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                win.attributes = attrs
            }
            if (isTemp2x) {
                latestOnSetPlaybackSpeed(preTempSpeed)
            }
            hostActivity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    LaunchedEffect(hudTick) {
        if (hudTick > 0) {
            delay(700L)
            hudKind = 0
        }
    }

    LaunchedEffect(showUnlockPill) {
        if (showUnlockPill) {
            delay(2_600L)
            showUnlockPill = false
        }
    }

    // Auto-hide minimal overlay after 3.5s while playing.
    LaunchedEffect(controlsVisible, playbackState.isPlaying, interactionTick, isScrubbing, isTouchLocked) {
        if (controlsVisible && playbackState.isPlaying && !isScrubbing && !isTouchLocked) {
            delay(3_500L)
            controlsVisible = false
        }
    }

    // Clear seek fade pulse after 650ms.
    LaunchedEffect(seekPulseTick) {
        if (seekPulseTick > 0) {
            delay(650L)
            seekPulseSide = 0
        }
    }

    // Reset surface zoom/pan when switching videos or tapping zoom pill.
    LaunchedEffect(item.id, resetSignal) {
        playerViewRef?.videoSurfaceView?.let { surface ->
            surface.scaleX = 1f
            surface.scaleY = 1f
            surface.translationX = 0f
            surface.translationY = 0f
        }
        zoomScale = 1f
    }

    LaunchedEffect(isFillMode, playerViewRef) {
        playerViewRef?.resizeMode = if (isFillMode) {
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        } else {
            AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
    }

    fun triggerSeekFeedback(side: Int) {
        seekPulseSide = side
        seekPulseTick += 1
        interactionTick += 1
        latestOnSeekBy(if (side < 0) -10_000L else 10_000L)
    }

    val durationFloat = playbackState.durationMs.coerceAtLeast(1L).toFloat()
    val sliderValue = if (isScrubbing) {
        scrubPosition
    } else {
        playbackState.positionMs.toFloat().coerceIn(0f, durationFloat)
    }

    val nextVideoHint = stringResource(R.string.player_next_video)
    val prevVideoHint = stringResource(R.string.player_prev_video)

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            securePolicy = SecureFlagPolicy.SecureOn
        )
    ) {
        HardenDialogWindow()
        val dialogView = LocalView.current
        DisposableEffect(dialogView) {
            activeDialogWindow = findDialogWindow(dialogView)
            onDispose {
                activeDialogWindow?.let { win ->
                    val attrs = win.attributes
                    attrs.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    win.attributes = attrs
                }
            }
        }
        val dismissProgress = (dismissOffsetY / 520f).coerceIn(0f, 1f)
        val dismissScale = 1f - (dismissProgress * 0.14f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = (1f - dismissProgress * 0.55f).coerceIn(0.45f, 1f)))
        ) {
            AndroidView(
                factory = { ctx ->
                    val playerView = (LayoutInflater.from(ctx).inflate(R.layout.view_vault_player, null) as PlayerView).apply {
                        this.player = player
                        useController = false
                        clipChildren = true
                        clipToPadding = true
                    }

                    var currentScale = 1f
                    var transX = 0f
                    var transY = 0f
                    var downX = 0f
                    var downY = 0f
                    var lastTouchX = 0f
                    var lastTouchY = 0f
                    var isPanningZoom = false
                    var isSwipingVideo = false
                    var isEdgeAdjust = 0 // 0 none, 1 brightness, 2 volume
                    var isDismissDrag = false
                    var edgeStartVal = 0f
                    var lastAppliedVol = -1

                    fun applySurfaceTransform() {
                        val surface = playerView.videoSurfaceView ?: return
                        val maxTx = (playerView.width * (currentScale - 1f)) / 2f
                        val maxTy = (playerView.height * (currentScale - 1f)) / 2f
                        transX = transX.coerceIn(-maxTx, maxTx)
                        transY = transY.coerceIn(-maxTy, maxTy)
                        surface.scaleX = currentScale
                        surface.scaleY = currentScale
                        surface.translationX = transX
                        surface.translationY = transY
                        zoomScale = currentScale
                    }

                    val scaleDetector = ScaleGestureDetector(
                        ctx,
                        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                            override fun onScale(detector: ScaleGestureDetector): Boolean {
                                currentScale = (currentScale * detector.scaleFactor).coerceIn(1f, 4f)
                                if (currentScale <= 1.02f) {
                                    currentScale = 1f
                                    transX = 0f
                                    transY = 0f
                                }
                                applySurfaceTransform()
                                return true
                            }
                        }
                    )

                    val gestureDetector = GestureDetector(
                        ctx,
                        object : GestureDetector.SimpleOnGestureListener() {
                            override fun onDown(e: MotionEvent): Boolean = true

                            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                                if (latestTouchLocked) {
                                    showUnlockPill = true
                                    return true
                                }
                                controlsVisible = !controlsVisible
                                if (controlsVisible) interactionTick += 1
                                return true
                            }

                            override fun onDoubleTap(e: MotionEvent): Boolean {
                                if (latestTouchLocked) {
                                    showUnlockPill = true
                                    return true
                                }
                                val width = playerView.width.coerceAtLeast(1)
                                when {
                                    e.x < width * 0.35f -> triggerSeekFeedback(-1)
                                    e.x > width * 0.65f -> triggerSeekFeedback(+1)
                                    else -> {
                                        latestOnTogglePlayPause()
                                        interactionTick += 1
                                    }
                                }
                                return true
                            }

                            override fun onLongPress(e: MotionEvent) {
                                if (latestTouchLocked || isSwipingVideo || isEdgeAdjust != 0 || isDismissDrag || currentScale > 1.02f) {
                                    return
                                }
                                if (latestIsPlaying && !isTemp2x) {
                                    preTempSpeed = latestPlaybackSpeed
                                    isTemp2x = true
                                    latestOnSetPlaybackSpeed(2f)
                                }
                            }
                        }
                    )

                    playerView.setOnTouchListener { _, event ->
                        if (latestTouchLocked) {
                            if (event.actionMasked == MotionEvent.ACTION_UP) {
                                showUnlockPill = true
                            }
                            return@setOnTouchListener true
                        }
                        // Keep local scale synchronized after video switch or reset pill click.
                        if (zoomScale == 1f && currentScale > 1f) {
                            currentScale = 1f
                            transX = 0f
                            transY = 0f
                        }

                        scaleDetector.onTouchEvent(event)
                        gestureDetector.onTouchEvent(event)

                        if (event.pointerCount >= 2 || scaleDetector.isInProgress) {
                            isPanningZoom = false
                            isSwipingVideo = false
                            isEdgeAdjust = 0
                            isDismissDrag = false
                            dismissOffsetY = 0f
                            swipeHintText = null
                            if (isTemp2x) {
                                isTemp2x = false
                                latestOnSetPlaybackSpeed(preTempSpeed)
                            }
                            return@setOnTouchListener true
                        }

                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                downX = event.x
                                downY = event.y
                                lastTouchX = event.x
                                lastTouchY = event.y
                                isPanningZoom = false
                                isSwipingVideo = false
                                isEdgeAdjust = 0
                                isDismissDrag = false
                                lastAppliedVol = -1
                                swipeHintText = null
                            }
                            MotionEvent.ACTION_MOVE -> {
                                if (isTemp2x) {
                                    return@setOnTouchListener true
                                }
                                if (currentScale > 1.02f) {
                                    val dx = event.x - lastTouchX
                                    val dy = event.y - lastTouchY
                                    if (abs(dx) > 3f || abs(dy) > 3f || isPanningZoom) {
                                        isPanningZoom = true
                                        transX += dx
                                        transY += dy
                                        lastTouchX = event.x
                                        lastTouchY = event.y
                                        applySurfaceTransform()
                                    }
                                } else {
                                    val totalDx = event.x - downX
                                    val totalDy = event.y - downY
                                    val viewW = playerView.width.coerceAtLeast(1)
                                    val viewH = playerView.height.coerceAtLeast(1)

                                    if (!isSwipingVideo && isEdgeAdjust == 0 && !isDismissDrag) {
                                        if (latestCount > 1 && abs(totalDx) > 45f && abs(totalDx) > abs(totalDy) * 1.3f) {
                                            isSwipingVideo = true
                                        } else if (abs(totalDy) > 36f && abs(totalDy) > abs(totalDx) * 1.3f) {
                                            when {
                                                downX < viewW * 0.30f -> {
                                                    isEdgeAdjust = 1
                                                    val cur = activeDialogWindow?.attributes?.screenBrightness ?: -1f
                                                    edgeStartVal = if (cur >= 0f) cur else 0.5f
                                                }
                                                downX > viewW * 0.70f -> {
                                                    isEdgeAdjust = 2
                                                    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                                    val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                                    edgeStartVal = curVol.toFloat() / maxVol.toFloat()
                                                    lastAppliedVol = curVol
                                                }
                                                totalDy > 0f -> {
                                                    isDismissDrag = true
                                                }
                                            }
                                        }
                                    }

                                    when {
                                        isSwipingVideo -> {
                                            swipeHintText = when {
                                                totalDx < 0 && latestIndex < latestCount - 1 -> nextVideoHint
                                                totalDx > 0 && latestIndex > 0 -> prevVideoHint
                                                else -> null
                                            }
                                        }
                                        isEdgeAdjust == 1 -> {
                                            val deltaFrac = -totalDy / (viewH * 0.6f)
                                            val next = (edgeStartVal + deltaFrac).coerceIn(0.02f, 1f)
                                            activeDialogWindow?.let { win ->
                                                val attrs = win.attributes
                                                attrs.screenBrightness = next
                                                win.attributes = attrs
                                            }
                                            hudKind = 1
                                            hudValue = next
                                            hudTick += 1
                                        }
                                        isEdgeAdjust == 2 -> {
                                            val deltaFrac = -totalDy / (viewH * 0.6f)
                                            val next = (edgeStartVal + deltaFrac).coerceIn(0f, 1f)
                                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                            val targetVol = (next * maxVol).roundToInt().coerceIn(0, maxVol)
                                            if (targetVol != lastAppliedVol) {
                                                lastAppliedVol = targetVol
                                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                                            }
                                            hudKind = 2
                                            hudValue = next
                                            hudTick += 1
                                        }
                                        isDismissDrag -> {
                                            dismissOffsetY = totalDy.coerceAtLeast(0f)
                                        }
                                    }
                                }
                            }
                            MotionEvent.ACTION_UP -> {
                                if (isTemp2x) {
                                    isTemp2x = false
                                    latestOnSetPlaybackSpeed(preTempSpeed)
                                } else if (isDismissDrag) {
                                    if (dismissOffsetY >= dismissThresholdPx) {
                                        dismissOffsetY = 0f
                                        latestOnClose()
                                    } else {
                                        dismissOffsetY = 0f
                                    }
                                } else if (isSwipingVideo && latestCount > 1) {
                                    val totalDx = event.x - downX
                                    val totalDy = event.y - downY
                                    if (abs(totalDx) > 130f && abs(totalDx) > abs(totalDy) * 1.3f) {
                                        if (totalDx < 0 && latestIndex < latestCount - 1) {
                                            latestOnNavigate(latestIndex + 1)
                                        } else if (totalDx > 0 && latestIndex > 0) {
                                            latestOnNavigate(latestIndex - 1)
                                        }
                                    }
                                }
                                isPanningZoom = false
                                isSwipingVideo = false
                                isEdgeAdjust = 0
                                isDismissDrag = false
                                swipeHintText = null
                            }
                            MotionEvent.ACTION_CANCEL -> {
                                if (isTemp2x) {
                                    isTemp2x = false
                                    latestOnSetPlaybackSpeed(preTempSpeed)
                                }
                                isPanningZoom = false
                                isSwipingVideo = false
                                isEdgeAdjust = 0
                                isDismissDrag = false
                                dismissOffsetY = 0f
                                swipeHintText = null
                            }
                        }
                        true
                    }

                    playerViewRef = playerView
                    playerView
                },
                update = { view ->
                    if (view.player !== player) {
                        view.player = player
                    }
                    playerViewRef = view
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = dismissScale
                        scaleY = dismissScale
                        translationY = dismissOffsetY
                    }
            )

            // Temporary press-and-hold 2x speed pill.
            AnimatedVisibility(
                visible = isTemp2x,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 24.dp)
            ) {
                Text(
                    text = "2× ▸▸",
                    style = MaterialTheme.typography.labelLarge,
                    color = VaultColors.OnPrimary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(VaultColors.Primary.copy(alpha = 0.92f))
                        .padding(horizontal = 16.dp, vertical = 7.dp)
                )
            }

            // In-tree frosted obsidian vertical HUD pill for brightness (left) / volume (right).
            AnimatedVisibility(
                visible = hudKind != 0,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(if (hudKind == 1) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 24.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 14.dp)
                ) {
                    Icon(
                        imageVector = if (hudKind == 1) Icons.Outlined.BrightnessMedium else Icons.Outlined.VolumeUp,
                        contentDescription = null,
                        tint = VaultColors.Primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Box(
                        modifier = Modifier
                            .width(6.dp)
                            .height(104.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(hudValue.coerceIn(0f, 1f))
                                .clip(RoundedCornerShape(999.dp))
                                .background(VaultColors.Primary)
                        )
                    }
                    Text(
                        text = "${(hudValue * 100f).roundToInt().coerceIn(0, 100)}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }

            // Double-tap seek soft fade pulses (visible even when controls are hidden).
            AnimatedVisibility(
                visible = seekPulseSide < 0,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .fillMaxWidth(0.32f)
                    .fillMaxSize()
                    .align(Alignment.CenterStart)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color.Black.copy(alpha = 0.58f), Color.Transparent)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Outlined.Replay10,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(36.dp)
                        )
                        Text("-10s", style = MaterialTheme.typography.labelMedium, color = Color.White)
                    }
                }
            }

            AnimatedVisibility(
                visible = seekPulseSide > 0,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .fillMaxWidth(0.32f)
                    .fillMaxSize()
                    .align(Alignment.CenterEnd)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.58f))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Outlined.Forward10,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(36.dp)
                        )
                        Text("+10s", style = MaterialTheme.typography.labelMedium, color = Color.White)
                    }
                }
            }

            // Live swipe hint pill when dragging horizontally to switch videos.
            swipeHintText?.let { hint ->
                Text(
                    text = hint,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 74.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .border(1.dp, VaultColors.Primary.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }

            // Minimal Compose Overlay: top bar + soft left/right -10s/+10s fade zones + center Play/Pause + clean bottom slider.
            AnimatedVisibility(
                visible = controlsVisible && !isTouchLocked,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Soft left -10s tap zone
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.26f)
                            .fillMaxSize()
                            .align(Alignment.CenterStart)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent)
                                )
                            )
                            .clickable(
                                interactionSource = null,
                                indication = null
                            ) { triggerSeekFeedback(-1) },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Outlined.Replay10,
                                contentDescription = stringResource(R.string.player_seek_back_desc),
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(30.dp)
                            )
                            Text(
                                text = "-10s",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }
                    }

                    // Soft right +10s tap zone
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.26f)
                            .fillMaxSize()
                            .align(Alignment.CenterEnd)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f))
                                )
                            )
                            .clickable(
                                interactionSource = null,
                                indication = null
                            ) { triggerSeekFeedback(+1) },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Outlined.Forward10,
                                contentDescription = stringResource(R.string.player_seek_fwd_desc),
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(30.dp)
                            )
                            Text(
                                text = "+10s",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }
                    }

                    // Single frosted center Play / Pause button
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                            .clickable {
                                interactionTick += 1
                                onTogglePlayPause()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (playbackState.isBuffering) {
                            CircularProgressIndicator(
                                color = VaultColors.Primary,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(28.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (playbackState.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription = stringResource(if (playbackState.isPlaying) R.string.common_pause else R.string.common_play),
                                tint = Color.White,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }

                    // Top bar with soft gradient and status bar inset
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                                )
                            )
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 10.dp)
                            .align(Alignment.TopCenter),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onClose) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.player_close_video),
                                tint = Color.White
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val swipeSuffix = stringResource(R.string.player_swipe_hint)
                            val subtitle = buildString {
                                if (items.size > 1) append("${currentIndex + 1} / ${items.size} • ")
                                append(formatFileSize(item.sizeBytes))
                                if (items.size > 1) append(" • $swipeSuffix")
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.75f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (zoomScale > 1.05f) {
                            Text(
                                text = String.format(Locale.getDefault(), "%.1f×", zoomScale),
                                style = MaterialTheme.typography.labelMedium,
                                color = VaultColors.OnPrimary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(VaultColors.Primary)
                                    .clickable { resetSignal += 1 }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        IconButton(onClick = onToggleFavorite) {
                            Icon(
                                imageVector = if (item.isFavorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                                contentDescription = stringResource(if (item.isFavorite) R.string.fav_remove else R.string.fav_add),
                                tint = if (item.isFavorite) Color(0xFFFBBF24) else Color.White
                            )
                        }
                        IconButton(onClick = {
                            interactionTick += 1
                            showInfoDialog = true
                        }) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = stringResource(R.string.info_dialog_title),
                                tint = Color.White
                            )
                        }
                        IconButton(onClick = {
                            interactionTick += 1
                            showDeleteDialog = true
                        }) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = stringResource(R.string.common_delete),
                                tint = Color.White
                            )
                        }
                    }

                    // Bottom scrub bar cleanly above Pixel 10 Pro virtual navigation bar / gesture pill
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                                )
                            )
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp)
                            .padding(top = 12.dp, bottom = 14.dp)
                            .align(Alignment.BottomCenter)
                    ) {
                        Slider(
                            value = sliderValue,
                            onValueChange = {
                                isScrubbing = true
                                scrubPosition = it
                                interactionTick += 1
                            },
                            onValueChangeFinished = {
                                onSeekTo(scrubPosition.toLong())
                                isScrubbing = false
                                interactionTick += 1
                            },
                            valueRange = 0f..durationFloat,
                            colors = SliderDefaults.colors(
                                thumbColor = VaultColors.Primary,
                                activeTrackColor = VaultColors.Primary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatDuration(sliderValue.toLong()),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
                                val speedLabel = if (playbackState.playbackSpeed % 1f == 0f) {
                                    "${playbackState.playbackSpeed.toInt()}×"
                                } else {
                                    "${playbackState.playbackSpeed}×"
                                }
                                Text(
                                    text = speedLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (playbackState.playbackSpeed != 1f) VaultColors.OnPrimary else Color.White,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(
                                            if (playbackState.playbackSpeed != 1f) VaultColors.Primary
                                            else Color.White.copy(alpha = 0.16f)
                                        )
                                        .clickable {
                                            interactionTick += 1
                                            val curIdx = speeds.indexOfFirst { abs(it - playbackState.playbackSpeed) < 0.05f }
                                            val next = speeds[(curIdx + 1) % speeds.size]
                                            onSetPlaybackSpeed(next)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                                IconButton(
                                    onClick = {
                                        interactionTick += 1
                                        isFillMode = !isFillMode
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isFillMode) Icons.Outlined.AspectRatio else Icons.Outlined.CropFree,
                                        contentDescription = stringResource(if (isFillMode) R.string.player_fit else R.string.player_fill),
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        interactionTick += 1
                                        isLandscapeLocked = !isLandscapeLocked
                                        hostActivity?.requestedOrientation = if (isLandscapeLocked) {
                                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                        } else {
                                            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                        }
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ScreenRotation,
                                        contentDescription = stringResource(R.string.player_rotate),
                                        tint = if (isLandscapeLocked) VaultColors.Primary else Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        isTouchLocked = true
                                        controlsVisible = false
                                        showUnlockPill = true
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Lock,
                                        contentDescription = stringResource(R.string.player_touch_lock),
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Text(
                                text = formatDuration(playbackState.durationMs),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.72f)
                            )
                        }
                    }
                }
            }

            // Floating unlock pill when screen touch-lock is active.
            AnimatedVisibility(
                visible = isTouchLocked && showUnlockPill,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 18.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .border(1.dp, VaultColors.Primary.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                        .clickable {
                            isTouchLocked = false
                            showUnlockPill = false
                            controlsVisible = true
                            interactionTick += 1
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LockOpen,
                        contentDescription = stringResource(R.string.player_touch_unlock),
                        tint = VaultColors.Primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.player_touch_unlock),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                }
            }

            if (playbackState.errorMessage != null) {
                Text(
                    text = playbackState.errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = VaultColors.Danger,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                        .background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
                        .padding(16.dp)
                )
            }
        }
    }

    if (showInfoDialog) {
        FileInfoDialog(item = item, folderPath = folderPath, onDismiss = { showInfoDialog = false })
    }
    if (showDeleteDialog) {
        ConfirmViewerDeleteDialog(
            itemName = item.name,
            onDismiss = { showDeleteDialog = false },
            onConfirm = {
                showDeleteDialog = false
                onDelete()
            }
        )
    }
}

@Composable
fun ImageViewerDialog(
    item: VaultItem,
    imageBytes: ByteArray,
    items: List<VaultItem>,
    currentIndex: Int,
    folderPath: String,
    prevImageBytes: ByteArray? = null,
    nextImageBytes: ByteArray? = null,
    onNavigate: (Int) -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, imageBytes) {
        value = withContext(Dispatchers.Default) {
            decodeViewerBitmapOffMain(imageBytes)
        }
    }
    val prevBitmap by produceState<Bitmap?>(initialValue = null, prevImageBytes) {
        value = if (prevImageBytes != null) {
            withContext(Dispatchers.Default) { decodeViewerBitmapOffMain(prevImageBytes) }
        } else null
    }
    val nextBitmap by produceState<Bitmap?>(initialValue = null, nextImageBytes) {
        value = if (nextImageBytes != null) {
            withContext(Dispatchers.Default) { decodeViewerBitmapOffMain(nextImageBytes) }
        } else null
    }
    val imageBitmap = remember(bitmap) { bitmap?.asImageBitmap() }
    val prevImageBitmap = remember(prevBitmap) { prevBitmap?.asImageBitmap() }
    val nextImageBitmap = remember(nextBitmap) { nextBitmap?.asImageBitmap() }

    val dismissThresholdPx = with(LocalDensity.current) { 120.dp.toPx() }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    var scale by remember(imageBytes) { mutableFloatStateOf(1f) }
    var offset by remember(imageBytes) { mutableStateOf(Offset.Zero) }
    var rotationDegrees by remember(imageBytes) { mutableFloatStateOf(0f) }
    var swipeOffsetX by remember(imageBytes) { mutableFloatStateOf(0f) }
    var dismissOffsetY by remember(imageBytes) { mutableFloatStateOf(0f) }
    var swipeHintText by remember(imageBytes) { mutableStateOf<String?>(null) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(controlsVisible, interactionTick) {
        if (controlsVisible) {
            delay(3200L)
            controlsVisible = false
        }
    }

    val hasPrev = currentIndex > 0 && items.size > 1
    val hasNext = currentIndex < items.lastIndex && items.size > 1

    val currentHasPrev by rememberUpdatedState(hasPrev)
    val currentHasNext by rememberUpdatedState(hasNext)
    val currentIdx by rememberUpdatedState(currentIndex)
    val currentItemCount by rememberUpdatedState(items.size)
    val currentOnNavigate by rememberUpdatedState(onNavigate)
    val currentOnClose by rememberUpdatedState(onClose)

    fun clampOffset(candidate: Offset, targetScale: Float, size: IntSize): Offset {
        if (targetScale <= 1.001f || size.width == 0 || size.height == 0) {
            return Offset.Zero
        }
        val maxX = (size.width * (targetScale - 1f)) / 2f
        val maxY = (size.height * (targetScale - 1f)) / 2f
        return Offset(
            x = candidate.x.coerceIn(-maxX, maxX),
            y = candidate.y.coerceIn(-maxY, maxY)
        )
    }

    val nextPhotoHint = stringResource(R.string.player_next_photo)
    val prevPhotoHint = stringResource(R.string.player_prev_photo)
    val dismissProgress = (dismissOffsetY / 520f).coerceIn(0f, 1f)
    val dismissScale = 1f - (dismissProgress * 0.14f)

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            securePolicy = SecureFlagPolicy.SecureOn
        )
    ) {
        HardenDialogWindow()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = (1f - dismissProgress * 0.55f).coerceIn(0.45f, 1f)))
                .onSizeChanged { containerSize = it }
                .pointerInput(imageBytes) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var wasMultiTouch = false
                        var passedSlop = false
                        var isPanning = false
                        var isSwiping = false
                        var isDismissing = false
                        var totalDx = 0f
                        var totalDy = 0f
                        var currentSwipeX = 0f

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressedChanges = event.changes.filter { it.pressed }
                            if (pressedChanges.isEmpty()) break

                            if (pressedChanges.size >= 2) {
                                wasMultiTouch = true
                                if (isSwiping || isDismissing) {
                                    isSwiping = false
                                    isDismissing = false
                                    currentSwipeX = 0f
                                    swipeOffsetX = 0f
                                    dismissOffsetY = 0f
                                    swipeHintText = null
                                }
                                val oldScale = scale
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = false)
                                val newScale = (oldScale * zoomChange).coerceIn(1f, 5f)
                                val ratio = if (oldScale > 0f) newScale / oldScale else 1f
                                val center = Offset(
                                    containerSize.width / 2f,
                                    containerSize.height / 2f
                                )
                                val centroidOffset = if (centroid != Offset.Unspecified) {
                                    (centroid - center) * (1f - ratio)
                                } else {
                                    Offset.Zero
                                }
                                scale = newScale
                                offset = clampOffset(
                                    candidate = offset * ratio + panChange + centroidOffset,
                                    targetScale = newScale,
                                    size = containerSize
                                )
                                if (newScale > 1.05f && controlsVisible) {
                                    controlsVisible = false
                                }
                                event.changes.forEach { it.consume() }
                            } else {
                                val change = pressedChanges.first()
                                val delta = change.position - change.previousPosition
                                totalDx += delta.x
                                totalDy += delta.y

                                if (!passedSlop && hypot(totalDx, totalDy) > viewConfiguration.touchSlop) {
                                    passedSlop = true
                                    if (scale > 1.02f) {
                                        isPanning = true
                                    } else if (!wasMultiTouch && totalDy > 0f && abs(totalDy) > abs(totalDx) * 1.2f) {
                                        isDismissing = true
                                    } else if (!wasMultiTouch && currentItemCount > 1 && abs(totalDx) > abs(totalDy)) {
                                        isSwiping = true
                                    }
                                }

                                if (scale > 1.02f && (isPanning || wasMultiTouch)) {
                                    offset = clampOffset(offset + delta, scale, containerSize)
                                    change.consume()
                                } else if (isDismissing) {
                                    dismissOffsetY = totalDy.coerceAtLeast(0f)
                                    change.consume()
                                } else if (isSwiping) {
                                    val canMoveDir = (totalDx < 0f && currentHasNext) || (totalDx > 0f && currentHasPrev)
                                    currentSwipeX = if (canMoveDir) totalDx else totalDx * 0.22f
                                    swipeOffsetX = currentSwipeX
                                    swipeHintText = when {
                                        currentSwipeX < -64f && currentHasNext -> nextPhotoHint
                                        currentSwipeX > 64f && currentHasPrev -> prevPhotoHint
                                        else -> null
                                    }
                                    change.consume()
                                } else if (passedSlop) {
                                    change.consume()
                                }
                            }
                        }

                        if (isDismissing) {
                            if (dismissOffsetY >= dismissThresholdPx) {
                                dismissOffsetY = 0f
                                currentOnClose()
                            } else {
                                dismissOffsetY = 0f
                            }
                        } else if (isSwiping) {
                            if (currentSwipeX < -110f && currentHasNext) {
                                currentOnNavigate(currentIdx + 1)
                            } else if (currentSwipeX > 110f && currentHasPrev) {
                                currentOnNavigate(currentIdx - 1)
                            }
                            swipeOffsetX = 0f
                            swipeHintText = null
                        }
                        if (scale <= 1.02f) {
                            scale = 1f
                            offset = Offset.Zero
                        }
                    }
                }
                .pointerInput(imageBytes) {
                    detectTapGestures(
                        onTap = {
                            val nextVisible = !controlsVisible
                            controlsVisible = nextVisible
                            if (nextVisible) {
                                interactionTick += 1
                            }
                        },
                        onDoubleTap = { tapOffset ->
                            if (scale > 1.2f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                val targetScale = 2.5f
                                val center = Offset(
                                    containerSize.width / 2f,
                                    containerSize.height / 2f
                                )
                                scale = targetScale
                                offset = clampOffset(
                                    candidate = -(tapOffset - center) * (targetScale - 1f),
                                    targetScale = targetScale,
                                    size = containerSize
                                )
                                controlsVisible = false
                            }
                        }
                    )
                }
        ) {
            if (scale <= 1.02f && swipeOffsetX > 0f && prevImageBitmap != null && containerSize.width > 0) {
                Image(
                    bitmap = prevImageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = swipeOffsetX - containerSize.width.toFloat()
                        }
                )
            }
            if (scale <= 1.02f && swipeOffsetX < 0f && nextImageBitmap != null && containerSize.width > 0) {
                Image(
                    bitmap = nextImageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = swipeOffsetX + containerSize.width.toFloat()
                        }
                )
            }

            if (imageBitmap != null) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = stringResource(R.string.player_image_desc),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val effScale = if (scale > 1.02f) scale else dismissScale
                            scaleX = effScale
                            scaleY = effScale
                            rotationZ = rotationDegrees
                            translationX = if (scale > 1.02f) offset.x else swipeOffsetX
                            translationY = if (scale > 1.02f) offset.y else dismissOffsetY
                        }
                )
            } else {
                CircularProgressIndicator(
                    color = VaultColors.Primary,
                    strokeWidth = 2.dp,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Live swipe hint pill when dragging horizontally to switch photos.
            swipeHintText?.let { hint ->
                Text(
                    text = hint,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 74.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .border(1.dp, VaultColors.Primary.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }

            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Vertical inward-fading shadow-box side zones (drawn before top bar so Close stays on top).
                    if (scale <= 1.05f && items.size > 1) {
                        if (hasPrev) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.18f)
                                    .fillMaxHeight()
                                    .align(Alignment.CenterStart)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                Color.Black.copy(alpha = 0.52f),
                                                Color.Black.copy(alpha = 0.18f),
                                                Color.Transparent
                                            )
                                        )
                                    )
                                    .clickable(
                                        interactionSource = null,
                                        indication = null
                                    ) {
                                        interactionTick += 1
                                        onNavigate(currentIndex - 1)
                                    },
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                                    contentDescription = stringResource(R.string.common_previous),
                                    tint = Color.White.copy(alpha = 0.88f),
                                    modifier = Modifier
                                        .padding(start = 10.dp)
                                        .size(34.dp)
                                )
                            }
                        }

                        if (hasNext) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.18f)
                                    .fillMaxHeight()
                                    .align(Alignment.CenterEnd)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                Color.Transparent,
                                                Color.Black.copy(alpha = 0.18f),
                                                Color.Black.copy(alpha = 0.52f)
                                            )
                                        )
                                    )
                                    .clickable(
                                        interactionSource = null,
                                        indication = null
                                    ) {
                                        interactionTick += 1
                                        onNavigate(currentIndex + 1)
                                    },
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                    contentDescription = stringResource(R.string.common_next),
                                    tint = Color.White.copy(alpha = 0.88f),
                                    modifier = Modifier
                                        .padding(end = 10.dp)
                                        .size(34.dp)
                                )
                            }
                        }
                    }

                    // Top bar with soft vertical gradient and status bar inset.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                                )
                            )
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 10.dp)
                            .align(Alignment.TopCenter),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onClose) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.player_close_image),
                                tint = Color.White
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subtitle = buildString {
                                if (items.size > 1) append("${currentIndex + 1} / ${items.size} • ")
                                append("RAM • ${formatFileSize(item.sizeBytes)}")
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.72f)
                            )
                        }
                        if (scale > 1.05f) {
                            Text(
                                text = String.format(Locale.getDefault(), "%.1f×", scale),
                                style = MaterialTheme.typography.labelMedium,
                                color = VaultColors.OnPrimary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(VaultColors.Primary)
                                    .clickable {
                                        scale = 1f
                                        offset = Offset.Zero
                                        interactionTick += 1
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        IconButton(onClick = {
                            interactionTick += 1
                            rotationDegrees = (rotationDegrees + 90f) % 360f
                        }) {
                            Icon(
                                imageVector = Icons.Outlined.RotateRight,
                                contentDescription = stringResource(R.string.player_rotate_90),
                                tint = Color.White
                            )
                        }
                        IconButton(onClick = onToggleFavorite) {
                            Icon(
                                imageVector = if (item.isFavorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                                contentDescription = stringResource(if (item.isFavorite) R.string.fav_remove else R.string.fav_add),
                                tint = if (item.isFavorite) Color(0xFFFBBF24) else Color.White
                            )
                        }
                        IconButton(onClick = {
                            interactionTick += 1
                            showInfoDialog = true
                        }) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = stringResource(R.string.info_dialog_title),
                                tint = Color.White
                            )
                        }
                        IconButton(onClick = {
                            interactionTick += 1
                            showDeleteDialog = true
                        }) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = stringResource(R.string.common_delete),
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }
    }

    if (showInfoDialog) {
        val resolution = bitmap?.let { "${it.width} × ${it.height}" }
        FileInfoDialog(
            item = item,
            folderPath = folderPath,
            resolution = resolution,
            onDismiss = { showInfoDialog = false }
        )
    }
    if (showDeleteDialog) {
        ConfirmViewerDeleteDialog(
            itemName = item.name,
            onDismiss = { showDeleteDialog = false },
            onConfirm = {
                showDeleteDialog = false
                onDelete()
            }
        )
    }
}

private class PdfSession(
    val renderer: PdfRenderer,
    val pfd: ParcelFileDescriptor,
    val reader: ChunkedVaultCrypto.RandomAccessReader? = null,
    val handlerThread: HandlerThread? = null,
    val masterKeyCopy: ByteArray? = null
) {
    val mutex = Mutex()
    val pageCount: Int get() = renderer.pageCount

    fun close() {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
        runCatching { reader?.close() }
        runCatching { handlerThread?.quitSafely() }
        masterKeyCopy?.let { Arrays.fill(it, 0.toByte()) }
    }
}

/**
 * 100% internal, RAM-only PDF viewer using Android's native [PdfRenderer].
 * On API 30+ (for PDFs <= 64 MiB), decrypts directly into a kernel anonymous `memfd_create`
 * descriptor (zero disk writes, fast random-access rendering). Falls back cleanly to
 * [StorageManager.openProxyFileDescriptor] backed by [ChunkedVaultCrypto.RandomAccessReader].
 */
@Composable
fun PdfViewerDialog(
    item: VaultItem,
    blobFile: File,
    masterKeyCopy: ByteArray,
    initialPageIndex: Int = 0,
    fastScrollOnLeft: Boolean = false,
    readingKeepScreenSeconds: Int = 0,
    folderPath: String = "Home",
    onPageChanged: (Int) -> Unit = {},
    onToggleFavorite: () -> Unit = {},
    onDelete: () -> Unit = {},
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var pdfSession by remember(item.id) { mutableStateOf<PdfSession?>(null) }
    var loadError by remember(item.id) { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    var zoomScale by remember(item.id) { mutableFloatStateOf(1f) }
    var panOffset by remember(item.id) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var nightMode by remember { mutableStateOf(false) }
    var chromeVisible by remember { mutableStateOf(true) }
    var showJumpDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var restoredInitialPage by remember(item.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    InactivityKeepScreenOn(
        timeoutSeconds = readingKeepScreenSeconds,
        interactionTick = interactionTick
    )

    fun clampPdfOffset(candidate: Offset, targetScale: Float, size: IntSize): Offset {
        if (targetScale <= 1.001f || size.width == 0 || size.height == 0) return Offset.Zero
        val maxX = (size.width * (targetScale - 1f)) / 2f
        val maxY = (size.height * (targetScale - 1f)) / 2f
        return Offset(candidate.x.coerceIn(-maxX, maxX), candidate.y.coerceIn(-maxY, maxY))
    }

    LaunchedEffect(item.id) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                // Fast, kernel-RAM path on API 30+ for PDFs up to 64 MiB.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && blobFile.length() <= 64L * 1024L * 1024L) {
                    val memfdSession = runCatching {
                        val rawFd = Os.memfd_create("vault_pdf", 0)
                        val dupFd = try {
                            ParcelFileDescriptor.dup(rawFd).also {
                                FileOutputStream(rawFd).use { out ->
                                    ChunkedVaultCrypto.decryptStream(blobFile, out, masterKeyCopy)
                                }
                            }
                        } finally {
                            runCatching { Os.close(rawFd) }
                        }
                        try {
                            Os.lseek(dupFd.fileDescriptor, 0L, OsConstants.SEEK_SET)
                            val renderer = PdfRenderer(dupFd)
                            Arrays.fill(masterKeyCopy, 0.toByte())
                            PdfSession(renderer = renderer, pfd = dupFd)
                        } catch (err: Exception) {
                            runCatching { dupFd.close() }
                            throw err
                        }
                    }.getOrNull()
                    if (memfdSession != null) return@runCatching memfdSession
                }

                // Fallback: streaming proxy FD backed by RandomAccessReader.
                val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
                val reader = ChunkedVaultCrypto.RandomAccessReader(blobFile, masterKeyCopy)
                val thread = HandlerThread("VaultPdfProxy").apply { start() }
                val handler = Handler(thread.looper)

                val callback = object : ProxyFileDescriptorCallback() {
                    override fun onGetSize(): Long = reader.plaintextLength

                    override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                        if (size == 0) return 0
                        return try {
                            val read = reader.readAt(offset, data, 0, size)
                            if (read < 0) 0 else read
                        } catch (_: Exception) {
                            throw ErrnoException("onRead", OsConstants.EIO)
                        }
                    }

                    override fun onRelease() {
                        runCatching { reader.close() }
                    }
                }

                val pfd = storageManager.openProxyFileDescriptor(
                    ParcelFileDescriptor.MODE_READ_ONLY,
                    callback,
                    handler
                )
                val renderer = PdfRenderer(pfd)
                PdfSession(renderer, pfd, reader, thread, masterKeyCopy)
            }
        }
        result.onSuccess { pdfSession = it }
            .onFailure { err ->
                Arrays.fill(masterKeyCopy, 0.toByte())
                loadError = context.getString(R.string.player_pdf_error, err.message ?: "")
            }
    }

    DisposableEffect(item.id) {
        onDispose {
            val active = pdfSession
            if (active != null) {
                active.close()
            } else {
                Arrays.fill(masterKeyCopy, 0.toByte())
            }
        }
    }

    val currentPageNumber by remember {
        derivedStateOf { listState.firstVisibleItemIndex + 1 }
    }

    LaunchedEffect(pdfSession) {
        val active = pdfSession ?: return@LaunchedEffect
        if (!restoredInitialPage && initialPageIndex > 0 && active.pageCount > 0) {
            restoredInitialPage = true
            listState.scrollToItem(initialPageIndex.coerceIn(0, active.pageCount - 1))
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { idx ->
                interactionTick += 1
                onPageChanged(idx)
            }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            securePolicy = SecureFlagPolicy.SecureOn
        )
    ) {
        HardenDialogWindow()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(VaultColors.Background)
        ) {
            AnimatedVisibility(visible = chromeVisible || loadError != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(VaultColors.Surface)
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.player_close_pdf),
                        tint = VaultColors.TextPrimary
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = VaultColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val total = pdfSession?.pageCount ?: 0
                    val subtitle = if (total > 0) {
                        val pct = ((currentPageNumber.toFloat() / total.toFloat()) * 100f).toInt().coerceIn(1, 100)
                        "${stringResource(R.string.player_pdf_page_counter, currentPageNumber, total)} ($pct%)"
                    } else {
                        stringResource(R.string.player_pdf_opening)
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (total > 0) VaultColors.Primary else VaultColors.TextSecondary,
                        modifier = if (total > 1) {
                            Modifier.clickable {
                                interactionTick += 1
                                showJumpDialog = true
                            }
                        } else Modifier
                    )
                }
                IconButton(onClick = {
                    interactionTick += 1
                    nightMode = !nightMode
                }) {
                    Icon(
                        imageVector = if (nightMode) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                        contentDescription = stringResource(R.string.pdf_night_mode),
                        tint = if (nightMode) VaultColors.Primary else VaultColors.TextPrimary
                    )
                }
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (item.isFavorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                        contentDescription = stringResource(if (item.isFavorite) R.string.fav_remove else R.string.fav_add),
                        tint = if (item.isFavorite) Color(0xFFFBBF24) else VaultColors.TextPrimary
                    )
                }
                IconButton(onClick = {
                    interactionTick += 1
                    showInfoDialog = true
                }) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = stringResource(R.string.info_dialog_title),
                        tint = VaultColors.TextPrimary
                    )
                }
                IconButton(onClick = {
                    interactionTick += 1
                    showDeleteDialog = true
                }) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = stringResource(R.string.common_delete),
                        tint = VaultColors.TextPrimary
                    )
                }
            }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .onSizeChanged { containerSize = it }
                    .pointerInput(item.id) {
                        detectTapGestures(
                            onTap = {
                                chromeVisible = !chromeVisible
                                if (chromeVisible) interactionTick += 1
                            }
                        )
                    }
                    .pointerInput(item.id) {
                        // Pinch-only detector: NEVER consumes 1-finger drags so LazyColumn scrolls natively.
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                if (pressed.size >= 2) {
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    val next = (zoomScale * zoomChange).coerceIn(1f, 3f)
                                    zoomScale = next
                                    panOffset = clampPdfOffset(panOffset + panChange, next, containerSize)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }
                    }
            ) {
                val activeSession = pdfSession
                when {
                    loadError != null -> {
                        Text(
                            text = loadError ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = VaultColors.Danger,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp)
                        )
                    }
                    activeSession == null -> {
                        CircularProgressIndicator(
                            color = VaultColors.Primary,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    else -> {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoomScale
                                    scaleY = zoomScale
                                    translationX = panOffset.x
                                    translationY = panOffset.y
                                }
                        ) {
                            items(activeSession.pageCount, key = { it }) { pageIndex ->
                                PdfPageCard(
                                    session = activeSession,
                                    pageIndex = pageIndex,
                                    nightMode = nightMode
                                )
                            }
                        }
                        if (zoomScale <= 1.05f) {
                            VaultFastScroller(
                                listState = listState,
                                totalItemCount = activeSession.pageCount,
                                onLeft = fastScrollOnLeft,
                                minItemsToShow = 4,
                                contextLabelProvider = { idx ->
                                    "${idx + 1} / ${activeSession.pageCount}"
                                }
                            )
                        }
                        // Compact zoom pill floating bottom-start/end away from fast scroller
                        androidx.compose.animation.AnimatedVisibility(
                            visible = chromeVisible || zoomScale > 1.05f,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier
                                .align(if (fastScrollOnLeft) Alignment.BottomEnd else Alignment.BottomStart)
                                .padding(14.dp)
                        ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(VaultColors.SurfaceElevated.copy(alpha = 0.9f))
                                .border(1.dp, VaultColors.Border, RoundedCornerShape(999.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "−",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (zoomScale > 1.05f) VaultColors.TextPrimary else VaultColors.TextSecondary.copy(alpha = 0.4f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = zoomScale > 1.05f) {
                                        interactionTick += 1
                                        val next = (zoomScale - 0.5f).coerceAtLeast(1f)
                                        zoomScale = next
                                        panOffset = clampPdfOffset(panOffset, next, containerSize)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                            Text(
                                text = String.format(Locale.getDefault(), "%.1f×", zoomScale),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (zoomScale > 1.05f) VaultColors.Primary else VaultColors.TextPrimary,
                                modifier = Modifier
                                    .clickable {
                                        interactionTick += 1
                                        zoomScale = 1f
                                        panOffset = Offset.Zero
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                            Text(
                                text = "+",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (zoomScale < 2.95f) VaultColors.TextPrimary else VaultColors.TextSecondary.copy(alpha = 0.4f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = zoomScale < 2.95f) {
                                        interactionTick += 1
                                        val next = (zoomScale + 0.5f).coerceAtMost(3f)
                                        zoomScale = next
                                        panOffset = clampPdfOffset(panOffset, next, containerSize)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        }
                    }
                }
            }
        }
    }

    if (showJumpDialog && pdfSession != null) {
        val total = pdfSession!!.pageCount
        var input by remember { mutableStateOf(currentPageNumber.toString()) }
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            containerColor = VaultColors.SurfaceElevated,
            title = {
                HardenDialogWindow()
                Text(stringResource(R.string.pdf_jump_title), color = VaultColors.TextPrimary)
            },
            text = {
                OutlinedTextField(
                    value = input,
                    onValueChange = { ch -> input = ch.filter { it.isDigit() } },
                    label = { Text(stringResource(R.string.pdf_jump_hint, total)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = vaultTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val pageNum = input.toIntOrNull()?.coerceIn(1, total)
                    showJumpDialog = false
                    if (pageNum != null) {
                        scope.launch { listState.scrollToItem(pageNum - 1) }
                    }
                }) {
                    Text(stringResource(R.string.common_ok), color = VaultColors.Primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showJumpDialog = false }) {
                    Text(stringResource(R.string.common_cancel), color = VaultColors.TextSecondary)
                }
            }
        )
    }
    if (showInfoDialog) {
        val pageExtra = pdfSession?.pageCount?.let { stringResource(R.string.player_pages_short, it) }
        FileInfoDialog(
            item = item,
            folderPath = folderPath,
            resolution = pageExtra,
            onDismiss = { showInfoDialog = false }
        )
    }
    if (showDeleteDialog) {
        ConfirmViewerDeleteDialog(
            itemName = item.name,
            onDismiss = { showDeleteDialog = false },
            onConfirm = {
                showDeleteDialog = false
                onDelete()
            }
        )
    }
}

@Composable
private fun PdfPageCard(
    session: PdfSession,
    pageIndex: Int,
    nightMode: Boolean
) {
    var pageBitmap by remember(session, pageIndex) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(session, pageIndex) {
        val rendered = withContext(Dispatchers.IO) {
            session.mutex.withLock {
                runCatching {
                    session.renderer.openPage(pageIndex).use { page ->
                        val targetWidth = 1080
                        val targetHeight = (targetWidth.toFloat() * page.height / page.width)
                            .toInt()
                            .coerceIn(1, 3200)
                        val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(AndroidColor.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }.getOrNull()
            }
        }
        pageBitmap = rendered
    }

    val imageBitmap = remember(pageBitmap) { pageBitmap?.asImageBitmap() }
    if (imageBitmap != null) {
        Image(
            bitmap = imageBitmap,
            contentDescription = stringResource(R.string.player_pdf_page_desc, pageIndex + 1),
            contentScale = ContentScale.FillWidth,
            colorFilter = if (nightMode) PDF_NIGHT_COLOR_FILTER else null,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(if (nightMode) Color(0xFF171717) else Color.White)
        )
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.707f)
                .clip(RoundedCornerShape(8.dp))
                .background(VaultColors.SurfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(
                color = VaultColors.Primary,
                strokeWidth = 2.dp,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}
