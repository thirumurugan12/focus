package com.focusshield.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.drawable.GradientDrawable
import android.view.View

/** Colours shared by every screen. Dark aurora theme with frosted-glass surfaces. */
object Palette {
    val INK: Int = Color.WHITE
    val MUTE: Int = 0xB3F4F6FF.toInt()
    val BG1: Int = 0xFF0D1030.toInt()
    val BG2: Int = 0xFF1B1F5E.toInt()
    val SHEET: Int = 0xFF171B52.toInt()
    val ACCENT_A: Int = 0xFF5EE7D0.toInt()
    val ACCENT_B: Int = 0xFF8B7BFF.toInt()
    val ACCENT_C: Int = 0xFFFF7EB6.toInt()
    val DANGER: Int = 0xFFFF6B7A.toInt()
    val AMBER: Int = 0xFFFFC857.toInt()
    const val GLASS_EDGE: Int = 0x40FFFFFF
}

object Ui {
    /** Translucent "glass" panel: soft white gradient with a light edge. */
    fun glass(density: Float, radiusDp: Int, strong: Boolean = false, tint: Int = 0): GradientDrawable {
        val top = if (tint != 0) tint else if (strong) 0x38FFFFFF else 0x24FFFFFF
        val bottom = if (tint != 0) tint else 0x0DFFFFFF
        return GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(top, bottom)).apply {
            cornerRadius = radiusDp * density
            setStroke(maxOf(1, density.toInt()), Palette.GLASS_EDGE)
        }
    }

    /** Violet to pink gradient used for primary buttons. */
    fun accent(density: Float, radiusDp: Int): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Palette.ACCENT_B, Palette.ACCENT_C)
        ).apply { cornerRadius = radiusDp * density }
    }
}

/** Full-screen aurora background drawn with gradients (no images needed). */
class AuroraView(context: Context) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        p.shader = LinearGradient(0f, 0f, w * 0.4f, h, Palette.BG1, Palette.BG2, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, p)
        blob(canvas, w * 0.10f, h * 0.06f, w * 0.80f, Palette.ACCENT_B, 150)
        blob(canvas, w * 0.95f, h * 0.45f, w * 0.70f, Palette.ACCENT_A, 90)
        blob(canvas, w * 0.05f, h * 0.88f, w * 0.65f, Palette.ACCENT_C, 80)
    }

    private fun blob(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int, alpha: Int) {
        val rgb = color and 0x00FFFFFF
        p.shader = RadialGradient(cx, cy, r, (alpha shl 24) or rgb, rgb, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, p)
    }
}

/** Circular progress ring with a gradient stroke. */
class RingView(context: Context) : View(context) {
    var progress: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x24FFFFFF
        strokeCap = Paint.Cap.ROUND
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val sw = w * 0.055f
        track.strokeWidth = sw
        arc.strokeWidth = sw
        val inset = sw / 2f + 2f
        rect.set(inset, inset, w - inset, h - inset)
        canvas.drawArc(rect, 0f, 360f, false, track)
        if (progress > 0f) {
            arc.shader = SweepGradient(
                w / 2f, h / 2f,
                intArrayOf(Palette.ACCENT_A, Palette.ACCENT_B, Palette.ACCENT_C), null
            )
            canvas.save()
            canvas.rotate(-90f, w / 2f, h / 2f)
            canvas.drawArc(rect, 0f, 360f * progress, false, arc)
            canvas.restore()
        }
    }
}
