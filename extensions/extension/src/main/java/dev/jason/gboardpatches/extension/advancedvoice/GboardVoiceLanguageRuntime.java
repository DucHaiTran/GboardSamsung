package dev.jason.gboardpatches.extension.advancedvoice;

import android.content.Context;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * Voice-only language choice for the header language key. Typing language is untouched.
 * Every keyboard session starts on Vietnamese.
 */
public final class GboardVoiceLanguageRuntime {
    public static final String DEFAULT_LANGUAGE = "vi";
    private static volatile String selected = DEFAULT_LANGUAGE;
    private static volatile ClassLoader loader;

    private GboardVoiceLanguageRuntime() {}

    public static void onSessionStarted(Context context) {
        try {
            if (context != null) loader = context.getClassLoader();
            GboardVoiceExtrasSettings.refresh(context, true);
        } catch (Throwable ignored) {
        }
    }

    public static void onKeyboardClosed() {
        selected = DEFAULT_LANGUAGE;
    }

    public static boolean active() {
        return GboardVoiceExtrasSettings.languageKeyEnabled();
    }

    public static String selectedLanguage() {
        return selected;
    }

    /** Two letters shown on the key, e.g. "VI". */
    public static String badge() {
        String language = selected;
        if (language == null || language.length() < 2) return "VI";
        return language.substring(0, 2).toUpperCase(Locale.ROOT);
    }

    /** Vietnamese first, then the other keyboard languages, one entry per language. */
    public static List<String> cycle() {
        List<String> languages = new ArrayList<>();
        languages.add(DEFAULT_LANGUAGE);
        for (Object tag : enabledLanguageTags()) {
            String language = languageOf(String.valueOf(tag));
            if (!language.isEmpty() && !languages.contains(language)) languages.add(language);
        }
        if (languages.size() == 1) languages.add("en");
        return languages;
    }

    public static String next() {
        List<String> languages = cycle();
        int index = languages.indexOf(selected);
        selected = languages.get((index + 1) % languages.size());
        return selected;
    }

    static String languageOf(String tag) {
        if (tag == null) return "";
        String trimmed = tag.trim().replace('_', '-');
        int dash = trimmed.indexOf('-');
        return (dash < 0 ? trimmed : trimmed.substring(0, dash)).toLowerCase(Locale.ROOT);
    }

    /** Hook: result of vec.aV (primary voice language). */
    public static Object overridePrimary(Object original) {
        try {
            if (!active() || original == null) return original;
            String wanted = selected;
            if (wanted.equals(languageOf(tagOf(original)))) return original;
            ClassLoader classLoader = original.getClass().getClassLoader();
            Object fromKeyboard = null;
            for (Object candidate : enabledLanguages(classLoader)) {
                if (wanted.equals(languageOf(tagOf(candidate)))) {
                    fromKeyboard = candidate;
                    break;
                }
            }
            if (fromKeyboard != null) return fromKeyboard;
            Locale locale = DEFAULT_LANGUAGE.equals(wanted)
                    ? Locale.forLanguageTag("vi-VN") : Locale.forLanguageTag(wanted);
            Method create = original.getClass().getDeclaredMethod("e", Locale.class);
            create.setAccessible(true);
            Object built = create.invoke(null, locale);
            return built != null ? built : original;
        } catch (Throwable ignored) {
            return original;
        }
    }

    /** Hook: true makes vec.aX return no secondary languages, so only the chosen one is heard. */
    public static boolean suppressSecondaryLanguages() {
        return active();
    }

    private static List<String> enabledLanguageTags() {
        List<String> tags = new ArrayList<>();
        try {
            for (Object value : enabledLanguages(loader)) {
                String tag = tagOf(value);
                if (tag != null) tags.add(tag);
            }
        } catch (Throwable ignored) {
        }
        return tags;
    }

    private static Collection<?> enabledLanguages(ClassLoader classLoader) throws Throwable {
        if (classLoader == null) return new ArrayList<>();
        Class<?> vec = Class.forName("vec", false, classLoader);
        Method all = vec.getDeclaredMethod("aY");
        all.setAccessible(true);
        Object result = all.invoke(null);
        return result instanceof Collection<?> collection ? collection : new ArrayList<>();
    }

    private static String tagOf(Object languageTag) {
        if (languageTag == null) return null;
        try {
            Field field = languageTag.getClass().getDeclaredField("n");
            field.setAccessible(true);
            Object value = field.get(languageTag);
            if (value instanceof String string) return string;
        } catch (Throwable ignored) {
        }
        return String.valueOf(languageTag);
    }
}
