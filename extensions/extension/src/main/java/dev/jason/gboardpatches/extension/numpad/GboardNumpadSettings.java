package dev.jason.gboardpatches.extension.numpad;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import dev.jason.gboardpatches.extension.settings.GboardPatchesSettings;

/** Persistent toggle for the SwiftKey-style 3x3 number pad opened by the ?123 key. */
public final class GboardNumpadSettings {
    public static final String PREF_KEY_NUMPAD_ENABLED = "pref_numpad_symbol_key_enabled";
    public static final boolean DEFAULT_NUMPAD_ENABLED = true;

    private static final long CACHE_TTL_MS = 1000L;
    private static volatile boolean cachedEnabled = DEFAULT_NUMPAD_ENABLED;
    private static volatile long cachedAtMs = -1L;

    private GboardNumpadSettings() {
    }

    /** Cached runtime read; safe in Direct Boot (falls back to the default). */
    public static boolean isEnabled(Context context) {
        long now = SystemClock.uptimeMillis();
        long cachedAt = cachedAtMs;
        if (cachedAt >= 0L && (now - cachedAt) < CACHE_TTL_MS) {
            return cachedEnabled;
        }
        boolean value = readEnabled(context);
        cachedEnabled = value;
        cachedAtMs = now;
        return value;
    }

    public static boolean readEnabled(Context context) {
        return GboardPatchesSettings.readRuntimeSetting(
                context, GboardNumpadSettings::readEnabled, DEFAULT_NUMPAD_ENABLED);
    }

    public static boolean readEnabled(SharedPreferences preferences) {
        if (preferences == null) {
            return DEFAULT_NUMPAD_ENABLED;
        }
        Object raw = preferences.getAll().get(PREF_KEY_NUMPAD_ENABLED);
        return raw instanceof Boolean value ? value : DEFAULT_NUMPAD_ENABLED;
    }

    public static boolean writeEnabled(Context context, boolean enabled) {
        SharedPreferences preferences = GboardPatchesSettings.preferencesOrNull(context);
        if (preferences == null) {
            return false;
        }
        try {
            boolean saved = preferences.edit().putBoolean(PREF_KEY_NUMPAD_ENABLED, enabled).commit();
            if (saved) {
                cachedEnabled = enabled;
                cachedAtMs = SystemClock.uptimeMillis();
            }
            return saved;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
}
