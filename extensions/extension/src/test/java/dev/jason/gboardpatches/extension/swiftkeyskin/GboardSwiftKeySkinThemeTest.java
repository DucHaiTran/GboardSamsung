package dev.jason.gboardpatches.extension.swiftkeyskin;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class GboardSwiftKeySkinThemeTest {
    @Test
    public void styleSheetHasSwiftKeyColoursAndNoPlaceholders() {
        String css = GboardSwiftKeySkinTheme.CSS;
        assertFalse(css.contains("%"));
        assertFalse("Gboard drops the rule after a comment", css.contains("/*"));
        assertTrue(css.contains("padding_bottom: 0;"));
        assertTrue(css.contains("@def color_base #141414FF;"));
        assertTrue(css.contains("@def color_state_key #232323FF;"));
        assertTrue(css.contains("@def color_state_key_dark #232323FF;"));
        assertTrue(css.contains("@def color_label_secondary #777777FF;"));
        assertTrue(css.contains("@def color_header #212121FF;"));
    }

    @Test
    public void metadataPointsAtTheStyleSheet() {
        assertTrue(GboardSwiftKeySkinTheme.METADATA.contains("\"style_sheet_md2.css\""));
        assertTrue(GboardSwiftKeySkinTheme.METADATA.contains(
                "swiftkey_dark_v" + GboardSwiftKeySkinTheme.VERSION + "\""));
        assertTrue(GboardSwiftKeySkinTheme.METADATA.contains("\"is_light_theme\": false"));
    }
}
