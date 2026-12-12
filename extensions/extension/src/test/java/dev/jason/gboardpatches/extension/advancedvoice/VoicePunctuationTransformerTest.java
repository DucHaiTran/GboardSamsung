package dev.jason.gboardpatches.extension.advancedvoice;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class VoicePunctuationTransformerTest {
    private static final List<VoicePunctuationRules.Rule> RULES =
            VoicePunctuationRules.active(VoicePunctuationRules.defaults());

    /** Converts the phrases that end the text, as after a pause. */
    private static String paused(String raw, String before) {
        Set<String> confirmed = new HashSet<>(VoicePunctuationTransformer.trailingKeys(raw, RULES));
        return VoicePunctuationTransformer.transform(new String[] {raw}, before, RULES, confirmed,
                true).text;
    }

    @Test
    public void convertsMarkAndAddsSpaceAfterIt() {
        assertEquals("Xin chào. ", paused("xin chào chấm", ""));
        assertEquals("Xin chào, ", paused("xin chào phẩy", ""));
        assertEquals("Thật à? ", paused("thật à chấm hỏi", ""));
        assertEquals("Thật à? ", paused("thật à dấu chấm hỏi", ""));
    }

    @Test
    public void chainsNewLineAfterColonWithoutSpaces() {
        assertEquals("Danh sách:\n", paused("danh sách hai chấm xuống dòng", ""));
    }

    @Test
    public void keepsConfirmedPhrasesWhenSpeechGoesOn() {
        Set<String> confirmed = new HashSet<>(
                VoicePunctuationTransformer.trailingKeys("xin chào chấm", RULES));
        String next = VoicePunctuationTransformer.transform(
                new String[] {"xin chào chấm tôi là Hải"}, "", RULES, confirmed, true).text;
        assertEquals("Xin chào. Tôi là Hải", next);
        String line = VoicePunctuationTransformer.transform(
                new String[] {"xin chào chấm tôi là Hải hai chấm xuống dòng một"}, "", RULES,
                union(confirmed, VoicePunctuationTransformer.trailingKeys(
                        "xin chào chấm tôi là Hải hai chấm xuống dòng", RULES)), true).text;
        assertEquals("Xin chào. Tôi là Hải:\nMột", line);
    }

    @Test
    public void leavesUnconfirmedWordsAlone() {
        VoicePunctuationTransformer.Result result = VoicePunctuationTransformer.transform(
                new String[] {"chấm điểm bài này"}, "abc ", RULES, Collections.emptySet(), false);
        assertFalse(result.changed);
        assertEquals("chấm điểm bài này", result.text);
        assertEquals("bằng cách làm", paused("bằng cách làm", "x "));
    }

    @Test
    public void capitalizesAfterSentenceEndsAndLineStarts() {
        Set<String> none = Collections.emptySet();
        assertEquals("Tôi đi", VoicePunctuationTransformer.transform(
                new String[] {"tôi đi"}, "Xong rồi. ", RULES, none, true).text);
        assertEquals("Tôi đi", VoicePunctuationTransformer.transform(
                new String[] {" tôi đi"}, "Dòng một:\n", RULES, none, true).text);
        assertEquals(" tôi đi", VoicePunctuationTransformer.transform(
                new String[] {" tôi đi"}, "và", RULES, none, true).text);
        assertEquals("tôi đi", VoicePunctuationTransformer.transform(
                new String[] {"tôi đi"}, null, RULES, none, true).text);
    }

    @Test
    public void dropsLeadingSpaceAtLineStart() {
        assertEquals("Một hai", VoicePunctuationTransformer.transform(
                new String[] {" một hai"}, "abc\n", RULES, Collections.emptySet(), true).text);
    }

    @Test
    public void givesTextBackToTheRightSegments() {
        String[] segments = {"xin chào", " chấm", " tôi"};
        Set<String> confirmed = new HashSet<>(
                VoicePunctuationTransformer.trailingKeys("xin chào chấm", RULES));
        VoicePunctuationTransformer.Result result = VoicePunctuationTransformer.transform(
                segments, "", RULES, confirmed, true);
        assertEquals("Xin chào. Tôi", result.text);
        assertArrayEquals(new String[] {"Xin chào", ". ", "Tôi"}, result.segments);
    }

    @Test
    public void openingAndOtherMarks() {
        assertEquals("Ghi chú (", paused("ghi chú mở ngoặc", "x. "));
        assertEquals("a -", paused("a gạch ngang", "x "));
    }

    @Test
    public void rewritesCommittedTail() {
        Object[] rewrite = VoicePunctuationTransformer.rewriteCommittedTail("xin chào chấm", RULES);
        assertEquals(5, rewrite[0]);
        assertEquals(". ", rewrite[1]);
        assertNull(VoicePunctuationTransformer.rewriteCommittedTail("chấm", RULES));
        assertNull(VoicePunctuationTransformer.rewriteCommittedTail("chấm điểm", RULES));
    }

    @Test
    public void rulesRoundTripAndCustomEntries() {
        List<VoicePunctuationRules.Rule> rules = new ArrayList<>(VoicePunctuationRules.defaults());
        rules.add(0, new VoicePunctuationRules.Rule("chấm chấm chấm", "…", true, false));
        rules.set(rules.size() - 1, rules.get(rules.size() - 1).withEnabled(false));
        List<VoicePunctuationRules.Rule> parsed =
                VoicePunctuationRules.parse(VoicePunctuationRules.serialize(rules));
        assertEquals(rules.size(), parsed.size());
        assertEquals("chấm chấm chấm", parsed.get(0).phrase);
        assertFalse(parsed.get(0).builtIn);
        assertFalse(parsed.get(parsed.size() - 1).enabled);
        VoicePunctuationRules.Rule newline = null;
        for (VoicePunctuationRules.Rule rule : parsed) {
            if (rule.phrase.equals("xuống dòng")) newline = rule;
        }
        assertEquals("\n", newline.mark);
        assertTrue(newline.builtIn);
        List<VoicePunctuationRules.Rule> active = VoicePunctuationRules.active(parsed);
        Set<String> keys = new HashSet<>(
                VoicePunctuationTransformer.trailingKeys("thế là chấm chấm chấm", active));
        assertEquals("Thế là… ", VoicePunctuationTransformer.transform(
                new String[] {"thế là chấm chấm chấm"}, "", active, keys, true).text);
        assertTrue(VoicePunctuationRules.parse("").size() > 10);
    }

    @Test
    public void delayLabelsUseQuarterSeconds() {
        assertEquals("0.25", BigDecimal.valueOf(250).movePointLeft(3).stripTrailingZeros()
                .toPlainString());
        assertEquals("2", BigDecimal.valueOf(2000).movePointLeft(3).stripTrailingZeros()
                .toPlainString());
        assertEquals(500, GboardVoiceExtrasSettings.DEFAULT_DELAY_MS);
        assertEquals(250, GboardVoiceExtrasSettings.sanitizeDelay(100));
        assertEquals(2000, GboardVoiceExtrasSettings.sanitizeDelay(5000));
        assertEquals(750, GboardVoiceExtrasSettings.sanitizeDelay(760));
    }

    private static Set<String> union(Set<String> a, List<String> b) {
        Set<String> all = new HashSet<>(a);
        all.addAll(b);
        return all;
    }

    @Test
    public void deleteWordRemovesTheWordSaidBeforeIt() {
        VoicePunctuationTransformer.Result result = VoicePunctuationTransformer.transform(
                new String[] {"xin chào bạn xóa từ tôi đi"}, "", RULES,
                new HashSet<>(VoicePunctuationTransformer.trailingKeys(
                        "xin chào bạn xóa từ", RULES)), true);
        assertEquals("Xin chào tôi đi", result.text);
        assertTrue(result.committedDeletes.isEmpty());
        assertEquals("Xin chào", paused("xin chào bạn xóa từ", ""));
        assertEquals("Xin chào", paused("xin chào bạn xoá từ", ""));
        assertEquals("Xin chào", paused("xin chào chấm xóa từ", ""));
        assertEquals("Một", paused("một hai ba xóa từ xóa từ", ""));
    }

    @Test
    public void deleteWordAtTheStartTargetsCommittedText() {
        Set<String> confirmed = new HashSet<>(
                VoicePunctuationTransformer.trailingKeys("xóa từ", RULES));
        VoicePunctuationTransformer.Result result = VoicePunctuationTransformer.transform(
                new String[] {"xóa từ tôi đi"}, "Xin chào bạn", RULES, confirmed, true);
        assertEquals("tôi đi", result.text);
        assertEquals(new ArrayList<>(confirmed), result.committedDeletes);
        VoicePunctuationTransformer.Result alone = VoicePunctuationTransformer.transform(
                new String[] {"xóa từ"}, "Xin chào bạn", RULES, confirmed, true);
        assertEquals("", alone.text);
        assertTrue(alone.changed);
    }

    @Test
    public void deleteWordTakesACount() {
        assertEquals("Một hai", paused("một hai ba bốn năm xóa 3 từ", ""));
        assertEquals("Một", paused("một hai ba bốn năm xoá bốn từ", ""));
        assertEquals("Một hai ba", paused("một hai ba bốn năm xóa hai từ", ""));
        assertEquals("Một hai ba bốn", paused("một hai ba bốn năm xóa một từ", ""));
        assertEquals("Một", paused("một hai ba bốn năm xóa tư từ", ""));
        assertEquals("Một", paused("một hai ba bốn năm xóa 3 từ xóa từ", ""));
    }

    @Test
    public void countedDeleteReachesIntoCommittedText() {
        Set<String> confirmed = new HashSet<>(
                VoicePunctuationTransformer.trailingKeys("bạn xóa 3 từ", RULES));
        VoicePunctuationTransformer.Result result = VoicePunctuationTransformer.transform(
                new String[] {"bạn xóa 3 từ"}, "Xin chào", RULES, confirmed, true);
        assertEquals("", result.text);
        // One word said in this hypothesis, two more taken from the field.
        assertEquals(2, result.committedDeletes.size());
        assertEquals(2, new HashSet<>(result.committedDeletes).size());
    }

    @Test
    public void unconfirmedDeleteWordStaysText() {
        VoicePunctuationTransformer.Result result = VoicePunctuationTransformer.transform(
                new String[] {"xóa từ điển"}, "", RULES, Collections.emptySet(), false);
        assertFalse(result.changed);
        assertEquals("xóa từ điển", result.text);
    }

    @Test
    public void dropLastWordKeepsTheRest() {
        assertEquals("Xin chào", VoicePunctuationTransformer.dropLastWord("Xin chào bạn "));
        assertEquals("Xin chào", VoicePunctuationTransformer.dropLastWord("Xin chào."));
        assertEquals("Dòng một", VoicePunctuationTransformer.dropLastWord("Dòng một\n"));
        assertEquals("", VoicePunctuationTransformer.dropLastWord("một"));
        assertNull(VoicePunctuationTransformer.dropLastWord("  "));
        assertNull(VoicePunctuationTransformer.dropLastWord(""));
    }

    @Test
    public void savedListsGainTheDeleteWordCommandOnce() {
        List<VoicePunctuationRules.Rule> legacy = new ArrayList<>();
        legacy.add(new VoicePunctuationRules.Rule("chấm", ".", true, true));
        String old = "1b\tchấm\t.\n";
        List<VoicePunctuationRules.Rule> upgraded = VoicePunctuationRules.parse(old);
        assertEquals(3, upgraded.size());
        assertEquals(VoicePunctuationRules.Kind.DELETE_WORD, upgraded.get(1).kind);
        String saved = VoicePunctuationRules.serialize(legacy);
        assertEquals(1, VoicePunctuationRules.parse(saved).size());
    }
}
