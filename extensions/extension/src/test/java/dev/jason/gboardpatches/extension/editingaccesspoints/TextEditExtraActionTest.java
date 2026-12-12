package dev.jason.gboardpatches.extension.editingaccesspoints;

import org.junit.Test;
import static org.junit.Assert.*;

public class TextEditExtraActionTest {
    @Test public void deletesPreviousWord() {
        assertEquals(4, TextEditExtraAction.wordDeleteLength("Xin chào"));
        assertEquals(5, TextEditExtraAction.wordDeleteLength("Xin chào "));
        assertEquals(3, TextEditExtraAction.wordDeleteLength("abc"));
        assertEquals(1, TextEditExtraAction.wordDeleteLength("abc."));
        assertEquals(3, TextEditExtraAction.wordDeleteLength("abc..."));
        assertEquals(2, TextEditExtraAction.wordDeleteLength("  "));
        assertEquals(0, TextEditExtraAction.wordDeleteLength(""));
        assertEquals(0, TextEditExtraAction.wordDeleteLength(null));
        String nfd = java.text.Normalizer.normalize("ấm", java.text.Normalizer.Form.NFD);
        assertEquals(nfd.length(), TextEditExtraAction.wordDeleteLength("x " + nfd));
    }

    @Test public void tokensRoundTrip() {
        for (TextEditExtraAction action : TextEditExtraAction.values()) {
            assertSame(action, TextEditExtraAction.fromToken(action.token));
        }
        assertNull(TextEditExtraAction.fromToken("text_edit_copy"));
    }
}
