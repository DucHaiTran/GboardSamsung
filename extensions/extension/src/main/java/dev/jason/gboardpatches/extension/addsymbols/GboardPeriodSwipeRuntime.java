package dev.jason.gboardpatches.extension.addsymbols;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * A swipe on the period key opens its long-press popup ("! . , ?") at once, as on SwiftKey, so
 * the finger picks a symbol without the long-press wait. Gboard already handles slide actions on
 * keys (the Japanese flick keys use them); the period key just has none. This adds SLIDE_UP,
 * SLIDE_LEFT and SLIDE_RIGHT actions to its definition; when Gboard switches to one of them
 * (qin.n), {@link #openPopupForSlide} runs Gboard's own long-press handler instead. If that
 * fails, the swipe types the "?" entry of the long-press popup.
 *
 * <p>Gboard hooks: qin.n calls openPopupForSlide, qin.G calls pickSlidePopup and
 * LatinGestureMotionEventHandler.p calls blocksGesture. How Gboard's touch handling works and
 * why each hook is needed: docs/dev/period-key-swipe.md.
 */
public final class GboardPeriodSwipeRuntime {
    private static final int KEYCODE_PERIOD = 56;
    private static final String QUESTION = "?";
    /** The popup before "," became its preselected cell; shown as "! , . ?". */
    private static final List<String> OLD_POPUP = Arrays.asList(".", "?", ",", "!");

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
        Object commaPopup = commaFirst(handles, longPress);
        if (commaPopup != null) {
            handles.putAction.invoke(metadataBuilder, commaPopup);
        }
        // HIGH counts a swipe after about 21 px on the S25 (NORMAL needs 42, LESS 84), so the
        // popup opens about as soon as the finger starts moving, as on SwiftKey.
        Object sensitivity = handles.builderSensitivity.get(metadataBuilder);
        String sensitivityName = sensitivity == null ? "null" : ((Enum<?>) sensitivity).name();
        if (!"ABSOLUTE".equals(sensitivityName) && !"HIGH".equals(sensitivityName)) {
            handles.builderSensitivity.set(metadataBuilder, handles.highSensitivity);
        }
        handles.putAction.invoke(metadataBuilder, slide(handles, press, handles.slideUpType, question));
        handles.putAction.invoke(metadataBuilder,
                slide(handles, press, handles.slideRightType, question));
        handles.putAction.invoke(metadataBuilder,
                slide(handles, press, handles.slideLeftType, question));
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

    /**
     * The long-press action with "," in the preselected cell, or null when it is not the
     * ". ? , !" popup. The layout XML already says ", ? . !", but Gboard keeps parsed keyboards
     * on disk (cache/auto_clean/kb_def) until its versionCode changes, which a patched build
     * never does, so an updated install still gets the old order from there.
     */
    private static Object commaFirst(Handles handles, Object longPress) throws Throwable {
        Object[] entries = handles.entries(longPress);
        List<String> data = new ArrayList<>();
        for (Object entry : entries) {
            Object value = handles.entryData.get(entry);
            data.add(value == null ? null : value.toString());
        }
        int comma = commaToSwap(data);
        if (comma < 0) {
            return null;
        }
        Object array = Array.newInstance(
                handles.entryConstructor.getDeclaringClass(), entries.length);
        String[] labels = new String[entries.length];
        for (int i = 0; i < entries.length; i++) {
            int from = i == 0 ? comma : i == comma ? 0 : i;
            Array.set(array, i, entries[from]);
            labels[i] = data.get(from);
        }
        Object builder = handles.actionBuilderConstructor.newInstance();
        handles.copyAction.invoke(builder, longPress);
        handles.setEntries.invoke(builder, array);
        handles.setPopupLabels.invoke(builder, (Object) labels);
        return handles.buildAction.invoke(builder);
    }

    /** Where "," is in the old ". ? , !" list, to trade places with "."; -1 for any other list. */
    static int commaToSwap(List<String> data) {
        return OLD_POPUP.equals(data) ? OLD_POPUP.indexOf(",") : -1;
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

    private static Field trackerLongPress;
    private static Field trackerLongPressTask;
    private static final ThreadLocal<Boolean> OPENING = new ThreadLocal<>();

    /**
     * Called at the start of Gboard's qin.n, which switches the touch to a new action while the
     * finger moves. When that action is one of the period key's swipes, open the key's
     * long-press popup right away instead, as SwiftKey does: the finger then picks "!", ".",
     * "," or "?" by where it goes, the same as after a long press. Returns true when the popup
     * took over, so qin.n skips the swipe.
     */
    public static boolean openPopupForSlide(Object tracker, Object action) {
        if (tracker == null || action == null || Boolean.TRUE.equals(OPENING.get())) {
            return false;
        }
        synchronized (SLIDES) {
            if (!SLIDES.containsKey(action)) {
                return false;
            }
        }
        OPENING.set(Boolean.TRUE);
        try {
            if (trackerLongPress == null) {
                Field task = tracker.getClass().getDeclaredField("A");
                task.setAccessible(true);
                Field runnable = tracker.getClass().getDeclaredField("L");
                runnable.setAccessible(true);
                trackerLongPressTask = task;
                trackerLongPress = runnable;
            }
            Object pending = trackerLongPressTask.get(tracker);
            if (pending instanceof java.util.concurrent.Future<?> future) {
                future.cancel(false); // the long-press timer would open it a second time
            }
            ((Runnable) trackerLongPress.get(tracker)).run();
            return true;
        } catch (Throwable error) {
            log("period swipe popup failed " + error);
            return false; // the swipe still types "?"
        } finally {
            OPENING.set(Boolean.FALSE);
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
        } catch (Throwable error) {
            log("period swipe pick failed " + error);
        }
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
        final Object slideLeftType;
        final Field builderSensitivity;
        final Object highSensitivity;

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
            slideLeftType = value(actionType, "SLIDE_LEFT");
            builderSensitivity = field(metadataBuilder, "l");
            highSensitivity = value(builderSensitivity.getType(), "HIGH");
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
