package com.jarvis.assistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The arc reactor core at the centre of the screen.
 * Draws a pulsing, glowing ring system whose motion follows the assistant's state.
 */
class ReactorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class State { IDLE, LISTENING, THINKING, SPEAKING }

    var state: State = State.IDLE
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var level: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
        }

    private val density = resources.displayMetrics.density
    private val startNanos = System.nanoTime()

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val core = 0xFF29D3FF.toInt()
    private val coreHot = 0xFF8CF0FF.toInt()
    private val corePale = 0xFFE8FBFF.toInt()
    private val coreDeep = 0xFF1B6F8C.toInt()
    private val coreMid = 0xFF2A8CAE.toInt()

    private var haloShader: Shader? = null

    private fun dp(value: Float) = value * density

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        haloShader = RadialGradient(
            w / 2f,
            h / 2f,
            min(w, h) / 2f,
            intArrayOf(core, 0x8029D3FF.toInt(), 0x00000000),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val radius = min(width, height) / 2f - dp(8f)
        if (radius <= 0f) return
        val t = (System.nanoTime() - startNanos) / 1_000_000_000f

        val speed: Float
        val glow: Float
        val spin: Float
        when (state) {
            State.IDLE -> {
                speed = 0.45f
                glow = 0.30f
                spin = 0.04f
            }
            State.LISTENING -> {
                speed = 2.0f
                glow = 0.70f + 0.30f * level
                spin = 0.25f
            }
            State.THINKING -> {
                speed = 3.4f
                glow = 0.70f
                spin = 1.4f
            }
            State.SPEAKING -> {
                speed = 1.8f
                glow = 0.65f + 0.35f * level
                spin = 0.70f
            }
        }
        val pulse = 0.5f + 0.5f * sin(2f * Math.PI.toFloat() * speed * t)

        // Soft halo around the whole core
        glowPaint.shader = haloShader
        glowPaint.alpha = ((0.20f + 0.40f * glow * pulse) * 255f).toInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, radius, glowPaint)
        glowPaint.shader = null

        // Rotating tick ring
        val tickR = radius * 0.92f
        paint.strokeWidth = dp(1.4f)
        paint.color = coreDeep
        paint.alpha = 190
        canvas.save()
        canvas.rotate(t * spin * 360f, cx, cy)
        for (i in 0 until 72) {
            val angle = Math.toRadians(i * 5.0)
            val long = i % 6 == 0
            val inner = tickR - (if (long) dp(12f) else dp(6f))
            canvas.drawLine(
                cx + cos(angle).toFloat() * inner,
                cy + sin(angle).toFloat() * inner,
                cx + cos(angle).toFloat() * tickR,
                cy + sin(angle).toFloat() * tickR,
                paint
            )
        }
        canvas.restore()

        // Two counter-rotating outer arcs
        val outer = RectF(
            cx - radius * 0.80f,
            cy - radius * 0.80f,
            cx + radius * 0.80f,
            cy + radius * 0.80f
        )
        paint.strokeWidth = dp(3f)
        paint.color = core
        paint.alpha = (140f + 115f * pulse).toInt().coerceIn(0, 255)
        canvas.save()
        canvas.rotate(-t * spin * 180f, cx, cy)
        canvas.drawArc(outer, 0f, 70f, false, paint)
        canvas.drawArc(outer, 180f, 70f, false, paint)
        canvas.restore()

        // Inner segmented ring
        val inner = RectF(
            cx - radius * 0.58f,
            cy - radius * 0.58f,
            cx + radius * 0.58f,
            cy + radius * 0.58f
        )
        paint.strokeWidth = dp(2f)
        paint.color = coreHot
        paint.alpha = 200
        canvas.save()
        canvas.rotate(t * spin * 240f, cx, cy)
        for (i in 0 until 3) canvas.drawArc(inner, i * 120f, 46f, false, paint)
        canvas.restore()

        // Thin guide ring
        paint.strokeWidth = dp(1.2f)
        paint.color = coreMid
        paint.alpha = 170
        canvas.drawCircle(cx, cy, radius * 0.66f, paint)

        // Orbiting node
        val nodeAngle = Math.toRadians(t * spin * 360.0 - 90.0)
        glowPaint.shader = null
        glowPaint.color = corePale
        glowPaint.alpha = 230
        canvas.drawCircle(
            cx + cos(nodeAngle).toFloat() * tickR,
            cy + sin(nodeAngle).toFloat() * tickR,
            dp(2.6f),
            glowPaint
        )

        // Bright centre
        glowPaint.color = core
        glowPaint.alpha = (80f + 90f * pulse).toInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, radius * (0.30f + 0.03f * pulse), glowPaint)
        glowPaint.color = corePale
        glowPaint.alpha = 235
        canvas.drawCircle(cx, cy, radius * 0.14f, glowPaint)

        postInvalidateOnAnimation()
    }
}
