package dev.jason.gboardpatches.extension.swiftkeyskin;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class GboardSwiftKeySkinSizeTest {
    private static final float S25_DENSITY = 2.625f;

    @Test
    public void portraitKeyAreaGetsSwiftKeyHeight() {
        assertEquals(583, GboardSwiftKeySkinSize.scaledHeight(641, S25_DENSITY, true, false));
    }

    @Test
    public void toolbarNumberRowAndLandscapeKeepTheirHeight() {
        assertEquals(116, GboardSwiftKeySkinSize.scaledHeight(116, S25_DENSITY, true, false));
        assertEquals(730, GboardSwiftKeySkinSize.scaledHeight(730, S25_DENSITY, true, true));
        assertEquals(500, GboardSwiftKeySkinSize.scaledHeight(500, S25_DENSITY, false, false));
    }
}
