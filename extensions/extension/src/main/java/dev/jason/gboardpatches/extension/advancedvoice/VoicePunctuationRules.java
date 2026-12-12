package dev.jason.gboardpatches.extension.advancedvoice;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Spoken phrase to mark table for voice typing: the built-in entries plus the user's own. */
public final class VoicePunctuationRules {
    /** How a mark joins the words around it. */
    public enum Kind {
        /** Sticks to the word before and is followed by one space: . , ; : ? ! … ) */
        CLOSING,
        /** Has a space before and sticks to the word after: ( [ { « “ */
        OPENING,
        NEWLINE,
        SPACE,
        /** Kept as a word of its own, with the spaces the speech had: - / & ... */
        OTHER,
        /** Not a mark: removes the word said before the phrase. */
        DELETE_WORD
    }

    /** Mark that makes a phrase a command removing the previous word ("xóa từ"). */
    public static final String DELETE_WORD_MARK = "\u232B";

    public static final class Rule {
        public final String phrase;
        public final String mark;
        public final boolean enabled;
        public final boolean builtIn;
        final String[] words;
        final String key;
        public final Kind kind;
        /** Words a delete command removes: "xóa 5 từ" gives 5. */
        final int count;

        public Rule(String phrase, String mark, boolean enabled, boolean builtIn) {
            this.phrase = cleanPhrase(phrase);
            this.mark = mark == null ? "" : mark;
            this.enabled = enabled;
            this.builtIn = builtIn;
            String normalized = normalize(this.phrase);
            this.words = normalized.isEmpty() ? new String[0] : normalized.split(" ");
            this.key = normalized;
            this.kind = kindOf(this.mark);
            this.count = 1;
        }

        /** The delete command with a number of words after its first word. */
        private Rule(Rule base, String number, int count) {
            String[] counted = new String[base.words.length + 1];
            counted[0] = base.words[0];
            counted[1] = number;
            System.arraycopy(base.words, 1, counted, 2, base.words.length - 1);
            this.phrase = String.join(" ", counted);
            this.mark = base.mark;
            this.enabled = base.enabled;
            this.builtIn = base.builtIn;
            this.words = counted;
            this.key = this.phrase;
            this.kind = base.kind;
            this.count = count;
        }

        Rule withEnabled(boolean value) {
            return new Rule(phrase, mark, value, builtIn);
        }

        boolean usable() {
            return enabled && words.length > 0 && !mark.isEmpty();
        }
    }

    private static final String CLOSING_CHARS = ".,;:?!…)]}»”%";
    private static final String OPENING_CHARS = "([{«“";
    private static final String SENTENCE_END_CHARS = ".?!…";

    private static final String[][] DEFAULTS = {
            {"dấu chấm phẩy", ";"},
            {"dấu chấm hỏi", "?"},
            {"dấu chấm than", "!"},
            {"dấu hỏi chấm", "?"},
            {"dấu hai chấm", ":"},
            {"dấu ba chấm", "…"},
            {"chấm phẩy", ";"},
            {"chấm hỏi", "?"},
            {"hỏi chấm", "?"},
            {"chấm than", "!"},
            {"hai chấm", ":"},
            {"ba chấm", "…"},
            {"dấu chấm", "."},
            {"dấu phẩy", ","},
            {"mở ngoặc", "("},
            {"đóng ngoặc", ")"},
            {"gạch ngang", "-"},
            {"xóa từ", DELETE_WORD_MARK},
            {"xoá từ", DELETE_WORD_MARK},
            {"dấu cách", " "},
            {"khoảng trắng", " "},
            {"xuống dòng", "\n"},
            {"chấm", "."},
            {"phẩy", ","},
            {"cách", " "},
    };

    /** Built-ins added after the first release: merged into lists saved before them. */
    private static final String[] ADDED_IN_V2 = {"xóa từ", "xoá từ"};
    private static final String VERSION_LINE = "v2";

    private VoicePunctuationRules() {}

    public static List<Rule> defaults() {
        List<Rule> rules = new ArrayList<>(DEFAULTS.length);
        for (String[] entry : DEFAULTS) {
            rules.add(new Rule(entry[0], entry[1], true, true));
        }
        return rules;
    }

    /**
     * Stored form: a version line, then one rule a line, "flags TAB phrase TAB mark"; flags
     * "1"/"0" plus "b".
     */
    public static String serialize(List<Rule> rules) {
        StringBuilder out = new StringBuilder(VERSION_LINE).append('\n');
        for (Rule rule : rules) {
            if (rule.phrase.isEmpty() || rule.mark.isEmpty()) continue;
            out.append(rule.enabled ? '1' : '0');
            if (rule.builtIn) out.append('b');
            out.append('\t').append(rule.phrase).append('\t').append(escape(rule.mark)).append('\n');
        }
        return out.toString();
    }

    /** The stored list, or the defaults when nothing usable is stored. */
    public static List<Rule> parse(String stored) {
        if (stored == null || stored.trim().isEmpty()) return defaults();
        List<Rule> rules = new ArrayList<>();
        String[] lines = stored.split("\n");
        boolean current = lines.length > 0 && VERSION_LINE.equals(lines[0].trim());
        for (String line : lines) {
            String[] parts = line.split("\t", -1);
            if (parts.length != 3) continue;
            String mark = unescape(parts[2]);
            Rule rule = new Rule(parts[1], mark, parts[0].startsWith("1"),
                    parts[0].indexOf('b') >= 0);
            if (rule.words.length > 0 && !rule.mark.isEmpty()) rules.add(rule);
        }
        if (rules.isEmpty()) return defaults();
        if (!current) addMissing(rules, ADDED_IN_V2);
        return rules;
    }

    /** Appends the named built-ins the list does not have yet, enabled. */
    private static void addMissing(List<Rule> rules, String[] phrases) {
        for (String phrase : phrases) {
            String key = normalize(phrase);
            boolean present = false;
            for (Rule rule : rules) {
                if (rule.key.equals(key)) {
                    present = true;
                    break;
                }
            }
            if (present) continue;
            for (String[] entry : DEFAULTS) {
                if (entry[0].equals(phrase)) rules.add(new Rule(entry[0], entry[1], true, true));
            }
        }
    }

    /** Spoken numbers a delete command takes ("xóa năm từ"), their value at their index. */
    private static final String[] NUMBER_WORDS = {
            "", "một", "hai", "ba", "bốn", "năm", "sáu", "bảy", "tám", "chín", "mười"};
    private static final int MAX_DELETE_COUNT = 50;

    /** Enabled rules, longest phrase first so "chấm hỏi" wins over "chấm". */
    public static List<Rule> active(List<Rule> rules) {
        List<Rule> active = new ArrayList<>();
        for (Rule rule : rules) {
            if (!rule.usable()) continue;
            active.add(rule);
            if (rule.kind == Kind.DELETE_WORD && rule.words.length >= 2) {
                // "xóa từ" also takes a count: "xóa 5 từ", "xoá năm từ", "xóa tư từ".
                for (int count = 1; count <= MAX_DELETE_COUNT; count++) {
                    active.add(new Rule(rule, Integer.toString(count), count));
                }
                for (int count = 1; count < NUMBER_WORDS.length; count++) {
                    active.add(new Rule(rule, NUMBER_WORDS[count], count));
                }
                active.add(new Rule(rule, "tư", 4));
            }
        }
        Collections.sort(active, (a, b) -> Integer.compare(b.words.length, a.words.length));
        return active;
    }

    public static Kind kindOf(String mark) {
        if (mark == null || mark.isEmpty()) return Kind.OTHER;
        if (DELETE_WORD_MARK.equals(mark)) return Kind.DELETE_WORD;
        if (mark.indexOf('\n') >= 0) return Kind.NEWLINE;
        if (mark.trim().isEmpty()) return Kind.SPACE;
        if (allIn(mark, CLOSING_CHARS)) return Kind.CLOSING;
        if (allIn(mark, OPENING_CHARS)) return Kind.OPENING;
        return Kind.OTHER;
    }

    static boolean endsSentence(char c) {
        return SENTENCE_END_CHARS.indexOf(c) >= 0;
    }

    static boolean isOpening(char c) {
        return OPENING_CHARS.indexOf(c) >= 0 || c == '"' || c == '\'';
    }

    public static boolean isValidPhrase(String phrase) {
        String clean = cleanPhrase(phrase);
        return !clean.isEmpty() && clean.length() <= 40;
    }

    public static boolean isValidMark(String mark) {
        return mark != null && !mark.isEmpty() && mark.length() <= 8 && mark.indexOf('\t') < 0;
    }

    static String cleanPhrase(String phrase) {
        if (phrase == null) return "";
        return phrase.replace('\t', ' ').replace('\n', ' ').trim().replaceAll("\\s+", " ");
    }

    static String normalize(String text) {
        if (text == null) return "";
        return Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT).trim()
                .replaceAll("\\s+", " ");
    }

    private static boolean allIn(String text, String allowed) {
        for (int index = 0; index < text.length(); index++) {
            if (allowed.indexOf(text.charAt(index)) < 0) return false;
        }
        return true;
    }

    private static String escape(String mark) {
        return mark.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t");
    }

    private static String unescape(String stored) {
        StringBuilder out = new StringBuilder(stored.length());
        for (int index = 0; index < stored.length(); index++) {
            char c = stored.charAt(index);
            if (c == '\\' && index + 1 < stored.length()) {
                char next = stored.charAt(++index);
                out.append(next == 'n' ? '\n' : next == 't' ? '\t' : next);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
