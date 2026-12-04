/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.bluetooth

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.SeekBar
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.customview.widget.ExploreByTouchHelper
import com.android.bluetooth.audioquality.aidl.LdacFrameLength
import com.android.settings.R
import com.android.settingslib.widget.theme.R as ThemeR
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What an [LdacBitrateSlider] shows.
 *
 * @property axis the frame lengths at the left and at the right end of the track
 * @property linkLimit the frame length the wall marks, past which the track is gray
 * @property linkLimitLabel the text in the gray part of the track
 * @property dots the frame lengths marked by a dot
 * @property stops the frame lengths a handle can stop at, shortest first, up to [linkLimit]
 * @property selection the frame lengths of the handles
 * @property handleNames the spoken name of each handle of [selection]
 * @property describeFrameLength the spoken value of a handle at a frame length
 */
internal data class LdacSliderContent(
    val axis: ClosedRange<LdacFrameLength>,
    val linkLimit: LdacFrameLength,
    val linkLimitLabel: CharSequence,
    val dots: List<LdacFrameLength>,
    val stops: List<LdacFrameLength>,
    val selection: LdacSliderSelection,
    val handleNames: Map<LdacSliderHandle, CharSequence>,
    val describeFrameLength: (LdacFrameLength) -> CharSequence,
)

/**
 * A slider over LDAC frame lengths, with one handle or two. A wall crosses the track at the link
 * limit, and the track past it is gray and shows the limit as text. Dots mark the steps. A handle
 * moves only to the stops, by touch, by the arrow keys and through accessibility.
 */
internal class LdacBitrateSlider(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    /** Runs each time a dragged handle moves to another stop. */
    var onSelectionMoved: (LdacSliderSelection) -> Unit = {}

    /**
     * Runs when the user lets go of a handle at a new stop, or moves it by an arrow key or through
     * accessibility.
     */
    var onSelectionChosen: (LdacSliderSelection) -> Unit = {}

    private var content: LdacSliderContent? = null

    /** The selection drawn: that of [content], or the one the user drags. */
    private var selection: LdacSliderSelection? = null

    /** The handle the user drags, or null while the user does not drag a handle. */
    private var draggedHandle: LdacSliderHandle? = null

    private val trackHeight = resources.getDimension(R.dimen.ldac_bitrate_slider_track_height)
    private val trackInnerCornerRadius =
        resources.getDimension(R.dimen.ldac_bitrate_slider_track_inner_corner_radius)
    private val handleWidth = resources.getDimension(R.dimen.ldac_bitrate_slider_handle_width)
    private val handleHeight = resources.getDimension(R.dimen.ldac_bitrate_slider_handle_height)
    private val handleGap = resources.getDimension(R.dimen.ldac_bitrate_slider_handle_gap)
    private val wallWidth = resources.getDimension(R.dimen.ldac_bitrate_slider_wall_width)
    private val wallHeight = resources.getDimension(R.dimen.ldac_bitrate_slider_wall_height)
    private val dotRadius = resources.getDimension(R.dimen.ldac_bitrate_slider_dot_radius)
    private val labelPadding = resources.getDimension(R.dimen.ldac_bitrate_slider_label_padding)

    private val filledColor = context.getColor(ThemeR.color.settingslib_materialColorPrimary)
    private val unfilledColor =
        context.getColor(ThemeR.color.settingslib_materialColorSecondaryContainer)
    private val beyondLimitColor =
        context.getColor(ThemeR.color.settingslib_materialColorSurfaceContainerHighest)
    private val limitColor =
        context.getColor(ThemeR.color.settingslib_materialColorOnSurfaceVariant)
    private val dotOnFilledColor = context.getColor(ThemeR.color.settingslib_materialColorOnPrimary)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = limitColor
            textAlign = Paint.Align.RIGHT
            textSize = resources.getDimension(R.dimen.ldac_bitrate_slider_label_text_size)
        }
    private val drawnBounds = RectF()
    private val trackPartPath = Path()
    private val trackPartCornerRadii = FloatArray(8)
    private val accessibility = HandleAccessibility()

    private val trackLeft
        get() = paddingLeft + handleWidth / 2

    private val trackRight
        get() = width - paddingRight - handleWidth / 2

    private val centerY
        get() = height / 2f

    init {
        ViewCompat.setAccessibilityDelegate(this, accessibility)
    }

    /** Shows [content]. The handle the user drags does not move until the user lets go of it. */
    fun show(content: LdacSliderContent) {
        this.content = content
        if (draggedHandle == null) {
            selection = content.selection
        }
        accessibility.invalidateRoot()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val content = content ?: return
        val selection = selection ?: return
        val handleXs = selection.frameLengthsLeftToRight.map { content.xOf(it) }
        val limitX = content.xOf(content.linkLimit)
        for (part in 0..handleXs.size) {
            val isFilled = part < handleXs.size && (part > 0 || selection.isFilledFromStart)
            drawTrackPart(
                canvas,
                from = if (part == 0) trackLeft else handleXs[part - 1] + handleGap,
                to = if (part == handleXs.size) limitX - handleGap else handleXs[part] - handleGap,
                color = if (isFilled) filledColor else unfilledColor,
            )
        }
        drawTrackPart(canvas, from = limitX + handleGap, to = trackRight, color = beyondLimitColor)
        drawLinkLimit(canvas, content, limitX)
        content.dots
            .filter { dot -> handleXs.none { abs(it - content.xOf(dot)) < handleGap + dotRadius } }
            .forEach { dot ->
                fillPaint.color =
                    when {
                        dot > content.linkLimit -> limitColor
                        selection.fills(dot) -> dotOnFilledColor
                        else -> filledColor
                    }
                canvas.drawCircle(content.xOf(dot), centerY, dotRadius, fillPaint)
            }
        fillPaint.color = filledColor
        handleXs.forEach { x ->
            drawnBounds.set(
                x - handleWidth / 2,
                centerY - handleHeight / 2,
                x + handleWidth / 2,
                centerY + handleHeight / 2,
            )
            canvas.drawRoundRect(drawnBounds, handleWidth / 2, handleWidth / 2, fillPaint)
        }
    }

    /** Draws the track from [from] to [to], rounded fully where it meets an end of the track. */
    private fun drawTrackPart(canvas: Canvas, from: Float, to: Float, color: Int) {
        if (to <= from) {
            return
        }
        val leftRadius = if (from <= trackLeft) trackHeight / 2 else trackInnerCornerRadius
        val rightRadius = if (to >= trackRight) trackHeight / 2 else trackInnerCornerRadius
        trackPartCornerRadii.fill(leftRadius, fromIndex = 0, toIndex = 2)
        trackPartCornerRadii.fill(rightRadius, fromIndex = 2, toIndex = 6)
        trackPartCornerRadii.fill(leftRadius, fromIndex = 6, toIndex = 8)
        drawnBounds.set(from, centerY - trackHeight / 2, to, centerY + trackHeight / 2)
        trackPartPath.reset()
        trackPartPath.addRoundRect(drawnBounds, trackPartCornerRadii, Path.Direction.CW)
        fillPaint.color = color
        canvas.drawPath(trackPartPath, fillPaint)
    }

    /** Draws the wall at [limitX], and the limit in the gray part when it fits there. */
    private fun drawLinkLimit(canvas: Canvas, content: LdacSliderContent, limitX: Float) {
        fillPaint.color = limitColor
        drawnBounds.set(
            limitX - wallWidth / 2,
            centerY - wallHeight / 2,
            limitX + wallWidth / 2,
            centerY + wallHeight / 2,
        )
        canvas.drawRoundRect(drawnBounds, wallWidth / 2, wallWidth / 2, fillPaint)
        val label = content.linkLimitLabel
        val labelRight = trackRight - labelPadding
        if (labelRight - labelPaint.measureText(label, 0, label.length) >= limitX + labelPadding) {
            val baseline = centerY - (labelPaint.ascent() + labelPaint.descent()) / 2
            canvas.drawText(label, 0, label.length, labelRight, baseline, labelPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val content = content ?: return false
        val shown = selection ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                draggedHandle = content.handleAt(event.x, shown)
                moveDraggedHandle(content, event.x)
            }
            MotionEvent.ACTION_MOVE -> moveDraggedHandle(content, event.x)
            MotionEvent.ACTION_UP -> {
                draggedHandle = null
                performClick()
                if (shown != content.selection) {
                    onSelectionChosen(shown)
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                draggedHandle = null
                selection = content.selection
                invalidate()
            }
        }
        return true
    }

    override fun performClick() = super.performClick()

    private fun moveDraggedHandle(content: LdacSliderContent, x: Float) {
        val handle = draggedHandle ?: return
        val shown = selection ?: return
        val stop = content.stops.minByOrNull { abs(content.xOf(it) - x) } ?: return
        val moved = shown.movedTo(handle, stop)?.takeIf { it != shown } ?: return
        selection = moved
        invalidate()
        onSelectionMoved(moved)
    }

    /**
     * The handle of [selection] grabbed by a touch at [x]. That is the nearest handle. Among
     * handles on one spot, it is the one on the side of the touch, so two handles on one spot can
     * be pulled apart.
     */
    private fun LdacSliderContent.handleAt(
        x: Float,
        selection: LdacSliderSelection,
    ): LdacSliderHandle {
        val handleXs = selection.handles.mapValues { xOf(it.value) }
        val nearestX = handleXs.values.minBy { abs(it - x) }
        val onNearestSpot = handleXs.filterValues { it == nearestX }.keys
        return if (x > nearestX) {
            onNearestSpot.maxBy(LdacSliderHandle::rank)
        } else {
            onNearestSpot.minBy(LdacSliderHandle::rank)
        }
    }

    private fun findHandleEntry(virtualViewId: Int) =
        selection?.handles?.entries?.find { it.key.rank == virtualViewId }

    private fun LdacSliderContent.xOf(frameLength: LdacFrameLength): Float {
        val axisBytes = axis.endInclusive.bytes - axis.start.bytes
        return trackLeft +
            (frameLength.bytes - axis.start.bytes) * (trackRight - trackLeft) / axisBytes
    }

    override fun dispatchHoverEvent(event: MotionEvent) =
        accessibility.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)

    override fun dispatchKeyEvent(event: KeyEvent) =
        moveFocusedHandleByKey(event) ||
            accessibility.dispatchKeyEvent(event) ||
            super.dispatchKeyEvent(event)

    /** Moves the handle with keyboard focus one stop on a press of the left or right arrow key. */
    private fun moveFocusedHandleByKey(event: KeyEvent): Boolean {
        val direction =
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_RIGHT -> StopDirection.LONGER
                KeyEvent.KEYCODE_DPAD_LEFT -> StopDirection.SHORTER
                else -> return false
            }
        return event.action == KeyEvent.ACTION_DOWN &&
            event.hasNoModifiers() &&
            moveHandleOneStop(accessibility.keyboardFocusedVirtualViewId, direction)
    }

    /**
     * Moves the handle with the virtual view ID [virtualViewId] to the next stop in [direction],
     * and returns whether it moved.
     */
    private fun moveHandleOneStop(virtualViewId: Int, direction: StopDirection): Boolean {
        val content = content ?: return false
        val shown = selection ?: return false
        val (handle, frameLength) = findHandleEntry(virtualViewId) ?: return false
        val stop = direction.nextStop(content.stops, frameLength) ?: return false
        val moved = shown.movedTo(handle, stop)?.takeIf { it != shown } ?: return false
        selection = moved
        invalidate()
        accessibility.invalidateVirtualView(virtualViewId)
        onSelectionChosen(moved)
        return true
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocused: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocused)
        accessibility.onFocusChanged(gainFocus, direction, previouslyFocused)
    }

    /** Each handle as a seek bar of its own, which moves to the next stop or the one before. */
    private inner class HandleAccessibility : ExploreByTouchHelper(this) {
        override fun getVirtualViewAt(x: Float, y: Float): Int {
            val content = content ?: return INVALID_ID
            val shown = selection ?: return INVALID_ID
            return content.handleAt(x, shown).rank
        }

        override fun getVisibleVirtualViews(virtualViewIds: MutableList<Int>) {
            selection?.handles?.keys?.map { it.rank }?.sorted()?.let(virtualViewIds::addAll)
        }

        override fun onPopulateNodeForVirtualView(
            virtualViewId: Int,
            node: AccessibilityNodeInfoCompat,
        ) {
            val content = content
            val handleEntry = findHandleEntry(virtualViewId)
            val location = IntArray(2).also(::getLocationOnScreen)
            if (content == null || handleEntry == null) {
                // ExploreByTouchHelper requires a description and bounds also for a handle that
                // went away with the last content.
                node.contentDescription = ""
                node.setBoundsInScreen(
                    Rect(0, 0, width, height).apply { offset(location[0], location[1]) }
                )
                return
            }
            val (handle, frameLength) = handleEntry
            val x = content.xOf(frameLength)
            node.className = SeekBar::class.java.name
            node.contentDescription = content.handleNames[handle]
            node.stateDescription = content.describeFrameLength(frameLength)
            node.setBoundsInScreen(
                Rect(
                        (x - handleHeight / 2).roundToInt(),
                        (centerY - handleHeight / 2).roundToInt(),
                        (x + handleHeight / 2).roundToInt(),
                        (centerY + handleHeight / 2).roundToInt(),
                    )
                    .apply { offset(location[0], location[1]) }
            )
            node.addAction(AccessibilityActionCompat.ACTION_SCROLL_FORWARD)
            node.addAction(AccessibilityActionCompat.ACTION_SCROLL_BACKWARD)
        }

        override fun onPerformActionForVirtualView(
            virtualViewId: Int,
            action: Int,
            arguments: Bundle?,
        ): Boolean =
            when (action) {
                AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD ->
                    moveHandleOneStop(virtualViewId, StopDirection.LONGER)
                AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD ->
                    moveHandleOneStop(virtualViewId, StopDirection.SHORTER)
                else -> false
            }
    }
}

/** The direction in which a handle moves to the next stop. */
private enum class StopDirection {
    LONGER {
        override fun nextStop(stops: List<LdacFrameLength>, from: LdacFrameLength) =
            stops.firstOrNull { it > from }
    },
    SHORTER {
        override fun nextStop(stops: List<LdacFrameLength>, from: LdacFrameLength) =
            stops.lastOrNull { it < from }
    };

    /**
     * The stop of [stops], shortest first, next to [from] in this direction, or null at the end.
     */
    abstract fun nextStop(stops: List<LdacFrameLength>, from: LdacFrameLength): LdacFrameLength?
}
