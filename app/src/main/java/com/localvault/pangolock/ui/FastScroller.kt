package com.localvault.pangolock.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Pixel-safe, single-edge overlay fast scroller for long lists, PDFs, and documents.
 *
 * Security & ergonomics invariants:
 * - Strictly rendered as an in-tree Compose [Box] overlay (NEVER a separate Popup window,
 *   so FLAG_SECURE / ContentCapture / Accessibility protections always apply).
 * - Never attaches LiveRegion semantics to the scrubbing pill.
 * - Applies [systemGestureExclusion] dynamically ONLY on the thumb's 64dp touch box
 *   (well under Android's 200dp per-edge cap) so edge Back navigation stays intact.
 */
@Composable
fun VaultFastScroller(
    listState: LazyListState,
    totalItemCount: Int,
    onLeft: Boolean,
    modifier: Modifier = Modifier,
    minItemsToShow: Int = 18,
    contextLabelProvider: ((Int) -> String?)? = null
) {
    if (totalItemCount < minItemsToShow) return

    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    val thumbTouchHeightPx = with(density) { 64.dp.toPx() }
    val thumbVisualHeightDp = 44.dp
    val edgeInsetDp = 4.dp

    var trackHeightPx by remember { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var isVisible by remember { mutableStateOf(false) }
    var lastHapticLabel by remember { mutableStateOf<String?>(null) }

    val scrollFraction by remember(totalItemCount) {
        derivedStateOf {
            val maxIdx = (totalItemCount - 1).coerceAtLeast(1)
            val layoutInfo = listState.layoutInfo
            val visibleCount = layoutInfo.visibleItemsInfo.size
            if (visibleCount > 0 && layoutInfo.visibleItemsInfo.last().index >= totalItemCount - 1 &&
                !listState.canScrollForward
            ) {
                1f
            } else {
                (listState.firstVisibleItemIndex.toFloat() / maxIdx.toFloat()).coerceIn(0f, 1f)
            }
        }
    }

    val activeFraction = if (isDragging) dragFraction else scrollFraction
    val currentTargetIndex = ((activeFraction * (totalItemCount - 1)).roundToInt())
        .coerceIn(0, (totalItemCount - 1).coerceAtLeast(0))
    val percent = (activeFraction * 100f).roundToInt().coerceIn(0, 100)
    val activeContextLabel = if (isDragging || listState.isScrollInProgress) {
        contextLabelProvider?.invoke(currentTargetIndex)
    } else null

    LaunchedEffect(isDragging, activeContextLabel) {
        if (isDragging && !activeContextLabel.isNullOrBlank()) {
            if (lastHapticLabel != null && lastHapticLabel != activeContextLabel) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            lastHapticLabel = activeContextLabel
        } else if (!isDragging) {
            lastHapticLabel = null
        }
    }

    LaunchedEffect(listState.isScrollInProgress, isDragging) {
        if (listState.isScrollInProgress || isDragging) {
            isVisible = true
        } else if (isVisible) {
            delay(1_600L)
            isVisible = false
        }
    }

    val maxThumbOffsetPx = (trackHeightPx - thumbTouchHeightPx).coerceAtLeast(0f)
    val thumbOffsetY = (activeFraction * maxThumbOffsetPx).roundToInt()

    val edgeAlignment = if (onLeft) Alignment.TopStart else Alignment.TopEnd
    val showBubble = isDragging || listState.isScrollInProgress

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 8.dp)
                .onSizeChanged { trackHeightPx = it.height }
        ) {
            // Subtle vertical track line
            Box(
                modifier = Modifier
                    .align(if (onLeft) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = edgeInsetDp + 5.dp)
                    .width(2.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(999.dp))
                    .background(VaultColors.TextSecondary.copy(alpha = if (isDragging) 0.28f else 0.14f))
            )

            // Floating inward indicator pill (% + optional smart context) — strictly in-tree Box, NO Popup window.
            if (showBubble && trackHeightPx > 0) {
                val contextLabel = contextLabelProvider?.invoke(currentTargetIndex)
                val pillText = if (contextLabel.isNullOrBlank()) {
                    "$percent%"
                } else {
                    "$percent% • $contextLabel"
                }
                Box(
                    modifier = Modifier
                        .align(edgeAlignment)
                        .offset { IntOffset(0, thumbOffsetY) }
                        .padding(
                            start = if (onLeft) 48.dp else 0.dp,
                            end = if (onLeft) 0.dp else 48.dp
                        )
                        .height(64.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = pillText,
                        style = MaterialTheme.typography.labelMedium,
                        color = VaultColors.TextPrimary,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(VaultColors.SurfaceElevated.copy(alpha = 0.94f))
                            .border(1.dp, VaultColors.Primary.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            // Draggable thumb touch box with gesture exclusion strictly bounded to 64dp height.
            Box(
                modifier = Modifier
                    .align(edgeAlignment)
                    .offset { IntOffset(0, thumbOffsetY) }
                    .width(40.dp)
                    .height(64.dp)
                    .systemGestureExclusion()
                    .pointerInput(totalItemCount, maxThumbOffsetPx) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                isDragging = true
                                dragFraction = scrollFraction
                            },
                            onDragEnd = { isDragging = false },
                            onDragCancel = { isDragging = false },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                if (maxThumbOffsetPx > 0f) {
                                    val next = (dragFraction + dragAmount / maxThumbOffsetPx).coerceIn(0f, 1f)
                                    dragFraction = next
                                    val target = (next * (totalItemCount - 1)).roundToInt()
                                        .coerceIn(0, (totalItemCount - 1).coerceAtLeast(0))
                                    scope.launch {
                                        listState.scrollToItem(target)
                                    }
                                }
                            }
                        )
                    },
                contentAlignment = if (onLeft) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = edgeInsetDp)
                        .width(if (isDragging) 10.dp else 6.dp)
                        .height(thumbVisualHeightDp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (isDragging) VaultColors.Primary else VaultColors.Primary.copy(alpha = 0.78f)
                        )
                )
            }
        }
    }
}

/**
 * Inactivity-bounded reading wake helper for PDF/Document dialog windows.
 *
 * Security invariants:
 * - If [timeoutSeconds] <= 0, never overrides OS screen timeout.
 * - While > 0, keeps the current view's window awake for [timeoutSeconds] after the last
 *   [interactionTick], then automatically releases keepScreenOn so Android sleeps and locks.
 * - Always clears keepScreenOn = false when disposed.
 */
@Composable
fun InactivityKeepScreenOn(
    timeoutSeconds: Int,
    interactionTick: Int
) {
    val view = LocalView.current

    DisposableEffect(view) {
        onDispose {
            view.keepScreenOn = false
        }
    }

    LaunchedEffect(view, timeoutSeconds, interactionTick) {
        if (timeoutSeconds <= 0) {
            view.keepScreenOn = false
            return@LaunchedEffect
        }
        view.keepScreenOn = true
        delay(timeoutSeconds * 1000L)
        view.keepScreenOn = false
    }
}
