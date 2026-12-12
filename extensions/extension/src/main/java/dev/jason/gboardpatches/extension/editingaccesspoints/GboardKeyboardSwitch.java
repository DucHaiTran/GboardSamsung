package dev.jason.gboardpatches.extension.editingaccesspoints;

import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import java.util.ArrayList;
import java.util.List;
import dev.jason.gboardpatches.extension.settings.GboardPatchesSettings;

/** The toolbar button that hands typing over to another installed keyboard. */
public final class GboardKeyboardSwitch {
    public static final String PREF_KEY_TARGET = "pref_switch_keyboard_target";
    /** MorpheSwiftKey. */
    public static final String DEFAULT_TARGET = "org.morphe.swiftkey/com.touchtype.KeyboardService";

    private GboardKeyboardSwitch() {}

    /** Keyboards enabled in system settings, other than this one: {id, label}. */
    public static List<String[]> choices(Context context) {
        List<String[]> out = new ArrayList<>();
        try {
            InputMethodManager manager = context.getSystemService(InputMethodManager.class);
            if (manager == null) return out;
            for (InputMethodInfo info : manager.getEnabledInputMethodList()) {
                if (context.getPackageName().equals(info.getPackageName())) continue;
                CharSequence label = info.loadLabel(context.getPackageManager());
                out.add(new String[] {info.getId(),
                        label == null || label.length() == 0 ? info.getId() : label.toString()});
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    public static String readTarget(Context context) {
        try {
            String stored = GboardPatchesSettings.readRuntimeSetting(context,
                    preferences -> preferences.getString(PREF_KEY_TARGET, DEFAULT_TARGET),
                    DEFAULT_TARGET);
            return stored == null || stored.isEmpty() ? DEFAULT_TARGET : stored;
        } catch (Throwable ignored) {
            return DEFAULT_TARGET;
        }
    }

    /** The chosen keyboard when it is enabled, else the next enabled one. */
    static String resolveTarget(Context context) {
        List<String[]> enabled = choices(context);
        String wanted = readTarget(context);
        for (String[] choice : enabled) {
            if (choice[0].equals(wanted)) return wanted;
        }
        for (String[] choice : enabled) {
            if (choice[0].equals(DEFAULT_TARGET)) return DEFAULT_TARGET;
        }
        return enabled.isEmpty() ? null : enabled.get(0)[0];
    }

    public static boolean switchKeyboard(InputMethodService service) {
        if (service == null) return false;
        try {
            String target = resolveTarget(service);
            if (target != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                service.switchInputMethod(target);
                return true;
            }
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    && service.switchToNextInputMethod(false);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
