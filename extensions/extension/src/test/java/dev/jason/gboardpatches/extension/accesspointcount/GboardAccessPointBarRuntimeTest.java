package dev.jason.gboardpatches.extension.accesspointcount;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class GboardAccessPointBarRuntimeTest {
    private static final int[] FIVE = {160, 160, 160, 160, 160};

    @Test
    public void alignsBlockOfFullBarSlots() {
        // A bar 800 wide that holds 8: each slot is 100.
        assertArrayEquals(new int[] {0, 100, 200, 300, 400},
                GboardAccessPointBarRuntime.positions(800, FIVE, 8, "left"));
        assertArrayEquals(new int[] {150, 250, 350, 450, 550},
                GboardAccessPointBarRuntime.positions(800, FIVE, 8, "center"));
        assertArrayEquals(new int[] {300, 400, 500, 600, 700},
                GboardAccessPointBarRuntime.positions(800, FIVE, 8, "right"));
    }

    @Test
    public void fullBarFillsTheWidth() {
        assertArrayEquals(new int[] {0, 100},
                GboardAccessPointBarRuntime.positions(200, new int[] {160, 160}, 2, "right"));
    }

    @Test
    public void spreadGivesEachButtonAnEqualShare() {
        // A short bar (header between other keys) 500 wide with 5 buttons: shares of 100.
        assertArrayEquals(new int[] {10, 110, 210, 310, 410},
                GboardAccessPointBarRuntime.positions(500, new int[] {80, 80, 80, 80, 80}, 8,
                        "spread"));
        // Buttons wider than their share are cut to it.
        assertArrayEquals(new int[] {0, 100},
                GboardAccessPointBarRuntime.positions(200, new int[] {160, 160}, 8, "spread"));
    }

    @Test
    public void unsetOrUnknownAlignmentIsSpread() {
        assertEquals("spread", GboardAccessPointCountSettings.readAlignment(null));
        assertEquals("spread", GboardAccessPointCountSettings.sanitizeAlignment("even"));
        assertEquals("center", GboardAccessPointCountSettings.sanitizeAlignment("center"));
        assertEquals("default", GboardAccessPointCountSettings.sanitizeAlignment("default"));
        assertEquals("right", GboardAccessPointCountSettings.sanitizeAlignment("right"));
    }
}
