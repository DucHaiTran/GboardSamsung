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
        OTHER
    }

    public static final class Rule {
        public final String phrase;
        public final String mark;
        public final boolean enabled;
        public final boolean builtIn;
        final String[] words;
        final String key;
        public final Kind kind;

        public Rule(String phrase, String mark, boolean enabled, boolean builtIn) {
            this.phrase = cleanPhrase(phrase);
            this.mark = mark == null ? "" : mark;
            this.enabled = enabled;
            this.builtIn = builtIn;
            String normalized = normalize(this.phrase);
            this.words = normalized.isEmpty() ? new String[0] : normalized.split(" ");
            this.key = normalized;
            this.kind = kindOf(this.mark);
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
            {"dấu cách", " "},
            {"khoảng trắng", " "},
            {"xuống dòng", "\n"},
            {"chấm", "."},
            {"phẩy", ","},
            {"cách", " "},
    };

    private VoicePunctuationRules() {}

    public static List<Rule> defaults() {
        List<Rule> rules = new ArrayList<>(DEFAULTS.length);
        for (String[] entry : DEFAULTS) {
            rules.add(new Rule(entry[0], entry[1], true, true));
        }
        return rules;
    }

    /** Stored form: one rule a line, "flags TAB phrase TAB mark"; flags "1"/"0" plus "b". */
    public static String serialize(List<Rule> rules) {
        StringBuilder out = new StringBuilder();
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
        for (String line : stored.split("\n")) {
            String[] parts = line.split("\t", -1);
            if (parts.length != 3) continue;
            String mark = unescape(parts[2]);
            Rule rule = new Rule(parts[1], mark, parts[0].startsWith("1"),
                    parts[0].indexOf('b') >= 0);
            if (rule.words.length > 0 && !rule.mark.isEmpty()) rules.add(rule);
        }
        return rules.isEmpty() ? defaults() : rules;
    }

    /** Enabled rules, longest phrase first so "chấm hỏi" wins over "chấm". */
    public static List<Rule> active(List<Rule> rules) {
        List<Rule> active = new ArrayList<>();
        for (Rule rule : rules) {
            if (rule.usable()) active.add(rule);
        }
        Collections.sort(active, (a, b) -> Integer.compare(b.words.length, a.words.length));
        return active;
    }

    public static Kind kindOf(String mark) {
        if (mark == null || mark.isEmpty()) return Kind.OTHER;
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
