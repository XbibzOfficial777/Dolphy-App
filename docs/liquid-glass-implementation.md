# Liquid Glass — bottom navigation implementation

Status: **2.17** (`versionCode 38`). This revision is the one that actually turns the optics on in the
bottom bar. Everything below documents what the code does now, which reference values it came from, and
which parts are still unverified.

## What was wrong in 2.16.1

The shipped bar was a flat dark capsule: a solid tint plus a hairline border, no blur, no refraction, no
rim light. Three independent defects produced that, and each one alone was enough to hide the glass.

1. **The bar was handed an empty backdrop.**
   `MainActivity` built `controlsBackdrop` as `contentBackdrop` only when
   `liquidGlassEnabled && liquidGlassNav && appStyleMode != 1 && SDK_INT >= S`, and as
   `emptyBackdrop()` otherwise. `LiquidBottomTabs` then required
   `backdrop.isCoordinatesDependent` for its "real glass" branch. `LayerBackdrop` reports that as
   `true`; `emptyBackdrop()` reports `false`. So any one failing flag silently downgraded the bar to the
   static `liquidSurface` material — a translucent gradient with a 1 dp border, which is exactly what the
   screenshot showed. Nothing logged, nothing errored. Note that the "modern" style (`appStyleMode != 1`)
   was an arbitrary exclusion: it had no relation to whether the capture worked.

2. **The lens was never given a shape it could shader.**
   `backdrop`'s `lens()` builds its refraction shader from the SDF of the target shape and **returns
   early** unless that shape is a `CornerBasedShape` (or an `AbsoluteRoundedCornerShape` /
   `RoundedRectangularShape` from `kyant-shapes`). A rounded rectangle expressed through a custom
   `Shape` therefore silently produces no refraction. The bar now uses
   `RoundedCornerShape(percent = 50)` — a real `CornerBasedShape`, and a capsule, which is the
   reference's own choice for this bar.

3. **The numbers were in the wrong unit and the wrong magnitude.**
   `LiquidLens.profileDepthPx()`/`amountPx()` take **pixels**, and the old call sites passed a fraction
   of the short side clamped to 6–30 px. At 3x density that is a 2–10 dp bevel on a 64 dp bar: below the
   perceptual threshold. Worse, with the lens dead (defect 2) the value never mattered at all.

On top of that the bar only had one animation: a single `Animatable` sliding horizontally. Press
progress — the value that drives the pill's lens, its highlight, its shadow and the panel squash — did
not exist, so even a working pipeline would have shown a still image sliding.

## What the code does now

`LiquidBottomTabs` (in `com.kyant.backdrop.catalog.components`) draws four layers per frame:

| # | layer | implementation | reference |
|---|-------|----------------|-----------|
| 1 | glass panel | `drawBackdrop(backdrop, {capsule})` → `vibrancy()` → `blur(8.dp)` → `lens(24.dp, 24.dp)` → `onDrawSurface { drawRect(containerTint) }` | `LiquidBottomTabs.kt` (catalog), same three effects |
| 2 | specular rim | invisible copy of the bar exported to its own backdrop, pressed with the same capsule, `Highlight.Default.copy(alpha = pressProgress)` | same file, second `drawBackdrop` |
| 3 | selection pill | sampled from `rememberCombinedBackdrop(content, bar)` → `lens(10.dp·p, 14.dp·p, chromaticAberration = true)`, `Highlight.Default.copy(p)`, `Shadow(alpha = p)`, `InnerShadow(radius = 8.dp·p)`, velocity stretch in `layerBlock` | same file, third `drawBackdrop` |
| 4 | labels | icons and text, tinted by selection state | `LiquidBottomTab.kt` |

Values live in `LiquidLens` (bar section) and in `LiquidLensTest`, which now asserts them, so a future
edit that "tidies" 24 dp into 24 px fails the build.

The capture is published whenever liquid glass is enabled and the modern style is in use
(`glassCaptureEnabled`); the SDK gates moved into the *effects* (blur needs API 31, the lens needs 33),
where they degrade instead of silently swapping the whole material.

Press physics is a port of the reference's `DampedDragAnimation` + `DragGestureInspector`
(`LiquidDragAnimation.kt`): position, press progress, scale X/Y and velocity are separate animatables,
the gesture starts on the **down** event rather than after touch slop, and the released tab is chosen
from the smoothed value. `LiquidInteractiveHighlight` reproduces the reference's touch-following
specular disc; it uses a Compose radial gradient instead of the reference's `RuntimeShader` so it also
appears on Android 12/12L, where the shader path does not exist.

## Why the pill stays visible at rest

The reference's pill is transparent until pressed, because in its demo the pill *is* the selection
indicator. Dolphy's navigation also has to show which section is active with no finger on screen, so the
pill paints a 16% accent wash under its optics and fades a 10% white (dark theme) or black (light theme)
veil out as the press progress rises. Everything else about the pill is the reference's.

## Legibility of the glass

A lens can only refract what is behind it. Sections draw an opaque `MaterialBackground` behind their
lists, so with a fully transparent bar the lens refracts a flat colour — correct physics, invisible
result. The container tint is therefore the reference's 40% (`0xFF121212` dark, `0xFFFAFAFA` light),
which is what gives the bar its readable dark-glass body on top of the refracted content and the rim.

## Recursion safety

The rule that matters most, and the one that produced two real crashes in earlier Dolphy builds
(2.16 and 2.16.1): **a glass surface may only sample a layer that does not draw that surface.**

- Exactly **one** content capture exists: `Modifier.layerBackdrop(contentBackdrop)` on the content
  subtree in `MainActivity`. Never add a second one.
- Only **sibling chrome** may sample it: the bottom bar, its FAB, and the scroll-edge chrome. All are
  drawn next to the captured content, never inside it.
- Inside the captured content (cards, panels, top bars, buttons) everything still uses the static
  `liquidGlassSurface` material. `LiquidLens.allowedLensSurfaces` and
  `LiquidLensTest.onlySiblingChromeMayUseTheLens` enforce this.
- The bar's own rim layer and the pill sample `content ∩ bar`, never the bar in isolation, which is the
  reference's own composition and is what makes the pill look like it sits inside the glass.

## Platform degradation

| API | what renders |
|-----|--------------|
| 33+ | full pipeline: capture, blur, vibrance, lens, rim, pill dispersion |
| 31–32 | capture, blur, vibrance, rim, tint — `lens()` is a no-op, so the bevel is absent |
| < 31 | capture + vibrancy + tint (no `RenderEffect` at all); `ProgressiveBlurContent` keeps the edge blur |

`LiquidLensTest` pins the dp↔px behaviour of the legacy `profileDepthPx`/`amountPx` helpers, which are
still used by `liquidLensSurface` for scroll-edge chrome.

## What is *not* claimed

- **No physical-device validation of this revision has been performed yet.** The build is verified by CI
  (compilation + unit tests); perceived refraction, rim brightness, frame pacing and how the bar looks
  under a real wallpaper are for the user's own hardware to confirm.
- The `smin` fusion between two glass bodies, the sensor-driven light source, and the scroll-edge
  progressive blur from the reference are **not** implemented.
- The bar's rim layer is `alpha(0f)` (as in the reference) and therefore cannot be observed directly in
  a screenshot's pixel values; it is composited under the bar's own draw.
