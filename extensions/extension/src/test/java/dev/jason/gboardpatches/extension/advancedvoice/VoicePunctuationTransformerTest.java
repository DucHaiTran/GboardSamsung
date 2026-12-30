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

    @Test
    public void reportsTheLastMarkToCommitAt() {
        Set<String> confirmed = new HashSet<>(
                VoicePunctuationTransformer.trailingKeys("ok rồi xuống dòng", RULES));
        VoicePunctuationTransformer.Result result = VoicePunctuationTransformer.transform(
                new String[] {"ok rồi xuống dòng bắt đầu"}, "", RULES, confirmed, true);
        assertEquals("Ok rồi\nBắt đầu", result.text);
        assertEquals(4, result.commitWords);
        assertEquals("Ok rồi\n", result.text.substring(0, result.commitEnd));
        assertTrue(result.tailVerbatim);

        confirmed = new HashSet<>(VoicePunctuationTransformer.trailingKeys("tôi đi chấm", RULES));
        result = VoicePunctuationTransformer.transform(
                new String[] {"tôi đi chấm"}, "", RULES, confirmed, true);
        assertEquals("Tôi đi. ", result.text);
        assertEquals(3, result.commitWords);
        assertEquals(result.text.length(), result.commitEnd);

        VoicePunctuationTransformer.Result plain = VoicePunctuationTransformer.transform(
                new String[] {"ok rồi"}, "", RULES, confirmed, true);
        assertEquals(-1, plain.commitWords);
        assertEquals(-1, plain.commitEnd);
        assertTrue(plain.tailVerbatim);
    }

    @Test
    public void lastMarkIsOneADeleteLeft() {
        String raw = "a xuống dòng b xuống dòng xóa từ";
        Set<String> confirmed = new HashSet<>(
                VoicePunctuationTransformer.trailingKeys("a xuống dòng", RULES));
        confirmed.addAll(VoicePunctuationTransformer.trailingKeys(raw, RULES));
        VoicePunctuationTransformer.Result result = VoicePunctuationTransformer.transform(
                new String[] {raw}, "", RULES, confirmed, true);
        assertEquals("A\nB", result.text);
        assertEquals(3, result.commitWords);
        assertEquals(2, result.commitEnd);
        assertFalse(result.tailVerbatim);
    }

    @Test
    public void commitsLongTextButItsLastWords() {
        String raw = "giao diện file trên cả desktop và mobile cần có thêm tùy chọn";
        VoicePunctuationTransformer.Result result = VoicePunctuationTransformer.transform(
                new String[] {raw}, "", RULES, new HashSet<>(), true);
        int[] commit = VoicePunctuationTransformer.earlyCommit(
                raw, result, 36, 4, Integer.MAX_VALUE);
        assertEquals(9, commit[0]);
        assertEquals("Giao diện file trên cả desktop và mobile cần ",
                result.text.substring(0, commit[1]));
        // A phrase still waiting for the pause stays composing.
        assertEquals(7, VoicePunctuationTransformer.earlyCommit(raw, result, 36, 4, 7)[0]);

        String shortRaw = "giao diện file";
        assertNull(VoicePunctuationTransformer.earlyCommit(shortRaw,
                VoicePunctuationTransformer.transform(
                        new String[] {shortRaw}, "", RULES, new HashSet<>(), true),
                36, 4, Integer.MAX_VALUE));
    }

    @Test
    public void commitsLongTextAfterTheLastMark() {
        String said = "hôm nay trời đẹp chấm";
        Set<String> confirmed = new HashSet<>(VoicePunctuationTransformer.trailingKeys(said, RULES));
        String raw = said + " chúng ta đi chơi công viên rồi ăn kem nhé";
        VoicePunctuationTransformer.Result result = VoicePunctuationTransformer.transform(
                new String[] {raw}, "", RULES, confirmed, true);
        assertEquals("Hôm nay trời đẹp. Chúng ta đi chơi công viên rồi ăn kem nhé", result.text);
        int[] commit = VoicePunctuationTransformer.earlyCommit(
                raw, result, 36, 4, Integer.MAX_VALUE);
        assertEquals(11, commit[0]);
        assertEquals("Hôm nay trời đẹp. Chúng ta đi chơi công viên ",
                result.text.substring(0, commit[1]));
    }

    @Test
    public void givesTheLastWordsOfCommittedText() {
        assertArrayEquals(new String[] {"đẹp", "chấm"},
                VoicePunctuationTransformer.lastWords("hôm nay trời đẹp chấm chúng", 5, 2));
        assertArrayEquals(new String[] {"hôm"},
                VoicePunctuationTransformer.lastWords("hôm nay", 1, 2));
    }

    @Test
    public void findsTheEndOfACommittedLineAfterRewrites() {
        String[] phrase = {"xuống", "dòng"};
        assertEquals(4, VoicePunctuationTransformer.lineEnd(
                "ok rồi xuống dòng bắt đầu", 4, phrase));
        // The recognizer merged two words before the phrase, or split one.
        assertEquals(3, VoicePunctuationTransformer.lineEnd("okay xuống dòng bắt đầu", 4, phrase));
        assertEquals(5, VoicePunctuationTransformer.lineEnd("ok à rồi xuống dòng bắt", 4, phrase));
        assertEquals(-1, VoicePunctuationTransformer.lineEnd("hãy lưu nội dung", 4, phrase));
    }

    @Test
    public void dropsTheWordsOfACommittedLine() {
        assertArrayEquals(new String[] {"bắt đầu"}, VoicePunctuationTransformer.dropWords(
                new String[] {"ok rồi xuống dòng bắt đầu"}, 4));
        assertArrayEquals(new String[] {"", "đi"}, VoicePunctuationTransformer.dropWords(
                new String[] {"ok xuống dòng ", "đi"}, 3));
        assertArrayEquals(new String[] {"", "đi"}, VoicePunctuationTransformer.dropWords(
                new String[] {"ok xuống", " dòng đi"}, 3));
        assertArrayEquals(new String[] {""}, VoicePunctuationTransformer.dropWords(
                new String[] {"ok xuống dòng"}, 3));
        assertArrayEquals(new String[] {"ok"}, VoicePunctuationTransformer.dropWords(
                new String[] {"ok"}, 0));
    }

    @Test
    public void tellsANewUtteranceFromTheSameOne() {
        String[] phrase = {"xuống", "dòng"};
        String then = "ok rồi xuống dòng";
        assertFalse(VoicePunctuationTransformer.continuesUtterance("hãy", then, 4, phrase));
        assertFalse(VoicePunctuationTransformer.continuesUtterance(
                "hãy lưu nội dung sửa", then, 4, phrase));
        assertFalse(VoicePunctuationTransformer.continuesUtterance("ok", then, 4, phrase));
        assertTrue(VoicePunctuationTransformer.continuesUtterance(
                "ok rồi xuống dòng", then, 4, phrase));
        assertTrue(VoicePunctuationTransformer.continuesUtterance(
                "okay xuống dòng bắt đầu", then, 4, phrase));
        // The phrase itself rewritten: most words are still there.
        assertTrue(VoicePunctuationTransformer.continuesUtterance(
                "ok rồi xuống đồng bắt đầu", then, 4, phrase));
        assertFalse(VoicePunctuationTransformer.continuesUtterance(
                "thể hiện một đoạn tin nhắn mới",
                "khi một lúc lâu mới mở lại thì nó hai chấm xuống dòng", 12, phrase));
    }

    @Test
    public void renumbersKeysAfterACommittedLine() {
        String raw = "ok xuống dòng bắt đầu chấm";
        List<String> keys = new ArrayList<>(
                VoicePunctuationTransformer.trailingKeys("ok xuống dòng", RULES));
        keys.addAll(VoicePunctuationTransformer.trailingKeys(raw, RULES));
        assertEquals(VoicePunctuationTransformer.trailingKeys("bắt đầu chấm", RULES),
                VoicePunctuationTransformer.shiftKeys(raw, 3, keys, RULES, false));

        String deleting = "ok xuống dòng xóa từ";
        List<String> pending = new ArrayList<>(
                VoicePunctuationTransformer.trailingKeys(deleting, RULES));
        pending.add(pending.get(pending.size() - 1) + "#1");
        List<String> shifted = VoicePunctuationTransformer.shiftKeys(
                deleting, 3, pending, RULES, true);
        String delete = VoicePunctuationTransformer.trailingKeys("xóa từ", RULES).get(0);
        assertEquals(java.util.Arrays.asList("~" + pending.get(0), delete, delete + "#1"),
                shifted);
    }

    @Test
    public void takesGboardsCaseButWhereASentenceOrLineStarts() {
        // Gboard lowercases the capitals the recognizer gives inside a sentence...
        assertEquals("Không biết đã được chưa nhưng mà cứ nói đã:",
                VoicePunctuationTransformer.caseFrom(
                        "Không biết đã được chưa nhưng mà cứ nói đã:",
                        "Không biết đã được chưa Nhưng mà cứ nói đã:"));
        // ...but misses line starts, and cases the first word by its own reading.
        assertEquals("Tiếp tục đi tôi không biết", VoicePunctuationTransformer.caseFrom(
                "tiếp tục đi tôi không biết", "Tiếp tục đi Tôi không biết"));
        assertEquals("phải sợ", VoicePunctuationTransformer.caseFrom("Phải sợ", "phải sợ"));
        assertEquals("đã:\nVâng và",
                VoicePunctuationTransformer.caseFrom("đã:\u2028vâng và", "đã:\nVâng và"));
        assertEquals("đã:\u2028Vâng và",
                VoicePunctuationTransformer.caseFrom("đã:\u2028vâng và", "đã:\u2028Vâng và"));
        assertEquals("trời đẹp. Chúng ta đi", VoicePunctuationTransformer.caseFrom(
                "trời đẹp. chúng ta đi", "trời đẹp. Chúng ta đi"));
        // Text Gboard does not show yet keeps its own case.
        assertEquals("Ok rồi\n", VoicePunctuationTransformer.caseFrom("ok", "Ok rồi\n"));
    }

    @Test
    public void dropsTextTypedAgainWhenTheMicStops() {
        String head = "Thế lớp discovery 1 thì học ";
        String rest = "vào buổi nào em";
        assertEquals(rest, VoicePunctuationTransformer.withoutRepeat(head + rest, head, rest));
        // Gboard adds marks and changes case as it commits, or keeps only the end.
        assertEquals("Vào buổi nào em?", VoicePunctuationTransformer.withoutRepeat(
                "thế lớp Discovery 1, thì học, Vào buổi nào em?", head, rest));
        assertEquals("vào buổi nào em", VoicePunctuationTransformer.withoutRepeat(
                "1 thì học vào buổi nào em", head, rest));
        // Nothing was left composing.
        assertEquals("", VoicePunctuationTransformer.withoutRepeat(
                "Vào buổi nào em? ", "vào buổi nào em? ", ""));
        // Not a repeat.
        assertNull(VoicePunctuationTransformer.withoutRepeat(rest, head, rest));
        assertNull(VoicePunctuationTransformer.withoutRepeat("Vào buổi nào em?", head, rest));
        assertNull(VoicePunctuationTransformer.withoutRepeat("dạ " + rest, head, rest));
        assertNull(VoicePunctuationTransformer.withoutRepeat("a", head, ""));
    }

    @Test
    public void casesTheFirstLetterOfTextWithAddedMarks() {
        assertTrue(VoicePunctuationTransformer.sameWords(
                "Không nhắn, tắt mic.", "không nhắn tắt mic"));
        assertFalse(VoicePunctuationTransformer.sameWords("không nhắn", "không nhắn tắt"));
        assertEquals("không nhắn, tắt mic.", VoicePunctuationTransformer.firstLetterFrom(
                "Không nhắn, tắt mic.", "không nhắn tắt mic"));
        // Another letter: left alone.
        assertEquals("Khi", VoicePunctuationTransformer.firstLetterFrom("Khi", "nhắn"));
    }
}
