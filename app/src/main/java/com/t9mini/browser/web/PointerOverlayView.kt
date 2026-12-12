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
import android.view.View
import androidx.core.content.ContextCompat
import com.t9mini.browser.R

/**
 * Opera Mini 8 style hybrid virtual pointer overlay:
 * - Short D-pad tap (<190ms): smart directional jump straight to the next link/input center
 *   (or smooth 40% scroll when no link exists in that direction).
 * - Long D-pad hold (>=190ms): 60fps accelerated free-pointer glide + edge auto-scrolling,
 *   followed by magnetic snap on release.
 * - Exposes [currentTarget] metadata (href/text/imgSrc) for link context menus.
 */
class PointerOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var pointerX: Float = -1f
        private set
    var pointerY: Float = -1f
        private set

    var currentTarget: WebTargetInfo? = null
        private set

    private var pendingDx: Int = 0
    private var pendingDy: Int = 0
    private var isHoldingGlide: Boolean = false
    private var holdStartMs: Long = 0L
    private var lastFrameMs: Long = 0L

    private var snapRects: List<RectF> = emptyList()
    private var snapTargetX: Float = -1f
    private var snapTargetY: Float = -1f

    private var targetWebView: T9WebView? = null
    var onTargetChanged: ((WebTargetInfo?) -> Unit)? = null
    var onTopBoundaryUp: (() -> Unit)? = null

    private val snapProbeRunnable = Runnable { probeSnapTarget() }
    private val enterHoldGlideRunnable = Runnable {
        if (pendingDx != 0 || pendingDy != 0) {
            isHoldingGlide = true
            holdStartMs = SystemClock.uptimeMillis()
            lastFrameMs = holdStartMs
            clearSnap()
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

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
    private val snapFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.focus_fill)
    }
    private val snapOuterStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.4f)
        color = Color.parseColor("#CC000000")
    }
    private val snapStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
        color = ContextCompat.getColor(context, R.color.focus_highlight)
    }
    private val cursorPath = Path()

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isHoldingGlide || (pendingDx == 0 && pendingDy == 0)) {
                isHoldingGlide = false
                return
            }
            val now = SystemClock.uptimeMillis()
            val dtSec = ((now - lastFrameMs).coerceIn(1L, 50L)) / 1000f
            lastFrameMs = now

            val heldSec = ((now - holdStartMs) / 1000f).coerceIn(0f, 1.2f)
            val speedDpPerSec = 115f + heldSec * 250f
            val stepPx = dp(speedDpPerSec) * dtSec

            moveBy(pendingDx * stepPx, pendingDy * stepPx)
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
        clearSnap()
        invalidate()
    }

    fun onDirectionDown(dx: Int, dy: Int, isRepeat: Boolean) {
        ensureInitialized()
        if (isRepeat) {
            // Hardware key repeat immediately promotes into smooth hold-glide
            if (!isHoldingGlide && (dx != 0 || dy != 0)) {
                pendingDx = dx
                pendingDy = dy
                removeCallbacks(enterHoldGlideRunnable)
                enterHoldGlideRunnable.run()
            }
            return
        }
        if (pendingDx == dx && pendingDy == dy && isHoldingGlide) return
        pendingDx = dx
        pendingDy = dy
        isHoldingGlide = false
        removeCallbacks(snapProbeRunnable)
        removeCallbacks(enterHoldGlideRunnable)
        postDelayed(enterHoldGlideRunnable, HOLD_THRESHOLD_MS)
    }

    fun onDirectionUp() {
        val dx = pendingDx
        val dy = pendingDy
        val wasGliding = isHoldingGlide
        pendingDx = 0
        pendingDy = 0
        isHoldingGlide = false
        removeCallbacks(enterHoldGlideRunnable)

        if (wasGliding) {
            removeCallbacks(snapProbeRunnable)
            postDelayed(snapProbeRunnable, 60L)
        } else if (dx != 0 || dy != 0) {
            performSmartTapJump(dx, dy)
        }
    }

    fun stopAllMotion() {
        pendingDx = 0
        pendingDy = 0
        isHoldingGlide = false
        removeCallbacks(enterHoldGlideRunnable)
        removeCallbacks(snapProbeRunnable)
    }

    fun clickCurrentPosition() {
        val wv = targetWebView ?: return
        ensureInitialized()
        val clickX = if (snapRects.isNotEmpty() && snapTargetX >= 0f) snapTargetX else pointerX
        val clickY = if (snapRects.isNotEmpty() && snapTargetY >= 0f) snapTargetY else pointerY
        wv.dispatchSyntheticTap(clickX, clickY, expectTextInput = (currentTarget?.kind == "input"))
    }

    fun probeTargetNow(callback: (WebTargetInfo?) -> Unit) {
        val wv = targetWebView
        if (wv == null || visibility != VISIBLE) {
            callback(currentTarget)
            return
        }
        ensureInitialized()
        val scale = wv.currentWebScale.coerceAtLeast(0.5f)
        val cssX = pointerX / scale
        val cssY = pointerY / scale
        wv.evaluateJavascript(
            "window.__t9Nav ? window.__t9Nav.findSnap($cssX, $cssY, 18) : '{\"found\":false}'"
        ) { raw ->
            val target = WebTargetInfo.parseFromJs(raw)
            applyTargetVisual(target, scale, movePointerToCenter = false)
            callback(target)
        }
    }

    private fun performSmartTapJump(dx: Int, dy: Int) {
        val wv = targetWebView ?: return
        ensureInitialized()
        val dir = when {
            dy < 0 -> "up"
            dy > 0 -> "down"
            dx < 0 -> "left"
            else -> "right"
        }
        val scale = wv.currentWebScale.coerceAtLeast(0.5f)
        val cssX = pointerX / scale
        val cssY = pointerY / scale

        wv.evaluateJavascript(
            "window.__t9Nav ? window.__t9Nav.findDirectionalTarget($cssX, $cssY, '$dir') : '{\"found\":false}'"
        ) { raw ->
            val target = WebTargetInfo.parseFromJs(raw)
            if (target != null) {
                applyTargetVisual(target, scale, movePointerToCenter = true)
            } else {
                // At very top of page pressing UP with no upper link -> notify shell (reveal/focus address bar)
                if (dy < 0 && wv.scrollY <= 4) {
                    onTopBoundaryUp?.invoke()
                    return@evaluateJavascript
                }
                // No interactive target ahead in viewport -> scroll smoothly and re-probe
                clearSnap()
                val stepY = (wv.height * 0.42f).toInt().coerceAtLeast(80)
                val stepX = (wv.width * 0.35f).toInt().coerceAtLeast(60)
                val targetY = (wv.scrollY + dy * stepY).coerceAtLeast(0)
                val targetX = (wv.scrollX + dx * stepX).coerceAtLeast(0)
                wv.scrollTo(targetX, targetY)
                postDelayed(snapProbeRunnable, 80L)
            }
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

    private fun probeSnapTarget() {
        val wv = targetWebView ?: return
        if (visibility != VISIBLE) return
        ensureInitialized()

        val scale = wv.currentWebScale.coerceAtLeast(0.5f)
        val cssX = pointerX / scale
        val cssY = pointerY / scale

        wv.evaluateJavascript(
            "window.__t9Nav ? window.__t9Nav.findSnap($cssX, $cssY, 16) : '{\"found\":false}'"
        ) { raw ->
            val target = WebTargetInfo.parseFromJs(raw)
            applyTargetVisual(target, scale, movePointerToCenter = false)
        }
    }

    private fun applyTargetVisual(target: WebTargetInfo?, scale: Float, movePointerToCenter: Boolean) {
        if (target == null) {
            clearSnap()
            return
        }
        val padH = dp(1f)
        val rects = target.rectsCss.map { r ->
            RectF(
                r.left * scale - padH,
                r.top * scale,
                r.right * scale + padH,
                r.bottom * scale
            )
        }
        val cx = (target.cxCss * scale).coerceIn(dp(4f), (width - dp(4f)).coerceAtLeast(dp(4f)))
        val cy = (target.cyCss * scale).coerceIn(dp(4f), (height - dp(4f)).coerceAtLeast(dp(4f)))

        currentTarget = target
        snapRects = rects
        snapTargetX = cx
        snapTargetY = cy
        if (movePointerToCenter) {
            pointerX = cx
            pointerY = cy
        }
        onTargetChanged?.invoke(target)
        invalidate()
    }

    fun clearSnap() {
        val changed = snapRects.isNotEmpty() || currentTarget != null
        snapRects = emptyList()
        currentTarget = null
        snapTargetX = -1f
        snapTargetY = -1f
        if (changed) {
            onTargetChanged?.invoke(null)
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

        if (snapRects.isNotEmpty()) {
            val radius = dp(2f)
            for (rect in snapRects) {
                canvas.drawRoundRect(rect, radius, radius, snapFillPaint)
            }
            for (rect in snapRects) {
                canvas.drawRoundRect(rect, radius, radius, snapOuterStrokePaint)
                canvas.drawRoundRect(rect, radius, radius, snapStrokePaint)
            }
        }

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

        // Always solid white fill + bold black outline for maximum contrast on any background
        cursorFillPaint.color = Color.WHITE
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
        private const val HOLD_THRESHOLD_MS = 190L
    }
}
