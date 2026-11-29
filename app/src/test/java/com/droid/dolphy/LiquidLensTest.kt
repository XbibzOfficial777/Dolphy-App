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
    fun dispersionStaysOptedOutByDefault() {
        assertFalse(LiquidLens.DispersionEnabled)
    }
}
