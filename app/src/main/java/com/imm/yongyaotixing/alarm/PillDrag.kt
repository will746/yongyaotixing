package com.imm.yongyaotixing.alarm

import android.animation.ValueAnimator
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import kotlin.math.hypot
import kotlin.math.roundToInt

/** 使用屏幕坐标，移动窗口时不会把窗口位移再次算入手指位移。 */
internal class PillDrag(
    private val wm: WindowManager,
    private val view: View,
    private val params: WindowManager.LayoutParams,
    private val expand: () -> Unit
) {
    private val slop = ViewConfiguration.get(view.context).scaledTouchSlop
    private val preferences = view.context.getSharedPreferences("reminder_position", 0)
    private var dock = PillDock(
        preferences.getBoolean("right", true), preferences.getFloat("height", 0.22f)
    )
    private var area = OverlayGeometry(0, 0, 0, 0)
    private var animation: ValueAnimator? = null
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var dragged = false

    fun cancel() {
        animation?.cancel()
        animation = null
    }

    fun place() {
        if (!view.isAttachedToWindow || view.width == 0 || view.height == 0) return
        cancel()
        area = if (Build.VERSION.SDK_INT >= 30) {
            val metrics = wm.currentWindowMetrics
            val bars = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            OverlayGeometry(
                metrics.bounds.width() - bars.left - bars.right,
                metrics.bounds.height() - bars.top - bars.bottom, view.width, view.height
            )
        } else {
            val metrics = view.resources.displayMetrics
            @Suppress("DEPRECATION")
            val top = view.rootWindowInsets?.stableInsetTop ?: 0
            OverlayGeometry(metrics.widthPixels, metrics.heightPixels - top, view.width, view.height)
        }
        move(area.x(dock), area.y(dock))
    }

    private fun move(x: Int, y: Int) {
        if (!view.isAttachedToWindow || (params.x == x && params.y == y)) return
        params.x = x
        params.y = y
        wm.updateViewLayout(view, params)
    }

    private fun settle() {
        dock = area.nearest(params.x, params.y)
        preferences.edit().putBoolean("right", dock.right).putFloat("height", dock.heightFraction).apply()
        animation = ValueAnimator.ofInt(params.x, area.x(dock)).apply {
            duration = 230L
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { move(it.animatedValue as Int, params.y) }
            start()
        }
    }

    fun touch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancel()
                downX = event.rawX
                downY = event.rawY
                startX = params.x
                startY = params.y
                dragged = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                if (hypot(dx, dy) > slop) dragged = true
                if (dragged) {
                    move(area.clampX((startX + dx).roundToInt()), area.clampY((startY + dy).roundToInt()))
                }
            }
            MotionEvent.ACTION_UP -> if (dragged) settle() else {
                place()
                expand()
            }
            MotionEvent.ACTION_CANCEL -> if (dragged) settle() else place()
        }
        return true
    }
}
