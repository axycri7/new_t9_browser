package com.t9mini.browser.web

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.t9mini.browser.R
import org.json.JSONObject

/**
 * Opera Mini 8 style hybrid virtual pointer overlay.
 * - Smooth 60fps accelerated movement on D-pad hold
 * - Auto-scrolls the underlying WebView when pointer nears screen edge
 * - Magnetically snaps to nearby links/inputs via nav_engine.js and draws crisp highlight
 * - Dispatches real MotionEvent taps to WebView on DPAD_CENTER
 */
class PointerOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var pointerX: Float = -1f
        private set
    var pointerY: Float = -1f
        private set

    private var dxDir: Int = 0
    private var dyDir: Int = 0
    private var holdStartMs: Long = 0L
    private var lastFrameMs: Long = 0L
    private var isAnimating: Boolean = false

    private var snapRect: RectF? = null
    private var snapKind: String = "none"
    private var snapTargetX: Float = -1f
    private var snapTargetY: Float = -1f

    private var targetWebView: T9WebView? = null
    var onHoverKindChanged: ((String) -> Unit)? = null

    private val snapProbeRunnable = Runnable { probeSnapTarget() }

    private val cursorFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val cursorStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
        color = Color.BLACK
    }
    private val snapFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.focus_fill)
    }
    private val snapStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
        color = ContextCompat.getColor(context, R.color.focus_highlight)
    }
    private val cursorPath = Path()

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isAnimating || (dxDir == 0 && dyDir == 0)) {
                isAnimating = false
                return
            }
            val now = SystemClock.uptimeMillis()
            val dtSec = ((now - lastFrameMs).coerceIn(1L, 50L)) / 1000f
            lastFrameMs = now

            val heldSec = ((now - holdStartMs) / 1000f).coerceIn(0f, 1.2f)
            val speedDpPerSec = 110f + heldSec * 240f
            val stepPx = dp(speedDpPerSec) * dtSec

            moveBy(dxDir * stepPx, dyDir * stepPx)
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    init {
        isClickable = false
        isFocusable = false
    }

    fun attachWebView(webView: T9WebView?) {
        targetWebView = webView
        clearSnap()
        invalidate()
    }

    fun centerPointer() {
        if (width > 0 && height > 0) {
            pointerX = width * 0.5f
            pointerY = height * 0.35f
            clearSnap()
            invalidate()
        }
    }

    fun startMove(dx: Int, dy: Int) {
        ensureInitialized()
        if (dxDir == dx && dyDir == dy && isAnimating) return
        dxDir = dx
        dyDir = dy
        holdStartMs = SystemClock.uptimeMillis()
        lastFrameMs = holdStartMs
        removeCallbacks(snapProbeRunnable)
        clearSnap()

        // Immediate crisp tap step so quick D-pad presses feel snappy
        moveBy(dx * dp(8f), dy * dp(8f))

        if (!isAnimating) {
            isAnimating = true
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    fun stopMove() {
        dxDir = 0
        dyDir = 0
        isAnimating = false
        removeCallbacks(snapProbeRunnable)
        postDelayed(snapProbeRunnable, 70L)
    }

    fun clickCurrentPosition() {
        val wv = targetWebView ?: return
        ensureInitialized()
        val clickX = if (snapRect != null && snapTargetX >= 0f) snapTargetX else pointerX
        val clickY = if (snapRect != null && snapTargetY >= 0f) snapTargetY else pointerY

        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, clickX, clickY, 0)
        val up = MotionEvent.obtain(downTime, downTime + 45L, MotionEvent.ACTION_UP, clickX, clickY, 0)
        wv.dispatchTouchEvent(down)
        wv.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }

    private fun moveBy(dx: Float, dy: Float) {
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)
        val edgeZone = dp(18f)

        var nx = pointerX + dx
        var ny = pointerY + dy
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

    private fun probeSnapTarget() {
        val wv = targetWebView ?: return
        if (visibility != VISIBLE) return
        ensureInitialized()

        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val cssX = pointerX / density
        val cssY = pointerY / density
        val radiusCss = 16f

        wv.evaluateJavascript(
            "window.__t9Nav ? window.__t9Nav.findSnap($cssX, $cssY, $radiusCss) : '{\"found\":false}'"
        ) { raw ->
            parseSnapResult(raw, density)
        }
    }

    private fun parseSnapResult(raw: String?, density: Float) {
        if (raw.isNullOrBlank() || raw == "null") {
            clearSnap()
            return
        }
        try {
            val unquoted = if (raw.startsWith("\"") && raw.endsWith("\"")) {
                JSONObject("{\"v\":$raw}").getString("v")
            } else {
                raw
            }
            val obj = JSONObject(unquoted)
            if (!obj.optBoolean("found", false)) {
                clearSnap()
                return
            }
            val left = obj.optDouble("left", 0.0).toFloat() * density
            val top = obj.optDouble("top", 0.0).toFloat() * density
            val right = obj.optDouble("right", 0.0).toFloat() * density
            val bottom = obj.optDouble("bottom", 0.0).toFloat() * density
            val cx = obj.optDouble("cx", 0.0).toFloat() * density
            val cy = obj.optDouble("cy", 0.0).toFloat() * density
            val kind = obj.optString("kind", "link")

            snapRect = RectF(left, top, right, bottom)
            snapKind = kind
            snapTargetX = cx.coerceIn(0f, width.toFloat())
            snapTargetY = cy.coerceIn(0f, height.toFloat())
            onHoverKindChanged?.invoke(kind)
            invalidate()
        } catch (_: Exception) {
            clearSnap()
        }
    }

    fun clearSnap() {
        val changed = snapRect != null || snapKind != "none"
        snapRect = null
        snapKind = "none"
        snapTargetX = -1f
        snapTargetY = -1f
        if (changed) {
            onHoverKindChanged?.invoke("none")
            invalidate()
        }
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

        snapRect?.let { rect ->
            canvas.drawRoundRect(rect, dp(2f), dp(2f), snapFillPaint)
            canvas.drawRoundRect(rect, dp(2f), dp(2f), snapStrokePaint)
        }

        val x = pointerX
        val y = pointerY
        val s = dp(11f)

        cursorPath.reset()
        cursorPath.moveTo(x, y)
        cursorPath.lineTo(x, y + s)
        cursorPath.lineTo(x + s * 0.32f, y + s * 0.72f)
        cursorPath.lineTo(x + s * 0.58f, y + s * 1.15f)
        cursorPath.lineTo(x + s * 0.74f, y + s * 1.05f)
        cursorPath.lineTo(x + s * 0.48f, y + s * 0.64f)
        cursorPath.lineTo(x + s * 0.85f, y + s * 0.64f)
        cursorPath.close()

        cursorFillPaint.color = if (snapRect != null) {
            ContextCompat.getColor(context, R.color.focus_highlight)
        } else {
            Color.WHITE
        }
        canvas.drawPath(cursorPath, cursorFillPaint)
        canvas.drawPath(cursorPath, cursorStrokePaint)
    }

    private fun ensureInitialized() {
        if (pointerX < 0f && width > 0) pointerX = width * 0.5f
        if (pointerY < 0f && height > 0) pointerY = height * 0.35f
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)
}
