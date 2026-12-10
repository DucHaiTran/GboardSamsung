package dev.jason.gboardpatches.extension.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

/**
 * One-time stock Gboard defaults for this patch set: turns off "Show emoji switch key" and
 * "Show language switch key" (Settings -> Preferences -> Keys). Applied once per install; any
 * later change the user makes in Gboard's own settings is kept.
 */
public final class GboardStockKeyDefaults {
    private static final String TAG = "GboardPatches";
    /** Gboard keys: strings 0x7f140a87 / 0x7f140a8a in 18.5.4. */
    public static final String STOCK_KEY_SHOW_EMOJI_SWITCH_KEY = "show_emoji_switch_key";
    public static final String STOCK_KEY_SHOW_LANGUAGE_SWITCH_KEY = "show_language_switch_key";
    public static final String PREF_KEY_APPLIED = "pref_stock_key_defaults_applied_v1";

    private static volatile boolean appliedThisProcess;

    private GboardStockKeyDefaults() {
    }

    /** Cheap to call repeatedly; does nothing until credential storage is unlocked. */
    public static void applyOnce(Context context) {
        if (appliedThisProcess || context == null) {
            return;
        }
        try {
            SharedPreferences patches = GboardPatchesSettings.preferencesOrNull(context);
            if (patches == null) {
                return;
            }
            if (patches.getBoolean(PREF_KEY_APPLIED, false)) {
                appliedThisProcess = true;
                return;
            }
            String pkg = context.getPackageName();
            SharedPreferences stock = GboardPatchesSettings.openPreferences(context, pkg + "_preferences");
            if (stock == null) {
                return;
            }
            boolean saved = apply(stock);
            if (saved) {
                patches.edit().putBoolean(PREF_KEY_APPLIED, true).commit();
                appliedThisProcess = true;
                Log.i(TAG, "Applied stock key defaults: emoji and language switch keys off");
            }
        } catch (Throwable failure) {
            Log.w(TAG, "Failed to apply stock key defaults", failure);
        }
    }

    static boolean apply(SharedPreferences stock) {
        return stock.edit()
                .putBoolean(STOCK_KEY_SHOW_EMOJI_SWITCH_KEY, false)
                .putBoolean(STOCK_KEY_SHOW_LANGUAGE_SWITCH_KEY, false)
                .commit();
    }
}
