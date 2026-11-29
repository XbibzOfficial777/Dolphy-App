package com.droid.dolphy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidLensTest {

    @Test
    fun smallControlsKeepAPhysicalEdgeBend() {
        // 48 dp icon button on a 3x density screen: 144 px short side.
        val depth = LiquidLens.profileDepthPx(144f)
        val amount = LiquidLens.amountPx(144f)
        assertTrue("profile depth must stay above the floor", depth >= LiquidLens.ProfileDepthMinDp)
        assertTrue("displacement must stay above the floor", amount >= LiquidLens.AmountMinDp)
        assertTrue("depth must not exceed the cap", depth <= LiquidLens.ProfileDepthMaxDp)
        assertTrue("displacement must not exceed the cap", amount <= LiquidLens.AmountMaxDp)
    }

    @Test
    fun largeSurfacesAreCappedInsteadOfBlurringTheWholePanel() {
        // A 420 dp sheet at 3x density.
        assertEquals(LiquidLens.ProfileDepthMaxDp, LiquidLens.profileDepthPx(420f * 3f))
        assertEquals(LiquidLens.AmountMaxDp, LiquidLens.amountPx(420f * 3f))
    }

    @Test
    fun displacementStaysProportionalForMidSizedControls() {
        val small = LiquidLens.amountPx(120f)
        val larger = LiquidLens.amountPx(200f)
        assertTrue("a larger shape must bend more than a smaller one", larger >= small)
    }

    @Test
    fun lensNeedsAgsL() {
        assertFalse(LiquidLens.lensAvailable(30))
        assertTrue(LiquidLens.lensAvailable(33))
        assertTrue(LiquidLens.fallsBackToBlur(32))
        assertFalse(LiquidLens.fallsBackToBlur(33))
    }

    @Test
    fun tintStaysSubtleEnoughForRefractionToRead() {
        assertTrue(LiquidLens.SurfaceTintAlpha < 0.6f)
        assertTrue(LiquidLens.BlurDp <= 20f)
        assertTrue(LiquidLens.HighlightAlpha in 0.2f..0.6f)
    }

    @Test
    fun referenceScaleKeepsCappedValues() {
        assertEquals(
            LiquidLens.ProfileDepthMaxDp * LiquidLens.ReferenceDensity,
            LiquidLens.ReferenceProfileDepthPx,
            0.001f,
        )
        // The cap applies, not a linear result: a very large shape still yields the ceiling.
        assertEquals(
            LiquidLens.ProfileDepthMaxDp,
            LiquidLens.profileDepthPx(LiquidLens.ReferenceProfileDepthPx * 10f),
        )
    }

    @Test
    fun onlySiblingChromeMayUseTheLens() {
        // Regression guard for the 2.16 crash: a surface drawn *inside* the captured content must not
        // sample that content. The allow-list is therefore limited to chrome that is a sibling of the
        // capture, and every other glass surface keeps the static material.
        val lensSurfaces = LiquidLens.allowedLensSurfaces
        assertTrue(lensSurfaces.contains(LiquidLens.LensSurface.BottomNavigationBar))
        assertTrue(lensSurfaces.contains(LiquidLens.LensSurface.ScrollEdgeChrome))
        assertFalse(lensSurfaces.contains(LiquidLens.LensSurface.TopBar))
        assertFalse(lensSurfaces.contains(LiquidLens.LensSurface.Button))
        assertFalse(lensSurfaces.contains(LiquidLens.LensSurface.ContentCard))
        assertFalse(lensSurfaces.contains(LiquidLens.LensSurface.TabIndicator))
    }

    @Test
    fun theSelectedPillDispersesLikeTheReference() {
        // The reference enables chromatic aberration on the *moving pill* only, where the 7-tap
        // dispersion is affordable and where it sells the refraction. It used to be off in Dolphy,
        // which is part of why the bar read as flat.
        assertTrue(LiquidLens.DispersionEnabled)
    }

    @Test
    fun barOpticsMatchTheReferenceCatalogValues() {
        // Kyant0/AndroidLiquidGlass `LiquidBottomTabs.kt`: blur(8.dp), lens(24.dp, 24.dp),
        // pill lens(10.dp, 14.dp), pressedScale 78f/56f, padding(4.dp), height(64.dp).
        assertEquals(8f, LiquidLens.BarBlurDp, 0.001f)
        assertEquals(24f, LiquidLens.BarRefractionHeightDp, 0.001f)
        // Deliberately *above* the reference's 24 dp: 2.17 shipped 24 dp over Dolphy's opaque dark
        // content and the bar read as a painted capsule (measured #3F434E on every pill row).
        assertEquals(34f, LiquidLens.BarRefractionAmountDp, 0.001f)
        assertEquals(10f, LiquidLens.PillRefractionHeightDp, 0.001f)
        assertEquals(14f, LiquidLens.PillRefractionAmountDp, 0.001f)
        assertEquals(78f / 56f, LiquidLens.PressedScale, 0.0001f)
        assertEquals(4f, LiquidLens.BarHorizontalPadding.value, 0.001f)
        assertEquals(4f, LiquidLens.BarVerticalInset.value, 0.001f)
        assertEquals(64f, LiquidSizing.NavigationHeight.value, 0.001f)
    }

    @Test
    fun theRimExistsWithoutAFingerOnTheScreen() {
        // A press-only rim leaves a dark, opaque screen with no specular term at all. Both the bar and
        // the pill keep a resting rim, and both still brighten under a press.
        assertTrue(LiquidLens.IdleHighlightAlpha > 0f)
        assertTrue(LiquidLens.PillIdleHighlightAlpha > 0f)
        assertTrue(LiquidLens.IdleHighlightAlpha < LiquidLens.HighlightAlpha)
        assertTrue(LiquidLens.PillIdleHighlightAlpha < LiquidLens.HighlightAlpha)
    }

    @Test
    fun theSelectedPillIsLegibleOnADarkBody() {
        // The pill body is a translucent accent wash, not a solid fill, so its label colour must be
        // contrasted against the *blended* body. Contrasting against the raw accent produced
        // dark-on-dark text in 2.17.
        assertTrue(LiquidLens.PillRestAlpha < 0.4f)
        assertTrue(LiquidLens.PillRestAlpha > 0f)
    }

    @Test
    fun barTintStaysTranslucentEnoughForTheLensToRead() {
        val dark = LiquidLens.containerColor(isDarkTheme = true)
        val light = LiquidLens.containerColor(isDarkTheme = false)
        assertEquals(0.40f, dark.alpha, 0.001f)
        assertEquals(0.40f, light.alpha, 0.001f)
        // "Refraction is only visible if content bleeds through": a tint past half opacity masks it.
        assertTrue(dark.alpha < 0.5f)
    }
}
