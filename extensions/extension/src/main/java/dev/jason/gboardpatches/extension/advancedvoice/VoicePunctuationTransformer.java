package dev.jason.gboardpatches.extension.advancedvoice;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * Turns spoken punctuation in a voice typing hypothesis into marks before Gboard shows it.
 *
 * <p>A phrase is only turned into its mark once it has been confirmed: it ended the hypothesis
 * and the speaker paused there. Confirmed phrases are remembered by word position, so the
 * recognizer's later, longer hypotheses keep them converted. Marks get the spacing typed text
 * has, and sentences and new lines start with a capital letter.
 */
final class VoicePunctuationTransformer {
    static final class Token {
        final int start;
        final int end;
        final String norm;

        Token(int start, int end, String norm) {
            this.start = start;
            this.end = end;
            this.norm = norm;
        }
    }

    static final class Result {
        final String text;
        final String[] segments;
        final boolean changed;
        /** Keys of "delete word" commands with no word before them here: theirs is committed. */
        final List<String> committedDeletes;
        /**
         * The last mark of text the text before may be committed at (".", ",", ":", a line
         * break, "("…): words of the hypothesis through its phrase, and the offset in text just
         * after it; -1 when there is none.
         */
        int commitWords = -1;
        int commitEnd = -1;
        /** Raw offset where the text after that mark (or all of it) comes from. */
        int tailRawStart;
        /** The text after that mark is the hypothesis as said: no mark, no deleted word. */
        boolean tailVerbatim;

        Result(String text, String[] segments, boolean changed, List<String> committedDeletes) {
            this.text = text;
            this.segments = segments;
            this.changed = changed;
            this.committedDeletes = committedDeletes;
        }
    }

    private static final class Occurrence {
        final int first;
        final VoicePunctuationRules.Rule rule;

        Occurrence(int first, VoicePunctuationRules.Rule rule) {
            this.first = first;
            this.rule = rule;
        }
    }

    private static final class Piece {
        final int rawStart;
        final int rawEnd;
        String text;
        /** Same length as its raw range, so it can be split at segment borders. */
        final boolean verbatim;
        /** Raw offset whose segment gets a replaced piece: the phrase's last character. */
        final int anchor;
        /** For a mark the text may be committed after: words of the hypothesis through it. */
        int commitWords = -1;

        Piece(int rawStart, int rawEnd, String text, boolean verbatim) {
            this(rawStart, rawEnd, text, verbatim, Math.max(rawStart, rawEnd - 1));
        }

        Piece(int rawStart, int rawEnd, String text, boolean verbatim, int anchor) {
            this.rawStart = rawStart;
            this.rawEnd = rawEnd;
            this.text = text;
            this.verbatim = verbatim;
            this.anchor = anchor;
        }
    }

    private VoicePunctuationTransformer() {}

    static List<Token> tokenize(String raw) {
        List<Token> tokens = new ArrayList<>();
        int index = 0;
        int length = raw.length();
        while (index < length) {
            while (index < length && Character.isWhitespace(raw.charAt(index))) index++;
            int start = index;
            while (index < length && !Character.isWhitespace(raw.charAt(index))) index++;
            if (index > start) {
                tokens.add(new Token(start, index, Normalizer.normalize(
                        raw.substring(start, index), Normalizer.Form.NFC)
                        .toLowerCase(Locale.ROOT)));
            }
        }
        return tokens;
    }

    /**
     * Where to commit text that has stayed composing too long, keeping its last keepWords
     * words composing (the recognizer may still change them) and no word from limitWords on:
     * the number of words of raw committed and the offset in result's text just after them.
     * Null when the text after the last mark is not over maxChars long, or holds marks or
     * deleted words.
     */
    static int[] earlyCommit(String raw, Result result, int maxChars, int keepWords,
            int limitWords) {
        if (!result.tailVerbatim) return null;
        int tailStart = Math.max(0, result.commitEnd);
        if (tailStart > result.text.length()) return null;
        if (result.text.length() - tailStart <= maxChars) return null;
        List<Token> tokens = tokenize(raw == null ? "" : raw);
        int first = Math.min(tokens.size() - keepWords, limitWords);
        if (first <= Math.max(0, result.commitWords) || first >= tokens.size()) return null;
        int rawStart = tokens.get(first).start;
        if (rawStart < result.tailRawStart) return null;
        int end = tailStart + rawStart - result.tailRawStart;
        if (end <= tailStart || end > result.text.length()) return null;
        return new int[] {first, end};
    }

    /**
     * ours, the text Gboard was handed, with each letter in the case Gboard shows it in (theirs:
     * the same text but for case, maybe shorter), but for the first letter of the text and of
     * each sentence or line, where ours decides. Gboard re-cases voice text as it composes it: it
     * lowercases the capitals the recognizer gives words it takes for sentence starts, and cases
     * the first word by its own reading of the text before, which misses line breaks.
     */
    static String caseFrom(String theirs, String ours) {
        if (theirs == null || ours == null) return ours;
        char[] chars = ours.toCharArray();
        boolean first = true;
        for (int index = 0; index < chars.length; index++) {
            char c = chars[index];
            if (!Character.isLetter(c)) continue;
            boolean wordStart = index == 0 || Character.isWhitespace(chars[index - 1])
                    || VoicePunctuationRules.isOpening(chars[index - 1]);
            boolean ourCase = first || (wordStart && startsSentence(chars, index, null));
            first = false;
            if (ourCase || index >= theirs.length()) continue;
            char their = theirs.charAt(index);
            if (Character.toLowerCase(their) == Character.toLowerCase(c)
                    || Character.toUpperCase(their) == Character.toUpperCase(c)) {
                chars[index] = their;
            }
        }
        return new String(chars);
    }

    /** The words of text without the marks around them; tokens of only marks are left out. */
    private static List<Token> plainWords(String text) {
        List<Token> words = new ArrayList<>();
        for (Token token : tokenize(text == null ? "" : text)) {
            String norm = token.norm;
            int start = 0;
            int end = norm.length();
            while (start < end && !isWordCodePoint(norm.charAt(start))) start++;
            while (end > start && !isWordCodePoint(norm.charAt(end - 1))) end--;
            if (end > start) {
                words.add(new Token(token.start, token.end, norm.substring(start, end)));
            }
        }
        return words;
    }

    private static boolean sameWords(List<Token> a, int from, List<Token> b, int at, int count) {
        for (int index = 0; index < count; index++) {
            if (!a.get(from + index).norm.equals(b.get(at + index).norm)) return false;
        }
        return true;
    }

    /** Whether the texts are the same words but for case and marks. */
    static boolean sameWords(String a, String b) {
        List<Token> first = plainWords(a);
        List<Token> second = plainWords(b);
        return first.size() == second.size() && sameWords(first, 0, second, 0, first.size());
    }

    /**
     * got, which Gboard typed after head for what should have been rest, without the words of
     * head it starts with: it typed head (or the end of it) a second time. Null when got is not
     * that. Marks and case may differ.
     */
    static String withoutRepeat(String got, String head, String rest) {
        List<Token> gotWords = plainWords(got);
        List<Token> headWords = plainWords(head);
        List<Token> restWords = plainWords(rest);
        int repeated = gotWords.size() - restWords.size();
        if (repeated <= 0 || repeated > headWords.size()) return null;
        if (!sameWords(gotWords, 0, headWords, headWords.size() - repeated, repeated)) return null;
        if (!sameWords(gotWords, repeated, restWords, 0, restWords.size())) return null;
        return restWords.isEmpty() ? "" : got.substring(gotWords.get(repeated).start);
    }

    /** text with its first letter in the case of ours' first letter, when they are the same. */
    static String firstLetterFrom(String text, String ours) {
        int at = firstLetter(text);
        int from = firstLetter(ours);
        if (at < 0 || from < 0) return text;
        char letter = ours.charAt(from);
        if (Character.toLowerCase(letter) != Character.toLowerCase(text.charAt(at))) return text;
        return text.substring(0, at) + letter + text.substring(at + 1);
    }

    private static int firstLetter(String text) {
        for (int index = 0; index < text.length(); index++) {
            if (Character.isLetter(text.charAt(index))) return index;
        }
        return -1;
    }

    /** The last count words of raw's first words words, normalized. */
    static String[] lastWords(String raw, int words, int count) {
        List<Token> tokens = tokenize(raw == null ? "" : raw);
        int end = Math.max(0, Math.min(words, tokens.size()));
        int start = Math.max(0, end - count);
        String[] out = new String[end - start];
        for (int index = start; index < end; index++) out[index - start] = tokens.get(index).norm;
        return out;
    }

    /**
     * Where the words a committed line took end in raw: at words, unless the recognizer has since
     * rewritten words before them so that phrase, which ended that line, now ends a few words
     * earlier or later. -1 when the phrase is not found there.
     */
    static int lineEnd(String raw, int words, String[] phrase) {
        List<Token> tokens = tokenize(raw == null ? "" : raw);
        if (phrase == null || phrase.length == 0) return words <= tokens.size() ? words : -1;
        if (endsWith(tokens, words, phrase)) return words;
        for (int delta = 1; delta <= 3; delta++) {
            if (endsWith(tokens, words - delta, phrase)) return words - delta;
            if (endsWith(tokens, words + delta, phrase)) return words + delta;
        }
        return -1;
    }

    /** The segments without their first words and the spaces after them; as many segments. */
    static String[] dropWords(String[] segments, int words) {
        StringBuilder joined = new StringBuilder();
        for (String segment : segments) joined.append(segment == null ? "" : segment);
        String raw = joined.toString();
        List<Token> tokens = tokenize(raw);
        int offset = words <= 0 ? 0 : words >= tokens.size() ? raw.length() : tokens.get(words).start;
        String[] out = new String[segments.length];
        int position = 0;
        for (int index = 0; index < segments.length; index++) {
            String segment = segments[index] == null ? "" : segments[index];
            int start = Math.max(0, Math.min(segment.length(), offset - position));
            out[index] = segment.substring(start);
            position += segment.length();
        }
        return out;
    }

    private static boolean endsWith(List<Token> tokens, int end, String[] phrase) {
        int first = end - phrase.length;
        if (first < 0 || end > tokens.size()) return false;
        for (int index = 0; index < phrase.length; index++) {
            if (!phrase[index].equals(tokens.get(first + index).norm)) return false;
        }
        return true;
    }

    /**
     * Whether raw goes on with the utterance whose first words words were committed as lines
     * from splitRaw, the last ending with phrase: that phrase is still about there, or half of
     * those words are, in that order. A new utterance starts with other words, and fewer.
     */
    static boolean continuesUtterance(String raw, String splitRaw, int words, String[] phrase) {
        if (words <= 0) return true;
        if (phrase != null && phrase.length > 0 && lineEnd(raw, words, phrase) >= 0) return true;
        List<Token> now = tokenize(raw == null ? "" : raw);
        List<Token> then = tokenize(splitRaw == null ? "" : splitRaw);
        int thenSize = Math.min(words, then.size());
        int nowSize = Math.min(now.size(), words + 3);
        int need = Math.max(1, (int) Math.ceil(thenSize * 0.5));
        if (nowSize < need) return false;
        // The longest common subsequence of the two word lists.
        int[] previous = new int[nowSize + 1];
        int[] current = new int[nowSize + 1];
        for (int i = 1; i <= thenSize; i++) {
            for (int j = 1; j <= nowSize; j++) {
                current[j] = then.get(i - 1).norm.equals(now.get(j - 1).norm)
                        ? previous[j - 1] + 1
                        : Math.max(previous[j], current[j - 1]);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[nowSize] >= need;
    }

    /**
     * Keys (made by key, maybe with a "#n" suffix) of phrases after the first words words of
     * raw, renumbered for raw without those words (see dropWords). Keys of phrases within those
     * words are left out, or with keepDropped kept with a "~" in front, so they match no key.
     */
    static List<String> shiftKeys(String raw, int words, Collection<String> keys,
            List<VoicePunctuationRules.Rule> active, boolean keepDropped) {
        List<Token> tokens = tokenize(raw == null ? "" : raw);
        int cut = Math.max(0, Math.min(words, tokens.size()));
        List<Token> rest = tokens.subList(cut, tokens.size());
        List<String> out = new ArrayList<>();
        for (String key : keys) {
            String shifted = shiftKey(tokens, rest, cut, key, "", active);
            int hash = key.lastIndexOf('#');
            if (shifted == null && hash > 0) {
                shifted = shiftKey(tokens, rest, cut, key.substring(0, hash),
                        key.substring(hash), active);
            }
            if (shifted != null && !shifted.isEmpty()) {
                out.add(shifted);
            } else if (keepDropped) {
                out.add("~" + key);
            }
        }
        return out;
    }

    /** The renumbered key; "" when its phrase is within the first cut words; null when none. */
    private static String shiftKey(List<Token> tokens, List<Token> rest, int cut, String key,
            String suffix, List<VoicePunctuationRules.Rule> active) {
        int colon = key.indexOf(':');
        if (colon <= 0) return null;
        int first;
        try {
            first = Integer.parseInt(key.substring(0, colon));
        } catch (NumberFormatException failure) {
            return null;
        }
        for (VoicePunctuationRules.Rule rule : active) {
            if (!matches(tokens, first, rule) || !key(tokens, first, rule).equals(key)) continue;
            return first < cut ? "" : key(rest, first - cut, rule) + suffix;
        }
        return null;
    }

    /** Identifies one phrase occurrence across the recognizer's successive hypotheses. */
    static String key(List<Token> tokens, int first, VoicePunctuationRules.Rule rule) {
        return first + ":" + rule.key + ":" + (first > 0 ? tokens.get(first - 1).norm : "");
    }

    private static boolean matches(List<Token> tokens, int first, VoicePunctuationRules.Rule rule) {
        if (first < 0 || first + rule.words.length > tokens.size()) return false;
        for (int index = 0; index < rule.words.length; index++) {
            if (!rule.words[index].equals(tokens.get(first + index).norm)) return false;
        }
        return true;
    }

    /** Keys of the phrases that end the text: "hai chấm xuống dòng" gives two. */
    static List<String> trailingKeys(String raw, List<VoicePunctuationRules.Rule> active) {
        List<String> keys = new ArrayList<>();
        if (raw == null || active.isEmpty()) return keys;
        List<Token> tokens = tokenize(raw);
        int end = tokens.size();
        while (end > 0) {
            VoicePunctuationRules.Rule found = null;
            for (VoicePunctuationRules.Rule rule : active) {
                if (matches(tokens, end - rule.words.length, rule)) {
                    found = rule;
                    break;
                }
            }
            if (found == null) break;
            int first = end - found.words.length;
            keys.add(0, key(tokens, first, found));
            end = first;
        }
        return keys;
    }

    /**
     * @param segments the recognizer's text pieces, joined they are the hypothesis
     * @param before   committed text before the hypothesis; null when unknown
     */
    static Result transform(String[] segments, String before,
            List<VoicePunctuationRules.Rule> active, Collection<String> confirmed,
            boolean capitalize) {
        StringBuilder joined = new StringBuilder();
        for (String segment : segments) joined.append(segment == null ? "" : segment);
        String raw = joined.toString();
        List<Token> tokens = tokenize(raw);

        List<Occurrence> occurrences = new ArrayList<>();
        if (!confirmed.isEmpty()) {
            int index = 0;
            while (index < tokens.size()) {
                VoicePunctuationRules.Rule found = null;
                for (VoicePunctuationRules.Rule rule : active) {
                    if (matches(tokens, index, rule)
                            && confirmed.contains(key(tokens, index, rule))) {
                        found = rule;
                        break;
                    }
                }
                if (found != null) {
                    occurrences.add(new Occurrence(index, found));
                    index += found.words.length;
                } else {
                    index++;
                }
            }
        }

        List<Piece> pieces = new ArrayList<>();
        int pos = 0;
        boolean atStart = before != null && (before.isEmpty()
                || Character.isWhitespace(before.charAt(before.length() - 1)));
        if (atStart) {
            int lead = 0;
            while (lead < raw.length() && Character.isWhitespace(raw.charAt(lead))) lead++;
            if (lead > 0) {
                pieces.add(new Piece(0, lead, "", false));
                pos = lead;
            }
        }
        List<String> committedDeletes = new ArrayList<>();
        for (Occurrence occurrence : occurrences) {
            Token firstToken = tokens.get(occurrence.first);
            Token lastToken = tokens.get(occurrence.first + occurrence.rule.words.length - 1);
            VoicePunctuationRules.Kind kind = occurrence.rule.kind;
            int phraseStart = Math.max(pos, firstToken.start);
            if (kind == VoicePunctuationRules.Kind.DELETE_WORD) {
                if (phraseStart > pos) {
                    pieces.add(new Piece(pos, phraseStart, raw.substring(pos, phraseStart), true));
                }
                String kept = joined(pieces);
                int remaining = occurrence.rule.count;
                while (remaining > 0) {
                    String shorter = dropLastWord(kept);
                    if (shorter == null) {
                        kept = "";
                        break;
                    }
                    kept = shorter;
                    remaining--;
                }
                if (remaining > 0) {
                    // Not that many words said before it in this hypothesis: the rest are
                    // in the field already, one entry per word.
                    String key = key(tokens, occurrence.first, occurrence.rule);
                    for (int word = 0; word < remaining; word++) {
                        committedDeletes.add(word == 0 ? key : key + "#" + word);
                    }
                }
                truncate(pieces, kept.length());
                int after = lastToken.end;
                if (kept.isEmpty() || kept.endsWith("\n")) {
                    while (after < raw.length() && Character.isWhitespace(raw.charAt(after))) {
                        after++;
                    }
                }
                pieces.add(new Piece(phraseStart, after, "", false, lastToken.end - 1));
                pos = after;
                continue;
            }
            int replaceFrom = phraseStart;
            boolean attachLeft = kind == VoicePunctuationRules.Kind.CLOSING
                    || kind == VoicePunctuationRules.Kind.NEWLINE
                    || kind == VoicePunctuationRules.Kind.SPACE;
            if (attachLeft) {
                while (replaceFrom > pos && Character.isWhitespace(raw.charAt(replaceFrom - 1))) {
                    replaceFrom--;
                }
            }
            if (replaceFrom > pos) {
                pieces.add(new Piece(pos, replaceFrom, raw.substring(pos, replaceFrom), true));
            }
            if (attachLeft) trimTrailingSpaces(pieces);
            int after = lastToken.end;
            String text;
            switch (kind) {
                case CLOSING:
                    while (after < raw.length() && Character.isWhitespace(raw.charAt(after))) {
                        after++;
                    }
                    text = occurrence.rule.mark + " ";
                    break;
                case NEWLINE:
                    while (after < raw.length() && Character.isWhitespace(raw.charAt(after))) {
                        after++;
                    }
                    text = "\n";
                    break;
                case OPENING:
                    while (after < raw.length() && Character.isWhitespace(raw.charAt(after))) {
                        after++;
                    }
                    text = occurrence.rule.mark;
                    break;
                case SPACE:
                    text = " ";
                    break;
                default:
                    text = occurrence.rule.mark;
                    break;
            }
            Piece piece = new Piece(replaceFrom, after, text, false, lastToken.end - 1);
            if (kind == VoicePunctuationRules.Kind.CLOSING || kind == VoicePunctuationRules.Kind.NEWLINE
                    || kind == VoicePunctuationRules.Kind.OPENING) {
                piece.commitWords = occurrence.first + occurrence.rule.words.length;
            }
            pieces.add(piece);
            pos = after;
        }
        if (pos < raw.length()) {
            pieces.add(new Piece(pos, raw.length(), raw.substring(pos), true));
        }

        if (capitalize) capitalize(pieces, before);

        StringBuilder out = new StringBuilder();
        for (Piece piece : pieces) out.append(piece.text);
        String text = out.toString();
        String[] result = split(pieces, segments, raw.length());
        Result converted = new Result(text, result, !text.equals(raw), committedDeletes);
        int offset = 0;
        int last = -1;
        for (int index = 0; index < pieces.size(); index++) {
            Piece piece = pieces.get(index);
            offset += piece.text.length();
            if (piece.commitWords > 0 && !piece.text.isEmpty()) {
                last = index;
                converted.commitWords = piece.commitWords;
                converted.commitEnd = offset;
                converted.tailRawStart = piece.rawEnd;
            }
        }
        converted.tailVerbatim = true;
        for (int index = last + 1; index < pieces.size(); index++) {
            Piece piece = pieces.get(index);
            boolean leadingSpace = index == 0 && piece.rawStart == 0 && piece.text.isEmpty();
            if (leadingSpace) {
                converted.tailRawStart = piece.rawEnd;
            } else if (!piece.verbatim || piece.text.length() != piece.rawEnd - piece.rawStart) {
                converted.tailVerbatim = false;
            }
        }
        return converted;
    }

    private static String joined(List<Piece> pieces) {
        StringBuilder out = new StringBuilder();
        for (Piece piece : pieces) out.append(piece.text);
        return out.toString();
    }

    /** Keeps the first length characters of the pieces' text. */
    private static void truncate(List<Piece> pieces, int length) {
        int remaining = length;
        for (Piece piece : pieces) {
            int size = piece.text.length();
            if (remaining >= size) {
                remaining -= size;
            } else {
                piece.text = piece.text.substring(0, remaining);
                remaining = 0;
            }
        }
    }

    /**
     * The text without its last word and the spaces around it, as "xóa từ" wants. A run of
     * symbols (a mark) or a line break counts as one word. Null when there is no word.
     */
    static String dropLastWord(String text) {
        if (text == null) return null;
        int index = text.length();
        while (index > 0 && isSpace(text.charAt(index - 1))) index--;
        if (index == 0) return null;
        if (text.charAt(index - 1) == '\n') {
            index--;
        } else {
            boolean word = isWordCodePoint(text.codePointBefore(index));
            while (index > 0) {
                int cp = text.codePointBefore(index);
                if (Character.isWhitespace(cp) || isWordCodePoint(cp) != word) break;
                index -= Character.charCount(cp);
            }
        }
        while (index > 0 && isSpace(text.charAt(index - 1))) index--;
        return text.substring(0, index);
    }

    private static boolean isSpace(char c) {
        return c != '\n' && Character.isWhitespace(c) || c == '\u00A0';
    }

    private static boolean isWordCodePoint(int cp) {
        if (Character.isLetterOrDigit(cp) || cp == '_') return true;
        int type = Character.getType(cp);
        return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
    }

    /** Drops spaces that a mark before this one left at the end of the output. */
    private static void trimTrailingSpaces(List<Piece> pieces) {
        for (int index = pieces.size() - 1; index >= 0; index--) {
            Piece piece = pieces.get(index);
            if (piece.verbatim) return;
            int end = piece.text.length();
            while (end > 0 && piece.text.charAt(end - 1) == ' ') end--;
            piece.text = piece.text.substring(0, end);
            if (end > 0) return;
        }
    }

    private static void capitalize(List<Piece> pieces, String before) {
        StringBuilder all = new StringBuilder();
        for (Piece piece : pieces) all.append(piece.text);
        String text = all.toString();
        char[] chars = text.toCharArray();
        boolean changed = false;
        for (int index = 0; index < chars.length; index++) {
            char c = chars[index];
            if (!Character.isLetter(c) || Character.isUpperCase(c)) continue;
            // Only the first letter of a word; the hypothesis itself starts a new word.
            if (index > 0 && !Character.isWhitespace(chars[index - 1])
                    && !VoicePunctuationRules.isOpening(chars[index - 1])) {
                continue;
            }
            if (startsSentence(chars, index, before)) {
                char upper = Character.toUpperCase(c);
                if (upper != c) {
                    chars[index] = upper;
                    changed = true;
                }
            }
        }
        if (!changed) return;
        int offset = 0;
        for (Piece piece : pieces) {
            int length = piece.text.length();
            piece.text = new String(chars, offset, length);
            offset += length;
        }
    }

    /** True when only spaces and opening marks stand between index and a sentence end. */
    private static boolean startsSentence(char[] chars, int index, String before) {
        // Voice typing puts a space between its text and the text before it.
        boolean sawSpace = index == 0;
        int cursor = index - 1;
        while (cursor >= 0) {
            char c = chars[cursor];
            if (c == '\n' || c == '\u2028') return true;
            if (Character.isWhitespace(c)) {
                sawSpace = true;
            } else if (!VoicePunctuationRules.isOpening(c)) {
                return sawSpace && VoicePunctuationRules.endsSentence(c);
            }
            cursor--;
        }
        if (before == null) return false;
        for (int at = before.length() - 1; at >= 0; at--) {
            char c = before.charAt(at);
            if (c == '\n' || c == '\u2028') return true;
            if (Character.isWhitespace(c)) {
                sawSpace = true;
            } else if (!VoicePunctuationRules.isOpening(c)) {
                return sawSpace && VoicePunctuationRules.endsSentence(c);
            }
        }
        return true; // start of the field
    }

    /** Gives every piece back to the segment its raw text came from. */
    private static String[] split(List<Piece> pieces, String[] segments, int rawLength) {
        int count = segments.length;
        StringBuilder[] out = new StringBuilder[count];
        int[] starts = new int[count + 1];
        for (int index = 0; index < count; index++) {
            out[index] = new StringBuilder();
            starts[index + 1] = starts[index]
                    + (segments[index] == null ? 0 : segments[index].length());
        }
        if (count == 0) return new String[0];
        for (Piece piece : pieces) {
            if (piece.verbatim && piece.text.length() == piece.rawEnd - piece.rawStart) {
                for (int index = 0; index < count; index++) {
                    int from = Math.max(piece.rawStart, starts[index]);
                    int to = Math.min(piece.rawEnd, starts[index + 1]);
                    if (to > from) {
                        out[index].append(piece.text, from - piece.rawStart, to - piece.rawStart);
                    }
                }
            } else {
                out[segmentOf(starts, Math.min(piece.anchor, Math.max(0, rawLength - 1)))]
                        .append(piece.text);
            }
        }
        String[] result = new String[count];
        for (int index = 0; index < count; index++) result[index] = out[index].toString();
        return result;
    }

    private static int segmentOf(int[] starts, int position) {
        int count = starts.length - 1;
        for (int index = 0; index < count; index++) {
            if (position >= starts[index] && position < starts[index + 1]) return index;
        }
        for (int index = count - 1; index >= 0; index--) {
            if (starts[index + 1] > starts[index]) return index;
        }
        return Math.max(0, count - 1);
    }

    /**
     * For text Gboard already committed: how to rewrite its end when it ends with a phrase.
     * Returns {deleteCount, replacement} or null.
     */
    static Object[] rewriteCommittedTail(String before, List<VoicePunctuationRules.Rule> active) {
        if (before == null || before.isEmpty()) return null;
        List<String> keys = trailingKeys(before, active);
        if (keys.isEmpty()) return null;
        List<Token> tokens = tokenize(before);
        if (tokens.size() <= 1) return null; // a lone word may be meant as the word
        Result result = transform(new String[] {before}, null, active, keys, false);
        if (!result.changed) return null;
        String text = result.text;
        int common = 0;
        int limit = Math.min(text.length(), before.length());
        while (common < limit && text.charAt(common) == before.charAt(common)) common++;
        return new Object[] {before.length() - common, text.substring(common)};
    }
}
