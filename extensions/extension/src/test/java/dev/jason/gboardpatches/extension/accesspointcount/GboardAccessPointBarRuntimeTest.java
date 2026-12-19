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
    public void unsetOrUnknownAlignmentIsCentre() {
        assertEquals("center", GboardAccessPointCountSettings.readAlignment(null));
        assertEquals("center", GboardAccessPointCountSettings.sanitizeAlignment("even"));
        assertEquals("default", GboardAccessPointCountSettings.sanitizeAlignment("default"));
        assertEquals("right", GboardAccessPointCountSettings.sanitizeAlignment("right"));
    }
}
