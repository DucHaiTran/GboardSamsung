package dev.jason.gboardpatches.extension.longpresskeys;

import android.content.Context;
import android.content.SharedPreferences;

import dev.jason.gboardpatches.extension.settings.GboardPatchesSettings;

/** Options of the long-press keys: two symbols per letter key and the Vietnamese order. */
public final class GboardLongPressKeysSettings {
    public static final String KEY_ENABLED = "pref_long_press_keys_two_symbols";
    public static final String KEY_SYMBOLS_FIRST = "pref_long_press_keys_symbols_first";
    public static final String KEY_NO_ACCENTS = "pref_long_press_keys_no_tone_marks";

    private GboardLongPressKeysSettings() {
    }

    static boolean defaultValue(String key) {
        return KEY_ENABLED.equals(key);
    }

    public static boolean read(Context context, String key) {
        return GboardPatchesSettings.readRuntimeSetting(
                context, preferences -> read(preferences, key), defaultValue(key));
    }

    static boolean read(SharedPreferences preferences, String key) {
        if (preferences == null) return defaultValue(key);
        Object raw = preferences.getAll().get(key);
        return raw instanceof Boolean value ? value : defaultValue(key);
    }

    /** Saves an option and rebuilds the keys on screen, so it applies without restarting Gboard. */
    public static void write(Context context, String key, boolean value) {
        SharedPreferences preferences = GboardPatchesSettings.preferencesOrNull(context);
        if (preferences == null) return;
        try {
            preferences.edit().putBoolean(key, value).commit();
        } catch (RuntimeException ignored) {
            return;
        }
        GboardLongPressKeysRuntime.refresh(context);
    }
}
