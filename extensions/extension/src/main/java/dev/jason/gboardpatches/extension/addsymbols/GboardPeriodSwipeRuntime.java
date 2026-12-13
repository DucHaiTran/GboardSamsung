package dev.jason.gboardpatches.extension.addsymbols;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Swipe the period key up or to the right for "?", as on SwiftKey. Gboard already handles slide
 * actions on keys (the Japanese flick keys use them); the period key just has none. This adds
 * SLIDE_UP and SLIDE_RIGHT actions to its definition, reusing the "?" entry of its long-press
 * popup, so Gboard types it like a "?" picked from that popup (space before it removed, etc.).
 */
public final class GboardPeriodSwipeRuntime {
    private static final int KEYCODE_PERIOD = 56;
    private static final String QUESTION = "?";

    private static final Map<ClassLoader, Handles> HANDLES = new WeakHashMap<>();
    /** Gboard reuses definitions; patch each one once. */
    private static final Map<Object, Object> PATCHED = new WeakHashMap<>();
    /** Slide actions this class built, with the "?" entry each one types. */
    private static final Map<Object, Object> SLIDES = new WeakHashMap<>();
    /** Period-key definitions this class built. */
    private static final Map<Object, Boolean> OURS = new WeakHashMap<>();
    private static Field viewKeyDef;
    private static volatile boolean failed;
    private static Field trackerAction;
    private static Field popupPick;

    private GboardPeriodSwipeRuntime() {
    }

    static Object patch(Object softKeyView, Object metadata) {
        if (softKeyView == null || metadata == null || failed) {
            return metadata;
        }
        try {
            synchronized (PATCHED) {
                Object cached = PATCHED.get(metadata);
                if (cached != null) {
                    return cached;
                }
            }
            Handles handles = handles(softKeyView.getClass().getClassLoader());
            Object result = build(handles, metadata);
            synchronized (PATCHED) {
                PATCHED.put(metadata, result);
                if (result != metadata) {
                    PATCHED.put(result, result);
                }
            }
            return result;
        } catch (Throwable error) {
            failed = true;
            log("period swipe disabled: " + error);
            return metadata;
        }
    }

    private static Object build(Handles handles, Object metadata) throws Throwable {
        Object press = handles.lookup.invoke(metadata, handles.pressType);
        Object[] pressEntries = handles.entries(press);
        if (pressEntries.length != 1) {
            return metadata;
        }
        Object pressEntry = pressEntries[0];
        Object pressData = handles.entryData.get(pressEntry);
        if (handles.entryKeycode.getInt(pressEntry) != KEYCODE_PERIOD
                && !".".equals(pressData == null ? null : pressData.toString())) {
            return metadata;
        }
        if (handles.lookup.invoke(metadata, handles.slideUpType) != null) {
            return metadata; // the layout already has its own slide
        }
        Object question = null;
        Object anyPopupEntry = null;
        Object longPress = handles.lookup.invoke(metadata, handles.longPressType);
        for (Object entry : handles.entries(longPress)) {
            if (anyPopupEntry == null) {
                anyPopupEntry = entry;
            }
            Object data = handles.entryData.get(entry);
            if (data != null && QUESTION.equals(data.toString())) {
                question = entry;
                break;
            }
        }
        if (question == null) {
            Object model = anyPopupEntry != null ? anyPopupEntry : pressEntry;
            question = handles.entryConstructor.newInstance(handles.entryKeycode.getInt(model),
                    handles.entryIntention.get(model), QUESTION, Integer.MAX_VALUE);
        }
        Object metadataBuilder = handles.metadataBuilderConstructor.newInstance();
        handles.copyMetadata.invoke(metadataBuilder, metadata);
        // Letter-row keys can come as NO_SLIDE (or LESS): Gboard then needs an endless swipe
        // before it counts as one. The period key gets the normal flick distance.
        Object sensitivity = handles.builderSensitivity.get(metadataBuilder);
        String sensitivityName = sensitivity == null ? "null" : ((Enum<?>) sensitivity).name();
        if (!"ABSOLUTE".equals(sensitivityName) && !"HIGH".equals(sensitivityName)
                && !"NORMAL".equals(sensitivityName)) {
            handles.builderSensitivity.set(metadataBuilder, handles.normalSensitivity);
        }
        handles.putAction.invoke(metadataBuilder, slide(handles, press, handles.slideUpType, question));
        handles.putAction.invoke(metadataBuilder,
                slide(handles, press, handles.slideRightType, question));
        Object patched = handles.buildMetadata.invoke(metadataBuilder);
        if (patched == null) {
            return metadata;
        }
        synchronized (OURS) {
            OURS.put(patched, Boolean.TRUE);
        }
        log("period key gets swipe for ? (sensitivity was " + sensitivityName + ")");
        return patched;
    }

    private static Object slide(Handles handles, Object press, Object type, Object entry)
            throws Throwable {
        Object builder = handles.actionBuilderConstructor.newInstance();
        handles.copyAction.invoke(builder, press);
        handles.actionBuilderType.set(builder, type);
        Object entries = Array.newInstance(handles.entryConstructor.getDeclaringClass(), 1);
        Array.set(entries, 0, entry);
        handles.setEntries.invoke(builder, entries);
        handles.setPopupLabels.invoke(builder, (Object) new String[] {QUESTION});
        handles.actionBuilderIcons.set(builder, new int[] {0});
        Object action = handles.buildAction.invoke(builder);
        if (action != null) {
            synchronized (SLIDES) {
                SLIDES.put(action, entry);
            }
        }
        return action;
    }

    /**
     * Called by Gboard's touch tracker (qin.G) when the finger lifts while a key popup is open,
     * right before it types the popup's pick. A swipe on the period key opens a one-cell "?"
     * popup; the finger is often beside that cell when it lifts, which leaves no pick and
     * types nothing. SwiftKey types "?" for the swipe wherever the finger ends, so do that.
     */
    /**
     * Called by Gboard's glide typing (LatinGestureMotionEventHandler.p) when a touch starts on
     * a key. Glide typing otherwise takes the period-key swipe as a word stroke and the key
     * never sees the finger lift, so a swipe that starts on the period key is never a stroke.
     */
    public static boolean blocksGesture(Object softKeyView) {
        if (softKeyView == null) {
            return false;
        }
        try {
            synchronized (OURS) {
                if (OURS.isEmpty()) {
                    return false;
                }
            }
            if (viewKeyDef == null) {
                Field field = softKeyView.getClass().getDeclaredField("e");
                field.setAccessible(true);
                viewKeyDef = field;
            }
            Object def = viewKeyDef.get(softKeyView);
            synchronized (OURS) {
                return def != null && OURS.containsKey(def);
            }
        } catch (Throwable error) {
            return false;
        }
    }

    public static void pickSlidePopup(Object tracker, Object popup) {
        if (tracker == null || popup == null) {
            return;
        }
        try {
            synchronized (SLIDES) {
                if (SLIDES.isEmpty()) {
                    return;
                }
            }
            if (trackerAction == null) {
                Field action = tracker.getClass().getDeclaredField("n");
                action.setAccessible(true);
                Field pick = popup.getClass().getDeclaredField("f");
                pick.setAccessible(true);
                popupPick = pick;
                trackerAction = action;
            }
            Object action = trackerAction.get(tracker);
            if (action == null) {
                return;
            }
            Object entry;
            synchronized (SLIDES) {
                entry = SLIDES.get(action);
            }
            if (entry == null) {
                return;
            }
            Object pick = popupPick.get(popup);
            if (pick == null) {
                popupPick.set(popup, entry);
            }
            log("period swipe lifted, popup pick was " + pick);
        } catch (Throwable error) {
            log("period swipe pick failed " + error);
        }
    }

    private static final ThreadLocal<Boolean> TRACING = new ThreadLocal<>();
    private static Method traceDirection;
    private static Field traceKeyView;
    private static Field traceKeyDef;
    private static Field[] traceFloats;
    private static int traceCount;
    private static boolean thresholdsLogged;

    /**
     * Diagnostics, called at the start of Gboard's slide direction check (qin.h): logs the
     * movement and what Gboard decides for the period key.
     */
    public static void traceSlide(Object tracker, float x, float y, Object current) {
        if (tracker == null || Boolean.TRUE.equals(TRACING.get()) || traceCount > 5000) {
            return;
        }
        try {
            Class<?> type = tracker.getClass();
            if (traceDirection == null) {
                traceKeyView = type.getDeclaredField("m");
                traceKeyView.setAccessible(true);
                traceFloats = new Field[] {type.getDeclaredField("b"), type.getDeclaredField("c")};
                for (Field field : traceFloats) {
                    field.setAccessible(true);
                }
                traceDirection = type.getDeclaredMethod("h", float.class, float.class,
                        current != null ? current.getClass() : Class.forName("qae", false,
                                type.getClassLoader()));
                traceDirection.setAccessible(true);
            }
            Object view = traceKeyView.get(tracker);
            if (view == null) {
                return;
            }
            if (traceKeyDef == null) {
                traceKeyDef = view.getClass().getDeclaredField("e");
                traceKeyDef.setAccessible(true);
            }
            Object def = traceKeyDef.get(view);
            if (def == null || !String.valueOf(def).contains("PERIOD")) {
                return;
            }
            periodSeenAt = android.os.SystemClock.uptimeMillis();
            TRACING.set(Boolean.TRUE);
            Object result;
            try {
                result = traceDirection.invoke(tracker, x, y, current);
            } finally {
                TRACING.set(Boolean.FALSE);
            }
            periodSeenAt = android.os.SystemClock.uptimeMillis();
            if (result == current && traceCount > 0) {
                return;
            }
            traceCount++;
            if (!thresholdsLogged) {
                thresholdsLogged = true;
                try {
                    Field owner = type.getDeclaredField("r");
                    owner.setAccessible(true);
                    Object bundle = owner.get(tracker);
                    StringBuilder values = new StringBuilder("slide thresholds");
                    for (String name : new String[] {"e", "f", "g", "h", "i"}) {
                        Field field = bundle.getClass().getDeclaredField(name);
                        field.setAccessible(true);
                        values.append(' ').append(name).append('=').append(field.get(bundle));
                    }
                    log(values.toString());
                } catch (Throwable error) {
                    log("slide thresholds unknown " + error);
                }
            }
            float startX = traceFloats[0].getFloat(tracker);
            float startY = traceFloats[1].getFloat(tracker);
            log("slide check dx=" + (x - startX) + " dy=" + (y - startY) + " current=" + current
                    + " -> " + result);
        } catch (Throwable error) {
            traceCount = 1000;
            log("slide trace failed " + error);
        }
    }

    private static volatile long periodSeenAt;
    private static int eventCount;

    /** Diagnostics: touch events after a period-key touch (removed once the swipe works). */
    public static void traceUp(Object tracker, Object event) {
        traceEvent("up(qil)", tracker, event);
    }

    public static void traceG(Object tracker, Object event) {
        traceEvent("G", tracker, null);
    }

    public static void traceFire(Object tracker, Object action) {
        traceEvent("fire", tracker, action);
    }

    public static void traceSwitch(Object tracker, Object view) {
        traceEvent("switch-key", tracker, view == null ? "null" : view.getClass().getSimpleName()
                + "@" + Integer.toHexString(System.identityHashCode(view)));
    }

    public static void traceReset(Object tracker) {
        traceEvent("reset", tracker, null);
    }

    public static void traceMotion(Object handler, Object event) {
        if (!(event instanceof android.view.MotionEvent motion)
                || motion.getActionMasked() == android.view.MotionEvent.ACTION_MOVE) {
            return;
        }
        traceEvent("motion " + android.view.MotionEvent.actionToString(motion.getActionMasked())
                + " handler=" + handler.getClass().getSimpleName(), null, null);
    }

    private static void traceEvent(String tag, Object tracker, Object extra) {
        if (android.os.SystemClock.uptimeMillis() - periodSeenAt > 3000 || eventCount > 5000) {
            return;
        }
        eventCount++;
        StringBuilder line = new StringBuilder("evt ").append(tag);
        try {
            if (tracker != null) {
                line.append(" t=").append(Integer.toHexString(System.identityHashCode(tracker)));
                Object view = traceKeyView == null ? null : traceKeyView.get(tracker);
                Object def = view == null || traceKeyDef == null ? null : traceKeyDef.get(view);
                line.append(" key=").append(def == null ? "null"
                        : String.valueOf(def).contains("PERIOD") ? "PERIOD"
                        : "other@" + Integer.toHexString(System.identityHashCode(view)));
                Field current = tracker.getClass().getDeclaredField("n");
                current.setAccessible(true);
                Object action = current.get(tracker);
                line.append(" cur=").append(action == null ? "null" : typeOf(action));
                Field popupField = tracker.getClass().getDeclaredField("q");
                popupField.setAccessible(true);
                Object popup = popupField.get(tracker);
                if (popup == null) {
                    line.append(" popup=null");
                } else {
                    Method showing = popup.getClass().getDeclaredMethod("b");
                    showing.setAccessible(true);
                    line.append(" popup=").append(showing.invoke(popup));
                }
                synchronized (SLIDES) {
                    line.append(" slides=").append(SLIDES.size());
                    if (action != null) {
                        line.append(" ours=").append(SLIDES.containsKey(action));
                    }
                }
            }
            if (extra != null) {
                String text = extra.getClass().getSimpleName().equals("ActionDef")
                        ? typeOf(extra) + " " + extra : String.valueOf(extra);
                line.append(" extra=").append(text.length() > 220 ? text.substring(0, 220) : text);
            }
        } catch (Throwable error) {
            line.append(" !").append(error);
        }
        log(line.toString());
    }

    private static String typeOf(Object action) throws Exception {
        Field type = action.getClass().getDeclaredField("e");
        type.setAccessible(true);
        return String.valueOf(type.get(action));
    }

    private static void log(String message) {
        try {
            dev.jason.gboardpatches.extension.advancedvoice.GboardVoicePunctuationRuntime
                    .log(message);
        } catch (Throwable ignored) {
        }
    }

    private static Handles handles(ClassLoader loader) throws Throwable {
        synchronized (HANDLES) {
            Handles cached = HANDLES.get(loader);
            if (cached == null) {
                cached = new Handles(loader);
                HANDLES.put(loader, cached);
            }
            return cached;
        }
    }

    private static final class Handles {
        final Method lookup;
        final Field actionEntries;
        final Field entryKeycode;
        final Field entryIntention;
        final Field entryData;
        final Constructor<?> entryConstructor;
        final Constructor<?> actionBuilderConstructor;
        final Field actionBuilderType;
        final Field actionBuilderIcons;
        final Method copyAction;
        final Method setEntries;
        final Method setPopupLabels;
        final Method buildAction;
        final Constructor<?> metadataBuilderConstructor;
        final Method copyMetadata;
        final Method putAction;
        final Method buildMetadata;
        final Object pressType;
        final Object longPressType;
        final Object slideUpType;
        final Object slideRightType;
        final Field builderSensitivity;
        final Object normalSensitivity;

        Handles(ClassLoader loader) throws Throwable {
            Class<?> softKeyDef = Class.forName(
                    "com.google.android.libraries.inputmethod.metadata.SoftKeyDef", false, loader);
            Class<?> actionDef = Class.forName(
                    "com.google.android.libraries.inputmethod.metadata.ActionDef", false, loader);
            Class<?> actionType = Class.forName("qae", false, loader);
            Class<?> entry = Class.forName("qbc", false, loader);
            Class<?> intention = Class.forName("qbb", false, loader);
            Class<?> actionBuilder = Class.forName("qaf", false, loader);
            Class<?> metadataBuilder = Class.forName("qcv", false, loader);

            lookup = method(softKeyDef, "g", actionType);
            actionEntries = field(actionDef, "f");
            entryKeycode = field(entry, "c");
            entryIntention = field(entry, "d");
            entryData = field(entry, "e");
            entryConstructor = entry.getDeclaredConstructor(
                    int.class, intention, Object.class, int.class);
            entryConstructor.setAccessible(true);
            actionBuilderConstructor = actionBuilder.getDeclaredConstructor();
            actionBuilderConstructor.setAccessible(true);
            actionBuilderType = field(actionBuilder, "a");
            actionBuilderIcons = field(actionBuilder, "d");
            copyAction = method(actionBuilder, "i", actionDef);
            setEntries = method(actionBuilder, "n", Array.newInstance(entry, 0).getClass());
            setPopupLabels = method(actionBuilder, "t", String[].class);
            buildAction = method(actionBuilder, "c");
            metadataBuilderConstructor = metadataBuilder.getDeclaredConstructor();
            metadataBuilderConstructor.setAccessible(true);
            copyMetadata = method(metadataBuilder, "k", softKeyDef);
            putAction = method(metadataBuilder, "t", actionDef);
            buildMetadata = method(metadataBuilder, "b");
            pressType = value(actionType, "PRESS");
            longPressType = value(actionType, "LONG_PRESS");
            slideUpType = value(actionType, "SLIDE_UP");
            slideRightType = value(actionType, "SLIDE_RIGHT");
            builderSensitivity = field(metadataBuilder, "l");
            normalSensitivity = value(builderSensitivity.getType(), "NORMAL");
        }

        Object[] entries(Object action) throws IllegalAccessException {
            Object value = action == null ? null : actionEntries.get(action);
            return value instanceof List<?> list ? list.toArray() : new Object[0];
        }

        private static Method method(Class<?> owner, String name, Class<?>... types)
                throws NoSuchMethodException {
            Method method = owner.getDeclaredMethod(name, types);
            method.setAccessible(true);
            return method;
        }

        private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        }

        @SuppressWarnings({"rawtypes", "unchecked"})
        private static Object value(Class<?> type, String name) {
            return Enum.valueOf((Class<? extends Enum>) type.asSubclass(Enum.class), name);
        }
    }
}
