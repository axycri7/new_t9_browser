package com.t9mini.browser.web

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Choreographer
import android.view.View

/**
 * Pure free-moving virtual mouse cursor overlay (no snapping or focus boxes —
 * spatial link jumping belongs exclusively to Focus mode).
 * - Immediate small step on D-pad press + smooth 60fps accelerated glide while held
 * - Edge auto-scrolling when approaching viewport borders
 * - Clicks the exact pixel under the cursor tip
 */
class PointerOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var pointerX: Float = -1f
        private set
    var pointerY: Float = -1f
        private set

    private var activeDx: Int = 0
    private var activeDy: Int = 0
    private var isGliding: Boolean = false
    private var holdStartMs: Long = 0L
    private var lastFrameMs: Long = 0L

    private var targetWebView: T9WebView? = null
    var onTopBoundaryUp: (() -> Unit)? = null

    private val cursorFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val cursorStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.8f)
        strokeJoin = Paint.Join.ROUND
        color = Color.BLACK
    }
    private val cursorPath = Path()

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isGliding || (activeDx == 0 && activeDy == 0)) {
                isGliding = false
                return
            }
            val now = SystemClock.uptimeMillis()
            val dtSec = ((now - lastFrameMs).coerceIn(1L, 50L)) / 1000f
            lastFrameMs = now

            // Wait briefly after initial nudge before smooth continuous glide kicks in
            val elapsedMs = now - holdStartMs
            if (elapsedMs >= GLIDE_DELAY_MS) {
                val heldSec = ((elapsedMs - GLIDE_DELAY_MS) / 1000f).coerceIn(0f, 1.1f)
                val speedDpPerSec = 100f + heldSec * 270f
                val stepPx = dp(speedDpPerSec) * dtSec
                moveBy(activeDx * stepPx, activeDy * stepPx)
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    init {
        isClickable = false
        isFocusable = false
    }

    fun attachWebView(webView: T9WebView?) {
        targetWebView = webView
        stopAllMotion()
        invalidate()
    }

    fun onDirectionDown(dx: Int, dy: Int, isRepeat: Boolean) {
        ensureInitialized()
        if (isRepeat) {
            if (!isGliding && (dx != 0 || dy != 0)) {
                startGlide(dx, dy)
            }
            return
        }
        if (dy < 0 && pointerY <= dp(3f) && (targetWebView?.scrollY ?: 0) <= 4) {
            onTopBoundaryUp?.invoke()
            return
        }
        // Instant crisp nudge on press, then smooth accelerated glide if held
        moveBy(dx * dp(TAP_STEP_DP), dy * dp(TAP_STEP_DP))
        startGlide(dx, dy)
    }

    fun onDirectionUp() {
        stopAllMotion()
    }

    fun stopAllMotion() {
        activeDx = 0
        activeDy = 0
        isGliding = false
    }

    fun clickCurrentPosition() {
        val wv = targetWebView ?: return
        ensureInitialized()
        wv.dispatchSyntheticTap(pointerX, pointerY, expectTextInput = false)
    }

    /**
     * Exact point hit-test (zero snapping) used on-demand for Link/Image Context Menu (key '1' or long-press OK).
     */
    fun probeTargetAtPointer(callback: (WebTargetInfo?) -> Unit) {
        val wv = targetWebView
        if (wv == null || visibility != VISIBLE) {
            callback(null)
            return
        }
        ensureInitialized()
        val scale = wv.currentWebScale.coerceAtLeast(0.5f)
        val cssX = pointerX / scale
        val cssY = pointerY / scale
        wv.evaluateJavascript(
            "window.__t9Nav ? window.__t9Nav.hitTestPoint($cssX, $cssY) : '{\"found\":false}'"
        ) { raw ->
            callback(WebTargetInfo.parseFromJs(raw))
        }
    }

    private fun startGlide(dx: Int, dy: Int) {
        if (activeDx == dx && activeDy == dy && isGliding) return
        activeDx = dx
        activeDy = dy
        holdStartMs = SystemClock.uptimeMillis()
        lastFrameMs = holdStartMs
        if (!isGliding) {
            isGliding = true
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    private fun moveBy(dx: Float, dy: Float) {
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)
        val edgeZone = dp(18f)

        val nx = pointerX + dx
        val ny = pointerY + dy
        var scrollX = 0
        var scrollY = 0

        if (ny < edgeZone && dy < 0f) {
            scrollY = dy.toInt().coerceAtMost(-4)
        } else if (ny > h - edgeZone && dy > 0f) {
            scrollY = dy.toInt().coerceAtLeast(4)
        }
        if (nx < edgeZone && dx < 0f) {
            scrollX = dx.toInt().coerceAtMost(-4)
        } else if (nx > w - edgeZone && dx > 0f) {
            scrollX = dx.toInt().coerceAtLeast(4)
        }

        pointerX = nx.coerceIn(dp(2f), w - dp(2f))
        pointerY = ny.coerceIn(dp(2f), h - dp(2f))

        if (scrollX != 0 || scrollY != 0) {
            targetWebView?.let { wv ->
                val targetY = (wv.scrollY + scrollY).coerceAtLeast(0)
                val targetX = (wv.scrollX + scrollX).coerceAtLeast(0)
                wv.scrollTo(targetX, targetY)
            }
        }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (pointerX < 0f || pointerY < 0f) {
            pointerX = w * 0.5f
            pointerY = h * 0.35f
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (visibility != VISIBLE) return
        ensureInitialized()

        val x = pointerX
        val y = pointerY
        val s = dp(12.5f)

        cursorPath.reset()
        cursorPath.moveTo(x, y)
        cursorPath.lineTo(x, y + s)
        cursorPath.lineTo(x + s * 0.32f, y + s * 0.72f)
        cursorPath.lineTo(x + s * 0.58f, y + s * 1.15f)
        cursorPath.lineTo(x + s * 0.74f, y + s * 1.05f)
        cursorPath.lineTo(x + s * 0.48f, y + s * 0.64f)
        cursorPath.lineTo(x + s * 0.85f, y + s * 0.64f)
        cursorPath.close()

        // Solid white fill + bold black outline for maximum contrast on any background
        canvas.drawPath(cursorPath, cursorFillPaint)
        canvas.drawPath(cursorPath, cursorStrokePaint)
    }

    private fun ensureInitialized() {
        if (pointerX < 0f && width > 0) pointerX = width * 0.5f
        if (pointerY < 0f && height > 0) pointerY = height * 0.35f
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

    companion object {
        private const val TAP_STEP_DP = 10f
        private const val GLIDE_DELAY_MS = 110L
    }
}
