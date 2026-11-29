# Liquid Glass in Dolphy — implementation notes

This document records what Dolphy actually implements, which reference each decision came from, and
what is deliberately *not* claimed. It exists so the design can be reviewed without re-reading the
upstream repositories.

## References read in full

1. **`QWEA0/Liquid-Glass-Android`** (MIT, `View`/XML library, API 24+)
   - `README.md` — the full component list, gotchas, enum values, API surface.
   - `llms.txt` — agent integration guide; explicitly states that Compose projects should use
     `Kyant0/AndroidLiquidGlass` instead, and that the View library must not be driven from Compose.
   - `docs/LIQUID_GLASS_V2.md` — the lens pipeline: SDF → bevel profile → normal → refraction →
     dispersion → rim highlight → tint, the inverse-power falloff, `smin` fusion, and the API 24–32
     C++/NEON fallback.
   - `liquidglass/src/main/java/com/example/liquidglass/GlassLensRenderer.kt` — the AGSL lens shader
     (`sdRoundedBox4`, `circleMap`-style bevel profile `pow(1 + 4t, -falloff)`, normals from the SDF
     gradient, twin specular lobes with `pow(4.5)` lobes, `half3(col * cov)` coverage output).
   - `LiquidGlassView.kt`, `ScrollEdgeBlurView.kt`, `GlassMaterial.kt`, `Highlight`-equivalent effects,
     `BackdropCapture.kt` — including the documented recursion limit: *a captured glass must not
     sample another glass that is sampling it*.

2. **`Kyant0/backdrop` 1.0.6** — the library Dolphy already depends on (`io.github.kyant0:backdrop`).
   Sources were read from the published `-sources.jar`, not guessed:
   - `Shaders.kt` — `RoundedRectRefractionShaderString` and the 7-tap
     `RoundedRectRefractionWithDispersionShaderString`, `DefaultHighlightShaderString`,
     `AmbientHighlightShaderString`.
   - `effects/Lens.kt` — `lens(refractionHeight, refractionAmount, depthEffect, chromaticAberration)`;
     displacement is `circleMap(1 - -sd / refractionHeight) * refractionAmount` along the SDF gradient,
     `padding` is expanded for the effect, and `cornerRadii` must be a `CornerBasedShape`.
   - `effects/Blur.kt`, `effects/ColorFilter.kt` (`vibrancy()` = saturation 1.5 colour matrix).
   - `highlight/Highlight.kt` and `HighlightStyle.kt` — `Default(angle = 45, falloff = 1)`,
     `Ambient`, `Plain`; the style draws a stroked outline with a shader built from the same SDF.
   - `DrawBackdropModifier.kt` — draw order is `onDrawBehind → backdrop layer → onDrawSurface →
     content → onDrawFront`, and the backdrop is recorded into an internal `GraphicsLayer` with its
     `renderEffect` attached, so one capture per surface is enough.
   - `backdrops/LayerBackdrop.kt` / `CanvasBackdrop.kt` — what a `Backdrop` can be: a captured layer
     (coordinates dependent) or a procedural canvas draw.

## Why the two libraries are not interchangeable

`QWEA0/Liquid-Glass-Android` is a `FrameLayout` subclass. Dolphy is 100 % Compose; dropping a
`ViewGroup` into the Compose tree would mean `AndroidView`, a second rendering path, and no access to
Compose's `GraphicsLayer` capture. The library's own integration guide says the same thing. So Dolphy
reproduces the *optics* on the stack it already ships (`drawBackdrop` + `lens` + `highlight`), which is
the same family of operations: SDF lens displacement, gradient-driven highlight, backdrop blur.

## The pipeline Dolphy implements

`Modifier.liquidLensSurface` (`LiquidLensSurface.kt`):

```
backdrop capture (a sibling layer that does not contain this surface)
  → gaussian blur          (LiquidLens.BlurDp = 14dp)
  → vibrancy               (saturation, as the reference calls it)
  → lens                   (SDF rounded rect, inward displacement, depthEffect = true)
  → specular rim           (Highlight width 0.5dp, angle 45°, falloff 1)
  → surface tint           (drawn after the optics, alpha from the token)
```

`LiquidLens.kt` holds every number in one place, with the reasoning:

| Token | Value | Why |
| --- | --- | --- |
| `ProfileDepthFraction` | 0.16 × short side | the bend must scale with the shape, as `bevelWidth` does upstream |
| `ProfileDepthMin/Max` | 6 / 30 dp | keeps a 48 dp button and a 420 dp sheet both readable |
| `AmountFraction` | 0.055 × short side | peak rim displacement; above this the rim smears |
| `AmountMin/Max` | 4 / 16 dp | same reason at both ends |
| `BlurDp` | 14 dp | iOS 26 glass keeps content recognisable through the surface |
| `HighlightWidthDp` | 0.5 dp | reference `Highlight` default |
| `HighlightAlpha` | 0.42 | the style blends with `Plus`, so small values are already bright |
| `HighlightAngleDegrees` | 45 | reference `HighlightStyle.Default` |
| `SurfaceTintAlpha` | 0.46 | tint is painted over the optics; above ~0.6 refraction stops reading |
| `DispersionEnabled` | false | 7 texture fetches per pixel; opt-in only |

## Recursion safety

The rule that matters most, and the one that produced a real SIGSEGV in an earlier Dolphy build:
**a glass surface may only sample a layer that does not draw that surface.**

- Bottom navigation and floating chrome are siblings of the captured content, so they sample
  `contentBackdrop` (the `layerBackdrop` on the content subtree).
- Top bars are *inside* that subtree. They therefore sample a second capture,
  `LocalLiquidGlassTopBarBackdrop`, attached at the same place. Only one `layerBackdrop` on a subtree
  is ever active: it records its source and skips nested captures, so the inner capture stays empty
  rather than sampling the chrome. When the inner capture is empty the top bar falls back to the
  static `liquidGlassSurface` material — it never samples itself.
- In-content glass cards sample `contentBackdrop`; because a `drawBackdrop` surface is drawn into its
  own `GraphicsLayer`, a card cannot re-enter the content capture.

## Accessibility and fallbacks

- API < 31: no `RenderEffect` → static material (`liquidGlassSurface`), no blur, no lens.
- API 31–32: blur + vibrance + rim, no lens (AGSL needs 33).
- API 33+: full lens.
- Reduced motion: pressed-scale and selection springs are disabled through `LocalReducedMotionEnabled`;
  the optics themselves are static, so there is no continuous animation cost.
- Contrast: content colour is chosen by `contrastingContentColor` against the surface tint, and the
  static fallback keeps its border when the lens is unavailable.

## What is *not* claimed

- No physical-device visual validation has been performed. Fluidity, perceived refraction strength and
  frame pacing on mid-range hardware are unverified.
- The `smin` fusion between two glass bodies, the sensor-driven light source, and the scroll-edge
  progressive blur are **not** implemented. The reference has them; Dolphy does not yet.
- Dispersion/chromatic aberration is implemented upstream in `lens()` but disabled here.
- Dolphy does not ship the `QWEA0` AAR. The dependency graph is unchanged: `io.github.kyant0:backdrop`
  plus Dolphy's own tokens and modifier.
