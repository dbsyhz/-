package com.limbus.giftoverlay.util

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import com.google.android.material.button.MaterialButton

object LimbusButtonEffects {

    /**
     * 뷰 트리 안의 모든 MaterialButton에 불타오르는 엠버 글로우 + 탄성 바운스 애니메이션을 일괄 적용합니다.
     */
    fun applyToAllButtons(root: View) {
        if (root is MaterialButton) {
            attachFlameEffect(root)
        } else if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                applyToAllButtons(root.getChildAt(i))
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attachFlameEffect(button: MaterialButton) {
        // 터치 리플 자체도 따뜻한 불꽃 주황빛으로 통일
        button.rippleColor = ColorStateList.valueOf(Color.parseColor("#66FF6A1A"))

        val radiusPx = button.cornerRadius.toFloat().coerceAtLeast(8f)
        val flameGlow = GradientDrawable(
            GradientDrawable.Orientation.BOTTOM_TOP,
            intArrayOf(
                Color.parseColor("#CCFF3D00"),
                Color.parseColor("#99FF8F00"),
                Color.parseColor("#00FFD54F")
            )
        ).apply {
            cornerRadius = radiusPx
            alpha = 0
        }
        button.foreground = flameGlow

        var flareAnimator: ValueAnimator? = null

        button.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    flareAnimator?.cancel()
                    v.animate().cancel()
                    v.animate()
                        .scaleX(0.93f)
                        .scaleY(0.93f)
                        .setDuration(75L)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                    flameGlow.alpha = 110
                    v.invalidate()
                }
                MotionEvent.ACTION_UP -> {
                    v.animate().cancel()
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(260L)
                        .setInterpolator(OvershootInterpolator(2.6f))
                        .start()

                    // 클릭 시 살짝 불타올랐다가 자연스럽게 사그라드는 엠버 플레어
                    flareAnimator?.cancel()
                    flareAnimator = ValueAnimator.ofInt(190, 235, 0).apply {
                        duration = 320L
                        addUpdateListener { anim ->
                            flameGlow.alpha = anim.animatedValue as Int
                            v.invalidate()
                        }
                        start()
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    flareAnimator?.cancel()
                    v.animate().cancel()
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(180L)
                        .setInterpolator(OvershootInterpolator(1.8f))
                        .start()
                    flameGlow.alpha = 0
                    v.invalidate()
                }
            }
            false // 기존 OnClickListener가 정상 실행되도록 false 반환
        }
    }
}
