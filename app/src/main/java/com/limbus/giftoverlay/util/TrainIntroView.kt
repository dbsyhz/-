package com.limbus.giftoverlay.util

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import com.limbus.giftoverlay.R
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * 앱 실행 시 검은 배경 소실점에서 메피스토펠레스 기차가 굴뚝 연기와 불티를 내뿜으며
 * 1인칭 시점으로 정면 돌진한 뒤 메인 화면으로 자연스럽게 전환되는 인트로 뷰.
 */
class TrainIntroView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private data class SmokePuff(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var radius: Float,
        var maxRadius: Float,
        var life: Float,
        var maxLife: Float,
        val warmTint: Boolean
    )

    private data class EmberSpark(
        val angle: Float,
        val speed: Float,
        var dist: Float,
        val size: Float
    )

    private val trainBitmap: Bitmap? = runCatching {
        BitmapFactory.decodeResource(resources, R.drawable.ic_mephi_train)
    }.getOrNull()

    private val smokePuffs = mutableListOf<SmokePuff>()
    private val embers = mutableListOf<EmberSpark>()

    private val bgPaint = Paint().apply { color = Color.BLACK }
    private val railPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#55A68246")
        strokeWidth = 3f
        style = Paint.Style.STROKE
    }
    private val sleeperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#447A5C30")
        strokeWidth = 4f
    }
    private val smokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val emberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val trainPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val destRect = RectF()

    private var progress: Float = 0f
    private var lastFrameMs: Long = 0L
    private var spawnAccum: Float = 0f
    private var animator: ValueAnimator? = null

    fun playIntro(onFinished: () -> Unit) {
        visibility = VISIBLE
        alpha = 1f
        smokePuffs.clear()
        embers.clear()
        for (i in 0 until 24) {
            embers.add(
                EmberSpark(
                    angle = Random.nextFloat() * 6.28318f,
                    speed = 0.45f + Random.nextFloat() * 0.9f,
                    dist = Random.nextFloat() * 0.35f,
                    size = 2.5f + Random.nextFloat() * 4.5f
                )
            )
        }
        lastFrameMs = System.currentTimeMillis()
        spawnAccum = 0f

        animator?.cancel()
        post {
            if (!isAttachedToWindow) return@post
            lastFrameMs = System.currentTimeMillis()
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1350L
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                progress = anim.animatedValue as Float
                val now = System.currentTimeMillis()
                val dt = ((now - lastFrameMs) / 1000f).coerceIn(0.001f, 0.05f)
                lastFrameMs = now
                stepParticles(dt)
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    visibility = GONE
                    onFinished()
                }
            })
                start()
            }
        }
    }

    private fun currentTrainScale(): Float {
        // 0.0 -> 0.85 구간 동안 1인칭 원근감으로 지수 가속 돌진 (0.08x -> 3.6x)
        val charge = (progress / 0.86f).coerceIn(0f, 1f)
        return 0.08f + 3.55f * charge.pow(2.7f)
    }

    private fun stepParticles(dt: Float) {
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)
        val cx = w * 0.5f
        val cy = h * 0.52f
        val baseSize = minOf(w, h) * 0.46f
        val scale = currentTrainScale()
        val drawSize = baseSize * scale

        // 기차 굴뚝 상단 위치에서 연기 연속 분출
        val chimneyX = cx
        val chimneyY = cy - drawSize * 0.36f

        if (progress < 0.82f) {
            spawnAccum += dt * (26f + 32f * progress)
            while (spawnAccum >= 1f) {
                spawnAccum -= 1f
                val spreadX = (Random.nextFloat() - 0.5f) * (drawSize * 0.14f + 16f)
                smokePuffs.add(
                    SmokePuff(
                        x = chimneyX + spreadX * 0.25f,
                        y = chimneyY,
                        vx = spreadX * 1.4f,
                        vy = -(h * (0.16f + Random.nextFloat() * 0.24f) + drawSize * 0.35f),
                        radius = (drawSize * 0.06f).coerceIn(8f, 52f),
                        maxRadius = (drawSize * 0.24f).coerceIn(28f, 190f),
                        life = 0f,
                        maxLife = 0.45f + Random.nextFloat() * 0.35f,
                        warmTint = Random.nextFloat() < 0.42f
                    )
                )
            }
        }

        val it = smokePuffs.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.life += dt
            if (p.life >= p.maxLife) {
                it.remove()
                continue
            }
            val ratio = p.life / p.maxLife
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.radius = p.radius + (p.maxRadius - p.radius) * (dt * 3.8f)
            // 가까워질수록 연기가 시야 바깥으로 퍼짐
            p.vx *= (1f + dt * 1.1f)
            p.vy *= (1f + dt * 0.6f)
            if (ratio > 1f) it.remove()
        }

        for (e in embers) {
            e.dist += e.speed * dt * (0.4f + progress * 2.4f)
            if (e.dist > 1.1f) e.dist = 0.04f
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // 마지막 0.80 ~ 1.00 구간에서 전체가 부드럽게 페이드아웃되며 메인 UI 등장
        val overallAlpha = if (progress > 0.78f) {
            (1f - (progress - 0.78f) / 0.22f).coerceIn(0f, 1f)
        } else 1f
        val masterAlphaInt = (overallAlpha * 255).toInt()

        // 1) 완전 검은 배경
        bgPaint.alpha = masterAlphaInt
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        val cx = w * 0.5f
        val cy = h * 0.52f

        // 2) 1인칭 소실점 철길 (어둠 속에서 중앙으로 수렴)
        railPaint.alpha = (masterAlphaInt * 0.45f).toInt()
        canvas.drawLine(cx - w * 0.015f, cy + h * 0.02f, cx - w * 0.48f, h, railPaint)
        canvas.drawLine(cx + w * 0.015f, cy + h * 0.02f, cx + w * 0.48f, h, railPaint)

        sleeperPaint.alpha = (masterAlphaInt * 0.35f).toInt()
        for (i in 0 until 8) {
            val rawT = ((i / 8f) + progress * 2.4f) % 1f
            val depth = rawT.pow(2.2f)
            val sy = cy + h * 0.03f + depth * (h * 0.47f)
            val halfW = w * (0.02f + depth * 0.48f)
            canvas.drawLine(cx - halfW, sy, cx + halfW, sy, sleeperPaint)
        }

        // 3) 헤드라이트 / 엔진 붉은 황금빛 후광
        val scale = currentTrainScale()
        val baseSize = minOf(w, h) * 0.46f
        val drawSize = baseSize * scale
        val glowRadius = (drawSize * 0.72f).coerceAtLeast(30f)
        glowPaint.shader = RadialGradient(
            cx, cy, glowRadius,
            intArrayOf(
                Color.argb((masterAlphaInt * 0.48f).toInt(), 255, 160, 40),
                Color.argb((masterAlphaInt * 0.22f).toInt(), 180, 30, 20),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, glowRadius, glowPaint)

        // 4) 굴뚝 연기 파티클 (기차 뒤/위로 피어오름)
        for (p in smokePuffs) {
            val lifeRatio = (p.life / p.maxLife).coerceIn(0f, 1f)
            val a = ((1f - lifeRatio).pow(1.4f) * overallAlpha * (if (p.warmTint) 155f else 125f)).toInt()
            if (a <= 2) continue
            smokePaint.color = if (p.warmTint) {
                Color.argb(a, 245, 195, 68) // 황금빛 불연기
            } else {
                Color.argb(a, 95, 86, 80)   // 짙은 증기 연기
            }
            canvas.drawCircle(p.x, p.y, p.radius, smokePaint)
        }

        // 5) 기차 본체 (정면 1인칭 돌진 + 미세 진동)
        val bmp = trainBitmap
        if (bmp != null) {
            val shakeAmp = (progress * 10f).coerceAtMost(10f)
            val shakeX = sin(progress * 52f) * shakeAmp
            val shakeY = cos(progress * 64f) * (shakeAmp * 0.6f)
            val half = drawSize * 0.5f
            destRect.set(
                cx - half + shakeX,
                cy - half + shakeY,
                cx + half + shakeX,
                cy + half + shakeY
            )
            trainPaint.alpha = masterAlphaInt
            canvas.drawBitmap(bmp, null, destRect, trainPaint)
        }

        // 6) 앞으로 스쳐 지나가는 불티 스파크
        val maxDist = maxOf(w, h) * 0.72f
        for (e in embers) {
            val d = e.dist.pow(1.8f) * maxDist
            val ex = cx + cos(e.angle) * d
            val ey = cy + sin(e.angle) * d
            val ea = ((1f - e.dist).coerceIn(0f, 1f) * overallAlpha * 220f).toInt()
            emberPaint.color = Color.argb(ea, 255, 200, 75)
            canvas.drawCircle(ex, ey, e.size * (0.5f + e.dist), emberPaint)
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
