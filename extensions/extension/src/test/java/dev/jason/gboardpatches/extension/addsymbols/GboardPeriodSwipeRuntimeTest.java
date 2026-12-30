package dev.jason.gboardpatches.extension.addsymbols;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class GboardPeriodSwipeRuntimeTest {
    @Test
    public void oldPopupFromGboardsCacheTradesPeriodAndComma() {
        assertEquals(2, GboardPeriodSwipeRuntime.commaToSwap(Arrays.asList(".", "?", ",", "!")));
    }

    @Test
    public void newPopupAndOtherLanguagesAreLeftAlone() {
        assertEquals(-1, GboardPeriodSwipeRuntime.commaToSwap(Arrays.asList(",", "?", ".", "!")));
        assertEquals(-1, GboardPeriodSwipeRuntime.commaToSwap(
                Arrays.asList(",", ".", "?", "!", "#", ")")));
        assertEquals(-1, GboardPeriodSwipeRuntime.commaToSwap(Collections.emptyList()));
    }
}
