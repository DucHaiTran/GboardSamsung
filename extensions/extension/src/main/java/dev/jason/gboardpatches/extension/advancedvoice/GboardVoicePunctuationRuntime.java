package dev.jason.gboardpatches.extension.advancedvoice;

import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.inputmethod.InputConnection;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Spoken punctuation for voice typing ("chấm" becomes "."), done on the recognizer's text
 * before Gboard shows it.
 *
 * <p>Every hypothesis the recognizer sends passes {@link #onVoiceResult}. When one ends with a
 * spoken mark and nothing new arrives for the configured delay, the phrase is confirmed and the
 * same hypothesis is handed to Gboard again, converted. Gboard takes it as the recognizer's own
 * update, so its composing text, the mic and later hypotheses all stay consistent: nothing is
 * typed twice and listening goes on. Later hypotheses keep the confirmed phrases converted.
 *
 * <p>When Gboard already committed the text, the end of the committed text is rewritten
 * through Gboard's input connection wrapper instead.
 */
public final class GboardVoicePunctuationRuntime {
    private static final String TAG = "GbVoicePunct";
    private static final int MAX_CONFIRMED = 400;
    private static final long VOICE_RECENT_MS = 4000L;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static WeakReference<InputMethodService> serviceRef = new WeakReference<>(null);
    private static WeakReference<Object> sinkRef = new WeakReference<>(null);
    private static Object lastResult;
    private static Object lastOptions;
    private static String lastExtra;
    private static int probes;
    private static String[] lastSegments;
    private static List<String> pendingKeys;
    private static final Set<String> CONFIRMED = new LinkedHashSet<>();
    /** "Xóa từ" commands whose word is in the committed text: to delete, and deleted. */
    private static final Set<String> DELETES_PENDING = new LinkedHashSet<>();
    private static final Set<String> DELETES_DONE = new LinkedHashSet<>();
    /** The converted text of the latest hypothesis; what voice typing has put in the field. */
    private static String lastOutput = "";
    /** The latest hypothesis was the recognizer's final one for its utterance. */
    private static boolean lastFinal;
    private static long lastResultAt = -1L;
    private static int sequence;
    private static boolean applying;
    private static int selStart = -1;
    private static int selEnd = -1;
    private static int candStart = -1;
    private static int candEnd = -1;
    /** Committed text before the text voice typing is composing; valid while beforeKnown. */
    private static String utteranceBefore;
    private static boolean beforeKnown;
    /** Absolute offset where voice text started composing; -1 when unknown. */
    private static int utteranceStart = -1;
    /** Absolute offset just after a newline this runtime produced; -1 when none. */
    private static int lineStart = -1;
    /**
     * Gboard ends dictation as soon as a hypothesis holds "\n" (it commits the text as if Enter
     * were pressed). Hypotheses carry LINE_SEPARATOR instead, and leave out a "\n" at the end;
     * trySplit types them as soon as Gboard composes the hypothesis. Should that fail, they are
     * typed once the text is committed. True while the field may still hold one.
     */
    private static boolean separatorsPending;
    /** Line breaks that ended the last hypothesis, left out of what Gboard was shown. */
    private static int trailingNewlines;
    /** The hypothesis text those line breaks follow. */
    private static String trailingExpected;
    /**
     * Saying "xuống dòng" commits the utterance so far with its line break right away (see
     * trySplit), and the rest of the utterance is then handled as a new one: its first splitWords
     * words, the last of them splitPhrase, are left out of later hypotheses. splitRaw is the
     * hypothesis they were committed from, splitCursor where the rest starts in the field.
     */
    private static int splitWords;
    private static String[] splitPhrase;
    private static String splitRaw;
    private static int splitCursor = -1;
    /** The last hypothesis in full, and how many of its words lastSegments leaves out. */
    private static String lastFullRaw;
    private static int lastBase;
    /** The last hypothesis Gboard was handed, as shown (sentVisible) and as meant (sentShown). */
    private static String sentVisible;
    private static String sentShown;
    /** sentShown holds a line break still to be typed. */
    private static boolean splitArmed;
    /**
     * For the armed split: the hypothesis text it was made from, how many of its words are
     * committed (armedBreakWords) and where they end in the text shown (armedCommitEnd).
     */
    private static String armedRaw;
    private static String armedFullRaw;
    private static int armedBase;
    private static int armedBreakWords;
    private static int armedCommitEnd;
    /** Where the hypothesis goes in the field: the cursor, or where Gboard composes it. */
    private static int armedCursor = -1;
    /** No hypothesis for this long before the mic starts again: a new utterance. */
    private static final long MIC_RESTART_QUIET_MS = 1500L;
    /**
     * Text composing longer than this after the last mark is committed, but for its last
     * KEEP_COMPOSING_WORDS words, which the recognizer may still change. Gboard drops all but
     * about the last 40 characters of long composing text when the mic is stopped.
     */
    private static final int EARLY_COMMIT_CHARS = 40;
    private static final int KEEP_COMPOSING_WORDS = 4;
    /** Committed words looked for again in later hypotheses (see lineEnd). */
    private static final int ANCHOR_WORDS = 2;
    /** The text Gboard was last handed to compose, as handed. */
    private static String handedText;
    /** A hypothesis was handed since the last onUpdateSelection: Gboard composes it now. */
    private static boolean handedSinceUpdate;
    /**
     * trySplit committed heldHead and left heldRest composing, but Gboard's decoder still holds
     * both as the last hypothesis it was handed, and types all of it when the mic is stopped
     * (see onMicStopping). Null once the decoder is handed anything else.
     */
    private static String heldHead;
    private static String heldRest;
    /** What onMicStopping took back from the decoder, to undo it should it type that anyway. */
    private static final long STOP_REPAIR_MS = 2000L;
    private static String stoppedHead;
    private static long stoppedAt = -1L;
    static final char LINE_SEPARATOR = '\u2028';
    private static final Runnable FIRE = GboardVoicePunctuationRuntime::fire;
    /** When the recognizer last sent a hypothesis; the mic icon shows speech from it. */
    private static volatile long hypothesisAt = -1L;

    private GboardVoicePunctuationRuntime() {}

    /**
     * Hook at the start of LatinIme.j(aaru, sgm, String), where every voice typing path
     * (legacy, universal dictation, oration) hands its hypothesis to the keyboard: returns the
     * hypothesis Gboard should show.
     */
    public static Object onVoiceResult(Object sink, Object result, Object options, String extra) {
        try {
            if (result == null || applying) return result;
            hypothesisAt = SystemClock.uptimeMillis();
            InputMethodService service = serviceRef.get();
            if (service != null) GboardVoiceExtrasSettings.refresh(service, false);
            boolean punctuation = GboardVoiceExtrasSettings.spokenPunctuationEnabled();
            boolean capitalize = GboardVoiceExtrasSettings.autoCapitalizeEnabled();
            if (!punctuation && !capitalize) return result;
            Proto proto = Proto.of(result);
            if (proto == null) return result;
            String[] segments = proto.texts(result);
            if (segments == null) return result;
            sequence++;
            sinkRef = new WeakReference<>(sink);
            lastResult = result;
            lastOptions = options;
            lastExtra = extra;
            lastResultAt = SystemClock.uptimeMillis();
            String fullRaw = String.join("", segments);

            boolean tracked = candStart >= 0 && candEnd > candStart;
            // Two hypotheses may come before onUpdateSelection tells what Gboard did with the
            // first: it composes that one already, so the text before it is unchanged.
            boolean assumed = !tracked && handedSinceUpdate;
            boolean composing = tracked || assumed;
            if (lastFinal && !composing) {
                // A new utterance: word positions start over.
                resetUtterance("final");
            } else if (splitWords > 0) {
                // Gboard may never mark the utterance final: the message was sent, the cursor
                // moved or the mic stopped. Its committed lines must not hide the next one.
                if (!composing && selStart == selEnd && splitCursor >= 0
                        && selEnd != splitCursor) {
                    resetUtterance("cursor " + selEnd + " left " + splitCursor);
                } else if (!VoicePunctuationTransformer.continuesUtterance(
                        fullRaw, splitRaw, splitWords, splitPhrase)) {
                    resetUtterance("other words");
                }
            }
            lastFinal = proto.isFinal(result);
            if (!assumed && (!composing || !beforeKnown)) {
                utteranceBefore = readBefore(service, composing);
                beforeKnown = utteranceBefore != null;
                utteranceStart = composing ? candStart : selEnd;
            }
            List<VoicePunctuationRules.Rule> rules = punctuation
                    ? GboardVoiceExtrasSettings.activeRules()
                    : new ArrayList<>();
            String[] working = segments;
            int base = 0;
            if (splitWords > 0) {
                int cut = VoicePunctuationTransformer.lineEnd(fullRaw, splitWords, splitPhrase);
                if (cut >= 0) {
                    splitWords = cut; // follow the recognizer rewriting earlier words
                } else {
                    cut = splitWords;
                }
                base = cut;
                working = VoicePunctuationTransformer.dropWords(segments, cut);
            }
            lastSegments = working;
            lastBase = base;
            lastFullRaw = fullRaw;
            String raw = String.join("", working);
            MAIN.removeCallbacks(FIRE);
            List<String> trailing = VoicePunctuationTransformer.trailingKeys(raw, rules);
            if (!trailing.isEmpty() && !CONFIRMED.containsAll(trailing)) {
                pendingKeys = trailing;
                MAIN.postDelayed(FIRE, GboardVoiceExtrasSettings.delayMs());
            } else {
                pendingKeys = null;
            }
            VoicePunctuationTransformer.Result converted = VoicePunctuationTransformer.transform(
                    working, beforeKnown ? utteranceBefore : null, rules, CONFIRMED, capitalize);
            String shown = String.join("", converted.segments);
            debug("hyp#" + sequence + (Looper.myLooper() == Looper.getMainLooper() ? "" : " bg")
                    + " " + proto.describe(result) + " cand=" + candStart + ","
                    + candEnd + " before=" + quote(tail(utteranceBefore)) + " pending="
                    + (pendingKeys != null) + " out=" + quote(shown)
                    + (splitWords > 0 ? " split=" + splitWords : "")
                    + (converted.committedDeletes.isEmpty() ? ""
                            : " deletes=" + converted.committedDeletes));
            lastOutput = shown;
            noteCommittedDeletes(converted.committedDeletes);
            int[] commit = commitPoint(converted, raw);
            int at = tracked ? candStart : selEnd;
            if (!converted.changed && splitWords == 0) {
                armSplit(converted.segments, shown, raw, commit, at);
                handed(String.join("", segments), lastFinal);
                return result;
            }
            String[] sent = withSeparators(converted.segments);
            Object rebuilt = proto.rebuild(result, sent);
            if (rebuilt == null) return result;
            armSplit(sent, shown, raw, commit, at);
            handed(String.join("", sent), lastFinal);
            return rebuilt;
        } catch (Throwable failure) {
            debug("voice result failed " + failure);
            return result;
        }
    }

    public static void onUpdateSelection(Object receiver, int oldSelStart, int oldSelEnd,
            int newSelStart, int newSelEnd, int candidatesStart, int candidatesEnd) {
        try {
            if (!(receiver instanceof InputMethodService service)) return;
            serviceRef = new WeakReference<>(service);
            boolean wasComposing = candStart >= 0 && candEnd > candStart;
            int oldStart = candStart;
            int oldLength = candEnd - candStart;
            selStart = newSelStart;
            selEnd = newSelEnd;
            candStart = candidatesStart;
            candEnd = candidatesEnd;
            handedSinceUpdate = false;
            if (applying) return;
            boolean composing = candidatesStart >= 0 && candidatesEnd > candidatesStart;
            if (!composing) beforeKnown = false;
            if (wasComposing && !composing) {
                // Gboard committed the voice text: put back what it may have dropped or recased.
                String expected = handedText;
                handedText = null;
                if (expected != null && !expected.isEmpty()
                        && oldLength >= expected.length() && oldLength <= expected.length() + 2) {
                    MAIN.post(() -> repairCommit(service, oldStart, oldLength, expected));
                }
            }
            String stopped = justStoppedHead();
            if (!wasComposing && !composing && stopped != null && oldSelStart == oldSelEnd
                    && newSelEnd > oldSelEnd && oldSelEnd == splitCursor) {
                MAIN.post(() -> removeRepeat(service, oldSelEnd, stopped));
            }
            // Before restoreLineBreaks, which must not type the same line break again.
            if (splitArmed) MAIN.post(() -> trySplit(service));
            if (!composing && separatorsPending) {
                MAIN.post(() -> restoreLineBreaks(service));
            }
            if (!composing && !DELETES_PENDING.isEmpty()) {
                MAIN.post(() -> applyCommittedDeletes(service));
            }
            long now = SystemClock.uptimeMillis();
            if (lastResultAt < 0 || now - lastResultAt > VOICE_RECENT_MS) {
                if (composing && probes < 3) {
                    probes++;
                    debug("composing without a voice result: sel=" + newSelStart + " cand="
                            + candidatesStart + "," + candidatesEnd);
                }
                return;
            }
            debug("update sel=" + newSelStart + "," + newSelEnd + " cand=" + candidatesStart
                    + "," + candidatesEnd);
            if (!composing && lineStart >= 0) {
                MAIN.post(() -> trimSpaceAfterLineBreak(service));
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Hook at the start of LatinIme.fI(), which tells the decoder that voice typing ended: it
     * then types the last hypothesis it was handed over the composing text. When part of that
     * one is committed already, that part would be typed twice, so hand the decoder only what is
     * still composing. Not done right at the commit: the decoder capitalizes the first word of
     * what it is handed, which would show in a message sent without stopping the mic.
     */
    public static void onMicStopping() {
        try {
            if (applying || heldHead == null) return;
            String head = heldHead;
            String rest = heldRest;
            heldHead = null;
            heldRest = null;
            InputMethodService service = serviceRef.get();
            Object sink = sinkRef.get();
            Object result = lastResult;
            if (service == null || sink == null || result == null || lastFinal) return;
            InputConnection connection = service.getCurrentInputConnection();
            if (connection == null || selStart != selEnd) return;
            // Only while the field still ends with that text: not once the message was sent.
            String wanted = head + rest;
            if (wanted.length() > 64) wanted = wanted.substring(wanted.length() - 64);
            CharSequence before = connection.getTextBeforeCursor(wanted.length(), 0);
            boolean composing = candStart >= 0 && candEnd > candStart;
            if (before == null || !wanted.equalsIgnoreCase(before.toString())
                    || composing == rest.isEmpty()) {
                debug("mic stopping: field does not end with " + quote(tail(wanted)));
                return;
            }
            stoppedHead = head;
            stoppedAt = SystemClock.uptimeMillis();
            Proto proto = Proto.of(result);
            String[] texts = proto == null ? null : proto.texts(result);
            if (texts == null || texts.length == 0) return;
            for (int index = 0; index < texts.length; index++) texts[index] = "";
            texts[texts.length - 1] = rest;
            Object rebuilt = proto.rebuild(result, texts);
            if (rebuilt == null) return;
            applying = true;
            try {
                proto.dispatch(sink, rebuilt, lastOptions, lastExtra);
            } finally {
                applying = false;
            }
            debug("mic stopping: decoder handed " + quote(rest) + " without " + quote(head));
        } catch (Throwable failure) {
            applying = false;
            debug("mic stopping failed " + failure);
        }
    }

    /** The text committed just before the mic was stopped; null when that was not just now. */
    private static String justStoppedHead() {
        return stoppedAt >= 0 && SystemClock.uptimeMillis() - stoppedAt <= STOP_REPAIR_MS
                ? stoppedHead : null;
    }

    /** Stopping the mic typed text at start that was committed already: delete it again. */
    private static void removeRepeat(InputMethodService service, int start, String head) {
        if (selStart != selEnd || (candStart >= 0 && candEnd > candStart)) return;
        int length = selEnd - start;
        if (length <= 0) return;
        try {
            InputConnection connection = service.getCurrentInputConnection();
            CharSequence typed = connection == null ? null
                    : connection.getTextBeforeCursor(length, 0);
            if (typed == null || typed.length() != length) return;
            String kept = VoicePunctuationTransformer.withoutRepeat(typed.toString(), head, "");
            if (kept == null) return;
            stoppedHead = null;
            boolean viaGboard = replaceViaGboard(service, length, kept);
            debug("removed repeat " + quote(typed) + " viaGboard=" + viaGboard);
        } catch (Throwable failure) {
            applying = false;
            debug("remove repeat failed " + failure);
        }
    }

    static long lastHypothesisAt() {
        return hypothesisAt;
    }

    public static void onSessionEnded() {
        MAIN.removeCallbacks(FIRE);
        pendingKeys = null;
        lastResult = null;
        lastOptions = null;
        lastExtra = null;
        lastSegments = null;
        lastResultAt = -1L;
        beforeKnown = false;
        lineStart = -1;
        resetUtterance("session ended");
        InputMethodService service = serviceRef.get();
        if (separatorsPending && service != null) MAIN.post(() -> restoreLineBreaks(service));
        DELETES_PENDING.clear();
        DELETES_DONE.clear();
        lastOutput = "";
        lastFinal = false;
    }

    /** The speaker paused after a spoken mark: convert it and show the hypothesis again. */
    private static void fire() {
        List<String> keys = pendingKeys;
        pendingKeys = null;
        if (keys == null) return;
        InputMethodService service = serviceRef.get();
        Object sink = sinkRef.get();
        Object result = lastResult;
        String[] segments = lastSegments;
        try {
            boolean composing = candStart >= 0 && candEnd > candStart;
            if (!composing) {
                rewriteCommitted(service);
                return;
            }
            if (sink == null || result == null || segments == null) return;
            CONFIRMED.addAll(keys);
            while (CONFIRMED.size() > MAX_CONFIRMED) {
                Iterator<String> oldest = CONFIRMED.iterator();
                oldest.next();
                oldest.remove();
            }
            Proto proto = Proto.of(result);
            if (proto == null) return;
            VoicePunctuationTransformer.Result converted = VoicePunctuationTransformer.transform(
                    segments, beforeKnown ? utteranceBefore : null,
                    GboardVoiceExtrasSettings.activeRules(), CONFIRMED,
                    GboardVoiceExtrasSettings.autoCapitalizeEnabled());
            String shown = String.join("", converted.segments);
            debug("fire keys=" + keys + " out=" + quote(shown)
                    + (splitWords > 0 ? " split=" + splitWords : "")
                    + (converted.committedDeletes.isEmpty() ? ""
                            : " deletes=" + converted.committedDeletes));
            String raw = String.join("", segments);
            int[] commit = commitPoint(converted, raw);
            if (!converted.changed && splitWords == 0) {
                armSplit(converted.segments, shown, raw, commit, candStart);
                if (splitArmed) MAIN.post(() -> trySplit(service));
                return;
            }
            String[] sent = withSeparators(converted.segments);
            Object rebuilt = proto.rebuild(result, sent);
            if (rebuilt == null) return;
            armSplit(sent, shown, raw, commit, candStart);
            handed(String.join("", sent), false);
            lastOutput = shown;
            noteCommittedDeletes(converted.committedDeletes);
            applying = true;
            try {
                proto.dispatch(sink, rebuilt, lastOptions, lastExtra);
            } finally {
                applying = false;
            }
            // An emptied hypothesis may leave nothing composing: the word can go right away.
            MAIN.post(() -> applyCommittedDeletes(service));
            if (splitArmed) MAIN.post(() -> trySplit(service));
        } catch (Throwable failure) {
            applying = false;
            debug("fire failed " + failure);
        }
    }

    /** Gboard committed before the pause ended: rewrite the end of the committed text. */
    private static void rewriteCommitted(InputMethodService service) {
        if (service == null || selStart != selEnd) return;
        try {
            InputConnection connection = service.getCurrentInputConnection();
            if (connection == null) return;
            CharSequence before = connection.getTextBeforeCursor(64, 0);
            Object[] rewrite = VoicePunctuationTransformer.rewriteCommittedTail(
                    before == null ? null : before.toString(),
                    GboardVoiceExtrasSettings.activeRules());
            debug("committed before=" + quote(before) + " rewrite=" + (rewrite != null));
            if (rewrite == null) return;
            int deleteCount = (Integer) rewrite[0];
            String replacement = (String) rewrite[1];
            if (!replaceViaGboard(service, deleteCount, replacement)) {
                applying = true;
                connection.beginBatchEdit();
                try {
                    if (connection.deleteSurroundingText(deleteCount, 0)) {
                        connection.commitText(replacement, 1);
                    }
                } finally {
                    connection.endBatchEdit();
                    applying = false;
                }
            }
            lineStart = replacement.endsWith("\n")
                    ? selStart - deleteCount + replacement.length() : -1;
            beforeKnown = false;
        } catch (Throwable failure) {
            applying = false;
            debug("committed rewrite failed " + failure);
        }
    }

    private static void noteCommittedDeletes(List<String> keys) {
        for (String key : keys) {
            if (!DELETES_DONE.contains(key)) DELETES_PENDING.add(key);
        }
    }

    /**
     * "Xóa từ" said before any other word of its utterance: once nothing is composing, remove
     * the last word of the text before what this utterance typed.
     */
    private static void applyCommittedDeletes(InputMethodService service) {
        if (DELETES_PENDING.isEmpty() || service == null) return;
        if ((candStart >= 0 && candEnd > candStart) || selStart != selEnd) return;
        int count = DELETES_PENDING.size();
        DELETES_DONE.addAll(DELETES_PENDING);
        DELETES_PENDING.clear();
        try {
            InputConnection connection = service.getCurrentInputConnection();
            if (connection == null) return;
            CharSequence read = connection.getTextBeforeCursor(1024, 0);
            if (read == null) return;
            String text = read.toString();
            String tail = lastOutput == null ? "" : lastOutput;
            // Gboard may have changed the case of letters: the field's own text is kept.
            if (tail.length() > text.length() || !text.regionMatches(true,
                    text.length() - tail.length(), tail, 0, tail.length())) {
                debug("delete word skipped: field does not end with " + quote(tail));
                return;
            }
            tail = text.substring(text.length() - tail.length());
            String head = text.substring(0, text.length() - tail.length());
            String kept = head;
            for (int index = 0; index < count; index++) {
                String shorter = VoicePunctuationTransformer.dropLastWord(kept);
                if (shorter == null) break;
                kept = shorter;
            }
            if (kept.equals(head)) return;
            boolean space = !tail.isEmpty() && !kept.isEmpty()
                    && !Character.isWhitespace(kept.charAt(kept.length() - 1))
                    && !Character.isWhitespace(tail.charAt(0));
            String wanted = kept + (space ? " " : "") + tail;
            int common = 0;
            int limit = Math.min(text.length(), wanted.length());
            while (common < limit && text.charAt(common) == wanted.charAt(common)) common++;
            int deleteCount = text.length() - common;
            String replacement = wanted.substring(common);
            boolean viaGboard = replaceViaGboard(service, deleteCount, replacement);
            if (!viaGboard) {
                applying = true;
                connection.beginBatchEdit();
                try {
                    if (connection.deleteSurroundingText(deleteCount, 0)
                            && !replacement.isEmpty()) {
                        connection.commitText(replacement, 1);
                    }
                } finally {
                    connection.endBatchEdit();
                    applying = false;
                }
            }
            beforeKnown = false;
            // The rest of a split utterance now starts where the deletion left the cursor.
            if (splitCursor >= 0 && splitCursor == selEnd) {
                splitCursor = selEnd - deleteCount + replacement.length();
            }
            debug("deleted " + count + " word(s) before " + quote(tail) + " now "
                    + quote(tail(wanted)) + " viaGboard=" + viaGboard);
        } catch (Throwable failure) {
            applying = false;
            debug("delete word failed " + failure);
        }
    }

    /**
     * The segments for Gboard. A "\n" at the very end is left out (shown as nothing rather than
     * as a placeholder glyph) and typed once the text is committed; any other "\n" becomes
     * LINE_SEPARATOR (see separatorsPending).
     */
    private static String[] withSeparators(String[] segments) {
        if (segments == null) return null;
        String[] out = segments.clone();
        trailingNewlines = 0;
        int last = out.length - 1;
        while (last >= 0 && (out[last] == null || out[last].isEmpty())) last--;
        if (last >= 0) {
            String tail = out[last];
            int end = tail.length();
            while (end > 0 && tail.charAt(end - 1) == '\n') end--;
            if (end < tail.length()) {
                trailingNewlines = tail.length() - end;
                out[last] = tail.substring(0, end);
                StringBuilder expected = new StringBuilder();
                for (int index = 0; index <= last; index++) {
                    if (out[index] != null) expected.append(out[index]);
                }
                trailingExpected = expected.toString();
                separatorsPending = true;
            }
        }
        for (int index = 0; index < out.length; index++) {
            if (out[index] != null && out[index].indexOf('\n') >= 0) {
                out[index] = out[index].replace('\n', LINE_SEPARATOR);
                separatorsPending = true;
            }
        }
        return out;
    }

    /**
     * Nothing composing any more: turn the LINE_SEPARATORs voice typing left into "\n" and type
     * the line break that ended the hypothesis.
     */
    private static void restoreLineBreaks(InputMethodService service) {
        if (!separatorsPending || service == null) return;
        if ((candStart >= 0 && candEnd > candStart) || selStart != selEnd) return;
        int newlines = trailingNewlines;
        String expected = trailingExpected;
        separatorsPending = false;
        trailingNewlines = 0;
        try {
            InputConnection connection = service.getCurrentInputConnection();
            if (connection == null) return;
            CharSequence read = connection.getTextBeforeCursor(4000, 0);
            if (read == null) return;
            String text = read.toString();
            String fixed = text.replace(LINE_SEPARATOR, '\n');
            if (newlines > 0 && expected != null) {
                // Gboard may change the case of the first letter when it commits.
                String wanted = expected.replace(LINE_SEPARATOR, '\n').toLowerCase(Locale.ROOT);
                String lower = fixed.toLowerCase(Locale.ROOT);
                StringBuilder breaks = new StringBuilder();
                for (int index = 0; index < newlines; index++) breaks.append('\n');
                if (lower.endsWith(wanted + " ")) {
                    fixed = fixed.substring(0, fixed.length() - 1) + breaks;
                } else if (lower.endsWith(wanted)) {
                    fixed = fixed + breaks;
                } else {
                    debug("line break skipped: field does not end with " + quote(tail(wanted)));
                }
                lineStart = selEnd - text.length() + fixed.length();
            }
            if (fixed.equals(text)) return;
            int common = 0;
            int limit = Math.min(text.length(), fixed.length());
            while (common < limit && text.charAt(common) == fixed.charAt(common)) common++;
            int deleteCount = text.length() - common;
            String replacement = fixed.substring(common);
            boolean viaGboard = replaceViaGboard(service, deleteCount, replacement);
            if (!viaGboard) {
                applying = true;
                connection.beginBatchEdit();
                try {
                    if (deleteCount == 0 || connection.deleteSurroundingText(deleteCount, 0)) {
                        connection.commitText(replacement, 1);
                    }
                } finally {
                    connection.endBatchEdit();
                    applying = false;
                }
            }
            debug("restored line breaks: replaced " + deleteCount + " chars with "
                    + quote(replacement) + " viaGboard=" + viaGboard);
        } catch (Throwable failure) {
            applying = false;
            debug("restore line breaks failed " + failure);
        }
    }

    /**
     * Where to commit the text shown so it stops composing: just after its last mark, or for
     * long text all but its last words; null when nowhere. Words of a phrase still waiting for
     * the pause stay composing.
     */
    private static int[] commitPoint(VoicePunctuationTransformer.Result converted, String raw) {
        int limit = Integer.MAX_VALUE;
        List<String> pending = pendingKeys;
        if (pending != null) {
            for (String key : pending) {
                if (CONFIRMED.contains(key)) continue;
                int colon = key.indexOf(':');
                try {
                    if (colon > 0) limit = Math.min(limit, Integer.parseInt(key.substring(0, colon)));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        int[] early = VoicePunctuationTransformer.earlyCommit(
                raw, converted, EARLY_COMMIT_CHARS, KEEP_COMPOSING_WORDS, limit);
        if (early != null) return early;
        if (converted.commitWords > 0 && converted.commitEnd > 0
                && converted.commitWords <= limit) {
            return new int[] {converted.commitWords, converted.commitEnd};
        }
        return null;
    }

    private static void handed(String visible, boolean isFinal) {
        heldHead = null;
        heldRest = null;
        stoppedHead = null;
        handedText = visible;
        handedSinceUpdate = !isFinal && visible != null && !visible.isEmpty();
    }

    private static void armSplit(String[] sent, String shown, String raw, int[] commit,
            int cursor) {
        sentVisible = String.join("", sent);
        sentShown = shown;
        armedRaw = raw;
        armedFullRaw = lastFullRaw;
        armedBase = lastBase;
        armedCursor = cursor;
        splitArmed = commit != null && commit[0] > 0 && commit[1] > 0
                && commit[1] <= shown.length();
        if (!splitArmed) return;
        armedBreakWords = commit[0];
        armedCommitEnd = commit[1];
    }

    /**
     * Once Gboard composes the hypothesis handed to it, commit it up to the commit point (just
     * after a mark, a line break included, or before the last words of long text), so it stops
     * being underlined and the recognizer cannot change it any more. Line breaks are typed as
     * real "\n"s: Gboard was handed LINE_SEPARATOR, or nothing at the end. What follows the
     * commit point stays composing. A hypothesis of only line breaks leaves nothing to compose:
     * they are typed where it would have gone. All edits go through Gboard's input connection
     * wrapper so it keeps track of them.
     */
    private static void trySplit(InputMethodService service) {
        if (!splitArmed || service == null || selStart != selEnd) return;
        String visible = sentVisible;
        String shown = sentShown;
        if (visible == null || shown == null) return;
        boolean composing = candStart >= 0 && candEnd > candStart;
        int cut = Math.min(armedCommitEnd, shown.length());
        String head = shown.substring(0, cut);
        String rest = shown.substring(cut);
        try {
            InputConnection connection = service.getCurrentInputConnection();
            if (connection == null) return;
            if (!composing) {
                if (!visible.trim().isEmpty() || !rest.trim().isEmpty()) return;
                if (selEnd != armedCursor
                        || SystemClock.uptimeMillis() - lastResultAt > VOICE_RECENT_MS) {
                    return;
                }
                splitArmed = false;
                CharSequence previous = connection.getTextBeforeCursor(1, 0);
                int space = previous != null && previous.length() == 1
                        && previous.charAt(0) == ' ' && head.startsWith("\n") ? 1 : 0;
                boolean viaGboard = replaceViaGboard(service, space, head);
                if (!viaGboard) {
                    applying = true;
                    connection.beginBatchEdit();
                    try {
                        if (space == 0 || connection.deleteSurroundingText(space, 0)) {
                            connection.commitText(head, 1);
                        }
                    } finally {
                        connection.endBatchEdit();
                        applying = false;
                    }
                }
                committedLine(selEnd - space + head.length(), head, "");
                return;
            }
            if (selEnd != candEnd) return;
            int length = candEnd - candStart;
            // One character more: whether the text composing starts a line.
            CharSequence read = connection.getTextBeforeCursor(length + 1, 0);
            if (read == null || read.length() < length) return;
            String composed = read.toString().substring(read.length() - length);
            boolean lineStarts = read.length() == length || read.charAt(0) == '\n'
                    || read.charAt(0) == LINE_SEPARATOR;
            int lead = leadingSpaces(composed);
            int sentLead = leadingSpaces(visible);
            // Gboard changes the case of letters it composes: still the text it was handed.
            if (!composed.substring(lead).equalsIgnoreCase(visible.substring(sentLead))) {
                debug("commit waits: composing " + quote(composed) + " sent " + quote(visible));
                return;
            }
            GboardIc ic = GboardIc.of(service);
            if (ic == null) return;
            splitArmed = false;
            // Gboard's case but where a sentence or line starts, and no space starting a line.
            String wanted = (lineStarts ? "" : composed.substring(0, lead))
                    + VoicePunctuationTransformer.caseFrom(composed.substring(lead),
                            shown.substring(sentLead));
            int common = 0;
            int limit = Math.min(composed.length(), wanted.length());
            while (common < limit && composed.charAt(common) == wanted.charAt(common)) common++;
            int start = candStart;
            int newLine = start + wanted.length() - rest.length();
            ic.beginBatch();
            try {
                ic.finishComposing();
                if (common < composed.length() || common < wanted.length()) {
                    replaceViaGboard(service, composed.length() - common,
                            wanted.substring(common));
                }
                if (!rest.isEmpty()) ic.setComposingRegion(newLine, start + wanted.length());
            } finally {
                ic.endBatch();
            }
            committedLine(newLine, head, rest);
        } catch (Throwable failure) {
            applying = false;
            debug("commit failed " + failure);
        }
    }

    /**
     * trySplit committed text, the rest of the hypothesis left composing from cursor: from
     * now on the utterance starts after it. Word positions in keys are renumbered.
     */
    private static void committedLine(int cursor, String head, String rest) {
        List<VoicePunctuationRules.Rule> rules = GboardVoiceExtrasSettings.activeRules();
        String raw = armedRaw == null ? "" : armedRaw;
        int words = armedBreakWords;
        List<String> confirmed = VoicePunctuationTransformer.shiftKeys(
                raw, words, CONFIRMED, rules, false);
        CONFIRMED.clear();
        CONFIRMED.addAll(confirmed);
        List<String> done = VoicePunctuationTransformer.shiftKeys(
                raw, words, DELETES_DONE, rules, false);
        DELETES_DONE.clear();
        DELETES_DONE.addAll(done);
        List<String> waiting = VoicePunctuationTransformer.shiftKeys(
                raw, words, DELETES_PENDING, rules, true);
        DELETES_PENDING.clear();
        DELETES_PENDING.addAll(waiting);
        if (pendingKeys != null) {
            List<String> pending = VoicePunctuationTransformer.shiftKeys(
                    raw, words, pendingKeys, rules, false);
            pendingKeys = pending.isEmpty() ? null : pending;
            if (pendingKeys == null) MAIN.removeCallbacks(FIRE);
        }
        if (lastSegments != null && raw.equals(String.join("", lastSegments))) {
            lastSegments = VoicePunctuationTransformer.dropWords(lastSegments, words);
        }
        splitWords = armedBase + words;
        splitPhrase = VoicePunctuationTransformer.lastWords(raw, words, ANCHOR_WORDS);
        splitRaw = armedFullRaw;
        splitCursor = cursor;
        lastBase = splitWords;
        // A delete still to be done goes before the text just committed (applyCommittedDeletes).
        if (DELETES_PENDING.isEmpty()) lastOutput = rest;
        separatorsPending = false;
        trailingNewlines = 0;
        if (head.endsWith("\n")) lineStart = cursor;
        beforeKnown = false;
        // What the field holds now; onUpdateSelection will say so too, later.
        selStart = cursor + rest.length();
        selEnd = selStart;
        candStart = rest.isEmpty() ? -1 : cursor;
        candEnd = rest.isEmpty() ? -1 : cursor + rest.length();
        handedText = rest;
        handedSinceUpdate = false;
        heldHead = head;
        heldRest = rest;
        debug("commit: committed " + quote(head) + " composing " + quote(rest)
                + " words=" + splitWords);
    }

    /**
     * Gboard committed the voice text that was composing from start (oldLength long, as
     * handed: expected). When the mic is stopped it may keep only the end of long text, and it
     * may change the case of letters (the first word of a line): put back what was handed.
     */
    private static void repairCommit(InputMethodService service, int start, int oldLength,
            String expected) {
        if (service == null || selStart != selEnd) return;
        if (candStart >= 0 && candEnd > candStart) return;
        int length = selEnd - start;
        String stopped = justStoppedHead();
        if (length <= 0
                || length > oldLength + 200 + (stopped == null ? 0 : stopped.length())) {
            return;
        }
        try {
            InputConnection connection = service.getCurrentInputConnection();
            if (connection == null) return;
            // One character more: whether the text starts a line, where no space goes before it.
            CharSequence read = connection.getTextBeforeCursor(length + 1, 0);
            if (read == null || read.length() < length) return;
            String got = read.toString().substring(read.length() - length);
            boolean lineStarts = read.length() == length || read.charAt(0) == '\n'
                    || read.charAt(0) == LINE_SEPARATOR;
            // Gboard may have composed a space before the text it was handed.
            int lead = Math.max(0, oldLength - expected.length());
            String spaces = got.length() >= lead && got.substring(0, lead).trim().isEmpty()
                    ? got.substring(0, lead) : "";
            String replacement;
            int deleteCount;
            String text = got.substring(spaces.length());
            String single = stopped == null ? null
                    : VoicePunctuationTransformer.withoutRepeat(got, stopped, expected);
            if (single != null) {
                // Stopping the mic typed text again that was committed before this.
                stoppedHead = null;
                deleteCount = got.length();
                replacement = VoicePunctuationTransformer.firstLetterFrom(single, expected);
            } else if (text.length() >= expected.length()
                    && !text.regionMatches(true, 0, expected, 0, expected.length())) {
                // Gboard may add marks as it commits; the first letter is still ours to case.
                if (!VoicePunctuationTransformer.sameWords(text, expected)) return;
                replacement = VoicePunctuationTransformer.firstLetterFrom(text, expected);
                if (replacement.equals(text)) return;
                deleteCount = text.length();
            } else if (text.length() >= expected.length()) {
                String head = text.substring(0, expected.length());
                // Gboard's case but where a sentence or line starts.
                String fixed = VoicePunctuationTransformer.caseFrom(head, expected);
                boolean trim = lineStarts && !spaces.isEmpty();
                if (fixed.equals(head) && !trim) return;
                deleteCount = text.length() + (trim ? spaces.length() : 0);
                replacement = fixed + text.substring(expected.length());
            } else {
                // Only the end is left: Gboard dropped the start, the spaces before it too.
                if (got.trim().isEmpty() || !expected.toLowerCase(Locale.ROOT)
                        .endsWith(got.toLowerCase(Locale.ROOT))) {
                    return;
                }
                // Not when the cursor is just inside the text (it was tapped).
                CharSequence after = connection.getTextAfterCursor(
                        expected.length() - got.length(), 0);
                if (after != null && after.toString().equals(expected.substring(got.length()))) {
                    return;
                }
                deleteCount = got.length();
                StringBuilder full = new StringBuilder();
                if (!lineStarts) for (int index = 0; index < lead; index++) full.append(' ');
                // What Gboard kept keeps its case.
                String seen = expected.substring(0, expected.length() - got.length()) + got;
                replacement = full.append(VoicePunctuationTransformer.caseFrom(seen, expected))
                        .toString();
            }
            boolean viaGboard = replaceViaGboard(service, deleteCount, replacement);
            debug("repaired commit: " + quote(got) + " -> " + quote(replacement)
                    + " viaGboard=" + viaGboard);
        } catch (Throwable failure) {
            applying = false;
            debug("repair commit failed " + failure);
        }
    }

    /** Word positions start over: a new utterance, or none any more. */
    private static void resetUtterance(String why) {
        boolean had = splitWords > 0 || !CONFIRMED.isEmpty() || !DELETES_DONE.isEmpty();
        CONFIRMED.clear();
        DELETES_DONE.clear();
        splitWords = 0;
        splitPhrase = null;
        splitRaw = null;
        splitCursor = -1;
        splitArmed = false;
        heldHead = null;
        heldRest = null;
        if (had) debug("new utterance (" + why + ")");
    }

    /**
     * The mic animation is drawn again after a while: voice typing listens anew. Unless the
     * recognizer was busy just now, what follows is a new utterance.
     */
    static void onMicStarted() {
        long heard = hypothesisAt;
        if (heard > 0 && SystemClock.uptimeMillis() - heard < MIC_RESTART_QUIET_MS) return;
        resetUtterance("mic started");
    }

    private static int leadingSpaces(String text) {
        int count = 0;
        while (count < text.length() && text.charAt(count) == ' ') count++;
        return count;
    }

    /** Voice typing may still put a space before the next words at a line start; drop it. */
    private static void trimSpaceAfterLineBreak(InputMethodService service) {
        try {
            int start = lineStart;
            if (start < 0 || candStart >= 0 || selStart != selEnd) return;
            int distance = selStart - start;
            if (distance <= 0) return; // nothing on the new line yet
            lineStart = -1;
            if (distance > 2000) return;
            InputConnection connection = service.getCurrentInputConnection();
            if (connection == null) return;
            CharSequence line = connection.getTextBeforeCursor(distance + 1, 0);
            if (line == null || line.length() != distance + 1
                    || (line.charAt(0) != '\n' && line.charAt(0) != LINE_SEPARATOR)) {
                return;
            }
            int spaces = 0;
            while (spaces < distance && (line.charAt(1 + spaces) == ' '
                    || line.charAt(1 + spaces) == ' ')) {
                spaces++;
            }
            if (spaces == 0) return;
            CharSequence rest = line.subSequence(1 + spaces, line.length());
            boolean viaGboard = replaceViaGboard(service, distance, rest);
            debug("trimmed " + spaces + " space(s) after line break viaGboard=" + viaGboard);
        } catch (Throwable ignored) {
        }
    }

    private static String readBefore(InputMethodService service, boolean composing) {
        if (service == null) return null;
        try {
            InputConnection connection = service.getCurrentInputConnection();
            if (connection == null) return null;
            if (!composing) {
                CharSequence before = connection.getTextBeforeCursor(64, 0);
                return before == null ? null
                        : before.toString().replace(LINE_SEPARATOR, '\n');
            }
            int composed = selEnd - candStart;
            if (composed < 0 || selStart != selEnd) return null;
            CharSequence text = connection.getTextBeforeCursor(composed + 64, 0);
            if (text == null || text.length() < composed) return null;
            return text.subSequence(0, text.length() - composed).toString()
                    .replace(LINE_SEPARATOR, '\n');
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Gboard's own replaceText (InputConnectionWrapper), tagged as an IME change. */
    static boolean replaceViaGboard(InputMethodService service, int deleteCount,
            CharSequence replacement) {
        try {
            Object wrapper = findWrapper(service);
            if (wrapper == null) return false;
            ClassLoader loader = wrapper.getClass().getClassLoader();
            Class<?> changeClass = Class.forName("pdl", false, loader);
            Class<?> typeClass = Class.forName("pdk", false, loader);
            Field imeField = typeClass.getDeclaredField("b");
            imeField.setAccessible(true);
            Method create = changeClass.getDeclaredMethod("a", typeClass);
            create.setAccessible(true);
            Object change = create.invoke(null, imeField.get(null));
            Method replace = wrapper.getClass().getDeclaredMethod("s", changeClass, int.class,
                    int.class, CharSequence.class, boolean.class, boolean.class);
            replace.setAccessible(true);
            applying = true;
            try {
                replace.invoke(wrapper, change, deleteCount, 0, replacement, false, false);
            } finally {
                applying = false;
            }
            return true;
        } catch (Throwable failure) {
            debug("gboard replace failed " + failure);
            return false;
        }
    }

    private static Object findWrapper(InputMethodService service) throws Exception {
        for (Class<?> type = service.getClass(); type != null; type = type.getSuperclass()) {
            if (!"phr".equals(type.getName())) continue;
            for (String name : new String[] {"u", "q"}) {
                Field field = type.getDeclaredField(name);
                if (!"pdf".equals(field.getType().getName())) continue;
                field.setAccessible(true);
                Object value = field.get(service);
                if (value != null) return value;
            }
        }
        return null;
    }

    /**
     * Gboard's input connection wrapper (pdf, the field of type pdf on phr) and its
     * InputConnectionAction (pdf.j, a pcy), with every call tagged as an IME change (pdl for
     * pdk.b), so Gboard's InputContextChangeTracker follows the edits. Names of this Gboard build.
     */
    private static final class GboardIc {
        final Object wrapper;
        final Object action;
        final Object change;
        final Method begin;
        final Method end;
        final Method finish;
        final Method region;

        private GboardIc(Object wrapper) throws Exception {
            this.wrapper = wrapper;
            ClassLoader loader = wrapper.getClass().getClassLoader();
            Class<?> changeClass = Class.forName("pdl", false, loader);
            Class<?> typeClass = Class.forName("pdk", false, loader);
            Field imeField = typeClass.getDeclaredField("b");
            imeField.setAccessible(true);
            Method create = changeClass.getDeclaredMethod("a", typeClass);
            create.setAccessible(true);
            change = create.invoke(null, imeField.get(null));
            Field actionField = wrapper.getClass().getDeclaredField("j");
            actionField.setAccessible(true);
            action = actionField.get(wrapper);
            begin = wrapper.getClass().getDeclaredMethod("g", changeClass);
            begin.setAccessible(true);
            end = wrapper.getClass().getDeclaredMethod("h", changeClass);
            end.setAccessible(true);
            finish = action.getClass().getDeclaredMethod("e", changeClass);
            finish.setAccessible(true);
            region = action.getClass().getDeclaredMethod("h", changeClass, int.class, int.class);
            region.setAccessible(true);
        }

        static GboardIc of(InputMethodService service) {
            try {
                Object wrapper = findWrapper(service);
                return wrapper == null ? null : new GboardIc(wrapper);
            } catch (Throwable failure) {
                debug("gboard input connection lookup failed " + failure);
                return null;
            }
        }

        void beginBatch() throws Exception {
            begin.invoke(wrapper, change);
        }

        void endBatch() throws Exception {
            end.invoke(wrapper, change);
        }

        void finishComposing() throws Exception {
            finish.invoke(action, change);
        }

        void setComposingRegion(int start, int stop) throws Exception {
            region.invoke(action, change, start, stop);
        }
    }

    /**
     * Gboard's voice result protos (obfuscated names of this Gboard build): aaru holds the
     * list b of aary segments whose text is c; aaln is the lite message base class with
     * toBuilder o(), aali its builder with copyOnWrite t(), instance b and build o().
     */
    private static final class Proto {
        private static Proto cached;

        final Class<?> resultClass;
        final Field list;
        final Field text;
        final Field bits;
        final Field[] flags;
        final Method toBuilder;
        final Method copyOnWrite;
        final Field instance;
        final Method build;
        final Method mutableCopy;
        final Class<?> optionsClass;
        final Method handle;

        private Proto(Class<?> resultClass) throws Exception {
            ClassLoader loader = resultClass.getClassLoader();
            this.resultClass = resultClass;
            Class<?> segmentClass = Class.forName("aary", false, loader);
            Class<?> messageClass = Class.forName("aaln", false, loader);
            Class<?> builderClass = Class.forName("aali", false, loader);
            Class<?> listClass = Class.forName("aamd", false, loader);
            Class<?> sinkClass = Class.forName("sgn", false, loader);
            optionsClass = Class.forName("sgm", false, loader);
            list = accessible(resultClass.getDeclaredField("b"));
            text = accessible(segmentClass.getDeclaredField("c"));
            bits = accessible(segmentClass.getDeclaredField("b"));
            flags = new Field[] {
                    accessible(segmentClass.getDeclaredField("d")),
                    accessible(segmentClass.getDeclaredField("e")),
                    accessible(segmentClass.getDeclaredField("k"))};
            toBuilder = accessible(messageClass.getDeclaredMethod("o"));
            copyOnWrite = accessible(builderClass.getDeclaredMethod("t"));
            instance = accessible(builderClass.getDeclaredField("b"));
            build = accessible(builderClass.getDeclaredMethod("o"));
            mutableCopy = accessible(messageClass.getDeclaredMethod("E", listClass));
            handle = sinkClass.getMethod("j", resultClass, optionsClass, String.class);
        }

        static Proto of(Object result) {
            Proto proto = cached;
            if (proto != null && proto.resultClass == result.getClass()) return proto;
            if (!"aaru".equals(result.getClass().getName())) return null;
            try {
                proto = new Proto(result.getClass());
                cached = proto;
                return proto;
            } catch (Throwable failure) {
                debug("proto lookup failed " + failure);
                return null;
            }
        }

        String[] texts(Object result) throws Exception {
            List<?> segments = (List<?>) list.get(result);
            if (segments == null) return null;
            String[] texts = new String[segments.size()];
            for (int index = 0; index < texts.length; index++) {
                Object value = text.get(segments.get(index));
                texts[index] = value == null ? "" : (String) value;
            }
            return texts;
        }

        @SuppressWarnings("unchecked")
        Object rebuild(Object result, String[] texts) {
            try {
                List<?> segments = (List<?>) list.get(result);
                if (segments == null || segments.size() != texts.length) return null;
                List<Object> copy = (List<Object>) mutableCopy.invoke(null, segments);
                for (int index = 0; index < texts.length; index++) {
                    Object segment = segments.get(index);
                    if (texts[index].equals(text.get(segment))) continue;
                    Object builder = toBuilder.invoke(segment);
                    copyOnWrite.invoke(builder);
                    Object fresh = instance.get(builder);
                    text.set(fresh, texts[index]);
                    bits.setInt(fresh, bits.getInt(fresh) | 1);
                    copy.set(index, build.invoke(builder));
                }
                Object builder = toBuilder.invoke(result);
                copyOnWrite.invoke(builder);
                list.set(instance.get(builder), copy);
                return build.invoke(builder);
            } catch (Throwable failure) {
                debug("rebuild failed " + failure);
                return null;
            }
        }

        /** The recognizer marks its last hypothesis of an utterance as final. */
        boolean isFinal(Object result) {
            try {
                for (Object segment : (List<?>) list.get(result)) {
                    if (flags[0].getBoolean(segment)) return true;
                }
            } catch (Throwable ignored) {
            }
            return false;
        }

        void dispatch(Object sink, Object result, Object options, String extra)
                throws Exception {
            handle.invoke(sink, result, options, extra == null ? "" : extra);
        }

        String describe(Object result) {
            StringBuilder out = new StringBuilder("segs=");
            try {
                for (Object segment : (List<?>) list.get(result)) {
                    out.append('[');
                    for (Field flag : flags) out.append(flag.getBoolean(segment) ? '1' : '0');
                    out.append(' ').append(String.valueOf(text.get(segment)).replace("\n", "\\n"))
                            .append(']');
                }
            } catch (Throwable ignored) {
                out.append('?');
            }
            return out.toString();
        }

        private static <T extends java.lang.reflect.AccessibleObject> T accessible(T member) {
            member.setAccessible(true);
            return member;
        }
    }

    private static String tail(String text) {
        if (text == null) return null;
        return text.length() > 24 ? text.substring(text.length() - 24) : text;
    }

    private static String quote(CharSequence text) {
        if (text == null) return "null";
        return "[" + text.toString().replace("\n", "\\n") + "]";
    }

    private static java.io.File logFile;

    /** Shared diagnostics file for the voice and header extras. */
    public static void log(String message) {
        debug(message);
    }

    /** Logcat on Samsung rotates within a minute, so keep a small file as well. */
    private static void debug(String message) {
        try {
            Log.d(TAG, message);
        } catch (Throwable ignored) {
        }
        try {
            InputMethodService service = serviceRef.get();
            if (logFile == null && service == null) {
                service = dev.jason.gboardpatches.extension.editingaccesspoints
                        .GboardEditingAccessPointsRuntime.currentService();
            }
            if (logFile == null && service != null) {
                java.io.File dir = service.getExternalFilesDir(null);
                if (dir != null) logFile = new java.io.File(dir, "voice-punct.log");
            }
            if (logFile == null) return;
            if (logFile.length() > 1_000_000L) logFile.delete();
            try (java.io.FileWriter writer = new java.io.FileWriter(logFile, true)) {
                writer.write(new java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.ROOT)
                        .format(new java.util.Date()) + " " + message + "\n");
            }
        } catch (Throwable ignored) {
        }
    }
}
