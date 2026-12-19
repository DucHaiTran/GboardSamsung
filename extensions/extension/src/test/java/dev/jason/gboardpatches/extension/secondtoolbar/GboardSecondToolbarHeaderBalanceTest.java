package dev.jason.gboardpatches.extension.secondtoolbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class GboardSecondToolbarHeaderBalanceTest {
    @Test
    public void slotMovesTheSuggestionsOntoTheHeaderCentre() {
        // Suggestions 5 px right of the header's centre with a 103 slot before them: 93.
        assertEquals(-93, GboardSecondToolbarRuntime.HeaderKeys.balanceWidth(-103, 889f, 884f, 392));
        assertEquals(0, GboardSecondToolbarRuntime.HeaderKeys.balanceWidth(0, 400f, 400f, 392));
    }

    @Test
    public void slotNeverGrowsPastHalfTheHeader() {
        // While the keyboard hides every view is at 0: the slot must not keep growing.
        int width = -95;
        for (int pass = 0; pass < 10; pass++) {
            width = GboardSecondToolbarRuntime.HeaderKeys.balanceWidth(width, 247f, 404f, 392);
        }
        assertEquals(-392, width);
    }
}
