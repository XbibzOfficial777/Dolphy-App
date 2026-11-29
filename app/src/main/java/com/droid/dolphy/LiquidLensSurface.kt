package com.droid.dolphy

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle

/**
 * Real Liquid Glass surface: backdrop capture → blur → vibrance → SDF lens → specular rim → tint.
 *
 * The lens and rim come from the same rounded-rect SDF inside the reference shader, so the highlight
 * follows the outline exactly and no longer needs a separately drawn border.
 *
 * Order matters. The surface tint is painted *after* the optics (`onDrawSurface`), which is what keeps
 * refraction readable through the glass; painting the tint underneath (the old `liquidGlassSurface`
 * fallback) is what made the chrome look like flat translucent plastic.
 *
 * Only call this from chrome that is a sibling of the capture (bottom navigation, scroll-edge bars).
 * A surface drawn inside the captured content must not call it: see [LiquidLens.allowedLensSurfaces]
 * and the regression test `onlySiblingChromeMayUseTheLens`.
 *
 * Deliberate constraints:
 *  - The sampled [backdrop] must be a sibling layer that does not contain this surface. Sampling an
 *    ancestor that also draws the surface is the documented RenderThread recursion path.
 *  - Below API 31 `drawBackdrop` cannot attach a RenderEffect, and below API 33 `lens()` is a no-op,
 *    so [LiquidLens.fallsBackToBlur] callers keep the static fallback material instead.
 */
@Composable
fun Modifier.liquidLensSurface(
    backdrop: Backdrop?,
    shape: Shape,
    tint: Color,
    variant: LiquidGlassVariant = LiquidGlassVariant.Primary,
    tintAlpha: Float = LiquidLens.SurfaceTintAlpha,
    refraction: Boolean = true,
): Modifier {
    val sdk = Build.VERSION.SDK_INT
    if (backdrop == null || sdk < Build.VERSION_CODES.S) {
        return liquidGlassSurface(shape = shape, tint = tint, variant = variant)
    }
    val surfaceColor = when (variant) {
        LiquidGlassVariant.Dark -> LiquidGlass.DarkGlass
        else -> tint
    }
    val shapeProvider = { shape }
    val useLens = refraction && LiquidLens.lensAvailable(sdk)
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = shapeProvider,
        effects = {
            val shortSide = size.minDimension
            vibrancy()
            blur(LiquidLens.BlurDp.dp.toPx())
            if (useLens) {
                lens(
                    refractionHeight = LiquidLens.profileDepthPx(shortSide),
                    refractionAmount = LiquidLens.amountPx(shortSide),
                    depthEffect = true,
                    chromaticAberration = LiquidLens.DispersionEnabled,
                )
            }
        },
        highlight = {
            Highlight(
                width = LiquidLens.HighlightWidthDp.dp,
                alpha = LiquidLens.HighlightAlpha,
                style = HighlightStyle.Default(
                    angle = LiquidLens.HighlightAngleDegrees,
                    falloff = LiquidLens.HighlightFalloff,
                ),
            )
        },
        onDrawSurface = {
            drawRect(surfaceColor.copy(alpha = tintAlpha))
        },
    )
}

/** Shared dark-glass tone so every lens surface agrees on one neutral value. */
internal object LiquidGlass {
    val DarkGlass = Color(0xFF141418)
}

/**
 * Whether the current configuration can render the real lens pipeline. Exposed so the design system
 * can decide between [liquidLensSurface] and its static fallback without duplicating the SDK gates.
 */
@Composable
fun liquidLensRenderAvailable(backdrop: Backdrop?): Boolean =
    backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
