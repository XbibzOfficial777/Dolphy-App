package com.droid.dolphy

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Lens optics for Dolphy's Liquid Glass chrome.
 *
 * These values are the reason the glass reads as a lens instead of a flat translucent card. They are
 * derived from two references that were read in full before this file was written:
 *
 *  - QWEA0/Liquid-Glass-Android — `GlassLensRenderer` (AGSL lens: SDF bevel profile, inverse-power
 *    falloff, rim band, twin specular lobes) and `docs/LIQUID_GLASS_V2.md`.
 *  - Kyant0/backdrop 1.0.6 sources — `Shaders.kt` (`RoundedRectRefractionShaderString`), `Lens.kt`
 *    (`circleMap` displacement), `Highlight.kt` / `HighlightStyle.kt` (`Default` highlight normal
 *    lobes, `Ambient`, `Plain`).
 *
 * The two libraries are not interchangeable. QWEA0 is a `View`/XML library and its own llms.txt says
 * *use Kyant0/AndroidLiquidGlass for Compose instead*; Dolphy is 100% Compose, so the optics are
 * reproduced on the pipeline Dolphy already ships (`drawBackdrop` + `lens` + `highlight`), rather than
 * by dropping a `ViewGroup` into a Compose hierarchy.
 *
 * Physical model, in draw order:
 *  1. backdrop capture of the layer behind the chrome (never the chrome's own layer),
 *  2. gaussian blur of that backdrop,
 *  3. vibrance (saturation) exactly as the reference calls it,
 *  4. lens: rounded-rect SDF, `circleMap` thickness profile, displacement **inward** along the SDF
 *     gradient, optional depth term pulling toward the shape centre, optional 7-tap dispersion,
 *  5. specular rim from the same SDF normals, angle 45° like the reference default,
 *  6. the surface tint is painted **after** the optics, so tint strength never washes out refraction.
 */
object LiquidLens {

    /**
     * How much of the shape edge bends light, in dp, as a fraction of the view's short side.
     *
     * `lens(refractionHeight)` in backdrop is a *profile depth*, not a pixel band: the displacement is
     * `circleMap(1 - -sd / refractionHeight) * refractionAmount`, so it reaches ~0 before the band ends
     * and piles up against the rim. QWEA0's equivalent (`refractionFalloff = 2`, inverse power,
     * `k = bevelWidth / 4`) also concentrates the bend at the very edge. Keeping the band proportional
     * to the shape means a 48 dp icon button and a 420 dp panel both read as glass instead of one of
     * them turning into a distorted blob.
     */
    const val ProfileDepthFraction = 0.16f

    /** Ceiling for [ProfileDepthFraction] on large surfaces such as sheets and top bars. */
    const val ProfileDepthMaxDp = 30f

    /** Floor so an icon button still shows a bend even at 32 dp. */
    const val ProfileDepthMinDp = 6f

    /** Peak inward displacement at the rim, as a fraction of the shape's short side. */
    const val AmountFraction = 0.055f

    /** Displacement ceiling; past this the rim turns into an unreadable smear. */
    const val AmountMaxDp = 16f

    /** Displacement floor for small controls. */
    const val AmountMinDp = 4f

    /**
     * Blur applied to the backdrop inside the glass.
     *
     * Deliberately restrained: iOS 26 Liquid Glass keeps content recognisable through the surface.
     * The previous Dolphy build used no backdrop sampling at all, which is why the chrome looked flat.
     */
    const val BlurDp = 14f

    /** Specular rim width from the reference `Highlight` default (`width = 0.5.dp`). */
    const val HighlightWidthDp = 0.5f

    /** Rim opacity. `Plus` blending means this is added, so small values are already bright. */
    const val HighlightAlpha = 0.42f

    /** Reference default light angle for the rim lobes. */
    const val HighlightAngleDegrees = 45f

    /** Falloff exponent; 1 keeps the two lobes broad and symmetric like `HighlightStyle.Default`. */
    const val HighlightFalloff = 1f

    /** Surface tint alpha after optics. Kept below 0.6 so refraction stays visible through it. */
    const val SurfaceTintAlpha = 0.46f

    /** Dispersion (chromatic aberration) is opt-in: it costs 7 texture fetches per pixel. */
    const val DispersionEnabled = true

    // ---------------------------------------------------------------------------------------------
    // Bottom navigation bar. These are the *reference's own numbers* for the capsule bar in
    // Kyant0/AndroidLiquidGlass (`LiquidBottomTabs.kt`): `blur(8.dp)`, `lens(24.dp, 24.dp)` for the
    // press lens, `lens(10.dp, 14.dp)` for the moving pill, `padding(4.dp)`, `height(64.dp)`.
    // They are kept in dp/pt rather than px because the shader consumes pixels: passing dp straight
    // into `lens()` on a 3x screen makes the bevel band invisible (3 px) — which is one of the
    // reasons the previous Dolphy bar showed no refraction at all.
    // ---------------------------------------------------------------------------------------------

    /** Backdrop blur inside the bar. Reference value: `blur(8.dp)`. */
    const val BarBlurDp = 8f

    /** Lens profile depth of the bar. Reference value: `lens(24.dp, 24.dp)`'s first argument. */
    const val BarRefractionHeightDp = 24f

    /**
     * Peak refraction displacement of the bar.
     *
     * The reference passes 24 dp here, but it demonstrates the bar over a photographic wallpaper: the
     * lens has real detail to bend. Dolphy's sections paint an opaque near-black `MaterialBackground`,
     * so the same 24 dp bends a flat colour and reads as "nothing happened" (verified against 2.17's
     * screenshot: the pill was exactly `#3F434E` on every row). 34 dp puts the bevel band and the
     * inward displacement far enough past the noise floor to be visible on a dark, low-contrast body.
     */
    const val BarRefractionAmountDp = 34f

    /** Inset of the bar's optical surface inside its box. Reference: `padding(4.dp)`. */
    val BarHorizontalPadding = 4.dp

    /** Vertical inset shared by the pill and the rim layer so they sit inside the panel. */
    val BarVerticalInset = 4.dp

    /** Whole-panel lean while dragging. Reference: `4.dp * fraction.sign * EaseOut(fraction)`. */
    val BarParallax = 4.dp

    /** Panel squash under the finger. Reference: `1 + 16.dp / size.width` at full press. */
    val PressedStretchDp = 16.dp

    /** Pressed scale of the moving pill. Reference: `78f / 56f`. */
    const val PressedScale = 78f / 56f

    /** Pill refraction while pressed. Reference: `lens(10.dp * progress, 14.dp * progress)`. */
    const val PillRefractionHeightDp = 10f
    const val PillRefractionAmountDp = 14f

    /** Inner shadow radius of the pressed pill. Reference: `InnerShadow(radius = 8.dp * progress)`. */
    val PillInnerShadowDp = 8.dp

    /**
     * Rim light that exists **without** a finger on the screen.
     *
     * The reference's rim is `Highlight.Default.copy(alpha = pressProgress)`, i.e. invisible at rest,
     * which is defensible on a bright wallpaper and indefensible on Dolphy's dark opaque content: the
     * bar then has no specular term at all and reads as a painted capsule. The rim keeps a resting
     * alpha and rises to [HighlightAlpha] while pressed, so the edge is always lit and the press
     * clearly brightens it.
     */
    const val IdleHighlightAlpha = 0.18f

    /** Lower bound for the pill's resting specular rim, same argument as [IdleHighlightAlpha]. */
    const val PillIdleHighlightAlpha = 0.10f

    /**
     * Resting accent wash of the selection pill.
     *
     * The reference bar's pill is fully transparent until you touch it, because in its demo the pill
     * *is* the selection indicator and the tabs underneath are unlabelled. Dolphy's navigation has to
     * show which section is active without a drag, so a faint accent wash is painted under the optics
     * at rest and fades out as the press progress rises.
     */
    const val PillRestAlpha = 0.26f

    /**
     * Container tint of the bar, painted after the optics with `onDrawSurface`.
     *
     * Reference values: `Color(0xFF121212).copy(0.4f)` in dark and `Color(0xFFFAFAFA).copy(0.4f)` in
     * light. Kept at 0.40 rather than the old 0.64: above ~0.5 the tint hides the refraction it is
     * supposed to sit on top of.
     */
    fun containerColor(isDarkTheme: Boolean): Color =
        if (isDarkTheme) {
            Color(0xFF121212).copy(alpha = 0.40f)
        } else {
            Color(0xFFFAFAFA).copy(alpha = 0.40f)
        }

    /**
     * Profile depth for a shape, in px. Called from `BackdropEffectScope` where `size` is available.
     */
    fun profileDepthPx(shortSidePx: Float): Float {
        val target = shortSidePx * ProfileDepthFraction
        val minPx = ProfileDepthMinDp
        val maxPx = ProfileDepthMaxDp
        return target.coerceIn(minPx, maxPx)
    }

    /** Rim displacement for a shape, in px. */
    fun amountPx(shortSidePx: Float): Float {
        val target = shortSidePx * AmountFraction
        return target.coerceIn(AmountMinDp, AmountMaxDp)
    }

    /**
     * Max scale factor applied to the reference lens values so an unknown-density call site stays
     * inside the caps. [profileDepthPx] and [amountPx] take **px**, never dp.
     */
    const val ReferenceDensity = 3f

    /** Largest profile depth in px at [ReferenceDensity]; useful for guards in tests. */
    const val ReferenceProfileDepthPx = ProfileDepthMaxDp * ReferenceDensity

    /**
     * Surfaces that are drawn *inside* the captured content must never sample that capture: doing so
     * re-enters their own draw and recurses through the RenderThread. Only chrome that is a sibling of
     * the capture may use the lens pipeline.
     */
    enum class LensSurface {
        BottomNavigationBar,
        ScrollEdgeChrome,
        TopBar,
        Button,
        ContentCard,
        TabIndicator,
    }

    /** The only surfaces allowed to sample the backdrop capture. */
    val allowedLensSurfaces: Set<LensSurface> = setOf(
        LensSurface.BottomNavigationBar,
        LensSurface.ScrollEdgeChrome,
    )

    /** True when the runtime shader path can be used at all (AGSL is API 33+). */
    fun lensAvailable(sdkInt: Int): Boolean = sdkInt >= 33

    /** True when the cheaper blur-only path applies instead of the lens. */
    fun fallsBackToBlur(sdkInt: Int): Boolean = sdkInt < 33

    /** Values in dp used by tests and by the design doc; keeps the numbers in one place. */
    object Dp {
        val ProfileDepthMin = ProfileDepthMinDp.dp
        val ProfileDepthMax = ProfileDepthMaxDp.dp
        val AmountMin = AmountMinDp.dp
        val AmountMax = AmountMaxDp.dp
        val Blur = BlurDp.dp
        val HighlightWidth = HighlightWidthDp.dp
    }
}
