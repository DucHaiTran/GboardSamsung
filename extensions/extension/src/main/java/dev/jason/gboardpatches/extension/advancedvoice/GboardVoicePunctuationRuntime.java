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
     * were pressed). Hypotheses carry LINE_SEPARATOR instead; once the text is committed it is
     * turned back into "\n". True while the field may still hold one.
     */
    private static boolean separatorsPending;
    static final char LINE_SEPARATOR = '\u2028';
    private static final Runnable FIRE = GboardVoicePunctuationRuntime::fire;

    private GboardVoicePunctuationRuntime() {}

    /**
     * Hook at the start of LatinIme.j(aaru, sgm, String), where every voice typing path
     * (legacy, universal dictation, oration) hands its hypothesis to the keyboard: returns the
     * hypothesis Gboard should show.
     */
    public static Object onVoiceResult(Object sink, Object result, Object options, String extra) {
        try {
            if (result == null || applying) return result;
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
            lastSegments = segments;
            lastResultAt = SystemClock.uptimeMillis();

            boolean composing = candStart >= 0 && candEnd > candStart;
            if (lastFinal && !composing) {
                // A new utterance: word positions start over.
                CONFIRMED.clear();
                DELETES_DONE.clear();
            }
            lastFinal = proto.isFinal(result);
            if (!composing || !beforeKnown) {
                utteranceBefore = readBefore(service, composing);
                beforeKnown = utteranceBefore != null;
                utteranceStart = composing ? candStart : selEnd;
            }
            List<VoicePunctuationRules.Rule> rules = punctuation
                    ? GboardVoiceExtrasSettings.activeRules()
                    : new ArrayList<>();
            String raw = String.join("", segments);
            MAIN.removeCallbacks(FIRE);
            List<String> trailing = VoicePunctuationTransformer.trailingKeys(raw, rules);
            if (!trailing.isEmpty() && !CONFIRMED.containsAll(trailing)) {
                pendingKeys = trailing;
                MAIN.postDelayed(FIRE, GboardVoiceExtrasSettings.delayMs());
            } else {
                pendingKeys = null;
            }
            VoicePunctuationTransformer.Result converted = VoicePunctuationTransformer.transform(
                    segments, beforeKnown ? utteranceBefore : null, rules, CONFIRMED, capitalize);
            debug("hyp#" + sequence + (Looper.myLooper() == Looper.getMainLooper() ? "" : " bg")
                    + " " + proto.describe(result) + " cand=" + candStart + ","
                    + candEnd + " before=" + quote(tail(utteranceBefore)) + " pending="
                    + (pendingKeys != null) + " out=" + quote(converted.text)
                    + (converted.committedDeletes.isEmpty() ? ""
                            : " deletes=" + converted.committedDeletes));
            lastOutput = converted.text;
            noteCommittedDeletes(converted.committedDeletes);
            if (!converted.changed) return result;
            noteNewline(converted.text);
            Object rebuilt = proto.rebuild(result, withSeparators(converted.segments));
            return rebuilt != null ? rebuilt : result;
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
            selStart = newSelStart;
            selEnd = newSelEnd;
            candStart = candidatesStart;
            candEnd = candidatesEnd;
            if (applying) return;
            boolean composing = candidatesStart >= 0 && candidatesEnd > candidatesStart;
            if (!composing) beforeKnown = false;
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
        CONFIRMED.clear();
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
            debug("fire keys=" + keys + " out=" + quote(converted.text)
                    + (converted.committedDeletes.isEmpty() ? ""
                            : " deletes=" + converted.committedDeletes));
            if (!converted.changed) return;
            Object rebuilt = proto.rebuild(result, withSeparators(converted.segments));
            if (rebuilt == null) return;
            noteNewline(converted.text);
            lastOutput = converted.text;
            noteCommittedDeletes(converted.committedDeletes);
            applying = true;
            try {
                proto.dispatch(sink, rebuilt, lastOptions, lastExtra);
            } finally {
                applying = false;
            }
            // An emptied hypothesis may leave nothing composing: the word can go right away.
            MAIN.post(() -> applyCommittedDeletes(service));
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
            if (!text.endsWith(tail)) {
                debug("delete word skipped: field does not end with " + quote(tail));
                return;
            }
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
            debug("deleted " + count + " word(s) before " + quote(tail) + " now "
                    + quote(tail(wanted)) + " viaGboard=" + viaGboard);
        } catch (Throwable failure) {
            applying = false;
            debug("delete word failed " + failure);
        }
    }

    /** The segments for Gboard, with each "\n" as LINE_SEPARATOR (see separatorsPending). */
    private static String[] withSeparators(String[] segments) {
        if (segments == null) return null;
        String[] out = segments.clone();
        for (int index = 0; index < out.length; index++) {
            if (out[index] != null && out[index].indexOf('\n') >= 0) {
                out[index] = out[index].replace('\n', LINE_SEPARATOR);
                separatorsPending = true;
            }
        }
        return out;
    }

    /** Nothing composing any more: turn the LINE_SEPARATORs voice typing left into "\n". */
    private static void restoreLineBreaks(InputMethodService service) {
        if (!separatorsPending || service == null) return;
        if ((candStart >= 0 && candEnd > candStart) || selStart != selEnd) return;
        try {
            InputConnection connection = service.getCurrentInputConnection();
            if (connection == null) return;
            CharSequence read = connection.getTextBeforeCursor(4000, 0);
            separatorsPending = false;
            if (read == null) return;
            String text = read.toString();
            int first = text.indexOf(LINE_SEPARATOR);
            if (first < 0) return;
            String replacement = text.substring(first).replace(LINE_SEPARATOR, '\n');
            int deleteCount = text.length() - first;
            boolean viaGboard = replaceViaGboard(service, deleteCount, replacement);
            if (!viaGboard) {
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
            debug("restored line breaks over " + deleteCount + " chars viaGboard=" + viaGboard);
        } catch (Throwable failure) {
            applying = false;
            debug("restore line breaks failed " + failure);
        }
    }

    private static void noteNewline(String text) {
        int newline = text.lastIndexOf('\n');
        if (newline >= 0 && utteranceStart >= 0) lineStart = utteranceStart + newline + 1;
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
