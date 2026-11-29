package com.droid.dolphy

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
    const val DispersionEnabled = false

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
