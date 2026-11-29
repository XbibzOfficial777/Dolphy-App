package com.kyant.backdrop.catalog.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.droid.dolphy.DolphySlider
import com.droid.dolphy.LiquidDampedDragAnimation
import com.droid.dolphy.LiquidGlassVariant
import com.droid.dolphy.LiquidInteractiveHighlight
import com.droid.dolphy.LiquidLens
import com.droid.dolphy.LiquidMotion
import com.droid.dolphy.LiquidRadius
import com.droid.dolphy.LiquidSizing
import com.droid.dolphy.LocalReducedMotionEnabled
import com.droid.dolphy.contrastingContentColor
import com.droid.dolphy.liquidGlassSurface
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

private fun Modifier.liquidSurface(
    shape: Shape,
    tint: Color,
    containerAlpha: Float? = null,
    variant: LiquidGlassVariant = LiquidGlassVariant.Secondary,
): Modifier = liquidGlassSurface(
    shape = shape,
    tint = tint,
    variant = variant,
    containerAlpha = containerAlpha,
)

@Composable
fun LiquidButton(
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    surfaceColor: Color = tint,
    applyDefaultHeight: Boolean = true,
    contentPaddingHorizontal: Dp = 24.dp,
    isInteractive: Boolean = true,
    motionEnabled: Boolean = !LocalReducedMotionEnabled.current,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && isInteractive && motionEnabled) LiquidMotion.PressScale else 1f,
        animationSpec = spring(
            dampingRatio = LiquidMotion.SpringDamping,
            stiffness = LiquidMotion.SpringStiffness,
        ),
        label = "liquid_button_press",
    )
    val heightModifier =
        if (applyDefaultHeight) Modifier.defaultMinSize(minHeight = LiquidSizing.ButtonHeight) else Modifier
    val contentColor = contrastingContentColor(surfaceColor)
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(heightModifier)
            // Buttons are drawn inside the captured content; sampling that capture here would
            // recursively draw the button into the layer it reads. Static material only.
            .liquidSurface(
                RoundedCornerShape(LiquidRadius.MajorSurface),
                surfaceColor,
                containerAlpha = 0.84f,
                variant = LiquidGlassVariant.Primary,
            )
            .then(
                if (isInteractive) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                }
            )
            .padding(horizontal = contentPaddingHorizontal, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        content = {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                content()
            }
        },
    )
}

/**
 * Liquid Glass bottom navigation, faithful to `Kyant0/AndroidLiquidGlass`'s own catalog bar.
 *
 * The bar is built from four stacked draw layers, in this order, and every one of them is required
 * for the surface to read as glass:
 *
 *  1. **Panel** — `drawBackdrop` sampling the captured content behind the bar: `vibrancy()` →
 *     `blur(8.dp)` → `lens(30.dp, 30.dp)` → a 40% container tint via `onDrawSurface`. The lens is fed
 *     a *capsule* SDF; `lens()` only builds its shader for `CornerBasedShape` /
 *     `AbsoluteRoundedCornerShape` descriptors, so a bare `RoundedRectShape` returns early and the
 *     bar would silently draw as a flat rectangle of blur.
 *  2. **Highlight layer** — an invisible copy of the bar, exported to its own backdrop and pressed
 *     with the same capsule, whose `Highlight.Default` alpha is the press progress. This is what
 *     draws the specular rim; without it there is no rim light at all.
 *  3. **Selection pill** — sampled from the *combined* backdrop (content ∩ bar), so it refracts the
 *     already-refracted bar instead of the raw screen, with dispersion switched on and a shadow and
 *     inner shadow that only exist while pressed.
 *  4. **Labels** — drawn last, in front of every optical layer.
 *
 * Two failure modes were found in the previous Dolphy implementation and are fixed here:
 *  - it sampled the *ancestor* capture (`LocalLiquidGlassBackdrop`) from a bar that lives inside the
 *    captured subtree, and it silently swapped to the flat `liquidSurface` material whenever the
 *    SDK/flag gate failed, so a misconfiguration looked identical to "no glass feature";
 *  - it drove a single sliding `Animatable`, so press progress — the value that feeds the lens and the
 *    rim — was always 0. The bar could slide and nothing else.
 *
 * The panel still animates its own scale with the press progress, taken from the reference
 * (`scaleX/scaleY` in `layerBlock`), so a drag looks like a body being squashed, not a bitmap sliding.
 */
@Composable
fun LiquidBottomTabs(
    selectedTabIndex: () -> Int,
    onTabSelected: (Int) -> Unit,
    backdrop: Backdrop,
    tabsCount: Int,
    modifier: Modifier = Modifier,
    barHeight: Dp = LiquidSizing.NavigationHeight,
    motionEnabled: Boolean = !LocalReducedMotionEnabled.current,
    containerColor: Color = LiquidLens.containerColor(
        isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f,
    ),
    accentColor: Color = MaterialTheme.colorScheme.primary,
    content: @Composable RowScope.() -> Unit,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val animationScope = rememberCoroutineScope()
    // Read out here: `onDrawSurface` is a DrawScope lambda, so a composition read inside it would
    // not compile.
    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    // The capsule shape is required: `lens()` only emits its refraction shader for a
    // CornerBasedShape-shaped SDF, and a capsule is the reference's own choice for this bar.
    val capsule = remember { RoundedCornerShape(percent = 50) }
    val tabsBackdrop = rememberLayerBackdrop()

    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        val horizontalPaddingPx = with(density) { LiquidLens.BarHorizontalPadding.toPx() }
        // Width available to the tabs: the bar minus its horizontal inset on both sides.
        val contentWidthPx = constraints.maxWidth.toFloat() - horizontalPaddingPx * 2f
        val tabWidthPx = (contentWidthPx / tabsCount).coerceAtLeast(1f)

        // Drag parallax: the whole panel leans by up to 4 dp in the drag direction and eases back.
        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density, constraints.maxWidth) {
            derivedStateOf {
                val fraction = (offsetAnimation.value / constraints.maxWidth).coerceIn(-1f, 1f)
                with(density) {
                    LiquidLens.BarParallax.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }

        val isLtr = layoutDirection == LayoutDirection.Ltr
        // Not keyed on the caller's lambda: Dolphy passes a fresh lambda on every recomposition,
        // and keying on it would reset the selection on each one.
        var currentIndex by remember { mutableIntStateOf(selectedTabIndex()) }

        // Keyed on the tab geometry so a rotation or a width change rebuilds the drag body with the
        // correct tab width instead of dragging a stale one.
        val dragAnimation = remember(animationScope, tabsCount, tabWidthPx) {
            LiquidDampedDragAnimation(
                animationScope = animationScope,
                initialValue = selectedTabIndex().toFloat(),
                valueRange = 0f..(tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = LiquidLens.PressedScale,
                onDragStarted = {},
                onDragStopped = {
                    val targetIndex = targetValue.roundToInt().coerceIn(0, tabsCount - 1)
                    currentIndex = targetIndex
                    animateToValue(targetIndex.toFloat())
                    animationScope.launch {
                        offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                    }
                },
                onDrag = { _, dragAmount ->
                    // Direction-aware: RTL drags move the pill the other way.
                    updateValue(
                        (targetValue + dragAmount.x / tabWidthPx * if (isLtr) 1f else -1f)
                            .coerceIn(0f, (tabsCount - 1).toFloat())
                    )
                    animationScope.launch {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                    }
                },
            )
        }

        LaunchedEffect(selectedTabIndex) {
            snapshotFlow { selectedTabIndex() }
                .collectLatest { index -> currentIndex = index }
        }
        LaunchedEffect(dragAnimation) {
            snapshotFlow { currentIndex }
                .drop(1)
                .collectLatest { index ->
                    if (motionEnabled) {
                        dragAnimation.animateToValue(index.toFloat())
                    } else {
                        dragAnimation.snapToValue(index.toFloat())
                    }
                    onTabSelected(index)
                }
        }

        val interactiveHighlight = remember(animationScope) {
            LiquidInteractiveHighlight(
                animationScope = animationScope,
                position = { size, _ ->
                    Offset(
                        if (isLtr) (dragAnimation.value + 0.5f) * tabWidthPx + panelOffset
                        else size.width - (dragAnimation.value + 0.5f) * tabWidthPx + panelOffset,
                        size.height / 2f,
                    )
                },
            )
        }

        // 1. The glass panel itself.
        Row(
            Modifier
                .graphicsLayer { translationX = panelOffset }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { capsule },
                    effects = {
                        vibrancy()
                        blur(LiquidLens.BarBlurDp.dp.toPx())
                        lens(
                            refractionHeight = LiquidLens.BarRefractionHeightDp.dp.toPx(),
                            refractionAmount = LiquidLens.BarRefractionAmountDp.dp.toPx(),
                        )
                    },
                    highlight = {
                        // Resting rim, rising with the press. See LiquidLens.IdleHighlightAlpha: the
                        // reference keeps this at press-only alpha, which on Dolphy's opaque dark
                        // content leaves the capsule edge completely unlit.
                        Highlight.Default.copy(
                            alpha = lerp(
                                LiquidLens.IdleHighlightAlpha,
                                LiquidLens.HighlightAlpha,
                                dragAnimation.pressProgress,
                            ),
                        )
                    },
                    layerBlock = {
                        val progress = dragAnimation.pressProgress
                        val scale = lerp(1f, 1f + with(density) { LiquidLens.PressedStretchDp.toPx() } / size.width, progress)
                        scaleX = scale
                        scaleY = scale
                    },
                    onDrawSurface = { drawRect(containerColor) },
                )
                .then(interactiveHighlight.modifier)
                .height(barHeight)
                .fillMaxWidth()
                .padding(horizontal = LiquidLens.BarHorizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )

        // 2. The specular rim. Drawn from an invisible copy of the bar so the highlight follows the
        //    exact capsule outline; its alpha is the press progress, exactly like the reference.
        CompositionLocalProvider(
            LocalLiquidBottomTabScale provides { lerp(1f, 1.2f, dragAnimation.pressProgress) },
        ) {
            Row(
                Modifier
                    .clearAndSetSemantics {}
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .graphicsLayer { translationX = panelOffset }
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { capsule },
                        effects = {
                            val progress = dragAnimation.pressProgress
                            vibrancy()
                            blur(LiquidLens.BarBlurDp.dp.toPx())
                            lens(
                                refractionHeight = LiquidLens.BarRefractionHeightDp.dp.toPx() * progress,
                                refractionAmount = LiquidLens.BarRefractionAmountDp.dp.toPx() * progress,
                            )
                        },
                        highlight = {
                            Highlight.Default.copy(alpha = dragAnimation.pressProgress)
                        },
                        onDrawSurface = { drawRect(containerColor) },
                    )
                    .then(interactiveHighlight.modifier)
                    .height(barHeight - LiquidLens.BarVerticalInset * 2)
                    .fillMaxWidth()
                    .padding(horizontal = LiquidLens.BarHorizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }

        // 3. The selection pill: refracts content + bar, disperses, and gains shadow while pressed.
        Box(
            Modifier
                .padding(horizontal = LiquidLens.BarHorizontalPadding)
                .graphicsLayer {
                    // `size` here is the *pill*, so RTL has to be computed from the bar width, not
                    // from the pill width (the reference's own RTL expression reads the pill's size
                    // and lands off-screen).
                    translationX =
                        if (isLtr) {
                            dragAnimation.value * tabWidthPx + panelOffset
                        } else {
                            contentWidthPx - (dragAnimation.value + 1f) * tabWidthPx + panelOffset
                        }
                }
                .then(interactiveHighlight.gestureModifier)
                .then(dragAnimation.modifier)
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop),
                    shape = { capsule },
                    effects = {
                        val progress = dragAnimation.pressProgress
                        lens(
                            refractionHeight = LiquidLens.PillRefractionHeightDp.dp.toPx() * progress,
                            refractionAmount = LiquidLens.PillRefractionAmountDp.dp.toPx() * progress,
                            chromaticAberration = LiquidLens.DispersionEnabled,
                        )
                    },
                    highlight = {
                        Highlight.Default.copy(
                            alpha = lerp(
                                LiquidLens.PillIdleHighlightAlpha,
                                LiquidLens.HighlightAlpha,
                                dragAnimation.pressProgress,
                            ),
                        )
                    },
                    shadow = {
                        Shadow(alpha = dragAnimation.pressProgress)
                    },
                    innerShadow = {
                        InnerShadow(radius = LiquidLens.PillInnerShadowDp * dragAnimation.pressProgress, alpha = dragAnimation.pressProgress)
                    },
                    layerBlock = {
                        scaleX = dragAnimation.scaleX
                        scaleY = dragAnimation.scaleY
                        val velocity = dragAnimation.velocity / 10f
                        scaleX /= 1f - (velocity * 0.75f).coerceIn(-0.2f, 0.2f)
                        scaleY *= 1f - (velocity * 0.25f).coerceIn(-0.2f, 0.2f)
                    },
                    onDrawSurface = {
                        val progress = dragAnimation.pressProgress
                        // Rest state. A single flat `drawRect` of the accent is what 2.17 shipped and
                        // it read as a painted pill: one colour value, no gradient, no edge. A body
                        // gradient (brighter at the top, where light enters the glass) plus a
                        // top-inner specular band gives the pill curvature even with nothing behind
                        // it to refract.
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = LiquidLens.PillRestAlpha + 0.10f),
                                    accentColor.copy(alpha = LiquidLens.PillRestAlpha),
                                    accentColor.copy(alpha = (LiquidLens.PillRestAlpha - 0.08f).coerceAtLeast(0f)),
                                ),
                            ),
                        )
                        drawRect(
                            brush = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0f to Color.White.copy(alpha = 0.22f),
                                    0.32f to Color.White.copy(alpha = 0.06f),
                                    0.55f to Color.Transparent,
                                ),
                            ),
                        )
                        if (isDarkTheme) {
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(Color.Black.copy(alpha = 0.10f), Color.Black.copy(alpha = 0.30f)),
                                    startY = size.height * 0.45f,
                                    endY = size.height,
                                ),
                            )
                        }
                        drawRect(
                            color = if (isDarkTheme) {
                                Color.White.copy(alpha = 0.10f)
                            } else {
                                Color.Black.copy(alpha = 0.10f)
                            },
                            alpha = 1f - progress,
                        )
                        drawRect(Color.Black.copy(alpha = 0.03f * progress))
                    },
                )
                .height(barHeight - LiquidLens.BarVerticalInset * 2)
                .fillMaxWidth(1f / tabsCount),
        )
    }
}

/** Visual scale applied to a tab's icon and label by the press progress of the pill. */
internal val LocalLiquidBottomTabScale = staticCompositionLocalOf { { 1f } }

@Composable
fun RowScope.LiquidBottomTab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scale = LocalLiquidBottomTabScale.current
    Box(
        modifier = modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(CircleShape)
            .clickable(
                interactionSource = null,
                indication = null,
                onClick = onClick,
            )
            .graphicsLayer {
                val current = scale()
                scaleX = current
                scaleY = current
            },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
fun LiquidToggle(
    selected: () -> Boolean,
    onSelect: (Boolean) -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
) {
    Switch(
        checked = selected(),
        onCheckedChange = onSelect,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = contrastingContentColor(accentColor),
            checkedTrackColor = accentColor.copy(alpha = 0.82f),
            checkedBorderColor = Color.White.copy(alpha = 0.16f),
        ),
    )
}

@Composable
fun LiquidSlider(
    value: () -> Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    visibilityThreshold: Float,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
) {
    DolphySlider(
        value = value(),
        onValueChange = onValueChange,
        valueRange = valueRange,
        modifier = modifier.fillMaxWidth(),
        colors = SliderDefaults.colors(
            thumbColor = accentColor,
            activeTrackColor = accentColor.copy(alpha = 0.82f),
            inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.64f),
        ),
    )
}
