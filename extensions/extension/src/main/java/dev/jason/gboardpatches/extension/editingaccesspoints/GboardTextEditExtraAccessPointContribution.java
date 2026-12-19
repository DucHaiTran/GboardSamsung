package dev.jason.gboardpatches.extension.editingaccesspoints;

import android.content.Context;
import android.graphics.drawable.Icon;
import android.os.Looper;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import dev.jason.gboardpatches.extension.R;
import dev.jason.gboardpatches.extension.settings.GboardPatchesSettings;
import dev.jason.gboardpatches.extension.settings.GboardSettingsText;

/** Delete word / delete all / undo / redo Access Points with drawn icons. */
public final class GboardTextEditExtraAccessPointContribution {
    public static final GboardTextEditExtraAccessPointContribution INSTANCE =
            new GboardTextEditExtraAccessPointContribution();
    private static volatile Handles handles;

    private GboardTextEditExtraAccessPointContribution() {}

    static boolean enabled(Context context) {
        try {
            return GboardPatchesSettings.readRuntimeSetting(context,
                    preferences -> GboardEditingAccessPointsSettings.read(preferences,
                            GboardEditingAccessPointsSettings.ENABLED), false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public Object extendOrderCatalog(Context context, Object original) {
        try {
            if (!(original instanceof Collection<?> stock) || !enabled(context)) return original;
            List<String> result = new ArrayList<>();
            for (Object value : stock) {
                if (value instanceof String token && !result.contains(token)) result.add(token);
            }
            for (TextEditExtraAction action : TextEditExtraAction.values()) {
                if (!result.contains(action.token)) result.add(action.token);
            }
            Class<?> catalog = Class.forName("wpa", false, original.getClass().getClassLoader());
            Method copy = catalog.getDeclaredMethod("n", Collection.class);
            copy.setAccessible(true);
            return copy.invoke(null, result);
        } catch (Throwable ignored) {
            return original;
        }
    }

    public void register(Object controller, Context context) throws Throwable {
        if (controller == null || context == null || !enabled(context)) return;
        ClassLoader loader = controller.getClass().getClassLoader();
        Handles binding = handles;
        if (binding == null || binding.loader != loader) {
            binding = new Handles(loader);
            handles = binding;
        }
        String tag = null;
        try {
            tag = GboardSettingsText.languageTag(context);
        } catch (Throwable ignored) {
        }
        for (TextEditExtraAction action : TextEditExtraAction.values()) {
            Icon icon = GboardEditingAccessPointIcons.createIcon(context, action.token);
            if (icon == null) continue;
            binding.register(controller, action.token, icon, label(action, tag),
                    () -> click(action));
        }
    }

    static void click(TextEditExtraAction action) {
        try {
            if (Looper.myLooper() != Looper.getMainLooper()) return;
            action.perform(GboardEditingAccessPointsRuntime.currentService());
        } catch (Throwable ignored) {
            // Access Point callbacks must never throw into Gboard.
        }
    }

    public static int labelRes(TextEditExtraAction action) {
        return switch (action) {
            case DELETE_WORD -> R.string.gboard_edit_ap_label_delete_word;
            case DELETE_ALL -> R.string.gboard_edit_ap_label_delete_all;
            case UNDO -> R.string.gboard_edit_ap_label_undo;
            case REDO -> R.string.gboard_edit_ap_label_redo;
            case SWITCH_KEYBOARD -> R.string.gboard_edit_ap_label_switch_keyboard;
            case WORD_LEFT -> R.string.gboard_edit_ap_label_word_left;
            case CHAR_LEFT -> R.string.gboard_edit_ap_label_arrow_left;
            case CHAR_RIGHT -> R.string.gboard_edit_ap_label_arrow_right;
            case WORD_RIGHT -> R.string.gboard_edit_ap_label_word_right;
        };
    }

    static String englishLabel(TextEditExtraAction action) {
        return switch (action) {
            case DELETE_WORD -> "Delete word";
            case DELETE_ALL -> "Delete all";
            case UNDO -> "Undo";
            case REDO -> "Redo";
            case SWITCH_KEYBOARD -> "Switch keyboard";
            case WORD_LEFT -> "Previous word";
            case CHAR_LEFT -> "Left";
            case CHAR_RIGHT -> "Right";
            case WORD_RIGHT -> "Next word";
        };
    }

    private static String label(TextEditExtraAction action, String tag) {
        try {
            String text = GboardSettingsText.getInLanguage(labelRes(action),
                    tag == null || tag.isEmpty() ? "en" : tag);
            if (text != null && !text.isEmpty()) return text;
        } catch (Throwable ignored) {
        }
        return englishLabel(action);
    }

    static final class Handles {
        final ClassLoader loader;
        final Method factory, token, icon, runnable, build, register;
        final Field iconObject, title;

        Handles(ClassLoader loader) throws ReflectiveOperationException {
            this.loader = loader;
            Class<?> descriptor = Class.forName("mtr", false, loader);
            Class<?> builder = Class.forName("mtm", false, loader);
            Class<?> controller = Class.forName("mwv", false, loader);
            factory = method(descriptor, "c", builder, true);
            token = method(builder, "l", void.class, false, String.class);
            icon = method(builder, "i", void.class, false, int.class);
            runnable = method(builder, "q", void.class, false, Runnable.class);
            build = method(builder, "a", descriptor, false);
            register = method(controller, "g", void.class, false, descriptor, boolean.class);
            iconObject = field(builder, "c", Icon.class);
            title = field(builder, "d", String.class);
        }

        void register(Object controller, String tokenValue, Icon image, String text,
                Runnable callback) throws ReflectiveOperationException {
            Object builder = factory.invoke(null);
            token.invoke(builder, tokenValue);
            icon.invoke(builder, 0);
            iconObject.set(builder, image);
            title.set(builder, text);
            runnable.invoke(builder, callback);
            register.invoke(controller, build.invoke(builder), false);
        }

        private static Field field(Class<?> owner, String name, Class<?> type)
                throws ReflectiveOperationException {
            Field field = owner.getDeclaredField(name);
            if (field.getType() != type || Modifier.isStatic(field.getModifiers())) {
                throw new NoSuchFieldException(name);
            }
            field.setAccessible(true);
            return field;
        }

        private static Method method(Class<?> owner, String name, Class<?> result,
                boolean isStatic, Class<?>... args) throws ReflectiveOperationException {
            Method method = owner.getDeclaredMethod(name, args);
            if (method.getReturnType() != result
                    || Modifier.isStatic(method.getModifiers()) != isStatic) {
                throw new NoSuchMethodException(name);
            }
            method.setAccessible(true);
            return method;
        }
    }
}
