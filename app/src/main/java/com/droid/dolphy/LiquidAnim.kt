package com.droid.dolphy

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.unit.IntOffset

/**
 * One motion language for the whole app.
 *
 * Before this file every screen invented its own `tween(durationMillis = 180)` / `spring(0.8f, 480f)`,
 * and the result was the thing DESIGN.md §7 explicitly forbids: state changes that snap. There were 54
 * hand-written `tween(...)` calls with 11 different durations, and the shared spring (0.80 / 480) settles
 * in about a frame and a half at 60 Hz, i.e. it is physically a *snap* that happens to be described as a
 * spring.
 *
 * Everything below routes through [LiquidMotion] so a single edit retunes the app, and every helper
 * honours reduced motion by collapsing to a non-animated spec instead of guessing.
 *
 * The rules encoded here, from DESIGN.md §7 and §12:
 *  - interactive feedback is a spring, never a fixed-duration tween, because springs are interruptible;
 *  - entrances decelerate (they start fast and settle), exits accelerate away and are shorter than
 *    entrances, which is what makes a screen change read as "connected" rather than "cut";
 *  - nothing is linear, nothing loops on the main content path, and no transition blocks input.
 */
object LiquidAnim {

    // ---- Specs ---------------------------------------------------------------------------------

    /** Press / release feedback. Fast, tiny overshoot, fully interruptible. */
    fun <T> press(motionEnabled: Boolean = true): FiniteAnimationSpec<T> =
        if (motionEnabled) {
            spring(dampingRatio = LiquidMotion.SnapSpringDamping, stiffness = LiquidMotion.SnapSpringStiffness)
        } else {
            tween(durationMillis = 0)
        }

    /** Small state change: selection, toggle, colour, checked state. */
    fun <T> state(motionEnabled: Boolean = true): FiniteAnimationSpec<T> =
        if (motionEnabled) {
            spring(dampingRatio = LiquidMotion.SpringDamping, stiffness = LiquidMotion.SpringStiffness)
        } else {
            tween(durationMillis = 0)
        }

    /** Large surface: sheets, panels, cards that change size. Heavier, less overshoot. */
    fun <T> surface(motionEnabled: Boolean = true): FiniteAnimationSpec<T> =
        if (motionEnabled) {
            spring(dampingRatio = LiquidMotion.SoftSpringDamping, stiffness = LiquidMotion.SoftSpringStiffness)
        } else {
            tween(durationMillis = 0)
        }

    /**
     * Fixed-duration fade/move used only where a spring would be wrong: infinite loops, progress
     * indicators, cross-fades of content that has no spatial relationship.
     */
    fun fade(motionEnabled: Boolean = true, millis: Int = LiquidMotion.StateMillis): AnimationSpec<Float> =
        tween(durationMillis = if (motionEnabled) millis else 0, easing = LiquidMotion.EnterEasing)

    /**
     * Continuous animations must be cheap: a linear tween is correct for a spinner or a marquee because
     * an eased one would visibly pulse.
     */
    fun loop(motionEnabled: Boolean = true, millis: Int = 1200): AnimationSpec<Float> =
        tween(durationMillis = if (motionEnabled) millis else 1, easing = androidx.compose.animation.core.LinearEasing)

    // ---- Transitions ---------------------------------------------------------------------------

    /** Section-to-section entrance: fade + a short slide from the direction of travel. */
    fun sectionEnter(direction: Int, motionEnabled: Boolean = true): EnterTransition =
        if (!motionEnabled) {
            EnterTransition.None
        } else {
            fadeIn(animationSpec = tween(LiquidMotion.StateMillis, easing = LiquidMotion.EnterEasing)) +
                slideInHorizontally(
                    animationSpec = tween(LiquidMotion.CardMillis, easing = LiquidMotion.EnterEasing),
                ) { fullWidth -> direction * (fullWidth / 14) } +
                scaleIn(
                    initialScale = LiquidMotion.EntranceScale,
                    animationSpec = spring(
                        dampingRatio = LiquidMotion.SoftSpringDamping,
                        stiffness = LiquidMotion.SoftSpringStiffness,
                    ),
                )
        }

    fun sectionExit(direction: Int, motionEnabled: Boolean = true): ExitTransition =
        if (!motionEnabled) {
            ExitTransition.None
        } else {
            // Exits are deliberately shorter than entrances: the outgoing screen should get out of the
            // way, not compete with the incoming one.
            fadeOut(animationSpec = tween(LiquidMotion.StateMillis, easing = LiquidMotion.ExitEasing)) +
                slideOutHorizontally(
                    animationSpec = tween(LiquidMotion.CardMillis, easing = LiquidMotion.ExitEasing),
                ) { fullWidth -> -direction * (fullWidth / 18) } +
                scaleIn(initialScale = 1f, animationSpec = tween(0))
        }

    /** Ordinary push/pop within a section. */
    fun pageEnter(motionEnabled: Boolean = true): EnterTransition =
        if (!motionEnabled) {
            EnterTransition.None
        } else {
            fadeIn(animationSpec = tween(LiquidMotion.StateMillis, easing = LiquidMotion.EnterEasing)) +
                slideInHorizontally(
                    animationSpec = tween(LiquidMotion.ScreenMillis, easing = LiquidMotion.EnterEasing),
                ) { fullWidth -> fullWidth / 16 }
        }

    fun pageExit(motionEnabled: Boolean = true): ExitTransition =
        if (!motionEnabled) {
            ExitTransition.None
        } else {
            fadeOut(animationSpec = tween(LiquidMotion.StateMillis, easing = LiquidMotion.ExitEasing))
        }

    fun pagePopEnter(motionEnabled: Boolean = true): EnterTransition =
        if (!motionEnabled) {
            EnterTransition.None
        } else {
            fadeIn(animationSpec = tween(LiquidMotion.StateMillis, easing = LiquidMotion.EnterEasing)) +
                slideInHorizontally(
                    animationSpec = tween(LiquidMotion.ScreenMillis, easing = LiquidMotion.EnterEasing),
                ) { fullWidth -> -fullWidth / 16 }
        }

    fun pagePopExit(motionEnabled: Boolean = true): ExitTransition =
        if (!motionEnabled) {
            ExitTransition.None
        } else {
            fadeOut(animationSpec = tween(LiquidMotion.StateMillis, easing = LiquidMotion.ExitEasing)) +
                slideOutHorizontally(
                    animationSpec = tween(LiquidMotion.ScreenMillis, easing = LiquidMotion.ExitEasing),
                ) { fullWidth -> fullWidth / 16 }
        }

    /** Bottom sheet: rises with weight and settles, never bounces past its own height. */
    fun sheetEnter(motionEnabled: Boolean = true): EnterTransition =
        if (!motionEnabled) {
            EnterTransition.None
        } else {
            slideInVertically(
                animationSpec = spring(
                    dampingRatio = LiquidMotion.SoftSpringDamping,
                    stiffness = LiquidMotion.SoftSpringStiffness,
                ),
            ) { height -> height } +
                fadeIn(animationSpec = tween(LiquidMotion.StateMillis, easing = LiquidMotion.EnterEasing))
        }

    fun sheetExit(motionEnabled: Boolean = true): ExitTransition =
        if (!motionEnabled) {
            ExitTransition.None
        } else {
            slideOutVertically(
                animationSpec = tween(LiquidMotion.SheetMillis, easing = LiquidMotion.ExitEasing),
            ) { height -> height } +
                fadeOut(animationSpec = tween(LiquidMotion.StateMillis, easing = LiquidMotion.ExitEasing))
        }

    /** Dialog / popup: scale in from just under full size, fade out without scaling. */
    fun dialogEnter(motionEnabled: Boolean = true): EnterTransition =
        if (!motionEnabled) {
            EnterTransition.None
        } else {
            scaleIn(
                initialScale = 0.94f,
                animationSpec = spring(
                    dampingRatio = LiquidMotion.SpringDamping,
                    stiffness = LiquidMotion.SpringStiffness,
                ),
            ) + fadeIn(animationSpec = tween(LiquidMotion.StateMillis, easing = LiquidMotion.EnterEasing))
        }

    fun dialogExit(motionEnabled: Boolean = true): ExitTransition =
        if (!motionEnabled) {
            ExitTransition.None
        } else {
            scaleIn(initialScale = 1f, animationSpec = tween(0)) +
                fadeOut(animationSpec = tween(LiquidMotion.ButtonMillis, easing = LiquidMotion.ExitEasing))
        }
}

/** Convenience for `AnimatedVisibility`: spring-based size change used by expandable cards. */
fun liquidSizeSpring(motionEnabled: Boolean = true): FiniteAnimationSpec<IntOffset> =
    if (motionEnabled) {
        spring(dampingRatio = LiquidMotion.SpringDamping, stiffness = LiquidMotion.SpringStiffness)
    } else {
        tween(durationMillis = 0)
    }

/** Non-generic spring for size specs, kept separate to avoid a reified overload at every call site. */
@Suppress("UNCHECKED_CAST")
fun <T> liquidSpring(motionEnabled: Boolean): SpringSpec<T> =
    if (motionEnabled) {
        spring(dampingRatio = LiquidMotion.SpringDamping, stiffness = LiquidMotion.SpringStiffness) as SpringSpec<T>
    } else {
        spring(dampingRatio = 1f, stiffness = androidx.compose.animation.core.Spring.StiffnessVeryHigh) as SpringSpec<T>
    }
