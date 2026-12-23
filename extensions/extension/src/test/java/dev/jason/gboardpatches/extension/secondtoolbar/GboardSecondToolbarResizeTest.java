package dev.jason.gboardpatches.extension.secondtoolbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class GboardSecondToolbarResizeTest {
    @Test
    public void dragAreaGrowsByTheRowButNotUnderTheStatusBar() {
        assertEquals(1050, GboardSecondToolbarResize.extendedTop(1166, 116, 96));
        assertEquals(96, GboardSecondToolbarResize.extendedTop(150, 116, 96));
        assertEquals(60, GboardSecondToolbarResize.extendedTop(60, 116, 96));
    }

    @Test
    public void withoutARowTheHeightStays() {
        assertEquals(700, GboardSecondToolbarResize.heightWithoutRow(null, 700));
        assertEquals(0, GboardSecondToolbarResize.extendLimits(null, null));
    }
}
