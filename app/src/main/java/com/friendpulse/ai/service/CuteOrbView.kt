package com.friendpulse.ai.service

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.view.View
import android.view.animation.LinearInterpolator
import com.friendpulse.ai.model.OrbVisualStyle
import com.friendpulse.ai.voice.VoiceState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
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
    private var visualStyle = OrbVisualStyle.NEON_NEBULA
    private var animPhase = 0f
    private var currentRadius = 0f

    private var orbAnimator: ValueAnimator? = null
    private var rimSweepShader: SweepGradient? = null
    private val sweepMatrix = Matrix()
    private val sphereClipPath = Path()

    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val spherePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#88FFFFFF")
    }
    private val flarePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val waveDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val cheekPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#66FB7185")
        style = Paint.Style.FILL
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

    fun setOrbVisualStyle(style: OrbVisualStyle) {
        if (visualStyle != style) {
            visualStyle = style
            updateShaders(width.toFloat(), height.toFloat())
            invalidate()
        }
    }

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
        if (isShown) startOrbAnimation()
    }

    override fun onDetachedFromWindow() {
        stopOrbAnimation()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (isShown && isAttachedToWindow) startOrbAnimation() else stopOrbAnimation()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE && isShown && isAttachedToWindow) {
            startOrbAnimation()
        } else {
            stopOrbAnimation()
        }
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

        // 2. Glassy sphere body with subtle vertical micro-bobbing
        val isEnergized = currentMood == OrbMood.LISTENING ||
            currentMood == OrbMood.SPEAKING ||
            currentMood == OrbMood.MUSIC
        val bounceOffset = if (isEnergized) {
            floatWave * (r * 0.045f)
        } else {
            floatWave * (r * 0.025f)
        }
        val sphereCy = cy + bounceOffset
        canvas.drawCircle(cx, sphereCy, r, spherePaint)

        // 3. Swirling internal 3D particle/sine-wave ribbon (for wave/nebula styles)
        if (visualStyle != OrbVisualStyle.CUTE_KAWAII) {
            drawSwirlingWaveRibbon(canvas, cx, sphereCy, r, isEnergized)
        }

        // 4. Translucent or rotating SweepGradient outer glass rim
        rimPaint.strokeWidth = (r * if (visualStyle == OrbVisualStyle.CUTE_KAWAII) 0.06f else 0.095f)
            .coerceAtLeast(2.2f)
        val sweep = rimSweepShader
        if (sweep != null && visualStyle != OrbVisualStyle.CUTE_KAWAII) {
            sweepMatrix.setRotate(animPhase * 360f, cx, sphereCy)
            sweep.setLocalMatrix(sweepMatrix)
            rimPaint.shader = sweep
        } else {
            rimPaint.shader = null
            rimPaint.color = Color.parseColor("#88FFFFFF")
        }
        canvas.drawCircle(cx, sphereCy, r - rimPaint.strokeWidth * 0.5f, rimPaint)

        // 5. Bright rotating edge flare spot (Nebula / Wave styles)
        if (visualStyle != OrbVisualStyle.CUTE_KAWAII) {
            val flareAngle = animPhase * 2.0 * PI
            val fx = cx + cos(flareAngle).toFloat() * (r * 0.88f)
            val fy = sphereCy + sin(flareAngle).toFloat() * (r * 0.88f)
            canvas.drawCircle(fx, fy, r * 0.20f, flarePaint)
        }

        // 6. Crisp top-left specular glass arc highlight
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

        // 7. Cute animated face for CUTE_KAWAII
        if (visualStyle == OrbVisualStyle.CUTE_KAWAII) {
            drawCuteFace(canvas, cx, sphereCy, r, floatWave)
        }
    }

    private fun drawSwirlingWaveRibbon(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        isEnergized: Boolean
    ) {
        canvas.save()
        sphereClipPath.rewind()
        sphereClipPath.addCircle(cx, cy, r * 0.92f, Path.Direction.CW)
        canvas.clipPath(sphereClipPath)

        val primaryDotColor: Int
        val secondaryDotColor: Int
        when (visualStyle) {
            OrbVisualStyle.EMERALD_WAVE -> {
                primaryDotColor = Color.parseColor("#1DB954")
                secondaryDotColor = Color.parseColor("#06B6D4")
            }
            OrbVisualStyle.SOLAR_GOLD -> {
                primaryDotColor = Color.parseColor("#F59E0B")
                secondaryDotColor = Color.parseColor("#F43F5E")
            }
            else -> {
                primaryDotColor = Color.parseColor("#EE00FF")
                secondaryDotColor = Color.parseColor("#3B82F6")
            }
        }

        val dotCount = 22
        val baseAmp = r * if (isEnergized) 0.28f else 0.17f
        val tiltDeg = 18f * sin(animPhase * 2.0 * PI).toFloat() - 16f
        canvas.rotate(tiltDeg, cx, cy)

        for (layer in 0..1) {
            val layerColor = if (layer == 0) primaryDotColor else secondaryDotColor
            val phaseOffset = layer * 1.45
            val amp = if (layer == 0) baseAmp else baseAmp * 0.72f
            for (i in 0 until dotCount) {
                val t = i.toFloat() / (dotCount - 1).toFloat()
                val x = cx + (t - 0.5f) * (r * 1.65f)
                val angle = (t * 2.4 * PI) + (animPhase * 4.0 * PI) + phaseOffset
                val y = cy + sin(angle).toFloat() * amp * (1f - abs(t - 0.5f) * 0.9f)
                val depthScale = 0.55f + 0.45f * (0.5f + 0.5f * cos(angle).toFloat())
                val dotR = r * 0.055f * depthScale * if (isEnergized) 1.18f else 1f
                waveDotPaint.color = layerColor
                waveDotPaint.alpha = (130 + (125 * depthScale).toInt()).coerceIn(90, 255)
                canvas.drawCircle(x, y, dotR, waveDotPaint)
            }
        }
        canvas.restore()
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

        // Left & right glowing eyes + rosy cheeks
        for (side in -1..1 step 2) {
            val ex = cx + side * eyeOffsetX + lookOffsetX
            eyeRect.set(ex - eyeW, baseEyeY - eyeH, ex + eyeW, baseEyeY + eyeH)
            canvas.drawRoundRect(eyeRect, eyeW, eyeW, eyePaint)
            canvas.drawCircle(ex + side * r * 0.07f, baseEyeY + r * 0.16f, r * 0.09f, cheekPaint)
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

        val (coreColor, edgeColor, auraColor) = if (visualStyle == OrbVisualStyle.CUTE_KAWAII) {
            when (currentMood) {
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
        } else {
            when (visualStyle) {
                OrbVisualStyle.EMERALD_WAVE -> Triple(
                    Color.parseColor("#052E24"),
                    Color.parseColor("#031510"),
                    Color.parseColor("#AA1DB954")
                )
                OrbVisualStyle.SOLAR_GOLD -> Triple(
                    Color.parseColor("#2A1205"),
                    Color.parseColor("#140703"),
                    Color.parseColor("#AAF59E0B")
                )
                else -> Triple(
                    Color.parseColor("#13092D"),
                    Color.parseColor("#090418"),
                    Color.parseColor("#AA9333EA")
                )
            }
        }

        val rimColors = when (visualStyle) {
            OrbVisualStyle.EMERALD_WAVE -> intArrayOf(
                Color.parseColor("#1DB954"),
                Color.parseColor("#06B6D4"),
                Color.parseColor("#34D399"),
                Color.parseColor("#1DB954")
            )
            OrbVisualStyle.SOLAR_GOLD -> intArrayOf(
                Color.parseColor("#F59E0B"),
                Color.parseColor("#F43F5E"),
                Color.parseColor("#FBBF24"),
                Color.parseColor("#F59E0B")
            )
            else -> intArrayOf(
                Color.parseColor("#EE00FF"),
                Color.parseColor("#7C3AED"),
                Color.parseColor("#3B82F6"),
                Color.parseColor("#EE00FF")
            )
        }
        rimSweepShader = SweepGradient(cx, cy, rimColors, null)

        flarePaint.shader = null
        flarePaint.color = Color.parseColor("#CCFFFFFF")

        auraPaint.shader = RadialGradient(
            cx,
            cy,
            (r * 1.35f).coerceAtLeast(1f),
            intArrayOf(auraColor, Color.TRANSPARENT),
            floatArrayOf(0.45f, 1f),
            Shader.TileMode.CLAMP
        )

        spherePaint.shader = RadialGradient(
            cx - r * 0.22f,
            cy - r * 0.22f,
            (r * 1.15f).coerceAtLeast(1f),
            intArrayOf(coreColor, edgeColor),
            floatArrayOf(0.12f, 1f),
            Shader.TileMode.CLAMP
        )

        glossPaint.shader = LinearGradient(
            cx,
            cy - r * 0.8f,
            cx,
            cy - r * 0.2f,
            Color.parseColor("#99FFFFFF"),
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
