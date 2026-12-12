package dev.jason.gboardpatches.extension.advancedvoice;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.List;
import dev.jason.gboardpatches.extension.settings.GboardPatchesSettings;

/** Voice language key, spoken punctuation ("chấm", "phẩy") and header balance key options. */
public final class GboardVoiceExtrasSettings {
    public static final String PREF_KEY_LANGUAGE_KEY_ENABLED = "pref_voice_language_key_enabled";
    public static final String PREF_KEY_SPOKEN_PUNCTUATION_ENABLED =
            "pref_voice_spoken_punctuation_enabled";
    public static final String PREF_KEY_SPOKEN_PUNCTUATION_DELAY_MS =
            "pref_voice_spoken_punctuation_delay_ms";
    public static final String PREF_KEY_SPOKEN_PUNCTUATION_RULES =
            "pref_voice_spoken_punctuation_rules";
    public static final String PREF_KEY_AUTO_CAPITALIZE = "pref_voice_auto_capitalize_enabled";
    public static final String PREF_KEY_HEADER_BALANCE_KEY = "pref_header_balance_key";
    public static final boolean DEFAULT_LANGUAGE_KEY_ENABLED = true;
    public static final boolean DEFAULT_SPOKEN_PUNCTUATION_ENABLED = true;
    public static final boolean DEFAULT_AUTO_CAPITALIZE = true;
    public static final int DEFAULT_DELAY_MS = 500;
    public static final int MIN_DELAY_MS = 250;
    public static final int MAX_DELAY_MS = 2000;
    public static final int DELAY_STEP_MS = 250;
    /** Header key left of the mic; "none" leaves an empty slot that only keeps the balance. */
    public static final String BALANCE_KEY_NONE = "none";
    public static final String DEFAULT_BALANCE_KEY = "text_edit_paste";
    public static final String[] BALANCE_KEY_TOKENS = {
            "text_edit_paste",
            "text_edit_undo",
            "text_edit_delete_word",
            "text_edit_select_all",
            "text_edit_copy",
            "text_edit_switch_keyboard",
            BALANCE_KEY_NONE};

    private static volatile long cachedAt;
    private static volatile boolean languageKey = DEFAULT_LANGUAGE_KEY_ENABLED;
    private static volatile boolean punctuation = DEFAULT_SPOKEN_PUNCTUATION_ENABLED;
    private static volatile boolean capitalize = DEFAULT_AUTO_CAPITALIZE;
    private static volatile int delayMs = DEFAULT_DELAY_MS;
    private static volatile String balanceKey = DEFAULT_BALANCE_KEY;
    private static volatile String rulesSource;
    private static volatile List<VoicePunctuationRules.Rule> activeRules =
            VoicePunctuationRules.active(VoicePunctuationRules.defaults());

    private GboardVoiceExtrasSettings() {}

    public static int sanitizeDelay(int value) {
        int clamped = Math.max(MIN_DELAY_MS, Math.min(MAX_DELAY_MS, value));
        return Math.round(clamped / (float) DELAY_STEP_MS) * DELAY_STEP_MS;
    }

    /** Re-reads the preferences at most once a second; IME hot paths call this. */
    public static void refresh(Context context, boolean force) {
        long now = android.os.SystemClock.uptimeMillis();
        if (!force && now - cachedAt < 1000L) return;
        cachedAt = now;
        try {
            SharedPreferences preferences = GboardPatchesSettings.preferencesOrNull(context);
            if (preferences == null) return;
            languageKey = preferences.getBoolean(PREF_KEY_LANGUAGE_KEY_ENABLED,
                    DEFAULT_LANGUAGE_KEY_ENABLED);
            punctuation = preferences.getBoolean(PREF_KEY_SPOKEN_PUNCTUATION_ENABLED,
                    DEFAULT_SPOKEN_PUNCTUATION_ENABLED);
            capitalize = preferences.getBoolean(PREF_KEY_AUTO_CAPITALIZE, DEFAULT_AUTO_CAPITALIZE);
            delayMs = sanitizeDelay(preferences.getInt(PREF_KEY_SPOKEN_PUNCTUATION_DELAY_MS,
                    DEFAULT_DELAY_MS));
            balanceKey = sanitizeBalanceKey(preferences.getString(PREF_KEY_HEADER_BALANCE_KEY,
                    DEFAULT_BALANCE_KEY));
            String source = preferences.getString(PREF_KEY_SPOKEN_PUNCTUATION_RULES, "");
            if (!java.util.Objects.equals(source, rulesSource)) {
                rulesSource = source;
                activeRules = VoicePunctuationRules.active(VoicePunctuationRules.parse(source));
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean languageKeyEnabled() {
        return languageKey;
    }

    public static boolean spokenPunctuationEnabled() {
        return punctuation;
    }

    public static boolean autoCapitalizeEnabled() {
        return capitalize;
    }

    public static int delayMs() {
        return delayMs;
    }

    public static String balanceKey() {
        return balanceKey;
    }

    static List<VoicePunctuationRules.Rule> activeRules() {
        return activeRules;
    }

    public static String sanitizeBalanceKey(String value) {
        for (String token : BALANCE_KEY_TOKENS) {
            if (token.equals(value)) return token;
        }
        return DEFAULT_BALANCE_KEY;
    }

    public static boolean readLanguageKey(SharedPreferences preferences) {
        try {
            return preferences.getBoolean(PREF_KEY_LANGUAGE_KEY_ENABLED, DEFAULT_LANGUAGE_KEY_ENABLED);
        } catch (Throwable ignored) {
            return DEFAULT_LANGUAGE_KEY_ENABLED;
        }
    }

    public static boolean readPunctuation(SharedPreferences preferences) {
        try {
            return preferences.getBoolean(PREF_KEY_SPOKEN_PUNCTUATION_ENABLED,
                    DEFAULT_SPOKEN_PUNCTUATION_ENABLED);
        } catch (Throwable ignored) {
            return DEFAULT_SPOKEN_PUNCTUATION_ENABLED;
        }
    }

    public static boolean readCapitalize(SharedPreferences preferences) {
        try {
            return preferences.getBoolean(PREF_KEY_AUTO_CAPITALIZE, DEFAULT_AUTO_CAPITALIZE);
        } catch (Throwable ignored) {
            return DEFAULT_AUTO_CAPITALIZE;
        }
    }

    public static int readDelay(SharedPreferences preferences) {
        try {
            return sanitizeDelay(preferences.getInt(PREF_KEY_SPOKEN_PUNCTUATION_DELAY_MS,
                    DEFAULT_DELAY_MS));
        } catch (Throwable ignored) {
            return DEFAULT_DELAY_MS;
        }
    }

    public static String readBalanceKey(SharedPreferences preferences) {
        try {
            return sanitizeBalanceKey(preferences.getString(PREF_KEY_HEADER_BALANCE_KEY,
                    DEFAULT_BALANCE_KEY));
        } catch (Throwable ignored) {
            return DEFAULT_BALANCE_KEY;
        }
    }

    public static List<VoicePunctuationRules.Rule> readRules(Context context) {
        try {
            SharedPreferences preferences = GboardPatchesSettings.preferencesOrNull(context);
            if (preferences != null) {
                return VoicePunctuationRules.parse(
                        preferences.getString(PREF_KEY_SPOKEN_PUNCTUATION_RULES, ""));
            }
        } catch (Throwable ignored) {
        }
        return VoicePunctuationRules.defaults();
    }

    /** Saves the whole list; null brings the built-in list back. */
    public static void writeRules(Context context, List<VoicePunctuationRules.Rule> rules) {
        try {
            SharedPreferences preferences = GboardPatchesSettings.preferencesOrNull(context);
            if (preferences == null) return;
            SharedPreferences.Editor editor = preferences.edit();
            if (rules == null) {
                editor.remove(PREF_KEY_SPOKEN_PUNCTUATION_RULES);
            } else {
                editor.putString(PREF_KEY_SPOKEN_PUNCTUATION_RULES,
                        VoicePunctuationRules.serialize(rules));
            }
            editor.commit();
            cachedAt = 0L;
        } catch (Throwable ignored) {
        }
    }

    public static void write(Context context, String key, Object value) {
        try {
            SharedPreferences preferences = GboardPatchesSettings.preferencesOrNull(context);
            if (preferences == null) return;
            SharedPreferences.Editor editor = preferences.edit();
            if (value instanceof Boolean bool) editor.putBoolean(key, bool);
            else if (value instanceof Integer number) editor.putInt(key, number);
            else if (value instanceof String string) editor.putString(key, string);
            editor.commit();
            cachedAt = 0L;
        } catch (Throwable ignored) {
        }
    }
}
