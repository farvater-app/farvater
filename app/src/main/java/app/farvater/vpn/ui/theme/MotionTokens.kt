package app.farvater.vpn.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing

object MotionDuration {
    const val ENTER = 400
    const val EXIT = 200
    const val STANDARD = 300
    const val EMPHASIZED = 500
    const val THEME_FADE = 350
    const val TAB = 340
    const val SHELL_TAB = 280
    const val QUICK = 160
    const val QUICK_EXIT = 100
    const val SHORT = 120
    const val MEDIUM = 220
    const val LONG = 340
    const val SCALE_ENTER = 240
    const val SCALE_EXIT = 110
    const val REDUCED_ENTER = 160
    const val REDUCED_EXIT = 100
}

object MotionEasing {
    val EmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    val Standard: Easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
    val Decelerate: Easing = CubicBezierEasing(0f, 0f, 0.2f, 1f)
    val Accelerate: Easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)
    val EaseOutQuint: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val EaseInOut: Easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
}
