package com.droid.dolphy

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object LiquidColors {
    val Background = Color(0xFF101114)
    val Surface = Color(0xFF191B20)
    val ElevatedSurface = Color(0xFF22252B)
    val ElevatedSurfaceHigh = Color(0xFF292D34)
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFFA5A7AF)
    val TextMuted = Color(0xFF777B85)
    val Accent = Color(0xFFA78BFA)
    val AccentSecondary = Color(0xFF8B9CF6)
    val Success = Color(0xFF65C995)
    val Warning = Color(0xFFE8B66D)
    val Error = Color(0xFFEF7777)
    val DarkGlass = Color(0xFF141418)

    val LightBackground = Color(0xFFF7F6F4)
    val LightSurface = Color(0xFFFFFFFF)
    val LightElevatedSurface = Color(0xFFF0EEEB)
    val LightTextPrimary = Color(0xFF1C1C1F)
    val LightTextSecondary = Color(0xFF5F6067)
}

object LiquidSpacing {
    val Micro = 4.dp
    val Tight = 8.dp
    val Small = 12.dp
    val Standard = 16.dp
    val Medium = 20.dp
    val Large = 24.dp
    val Section = 32.dp
    val Major = 40.dp
    val Layout = 48.dp
}

object LiquidRadius {
    val Control = 8.dp
    val Standard = 12.dp
    val Card = 16.dp
    val LargeCard = 20.dp
    val Panel = 24.dp
    val MajorSurface = 28.dp
}

object LiquidSizing {
    val TouchTarget = 48.dp
    val ButtonHeight = 56.dp
    val NavigationHeight = 64.dp
    val NavigationIcon = 22.dp
}

object LiquidMotion {
    // ---- Timings -------------------------------------------------------------------------------
    // One scale, used everywhere. They sit at the top of DESIGN.md §7.2's ranges on purpose: the
    // previous values were at the *bottom* of each range, which on a 60 Hz panel leaves 3-6 frames for
    // a whole state change and reads as a snap rather than a movement.
    const val ButtonMillis = 150      // button feedback, DESIGN.md range 100-160
    const val IconMillis = 200         // icon transition, 150-220
    const val StateMillis = 220        // small state change, 160-240
    const val CardMillis = 300         // card transition, 220-320
    const val ScreenMillis = 380       // screen transition, 280-420
    const val SheetMillis = 420        // bottom sheet, 300-450
    const val ComplexMillis = 480      // complex entrance, 350-550

    /**
     * "Breathing" loops: scanning pulses, active-state halos.
     *
     * These used to run at 800-1000 ms linear and reverse, which is fast enough to read as a twitch on a
     * screen the user is watching for a while. 1900 ms with a decelerating curve reads as breathing, and
     * a longer period means fewer state writes per second on mid-range hardware.
     */
    const val BreathMillis = 1900

    // ---- Springs -------------------------------------------------------------------------------
    // dampingRatio / stiffness pairs. Softer than the old 0.80 / 480 (which is a 1.5-frame settle at
    // 60 Hz): these overshoot by a hair and take ~8-12 frames, which is the "expensive" feel without
    // becoming bouncy, and they are still interruptible because they are springs, not tweens.
    const val SpringDamping = 0.72f
    const val SpringStiffness = 300f

    /** Softer body for large surfaces (sheets, full screens): weight, not snap. */
    const val SoftSpringDamping = 0.86f
    const val SoftSpringStiffness = 220f

    /** Snappier spring for direct-manipulation feedback (press, drag, thumb). */
    const val SnapSpringDamping = 0.66f
    const val SnapSpringStiffness = 520f

    // ---- Scales --------------------------------------------------------------------------------
    const val PressScale = 0.972f       // DESIGN.md §7.5: pressed 0.97-0.985
    const val SelectedIconScale = 1.06f
    const val EntranceScale = 0.98f

    // ---- Shared easing -------------------------------------------------------------------------
    // Material 3's own curve definitions, used verbatim so the whole app has one motion signature.
    // "Emphasised decelerate" is the curve that makes an entrance read as heavy-but-quick at the start
    // and slow at the end, i.e. the quality DESIGN.md §7.1 calls "natural deceleration".
    val EnterEasing: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val ExitEasing: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    val MoveEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}

enum class LiquidGlassVariant {
    Primary,
    Secondary,
    Dark,
}
