package dev.jason.gboardpatches.extension.swiftkeyskin;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.io.File;

import dev.jason.gboardpatches.extension.customtheme.GboardCustomThemeInstaller;
import dev.jason.gboardpatches.extension.longpresskeys.GboardLongPressKeysRuntime;
import dev.jason.gboardpatches.extension.settings.GboardPatchesSettings;

/**
 * "SwiftKey look" option. Turning it on installs the SwiftKey theme and remembers the theme that
 * was in use; turning it off puts that theme back.
 */
public final class GboardSwiftKeySkinSettings {
    public static final String KEY_ENABLED = "pref_swiftkey_skin_enabled";
    static final String KEY_SAVED = "pref_swiftkey_skin_saved";
    static final String KEY_PREVIOUS_THEME = "pref_swiftkey_skin_previous_theme";
    static final String KEY_PREVIOUS_BORDER = "pref_swiftkey_skin_previous_border";
    static final String KEY_THEME_VERSION = "pref_swiftkey_skin_theme_version";
    /** Gboard's own theme preferences (device-protected storage). */
    static final String GBOARD_THEME = "additional_keyboard_theme";
    static final String GBOARD_BORDER = "enable_key_border";
    private static final String TAG = "GbSkin";

    private GboardSwiftKeySkinSettings() {
    }

    public static boolean isEnabled(Context context) {
        return GboardPatchesSettings.readRuntimeSetting(context,
                preferences -> preferences != null
                        && preferences.getAll().get(KEY_ENABLED) instanceof Boolean value
                        && value,
                false);
    }

    /** Returns whether the change was made. */
    public static boolean write(Context context, boolean enable) {
        SharedPreferences own = GboardPatchesSettings.preferencesOrNull(context);
        if (own == null) return false;
        SharedPreferences gboard = gboardPreferences(context);
        try {
            if (enable) {
                if (!own.getBoolean(KEY_SAVED, false)) {
                    SharedPreferences.Editor editor = own.edit().putBoolean(KEY_SAVED, true);
                    if (gboard.contains(GBOARD_THEME)) {
                        editor.putString(KEY_PREVIOUS_THEME, gboard.getString(GBOARD_THEME, null));
                    } else {
                        editor.remove(KEY_PREVIOUS_THEME);
                    }
                    if (gboard.contains(GBOARD_BORDER)) {
                        editor.putBoolean(KEY_PREVIOUS_BORDER, gboard.getBoolean(GBOARD_BORDER, false));
                    } else {
                        editor.remove(KEY_PREVIOUS_BORDER);
                    }
                    editor.commit();
                }
                File archive = new File(context.getCacheDir(), "swiftkey_skin_theme.zip");
                GboardSwiftKeySkinTheme.write(archive);
                GboardCustomThemeInstaller.install(context, archive, true);
                own.edit().putBoolean(KEY_ENABLED, true)
                        .putInt(KEY_THEME_VERSION, GboardSwiftKeySkinTheme.VERSION).commit();
            } else {
                SharedPreferences.Editor editor = gboard.edit();
                if (own.getBoolean(KEY_SAVED, false)) {
                    String theme = own.getString(KEY_PREVIOUS_THEME, null);
                    if (theme != null) editor.putString(GBOARD_THEME, theme);
                    else editor.remove(GBOARD_THEME);
                    if (own.contains(KEY_PREVIOUS_BORDER)) {
                        editor.putBoolean(GBOARD_BORDER, own.getBoolean(KEY_PREVIOUS_BORDER, false));
                    } else {
                        editor.remove(GBOARD_BORDER);
                    }
                }
                editor.commit();
                own.edit().putBoolean(KEY_ENABLED, false).putBoolean(KEY_SAVED, false)
                        .remove(KEY_PREVIOUS_THEME).remove(KEY_PREVIOUS_BORDER).commit();
            }
        } catch (Throwable error) {
            Log.w(TAG, "SwiftKey look " + (enable ? "on" : "off") + " failed", error);
            return false;
        } finally {
            GboardSwiftKeySkinRuntime.refresh(context);
            GboardLongPressKeysRuntime.refresh(context);
        }
        return true;
    }

    /** After an update: replaces the installed SwiftKey theme when it is an older version. */
    static void updateThemeInBackground(Context context) {
        Context app = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        new Thread(() -> {
            try {
                updateTheme(app);
            } catch (Throwable error) {
                Log.w(TAG, "SwiftKey theme update failed", error);
            }
        }, "GbSkinTheme").start();
    }

    private static void updateTheme(Context context) throws Exception {
        SharedPreferences own = GboardPatchesSettings.preferencesOrNull(context);
        if (own == null || own.getInt(KEY_THEME_VERSION, 1) >= GboardSwiftKeySkinTheme.VERSION) {
            return;
        }
        String current = gboardPreferences(context).getString(GBOARD_THEME, null);
        File installed = current != null && current.startsWith("files:")
                ? new File(context.getFilesDir(), current.substring("files:".length())) : null;
        // The user may have picked another theme since; that choice stays.
        if (installed != null && GboardSwiftKeySkinTheme.isOurs(installed)) {
            File archive = new File(context.getCacheDir(), "swiftkey_skin_theme.zip");
            GboardSwiftKeySkinTheme.write(archive);
            File updated = GboardCustomThemeInstaller.install(context, archive, true);
            if (!updated.equals(installed)) installed.delete();
        }
        own.edit().putInt(KEY_THEME_VERSION, GboardSwiftKeySkinTheme.VERSION).commit();
    }

    private static SharedPreferences gboardPreferences(Context context) {
        Context storage = context.createDeviceProtectedStorageContext();
        return storage.getSharedPreferences(context.getPackageName() + "_preferences",
                Context.MODE_PRIVATE);
    }
}
