package com.droid.dolphy

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the motion system against the two ways it regressed before 2.19:
 * a duration drifting out of DESIGN.md §7.2's ranges, and a spring stiff enough to be a snap wearing a
 * spring's name.
 */
class LiquidMotionTest {

    // DESIGN.md §7.2 ranges.
    @Test
    fun timingsStayInsideTheDesignRanges() {
        assertTrue(LiquidMotion.ButtonMillis in 100..160)
        assertTrue(LiquidMotion.IconMillis in 150..220)
        assertTrue(LiquidMotion.StateMillis in 160..240)
        assertTrue(LiquidMotion.CardMillis in 220..320)
        assertTrue(LiquidMotion.ScreenMillis in 280..420)
        assertTrue(LiquidMotion.SheetMillis in 300..450)
        assertTrue(LiquidMotion.ComplexMillis in 350..550)
    }

    @Test
    fun everyTimingIsAStrictlyIncreasingScale() {
        // A slower, larger change must never be described with a shorter duration than a small one.
        val ordered = listOf(
            LiquidMotion.ButtonMillis,
            LiquidMotion.IconMillis,
            LiquidMotion.StateMillis,
            LiquidMotion.CardMillis,
            LiquidMotion.ScreenMillis,
            LiquidMotion.SheetMillis,
            LiquidMotion.ComplexMillis,
        )
        ordered.zipWithNext().forEach { (slower, faster) ->
            assertTrue("motion scale must increase", faster > slower)
        }
    }

    @Test
    fun springsAreSoftEnoughToReadAsMovement() {
        // The old shared spring was 0.80 / 480, which settles in about a frame and a half at 60 Hz.
        // Anything at or above that stiffness is a snap, not motion.
        assertTrue(LiquidMotion.SpringStiffness < 480f)
        assertTrue(LiquidMotion.SpringDamping < 0.80f)
        assertTrue(LiquidMotion.SoftSpringStiffness < LiquidMotion.SpringStiffness)
        assertTrue(LiquidMotion.SoftSpringDamping > LiquidMotion.SpringDamping)
        assertTrue(LiquidMotion.SnapSpringStiffness >= LiquidMotion.SpringStiffness)
        // Bouncy is forbidden by DESIGN.md §7.1; stay above the underdamped threshold with a margin.
        assertTrue(LiquidMotion.SnapSpringDamping > 0.6f)
    }

    @Test
    fun pressScaleIsASubtleCompression() {
        // DESIGN.md §7.5: pressed 0.97-0.985.
        assertTrue(LiquidMotion.PressScale in 0.97f..0.985f)
        assertTrue(LiquidMotion.EntranceScale < 1f)
        assertTrue(LiquidMotion.SelectedIconScale > 1f)
    }

    @Test
    fun breathingLoopsAreSlowEnoughToSettleTheEye() {
        // 800-1000 ms reverse loops read as a twitch; the ambient pulses run at 1.9 s.
        assertTrue(LiquidMotion.BreathMillis >= 1500)
    }

    // ---- LiquidAnim: reduced motion must collapse every spec, not drop the animation path ----------

    @Test
    fun reducedMotionCollapsesSpecsToZeroDuration() {
        listOf(
            LiquidAnim.press<Float>(motionEnabled = false),
            LiquidAnim.state<Float>(motionEnabled = false),
            LiquidAnim.surface<Float>(motionEnabled = false),
        ).forEach { spec ->
            assertTrue("expected a finite spec", spec is FiniteAnimationSpec<*>)
            assertEquals(0, (spec as TweenSpec<*>).durationMillis)
        }
    }

    @Test
    fun enabledMotionUsesSpringsForInteractiveFeedback() {
        assertTrue(LiquidAnim.press<Float>(true) is SpringSpec<*>)
        assertTrue(LiquidAnim.state<Float>(true) is SpringSpec<*>)
        assertTrue(LiquidAnim.surface<Float>(true) is SpringSpec<*>)
    }

    @Test
    fun enabledSpecsCarryTheSharedTokens() {
        val press = LiquidAnim.press<Float>(true) as SpringSpec<Float>
        assertEquals(LiquidMotion.SnapSpringDamping, press.dampingRatio)
        assertEquals(LiquidMotion.SnapSpringStiffness, press.stiffness)

        val state = LiquidAnim.state<Float>(true) as SpringSpec<Float>
        assertEquals(LiquidMotion.SpringDamping, state.dampingRatio)
        assertEquals(LiquidMotion.SpringStiffness, state.stiffness)

        val surface = LiquidAnim.surface<Float>(true) as SpringSpec<Float>
        assertEquals(LiquidMotion.SoftSpringDamping, surface.dampingRatio)
        assertEquals(LiquidMotion.SoftSpringStiffness, surface.stiffness)
    }
}
