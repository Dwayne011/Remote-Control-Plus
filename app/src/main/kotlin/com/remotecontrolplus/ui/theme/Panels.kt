package com.remotecontrolplus.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * A panel that arrives and can leave the way it came (Atrium spec 3.3, `PanelMotion`): it fades
 * in and rises into place on smooth; [leave] sends it back down and out on interactive, then runs
 * `then`. Leaving can start part-way through arriving. With no rise given, the panel rises its
 * own full height, as a sheet from the bottom edge.
 */
class PanelMotion internal constructor(
    private val shown: Animatable<Float, AnimationVector1D>,
    private val rise: Float?,
    private val scope: CoroutineScope,
) {
    /** Extra distance the panel has been dragged down by a finger, in px. */
    internal val dragged = Animatable(0f)

    /** 0 hidden, 1 in place: for a scrim behind the panel. */
    val progress: Float get() = shown.value.coerceIn(0f, 1f)

    var leaving by mutableStateOf(false)
        private set

    val modifier: Modifier = Modifier.graphicsLayer {
        val v = shown.value
        alpha = (v * 3f).coerceIn(0f, 1f)
        translationY = (1f - v) * (rise ?: size.height) + dragged.value
    }

    internal suspend fun arrive() = shown.animateTo(1f, AtriumMotion.smooth(0.001f))

    /** Leave the way it came, then run [then] (closing the screen or the sheet). */
    fun leave(then: () -> Unit) {
        if (leaving) return
        leaving = true
        scope.launch {
            shown.animateTo(0f, AtriumMotion.interactive(0.001f))
            then()
        }
    }
}

/** A [PanelMotion] that starts arriving as soon as it is shown. [rise] null: the panel's own height. */
@Composable
fun rememberPanelMotion(rise: Dp? = 24.dp): PanelMotion {
    val scope = rememberCoroutineScope()
    val risePx = rise?.let { with(LocalDensity.current) { it.toPx() } }
    val motion = remember { PanelMotion(Animatable(0f), risePx, scope) }
    LaunchedEffect(motion) { motion.arrive() }
    return motion
}

/**
 * A sheet from the bottom edge, moving the Atrium way (spec 3.3, and the launcher's agenda
 * sheets): it rises in on smooth and leaves the way it came on interactive, whether closed from
 * inside ([content] is given the close action), by Back, by a tap outside, or by a drag down of
 * 90 dp or a fling faster than 1,800 px/s; a shorter drag returns on smooth. Anything the sheet
 * does on a tap happens at once; the sheet leaves over it.
 */
@Composable
fun FrostSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    val motion = rememberPanelMotion(rise = null)
    val scope = rememberCoroutineScope()
    val close = { motion.leave(onDismiss) }
    val leaveAt = with(LocalDensity.current) { 90.dp.toPx() }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { w ->
                // The sheet and its scrim do all the moving; the window itself stays still.
                w.setWindowAnimations(0)
                w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                w.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                @Suppress("DEPRECATION")
                w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }
        }
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = motion.progress }
                    .background(Color.Black.copy(alpha = 0.32f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() },
            )
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .then(motion.modifier)
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { delta ->
                            scope.launch { motion.dragged.snapTo((motion.dragged.value + delta).coerceAtLeast(0f)) }
                        },
                        onDragStopped = { velocity ->
                            if (motion.dragged.value > leaveAt || velocity > 1_800f) {
                                close()
                            } else {
                                motion.dragged.animateTo(0f, AtriumMotion.smooth())
                            }
                        },
                    )
                    .clip(FrostShapes.sheet)
                    .background(Frost.current.sheet)
                    .border(1.dp, Frost.current.border, FrostShapes.sheet)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 12.dp, bottom = 12.dp)
                        .width(32.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Frost.current.textTertiary.copy(alpha = 0.4f)),
                )
                content(close)
            }
        }
    }
}

/**
 * A "more options" menu that moves as the launcher's `FrostDropdown` (spec 7): it grows from a
 * start scale of the anchor's width over the menu's width, kept between 12% and 50%, with its
 * opacity at 3 × progress; it opens on snappy and closes on interactive. Place it next to the
 * anchor inside the anchor's parent; it opens below the anchor, or above when there is no room.
 */
@Composable
fun FrostDropdown(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val progress = remember { Animatable(0f) }
    var showing by remember { mutableStateOf(expanded) }
    LaunchedEffect(expanded) {
        if (expanded) {
            showing = true
            progress.animateTo(1f, AtriumMotion.snappy(0.001f))
        } else {
            progress.animateTo(0f, AtriumMotion.interactive(0.001f))
            showing = false
        }
    }
    if (!showing) return
    val sizes = remember { IntArray(2) } // anchor width, menu width; read when drawing
    val above = remember { BooleanArray(1) }
    val gap = with(LocalDensity.current) { 4.dp.roundToPx() }
    val provider = remember {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                sizes[0] = anchorBounds.width
                val x = anchorBounds.left.coerceAtMost(windowSize.width - popupContentSize.width).coerceAtLeast(0)
                val below = anchorBounds.bottom + gap
                val fitsBelow = below + popupContentSize.height <= windowSize.height
                above[0] = !fitsBelow
                val y = if (fitsBelow) below else (anchorBounds.top - gap - popupContentSize.height).coerceAtLeast(0)
                return IntOffset(x, y)
            }
        }
    }
    Popup(popupPositionProvider = provider, onDismissRequest = onDismissRequest, properties = PopupProperties(focusable = true)) {
        Column(
            Modifier
                .onSizeChanged { sizes[1] = it.width }
                .graphicsLayer {
                    val p = progress.value
                    val start = if (sizes[0] > 0 && sizes[1] > 0) (sizes[0].toFloat() / sizes[1]).coerceIn(0.12f, 0.5f) else 0.3f
                    val k = start + (1f - start) * p
                    scaleX = k
                    scaleY = k
                    alpha = (p * 3f).coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(0f, if (above[0]) 1f else 0f)
                }
                .width(IntrinsicSize.Max)
                .clip(FrostShapes.inner)
                .background(Frost.current.sheet)
                .border(1.dp, Frost.current.border, FrostShapes.inner)
                .padding(vertical = 6.dp),
            content = content,
        )
    }
}

/**
 * Scroll so the last item ([index]) is in view, on smooth (rule 1), measured from what is laid
 * out. When it is far away (more than 40 items), jump instead of racing through the list.
 */
suspend fun LazyListState.animateScrollToEnd(index: Int) {
    if (index < 0) return
    val info = layoutInfo
    val visible = info.visibleItemsInfo
    val last = visible.lastOrNull()
    if (last == null || index - last.index > 40) {
        scrollToItem(index)
        return
    }
    val average = visible.sumOf { it.size }.toFloat() / visible.size
    val end = info.viewportEndOffset - info.afterContentPadding
    val distance = (last.offset + last.size - end) + (index - last.index) * average
    if (abs(distance) > 0.5f) animateScrollBy(distance, AtriumMotion.smooth())
    // The estimate can fall short when the new lines are taller than the average.
    val after = layoutInfo.visibleItemsInfo.lastOrNull()
    if (after == null || after.index < index || after.offset + after.size > end) scrollToItem(index)
}
