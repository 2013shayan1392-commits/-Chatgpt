package com.shayan.apphub.killapps

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

internal object CleanKillAppsProgressWindow {
    private var manager: WindowManager? = null
    private var root: LinearLayout? = null
    private var progress: CircleProgressView? = null
    private var title: TextView? = null
    private var message: TextView? = null
    private var cancelAction: (() -> Unit)? = null
    private var totalItems: Int = 0

    fun show(context: Context, total: Int, onCancel: () -> Unit): Boolean {
        if (root != null) {
            cancelAction = onCancel
            update(0, total, "آماده‌سازی", "در حال آماده‌سازی فهرست...")
            return true
        }

        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val density = context.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(18), dp(20), dp(16))
            background = GradientDrawable().apply {
                setColor(0xF01D2530.toInt())
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), 0xFF526273.toInt())
            }
            elevation = dp(10).toFloat()
        }

        val heading = TextView(context).apply {
            text = "در حال بستن برنامه‌ها..."
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
        }
        container.addView(
            heading,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val progressView = CircleProgressView(context).apply {
            max = total.coerceAtLeast(1)
            value = 0
        }
        container.addView(
            progressView,
            LinearLayout.LayoutParams(dp(132), dp(132)).apply {
                topMargin = dp(22)
            }
        )

        val appLabel = TextView(context).apply {
            text = "آماده‌سازی"
            textSize = 16f
            setTextColor(0xFFEAF1F8.toInt())
            gravity = Gravity.CENTER
            maxLines = 2
            setPadding(0, dp(15), 0, dp(3))
        }
        container.addView(
            appLabel,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val statusLabel = TextView(context).apply {
            text = "در حال شروع..."
            textSize = 13f
            setTextColor(0xFFB8C5D4.toInt())
            gravity = Gravity.CENTER
            maxLines = 3
        }
        container.addView(
            statusLabel,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val cancel = Button(context).apply {
            text = "لغو عملیات"
            isAllCaps = false
            setOnClickListener { cancelAction?.invoke() }
        }
        val cancelParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(48)
        ).apply {
            topMargin = dp(14)
        }
        container.addView(cancel, cancelParams)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            windowAnimations = android.R.style.Animation_Dialog
        }

        return try {
            windowManager.addView(container, params)
            manager = windowManager
            root = container
            progress = progressView
            title = appLabel
            message = statusLabel
            totalItems = total.coerceAtLeast(1)
            cancelAction = onCancel
            true
        } catch (_: Exception) {
            dismiss()
            false
        }
    }

    fun update(completed: Int, total: Int, appName: String, messageText: String) {
        totalItems = total.coerceAtLeast(1)
        progress?.max = totalItems
        progress?.value = completed.coerceIn(0, totalItems)
        title?.text = appName
        message?.text = messageText + "  (" + completed.coerceIn(0, totalItems) + "/" + total + ")"
    }

    fun dismiss() {
        val oldRoot = root
        val oldManager = manager
        if (oldRoot != null && oldManager != null) {
            try {
                oldManager.removeView(oldRoot)
            } catch (_: Exception) {
            }
        }
        manager = null
        root = null
        progress = null
        title = null
        message = null
        cancelAction = null
        totalItems = 0
    }
}

private class CircleProgressView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 7f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val arc = RectF()
    var max: Int = 1
    var value: Int = 0
        set(newValue) {
            field = newValue.coerceIn(0, max.coerceAtLeast(1))
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(width, height) / 2f - ringPaint.strokeWidth
        arc.set(cx - radius, cy - radius, cx + radius, cy + radius)
        ringPaint.color = 0x55FFFFFF
        canvas.drawArc(arc, 0f, 360f, false, ringPaint)
        ringPaint.color = 0xFFFFFFFF.toInt()
        val fraction = value.toFloat() / max.coerceAtLeast(1).toFloat()
        canvas.drawArc(arc, -90f, fraction * 360f, false, ringPaint)
        textPaint.textSize = 25f * density
        val baseline = cy - (textPaint.ascent() + textPaint.descent()) / 2f
        canvas.drawText((fraction * 100f).toInt().toString() + "%", cx, baseline, textPaint)
    }
}
