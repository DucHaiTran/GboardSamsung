package dev.jason.gboardpatches.extension.numpad;

import org.junit.Assert;
import org.junit.Test;

public final class GboardNumpadRuntimeTest {
    @Test
    public void redirectsOnlyPrimeSymbolSwitchPress() {
        Assert.assertTrue(GboardNumpadRuntime.shouldRedirect(true, "PRESS", -10030, "symbol"));
        // The digit pad's "=\\<" key uses plain SWITCH_KEYBOARD and must keep opening symbols.
        Assert.assertFalse(GboardNumpadRuntime.shouldRedirect(true, "PRESS", -10004, "symbol"));
        Assert.assertFalse(GboardNumpadRuntime.shouldRedirect(false, "PRESS", -10030, "symbol"));
        Assert.assertFalse(GboardNumpadRuntime.shouldRedirect(true, "LONG_PRESS", -10030, "symbol"));
        Assert.assertFalse(GboardNumpadRuntime.shouldRedirect(true, "PRESS", -10030, "digit"));
        Assert.assertFalse(GboardNumpadRuntime.shouldRedirect(true, "PRESS", -10030, "emoji"));
        Assert.assertFalse(GboardNumpadRuntime.shouldRedirect(true, "PRESS", 67, "symbol"));
    }

    @Test
    public void numpadIsOnByDefault() {
        Assert.assertTrue(GboardNumpadSettings.DEFAULT_NUMPAD_ENABLED);
    }
}
