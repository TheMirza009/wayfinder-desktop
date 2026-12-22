// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Layout
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.droid.wayfinder.ui.browser.label
import com.droid.wayfinder.ui.list.DragController
import com.droid.wayfinder.ui.list.PointerSource
import com.droid.wayfinder.ui.list.icon

internal const val TOOLTIP_TEST_TAG = "wayfinder_hover_tooltip"
internal const val SCROLLBAR_THUMB_TAG_PREFIX = "wayfinder_scrollbar_"
internal const val SCROLLBAR_TRACK_TAG_PREFIX = "wayfinder_scrollbar_track_"

/** Unique window identifier for distinguishing same-window drags from cross-window / external drags. */
internal val LocalWindowDragId = staticCompositionLocalOf { 0 }

/** Lets Ctrl/Meta toggle copy mode while an in-window drag is active. */
@Composable
internal fun Modifier.sameWindowDragBridge(drag: DragController, windowDragId: Int): Modifier =
    this.onPreviewKeyEvent { e ->
        if (drag.active) {
            drag.updateCopyMode(e.isCtrlPressed || e.isMetaPressed)
        }
        false
    }

/**
 * Wraps an icon-only or compact control with a high-contrast desktop hover tooltip that clamps inside
 * the window edges and dismisses immediately on pointer exit, press, or unmount.
 */
@Composable
fun ActionTooltip(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    delayMs: Long = 120L,
    content: @Composable () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current
    var pointerInside by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    // A click has shown what the button does: no tooltip again until the pointer comes back.
    val clicked = remember { booleanArrayOf(false) }

    LaunchedEffect(pointerInside, enabled, text) {
        if (pointerInside && enabled && text.isNotBlank()) {
            delay(delayMs)
            visible = true
        } else {
            visible = false
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            pointerInside = false
            visible = false
        }
    }

    val positionProvider = remember(density) { ClampedTooltipPositionProvider(density) }
    Box(
        modifier.pointerInput(text, enabled) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    when (event.type) {
                        PointerEventType.Enter, PointerEventType.Move -> {
                            val isMouseOrStylus = event.changes.any {
                                it.type == androidx.compose.ui.input.pointer.PointerType.Mouse ||
                                    it.type == androidx.compose.ui.input.pointer.PointerType.Stylus ||
                                    PointerSource.precise
                            }
                            if (isMouseOrStylus && !clicked[0] && event.changes.none { it.pressed }) {
                                pointerInside = true
                            }
                        }
                        PointerEventType.Press -> {
                            clicked[0] = true
                            pointerInside = false
                        }
                        PointerEventType.Release -> pointerInside = false
                        PointerEventType.Exit -> {
                            clicked[0] = false
                            pointerInside = false
                        }
                    }
                }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        content()
        if (visible && text.isNotBlank()) {
            Popup(
                popupPositionProvider = positionProvider,
                properties = PopupProperties(
                    focusable = false,
                    dismissOnBackPress = false,
                    dismissOnClickOutside = false,
                    clippingEnabled = true,
                ),
            ) {
                Surface(
                    modifier = Modifier
                        .testTag(TOOLTIP_TEST_TAG)
                        .border(1.dp, cs.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(6.dp)),
                    shape = RoundedCornerShape(6.dp),
                    color = cs.inverseSurface,
                    contentColor = cs.inverseOnSurface,
                    shadowElevation = 4.dp,
                ) {
                    Text(
                        text = text,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

internal class ClampedTooltipPositionProvider(private val density: Density) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val marginPx = with(density) { 8.dp.roundToPx() }
        val gapPx = with(density) { 6.dp.roundToPx() }
        val idealX = anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2
        val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
        val clampedX = idealX.coerceIn(marginPx, maxX)

        val belowY = anchorBounds.bottom + gapPx
        val aboveY = anchorBounds.top - popupContentSize.height - gapPx
        val clampedY = if (belowY + popupContentSize.height + marginPx <= windowSize.height || aboveY < marginPx) {
            belowY.coerceAtMost((windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx))
        } else {
            aboveY
        }
        return IntOffset(clampedX, clampedY)
    }
}

// ------------------------------------------------------------------ Proportional Desktop Scrollbars

internal data class ScrollbarMetrics(
    val visible: Boolean,
    val thumbFraction: Float,
    val offsetFraction: Float,
)

internal fun computeLazyScrollbarMetrics(
    totalItemsCount: Int,
    viewportMainAxisPx: Int,
    firstIndex: Int,
    firstScrollOffsetPx: Int,
    visibleItemsMainAxisSumPx: Int,
    visibleItemsCount: Int,
    spanCount: Int = 1,
    canScrollForward: Boolean,
    canScrollBackward: Boolean,
): ScrollbarMetrics {
    if ((!canScrollForward && !canScrollBackward) || totalItemsCount <= 0 || viewportMainAxisPx <= 0 || visibleItemsCount <= 0) {
        return ScrollbarMetrics(visible = false, thumbFraction = 1f, offsetFraction = 0f)
    }
    val effectiveSpan = spanCount.coerceAtLeast(1)
    val visibleRows = ((visibleItemsCount + effectiveSpan - 1) / effectiveSpan).coerceAtLeast(1)
    val totalRows = ((totalItemsCount + effectiveSpan - 1) / effectiveSpan).coerceAtLeast(1)
    val avgRowPx = (visibleItemsMainAxisSumPx.toFloat() / visibleItemsCount.toFloat()).coerceAtLeast(1f)
    val estimatedContentPx = (totalRows * avgRowPx).coerceAtLeast(viewportMainAxisPx.toFloat() + 1f)
    val currentRow = firstIndex / effectiveSpan
    val estimatedScrolledPx = (currentRow * avgRowPx + firstScrollOffsetPx).coerceAtLeast(0f)
    val maxScrollPx = (estimatedContentPx - viewportMainAxisPx).coerceAtLeast(1f)
    val thumbFraction = (viewportMainAxisPx / estimatedContentPx).coerceIn(0.06f, 0.92f)
    val offsetFraction = (estimatedScrolledPx / maxScrollPx).coerceIn(0f, 1f)
    return ScrollbarMetrics(visible = true, thumbFraction = thumbFraction, offsetFraction = offsetFraction)
}

@Composable
fun VerticalScrollbar(
    state: LazyListState,
    modifier: Modifier = Modifier,
    tag: String = "list",
) {
    val scope = rememberCoroutineScope()
    val metrics = remember(state) {
        derivedStateOf {
            val info = state.layoutInfo
            val visible = info.visibleItemsInfo
            val viewportPx = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(0)
            computeLazyScrollbarMetrics(
                totalItemsCount = info.totalItemsCount,
                viewportMainAxisPx = viewportPx,
                firstIndex = state.firstVisibleItemIndex,
                firstScrollOffsetPx = state.firstVisibleItemScrollOffset,
                visibleItemsMainAxisSumPx = visible.sumOf { it.size },
                visibleItemsCount = visible.size,
                canScrollForward = state.canScrollForward,
                canScrollBackward = state.canScrollBackward,
            )
        }
    }
    VerticalScrollbarTrack(
        metrics = { metrics.value },
        isScrollInProgress = { state.isScrollInProgress },
        modifier = modifier,
        tag = tag,
        onScrubToFraction = { targetFraction ->
            val total = state.layoutInfo.totalItemsCount
            if (total > 0) {
                val targetIndex = (targetFraction * (total - 1)).roundToInt().coerceIn(0, total - 1)
                scope.launch { state.scrollToItem(targetIndex) }
            }
        },
    )
}

@Composable
fun VerticalScrollbar(
    state: LazyGridState,
    spanCount: Int,
    modifier: Modifier = Modifier,
    tag: String = "grid",
) {
    val scope = rememberCoroutineScope()
    val currentSpan by rememberUpdatedState(spanCount.coerceAtLeast(1))
    val metrics = remember(state) {
        derivedStateOf {
            val info = state.layoutInfo
            val visible = info.visibleItemsInfo
            val viewportPx = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(0)
            computeLazyScrollbarMetrics(
                totalItemsCount = info.totalItemsCount,
                viewportMainAxisPx = viewportPx,
                firstIndex = state.firstVisibleItemIndex,
                firstScrollOffsetPx = state.firstVisibleItemScrollOffset,
                visibleItemsMainAxisSumPx = visible.sumOf { it.size.height },
                visibleItemsCount = visible.size,
                spanCount = currentSpan,
                canScrollForward = state.canScrollForward,
                canScrollBackward = state.canScrollBackward,
            )
        }
    }
    VerticalScrollbarTrack(
        metrics = { metrics.value },
        isScrollInProgress = { state.isScrollInProgress },
        modifier = modifier,
        tag = tag,
        onScrubToFraction = { targetFraction ->
            val total = state.layoutInfo.totalItemsCount
            if (total > 0) {
                val targetIndex = (targetFraction * (total - 1)).roundToInt().coerceIn(0, total - 1)
                scope.launch { state.scrollToItem(targetIndex) }
            }
        },
    )
}

@Composable
fun VerticalScrollbar(
    state: ScrollState,
    modifier: Modifier = Modifier,
    tag: String = "scroll",
) {
    val scope = rememberCoroutineScope()
    val metrics = remember(state) {
        derivedStateOf {
            val max = state.maxValue
            val vp = state.viewportSize
            if (max <= 0 || vp <= 0) {
                ScrollbarMetrics(visible = false, thumbFraction = 1f, offsetFraction = 0f)
            } else {
                val total = (vp + max).toFloat()
                ScrollbarMetrics(
                    visible = true,
                    thumbFraction = (vp / total).coerceIn(0.08f, 0.92f),
                    offsetFraction = (state.value.toFloat() / max.toFloat()).coerceIn(0f, 1f),
                )
            }
        }
    }
    VerticalScrollbarTrack(
        metrics = { metrics.value },
        isScrollInProgress = { state.isScrollInProgress },
        modifier = modifier,
        tag = tag,
        onScrubToFraction = { targetFraction ->
            val targetPx = (targetFraction * state.maxValue).roundToInt().coerceIn(0, state.maxValue)
            scope.launch { state.scrollTo(targetPx) }
        },
    )
}

private val DialogScrollbarGutter = 12.dp

/** A dialog's scrolling body: the scrollbar is as tall as the body and never makes the dialog taller. */
@Composable
internal fun ScrollableDialogBody(
    scroll: ScrollState,
    tag: String,
    modifier: Modifier = Modifier,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    Layout(
        content = {
            // The gutter is always reserved: reserving it only on overflow rewraps text and can loop.
            Column(
                Modifier.fillMaxWidth().verticalScroll(scroll).padding(end = DialogScrollbarGutter),
                verticalArrangement = verticalArrangement,
                content = content,
            )
            VerticalScrollbar(scroll, tag = tag)
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val body = measurables[0].measure(constraints)
        // The scrollbar emits nothing while the content fits.
        val bar = measurables.getOrNull(1)?.measure(Constraints.fixed(DialogScrollbarGutter.roundToPx(), body.height))
        layout(body.width, body.height) {
            body.placeRelative(0, 0)
            bar?.placeRelative(body.width - bar.width, 0)
        }
    }
}

@Composable
fun HorizontalScrollbar(
    state: ScrollState,
    modifier: Modifier = Modifier,
    tag: String = "hscroll",
) {
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentIsRtl by rememberUpdatedState(isRtl)
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    var dragging by remember { mutableStateOf(false) }
    var recentlyScrolled by remember { mutableStateOf(false) }
    var trackWidthPx by remember { mutableIntStateOf(0) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    // The metrics change on every scroll frame: they are read only in layout and in handlers, never in composition.
    val metrics = remember(state) {
        derivedStateOf {
            val max = state.maxValue
            val vp = state.viewportSize
            if (max <= 0 || vp <= 0) {
                ScrollbarMetrics(visible = false, thumbFraction = 1f, offsetFraction = 0f)
            } else {
                val total = (vp + max).toFloat()
                ScrollbarMetrics(
                    visible = true,
                    thumbFraction = (vp / total).coerceIn(0.08f, 0.92f),
                    offsetFraction = (state.value.toFloat() / max.toFloat()).coerceIn(0f, 1f),
                )
            }
        }
    }

    val visible by remember(state) { derivedStateOf { metrics.value.visible } }
    val scrolling by remember(state) { derivedStateOf { state.isScrollInProgress } }

    LaunchedEffect(scrolling) {
        if (scrolling) {
            recentlyScrolled = true
        } else if (recentlyScrolled) {
            delay(1_200L)
            recentlyScrolled = false
        }
    }

    if (!visible) return
    val active = hovered || dragging || scrolling || recentlyScrolled
    val alpha = animateFloatAsState(if (active) 0.90f else 0.45f, animationSpec = tween(160), label = "hScrollbarAlpha")
    val minThumbPx = with(density) { 32.dp.roundToPx() }
    val thumbWidthPx = {
        if (trackWidthPx > 0) {
            (trackWidthPx * metrics.value.thumbFraction).roundToInt().coerceIn(minThumbPx.coerceAtMost(trackWidthPx), trackWidthPx)
        } else {
            minThumbPx
        }
    }
    // Note: Modifier.offset { IntOffset(x, y) } is already RTL-aware (shifts Start -> End in both LTR and RTL),
    // whereas pointer drag deltas in detectHorizontalDragGestures are physical screen pixels (+x = rightward).
    val thumbOffsetX = { ((trackWidthPx - thumbWidthPx()).coerceAtLeast(0) * metrics.value.offsetFraction).roundToInt() }

    Box(
        modifier
            .fillMaxWidth()
            .height(12.dp)
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .onSizeChanged { trackWidthPx = it.width }
            .hoverable(hover)
            .pointerInput(tag, "tap") {
                detectTapGestures { offset ->
                    val denom = (trackWidthPx - thumbWidthPx()).coerceAtLeast(1)
                    val physX = if (currentIsRtl) trackWidthPx - offset.x else offset.x
                    val frac = ((physX - thumbWidthPx() / 2f) / denom).coerceIn(0f, 1f)
                    val targetPx = (frac * state.maxValue).roundToInt().coerceIn(0, state.maxValue)
                    scope.launch { state.scrollTo(targetPx) }
                }
            }
            .pointerInput(tag) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragging = true
                        dragFraction = metrics.value.offsetFraction
                    },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                ) { change, dragAmount ->
                    change.consume()
                    val denom = (trackWidthPx - thumbWidthPx()).coerceAtLeast(1)
                    val signedDrag = if (currentIsRtl) -dragAmount else dragAmount
                    dragFraction = (dragFraction + signedDrag / denom).coerceIn(0f, 1f)
                    val targetPx = (dragFraction * state.maxValue).roundToInt().coerceIn(0, state.maxValue)
                    scope.launch { state.scrollTo(targetPx) }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .offset { IntOffset(thumbOffsetX(), 0) }
                .layout { measurable, constraints ->
                    val w = thumbWidthPx()
                    val h = (if (hovered || dragging) 8.dp else 6.dp).roundToPx()
                    val placeable = measurable.measure(Constraints.fixed(w, h))
                    layout(w, h) { placeable.place(0, 0) }
                }
                .graphicsLayer { this.alpha = alpha.value }
                .clip(RoundedCornerShape(4.dp))
                .background(if (hovered || dragging) cs.primary else cs.onSurfaceVariant)
                .testTag(SCROLLBAR_THUMB_TAG_PREFIX + tag),
        )
    }
}

@Composable
private fun VerticalScrollbarTrack(
    metrics: () -> ScrollbarMetrics,
    isScrollInProgress: () -> Boolean,
    modifier: Modifier,
    tag: String,
    onScrubToFraction: (Float) -> Unit,
) {
    // The metrics change on every scroll frame: they are read only in layout and in handlers, never in composition.
    val visible by remember { derivedStateOf { metrics().visible } }
    if (!visible) return
    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    var dragging by remember { mutableStateOf(false) }
    var recentlyScrolled by remember { mutableStateOf(false) }
    var trackHeightPx by remember { mutableIntStateOf(0) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val scrolling by remember { derivedStateOf { isScrollInProgress() } }
    LaunchedEffect(scrolling) {
        if (scrolling) {
            recentlyScrolled = true
        } else if (recentlyScrolled) {
            delay(1_200L)
            recentlyScrolled = false
        }
    }

    val active = hovered || dragging || scrolling || recentlyScrolled
    val alpha = animateFloatAsState(if (active) 0.90f else 0.45f, animationSpec = tween(160), label = "vScrollbarAlpha")
    val minThumbPx = with(density) { 32.dp.roundToPx() }
    val thumbHeightPx = {
        if (trackHeightPx > 0) {
            (trackHeightPx * metrics().thumbFraction).roundToInt().coerceIn(minThumbPx.coerceAtMost(trackHeightPx), trackHeightPx)
        } else {
            minThumbPx
        }
    }
    val thumbOffsetY = { ((trackHeightPx - thumbHeightPx()).coerceAtLeast(0) * metrics().offsetFraction).roundToInt() }
    val onScrub by rememberUpdatedState(onScrubToFraction)

    Box(
        modifier
            .fillMaxHeight()
            .width(12.dp)
            .padding(horizontal = 2.dp, vertical = 4.dp)
            .onSizeChanged { trackHeightPx = it.height }
            .testTag(SCROLLBAR_TRACK_TAG_PREFIX + tag)
            .hoverable(hover)
            .pointerInput(tag, "tap") {
                detectTapGestures { offset ->
                    val denom = (trackHeightPx - thumbHeightPx()).coerceAtLeast(1)
                    val frac = ((offset.y - thumbHeightPx() / 2f) / denom).coerceIn(0f, 1f)
                    onScrub(frac)
                }
            }
            .pointerInput(tag) {
                detectVerticalDragGestures(
                    onDragStart = {
                        dragging = true
                        dragFraction = metrics().offsetFraction
                    },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                ) { change, dragAmount ->
                    change.consume()
                    val denom = (trackHeightPx - thumbHeightPx()).coerceAtLeast(1)
                    dragFraction = (dragFraction + dragAmount / denom).coerceIn(0f, 1f)
                    onScrub(dragFraction)
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            Modifier
                .offset { IntOffset(0, thumbOffsetY()) }
                .layout { measurable, constraints ->
                    val w = (if (hovered || dragging) 8.dp else 6.dp).roundToPx()
                    val h = thumbHeightPx()
                    val placeable = measurable.measure(Constraints.fixed(w, h))
                    layout(w, h) { placeable.place(0, 0) }
                }
                .graphicsLayer { this.alpha = alpha.value }
                .clip(RoundedCornerShape(4.dp))
                .background(if (hovered || dragging) cs.primary else cs.onSurfaceVariant)
                .testTag(SCROLLBAR_THUMB_TAG_PREFIX + tag),
        )
    }
}

/** Convenience wrapper around [VerticalScrollbar] for [LazyListState] containers. */
@Composable
fun LazyListScrollbar(state: LazyListState, modifier: Modifier = Modifier) {
    VerticalScrollbar(state = state, modifier = modifier, tag = "list")
}

/** Convenience wrapper around [VerticalScrollbar] for [LazyGridState] containers. */
@Composable
fun LazyGridScrollbar(state: LazyGridState, modifier: Modifier = Modifier) {
    val span = remember(state) {
        derivedStateOf {
            val vis = state.layoutInfo.visibleItemsInfo
            if (vis.isEmpty()) 1 else vis.count { it.row == vis.first().row }.coerceAtLeast(1)
        }
    }
    VerticalScrollbar(state = state, spanCount = span.value, modifier = modifier, tag = "grid")
}

/** Convenience wrapper around [VerticalScrollbar] for [ScrollState] containers. */
@Composable
fun ColumnScrollbar(state: ScrollState, modifier: Modifier = Modifier) {
    VerticalScrollbar(state = state, modifier = modifier, tag = "scroll")
}

/** M3 Expressive loading indicator for waits of unknown length; short waits show nothing. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DelayedLoadingIndicator(modifier: Modifier = Modifier) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(300)
        show = true
    }
    if (show) LoadingIndicator(modifier) else Box(modifier)
}
