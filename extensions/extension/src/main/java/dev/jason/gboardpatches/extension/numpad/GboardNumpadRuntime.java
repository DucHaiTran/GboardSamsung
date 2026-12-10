package dev.jason.gboardpatches.extension.numpad;

import android.content.Context;
import android.util.Log;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * SwiftKey-style number pad: the "?123" key of the letter keyboard sends
 * SWITCH_TO_NON_PRIME_KEYBOARD (-10030) with the "symbol" keyboard as payload. When the option is
 * on, the press is rewritten to a plain SWITCH_KEYBOARD (-10004) to Gboard's own "digit" keyboard, which shows 1-9 in a 3x3 grid with
 * operators beside it. The digit keyboard's "=\<" key uses plain SWITCH_KEYBOARD (-10004) and is
 * left untouched, so the symbols page stays one tap away.
 *
 * <p>Runs inside the shared IME input-event hook and only rewrites the event's key data; it never
 * consumes the event, so the stock keyboard switch still performs the transition.
 */
public final class GboardNumpadRuntime {
    private static final String TAG = "GboardPatches";
    private static final String LOG_PREFIX = "[gboard-numpad-18.5.4] ";

    public static final int KEYCODE_SWITCH_TO_NON_PRIME_KEYBOARD = -10030;
    public static final int KEYCODE_SWITCH_KEYBOARD = -10004;
    public static final String SYMBOL_KEYBOARD = "symbol";
    public static final String DIGIT_KEYBOARD = "numpad_swiftkey";
    private static final String PRESS = "PRESS";

    private static final String EVENT_CLASS = "ohe";
    private static final String ENTRY_CLASS = "qbc";

    private static final AtomicInteger LOG_COUNT = new AtomicInteger();
    private static volatile Handles handles;
    private static volatile boolean handlesFailed;

    private GboardNumpadRuntime() {
    }

    /** Pure decision used by the runtime and unit tests. */
    public static boolean shouldRedirect(boolean enabled, String actionTypeName, int keyCode,
            Object payload) {
        return enabled
                && PRESS.equals(actionTypeName)
                && keyCode == KEYCODE_SWITCH_TO_NON_PRIME_KEYBOARD
                && SYMBOL_KEYBOARD.equals(payload);
    }

    /** Rewrites a "?123" press in place; always lets the stock dispatcher continue. */
    public static void maybeRedirect(Context context, Object event) {
        if (event == null || handlesFailed) {
            return;
        }
        try {
            Handles h = handles(event.getClass().getClassLoader());
            if (h == null || !h.eventClass.isInstance(event)) {
                return;
            }
            Object entries = h.eventEntries.get(event);
            if (entries == null || !entries.getClass().isArray() || Array.getLength(entries) != 1) {
                return;
            }
            Object entry = Array.get(entries, 0);
            if (entry == null) {
                return;
            }
            Object actionType = h.eventActionType.get(event);
            String actionTypeName = actionType instanceof Enum<?> e ? e.name() : null;
            int keyCode = h.entryCode.getInt(entry);
            Object payload = h.entryPayload.get(entry);
            if (!shouldRedirect(GboardNumpadSettings.isEnabled(context),
                    actionTypeName, keyCode, payload)) {
                return;
            }
            Object replacement = h.entryConstructor.newInstance(
                    KEYCODE_SWITCH_KEYBOARD, h.entryIntention.get(entry), DIGIT_KEYBOARD, h.entryExtra.getInt(entry));
            Object rewritten = Array.newInstance(h.entryClass, 1);
            Array.set(rewritten, 0, replacement);
            h.eventEntries.set(event, rewritten);
            log("redirected ?123 to digit keyboard");
        } catch (Throwable failure) {
            logFailure("redirect failed", failure);
        }
    }

    private static Handles handles(ClassLoader classLoader) {
        Handles cached = handles;
        if (cached != null) {
            return cached;
        }
        synchronized (GboardNumpadRuntime.class) {
            if (handles != null || handlesFailed) {
                return handles;
            }
            try {
                handles = new Handles(classLoader);
            } catch (Throwable failure) {
                handlesFailed = true;
                logFailure("reflection binding failed", failure);
            }
            return handles;
        }
    }

    private static final class Handles {
        final Class<?> eventClass;
        final Class<?> entryClass;
        final Field eventActionType;
        final Field eventEntries;
        final Field entryCode;
        final Field entryIntention;
        final Field entryPayload;
        final Field entryExtra;
        final Constructor<?> entryConstructor;

        Handles(ClassLoader classLoader) throws Throwable {
            eventClass = Class.forName(EVENT_CLASS, false, classLoader);
            entryClass = Class.forName(ENTRY_CLASS, false, classLoader);
            eventActionType = field(eventClass, "a");
            eventEntries = field(eventClass, "b");
            entryCode = field(entryClass, "c");
            entryIntention = field(entryClass, "d");
            entryPayload = field(entryClass, "e");
            entryExtra = field(entryClass, "g");
            if (!eventEntries.getType().isArray()
                    || eventEntries.getType().getComponentType() != entryClass
                    || entryCode.getType() != int.class
                    || entryExtra.getType() != int.class
                    || entryPayload.getType() != Object.class) {
                throw new IllegalStateException("Unexpected event/entry layout");
            }
            entryConstructor = entryClass.getDeclaredConstructor(
                    int.class, entryIntention.getType(), Object.class, int.class);
            entryConstructor.setAccessible(true);
        }

        private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        }
    }

    private static void log(String message) {
        try {
            if (LOG_COUNT.getAndIncrement() < 20) Log.i(TAG, LOG_PREFIX + message);
        } catch (Throwable ignored) {
            // Logging must not affect the keyboard path.
        }
    }

    private static void logFailure(String message, Throwable failure) {
        try {
            if (LOG_COUNT.getAndIncrement() < 20) Log.w(TAG, LOG_PREFIX + message, failure);
        } catch (Throwable ignored) {
            // Logging must not affect the keyboard path.
        }
    }
}
