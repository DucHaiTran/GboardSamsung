package dev.jason.gboardpatches.extension.swiftkeyskin;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class GboardSwiftKeySkinSizeTest {
    private static final float S25_DENSITY = 2.625f;

    @Test
    public void portraitKeyAreaGetsSwiftKeyHeight() {
        int height = GboardSwiftKeySkinSize.scaledHeight(641, S25_DENSITY, true, false);
        assertEquals(651, height);
        assertEquals(583, Math.round(height * GboardSwiftKeySkinSize.OWNER_LEVEL));
    }

    @Test
    public void toolbarNumberRowAndLandscapeKeepTheirHeight() {
        assertEquals(116, GboardSwiftKeySkinSize.scaledHeight(116, S25_DENSITY, true, false));
        assertEquals(730, GboardSwiftKeySkinSize.scaledHeight(730, S25_DENSITY, true, true));
        assertEquals(500, GboardSwiftKeySkinSize.scaledHeight(500, S25_DENSITY, false, false));
    }
}
