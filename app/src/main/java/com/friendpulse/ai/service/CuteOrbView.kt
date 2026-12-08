package com.friendpulse.ai.service

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator
import com.friendpulse.ai.voice.VoiceState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/**
 * Custom 60fps Canvas-drawn glassy cute orb with animated blinking eyes, mood glow,
 * music equalizer bars, and specular glass highlights.
 */
class CuteOrbView(context: Context) : View(context) {

    enum class OrbMood {
        IDLE,
        LISTENING,
        THINKING,
        SPEAKING,
        MUSIC
    }

    private var currentMood = OrbMood.IDLE
    private var animPhase = 0f
    private var currentRadius = 0f

    private var orbAnimator: ValueAnimator? = null

    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val spherePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#88FFFFFF")
    }
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val smilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E6FFFFFF")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F8FAFC")
        style = Paint.Style.FILL
    }

    private val arcRect = RectF()
    private val glossRect = RectF()
    private val eyeRect = RectF()
    private val barRect = RectF()

    fun setOrbState(
        voiceState: VoiceState,
        isMusicPlaying: Boolean,
        agentEmoji: String
    ) {
        val nextMood = when (voiceState) {
            VoiceState.SPEAKING -> OrbMood.SPEAKING
            VoiceState.LISTENING -> OrbMood.LISTENING
            VoiceState.THINKING -> OrbMood.THINKING
            VoiceState.IDLE -> if (isMusicPlaying) OrbMood.MUSIC else OrbMood.IDLE
        }
        if (currentMood != nextMood) {
            currentMood = nextMood
            updateShaders(width.toFloat(), height.toFloat())
            invalidate()
        }
        // Keep agentEmoji parameter used cleanly for accessibility description
        contentDescription = "FriendPulse AI $agentEmoji (${nextMood.name.lowercase()})"
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startOrbAnimation()
    }

    override fun onDetachedFromWindow() {
        stopOrbAnimation()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateShaders(w.toFloat(), h.toFloat())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = min(w, h) * 0.36f
        if (r <= 0f) return

        val pulseWave = sin(animPhase * 2.0 * PI).toFloat()
        val floatWave = sin(animPhase * 4.0 * PI).toFloat()

        // 1. Soft outer neon aura glow
        val auraScale = when (currentMood) {
            OrbMood.SPEAKING, OrbMood.MUSIC -> 1.18f + 0.10f * pulseWave
            OrbMood.LISTENING -> 1.22f + 0.12f * pulseWave
            else -> 1.12f + 0.06f * pulseWave
        }
        canvas.drawCircle(cx, cy, r * auraScale, auraPaint)

        // 2. Glassy sphere body
        val bounceOffset = when (currentMood) {
            OrbMood.SPEAKING, OrbMood.MUSIC -> floatWave * (r * 0.04f)
            else -> floatWave * (r * 0.02f)
        }
        val sphereCy = cy + bounceOffset
        canvas.drawCircle(cx, sphereCy, r, spherePaint)

        // 3. Translucent outer glass rim
        rimPaint.strokeWidth = (r * 0.06f).coerceAtLeast(2f)
        canvas.drawCircle(cx, sphereCy, r - rimPaint.strokeWidth * 0.5f, rimPaint)

        // 4. Crisp top-left specular glass arc highlight
        canvas.save()
        canvas.rotate(-28f, cx, sphereCy)
        glossRect.set(
            cx - r * 0.56f,
            sphereCy - r * 0.78f,
            cx + r * 0.36f,
            sphereCy - r * 0.24f
        )
        canvas.drawOval(glossRect, glossPaint)
        canvas.restore()

        // 5. Cute animated face inside orb
        drawCuteFace(canvas, cx, sphereCy, r, floatWave)
    }

    private fun drawCuteFace(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        floatWave: Float
    ) {
        val eyeOffsetX = r * 0.30f
        val baseEyeY = cy - r * 0.06f + when (currentMood) {
            OrbMood.THINKING -> -r * 0.06f
            OrbMood.SPEAKING -> floatWave * r * 0.03f
            else -> 0f
        }
        val lookOffsetX = if (currentMood == OrbMood.THINKING) r * 0.08f else 0f
        val isBlinking = animPhase in 0.92f..0.97f

        val eyeW = r * 0.15f
        val eyeH = if (isBlinking) r * 0.045f else r * 0.19f

        // Left & right glowing eyes
        for (side in -1..1 step 2) {
            val ex = cx + side * eyeOffsetX + lookOffsetX
            eyeRect.set(ex - eyeW, baseEyeY - eyeH, ex + eyeW, baseEyeY + eyeH)
            canvas.drawRoundRect(eyeRect, eyeW, eyeW, eyePaint)
        }

        // Mouth / equalizer bars
        when (currentMood) {
            OrbMood.SPEAKING, OrbMood.MUSIC -> {
                val barCount = 4
                val barWidth = r * 0.11f
                val gap = r * 0.08f
                val totalWidth = barCount * barWidth + (barCount - 1) * gap
                val startX = cx - totalWidth * 0.5f
                val baseBottom = cy + r * 0.42f
                for (i in 0 until barCount) {
                    val phaseShift = (animPhase * 6.0 * PI) + i * 1.15
                    val barHeight = r * (0.14f + 0.18f * abs(sin(phaseShift)).toFloat())
                    val left = startX + i * (barWidth + gap)
                    barRect.set(left, baseBottom - barHeight, left + barWidth, baseBottom)
                    canvas.drawRoundRect(barRect, barWidth * 0.5f, barWidth * 0.5f, barPaint)
                }
            }

            else -> {
                smilePaint.strokeWidth = (r * 0.09f).coerceAtLeast(2.2f)
                val smileW = r * 0.28f
                val smileH = r * 0.18f
                val smileCy = cy + r * 0.22f
                arcRect.set(cx - smileW, smileCy - smileH, cx + smileW, smileCy + smileH)
                val sweep = if (currentMood == OrbMood.THINKING) 110f else 150f
                val startAngle = if (currentMood == OrbMood.THINKING) 35f else 15f
                canvas.drawArc(arcRect, startAngle, sweep, false, smilePaint)
            }
        }
    }

    private fun updateShaders(w: Float, h: Float) {
        if (w <= 0f || h <= 0f) return
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = min(w, h) * 0.36f
        currentRadius = r

        val (coreColor, edgeColor, auraColor) = when (currentMood) {
            OrbMood.IDLE -> Triple(
                Color.parseColor("#818CF8"),
                Color.parseColor("#312E81"),
                Color.parseColor("#886366F1")
            )
            OrbMood.LISTENING -> Triple(
                Color.parseColor("#FDA4AF"),
                Color.parseColor("#9F1239"),
                Color.parseColor("#99FB7185")
            )
            OrbMood.THINKING -> Triple(
                Color.parseColor("#FDE68A"),
                Color.parseColor("#92400E"),
                Color.parseColor("#99FBBF24")
            )
            OrbMood.SPEAKING -> Triple(
                Color.parseColor("#7DD3FC"),
                Color.parseColor("#3730A3"),
                Color.parseColor("#9938BDF8")
            )
            OrbMood.MUSIC -> Triple(
                Color.parseColor("#4ADE80"),
                Color.parseColor("#064E3B"),
                Color.parseColor("#991DB954")
            )
        }

        auraPaint.shader = RadialGradient(
            cx,
            cy,
            (r * 1.35f).coerceAtLeast(1f),
            intArrayOf(auraColor, Color.TRANSPARENT),
            floatArrayOf(0.45f, 1f),
            Shader.TileMode.CLAMP
        )

        spherePaint.shader = RadialGradient(
            cx - r * 0.28f,
            cy - r * 0.28f,
            (r * 1.2f).coerceAtLeast(1f),
            intArrayOf(coreColor, edgeColor),
            floatArrayOf(0.15f, 1f),
            Shader.TileMode.CLAMP
        )

        glossPaint.shader = LinearGradient(
            cx,
            cy - r * 0.8f,
            cx,
            cy - r * 0.2f,
            Color.parseColor("#AAFFFFFF"),
            Color.parseColor("#00FFFFFF"),
            Shader.TileMode.CLAMP
        )
    }

    private fun startOrbAnimation() {
        if (orbAnimator?.isRunning == true) return
        orbAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 3500L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { animator ->
                animPhase = animator.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopOrbAnimation() {
        orbAnimator?.cancel()
        orbAnimator = null
    }
}
