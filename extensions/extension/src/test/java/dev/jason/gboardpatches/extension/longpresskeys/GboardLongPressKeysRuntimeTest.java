package dev.jason.gboardpatches.extension.longpresskeys;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class GboardLongPressKeysRuntimeTest {
    private static List<GboardLongPressKeysRuntime.Item> vietnameseG() {
        // The patched Vietnamese G: "-" committed, then Telex "f" shown as a grave accent.
        return new ArrayList<>(Arrays.asList(
                new GboardLongPressKeysRuntime.Item("dash", "-", "-"),
                new GboardLongPressKeysRuntime.Item("grave", "f", "\u25cc\u0300")));
    }

    private static List<Object> entries(GboardLongPressKeysRuntime.Arranged arranged) {
        List<Object> result = new ArrayList<>();
        for (GboardLongPressKeysRuntime.Item item : arranged.items) result.add(item.entry);
        return result;
    }

    @Test
    public void toneFirstByDefaultKeepsTheKeyHint() throws Exception {
        GboardLongPressKeysRuntime.Arranged arranged = GboardLongPressKeysRuntime.arrange(
                null, vietnameseG(), "g", false, false, "vi-vn", "` -");
        assertEquals(Arrays.asList("grave", "dash"), entries(arranged));
        assertEquals("` -", arranged.hint);
    }

    @Test
    public void symbolsFirstSwapsListAndHint() throws Exception {
        GboardLongPressKeysRuntime.Arranged arranged = GboardLongPressKeysRuntime.arrange(
                null, vietnameseG(), "g", true, false, "vi-vn", "` -");
        assertEquals(Arrays.asList("dash", "grave"), entries(arranged));
        assertEquals("- `", arranged.hint);
    }

    @Test
    public void hookToneKeepsItsNoBreakSpace() {
        GboardLongPressKeysRuntime.Item tone =
                new GboardLongPressKeysRuntime.Item("hook", "r", "\u25cc\u0309");
        assertEquals("\u00a0\u0309",
                GboardLongPressKeysRuntime.toneGlyph("\u00a0\u0309+", "+", tone));
        assertEquals("\u00a0\u0309", GboardLongPressKeysRuntime.toneGlyph(null, "+", tone));
    }

    @Test
    public void englishKeyWithoutChangeIsKept() throws Exception {
        List<GboardLongPressKeysRuntime.Item> stock = new ArrayList<>(Arrays.asList(
                new GboardLongPressKeysRuntime.Item("one", "1", "1")));
        // Without Gboard's classes no new symbol can be made, so nothing changes.
        assertNull(GboardLongPressKeysRuntime.arrange(null, stock, "q", false, false, "en-us", "1"));
    }

    @Test
    public void tonesAndSymbols() {
        assertEquals(true, GboardLongPressKeysRuntime.isMark("\u0300"));
        assertEquals(false, GboardLongPressKeysRuntime.isMark("-"));
        assertEquals(true, GboardLongPressKeysRuntime.isCurrency("\u20ab"));
        assertEquals("1`", GboardLongPressKeysRuntime.hintText(Arrays.asList("1", "`")));
        assertArrayEquals(new String[] {"&", "%"}, GboardLongPressKeysRuntime.SYMBOLS.get("d"));
        assertEquals(1, GboardLongPressKeysRuntime.SYMBOLS.get("c").length);
    }

    @Test
    public void currencyFollowsKeyboardLanguage() {
        assertEquals("$", GboardLongPressKeysRuntime.currencySymbol("en-us"));
        assertEquals("\u20ab", GboardLongPressKeysRuntime.currencySymbol("vi-vn"));
        assertEquals("\u20ab", GboardLongPressKeysRuntime.currencySymbol("vi"));
    }

    @Test
    public void popupIconsStayWithTheirEntries() {
        // V: the symbol ' and then Paste, which has an icon and no text.
        assertEquals(0, GboardLongPressKeysRuntime.iconAt(new int[] {0, 77}, 0));
        assertEquals(77, GboardLongPressKeysRuntime.iconAt(new int[] {0, 77}, 1));
        assertEquals(5, GboardLongPressKeysRuntime.iconAt(new int[] {5}, 3));
        assertEquals(0, GboardLongPressKeysRuntime.iconAt(new int[0], 0));
        assertEquals(0, GboardLongPressKeysRuntime.iconAt(null, 0));
    }

    @Test
    public void reorderingKeepsTheIcon() throws Exception {
        List<GboardLongPressKeysRuntime.Item> stock = new ArrayList<>(Arrays.asList(
                new GboardLongPressKeysRuntime.Item("paste", null, "", 77),
                new GboardLongPressKeysRuntime.Item("quote", "'", "'")));
        GboardLongPressKeysRuntime.Arranged arranged = GboardLongPressKeysRuntime.arrange(
                null, stock, "v", false, false, "en-us", "");
        assertEquals(Arrays.asList("quote", "paste"), entries(arranged));
        assertEquals(77, arranged.items.get(1).icon);
    }

    @Test
    public void entriesWithNothingToDrawAreDropped() {
        GboardLongPressKeysRuntime.Item quote =
                new GboardLongPressKeysRuntime.Item("quote", "'", "'");
        GboardLongPressKeysRuntime.Item paste =
                new GboardLongPressKeysRuntime.Item("paste", null, "", 77);
        GboardLongPressKeysRuntime.Item blank =
                new GboardLongPressKeysRuntime.Item("blank", null, "");
        assertEquals(Arrays.asList(quote, paste),
                GboardLongPressKeysRuntime.drawable(Arrays.asList(quote, blank, paste)));
        assertEquals(Arrays.asList(blank),
                GboardLongPressKeysRuntime.drawable(Arrays.asList(blank)));
    }
}
