package app.pageos.reader.readium

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.FrameLayout
import app.pageos.reader.PinchEvent

/**
 * Watches every touch for a two-finger pinch. Until a pinch really starts (the span moves past the
 * detector's slop) events pass through untouched, so taps and swipes stay Readium's. Once it starts,
 * the page gets a CANCEL and the rest of the gesture, until the last finger lifts, is ours.
 * Works in dispatchTouchEvent because the pager disallows parent intercepts while it drags.
 */
@SuppressLint("ViewConstructor")
internal class PinchFrameLayout(
    context: Context,
    private val onPinch: (PinchEvent) -> Unit,
) : FrameLayout(context) {
    private var startSpan = 1f
    private var scale = 1f
    private var pinching = false
    /** True from the pinch start until every finger is up. */
    private var consuming = false

    private val detector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(d: ScaleGestureDetector): Boolean {
            startSpan = d.currentSpan.coerceAtLeast(1f)
            scale = 1f
            pinching = true
            return true
        }

        override fun onScale(d: ScaleGestureDetector): Boolean {
            scale = d.currentSpan / startSpan
            onPinch(PinchEvent(scale, ended = false))
            return false // keep measuring from the start span
        }

        override fun onScaleEnd(d: ScaleGestureDetector) = endPinch()
    }).apply { isQuickScaleEnabled = false }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) consuming = false
        detector.onTouchEvent(ev)
        if (pinching && !consuming) {
            consuming = true
            val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
            super.dispatchTouchEvent(cancel)
            cancel.recycle()
        }
        if (!consuming) return super.dispatchTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            endPinch()
            consuming = false
        }
        return true
    }

    private fun endPinch() {
        if (!pinching) return
        pinching = false
        onPinch(PinchEvent(scale, ended = true))
    }
}
