package dev.jason.gboardpatches.extension.longpresskeys;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Long-press characters of the letter keys, as on the patched SwiftKey: every letter key of the
 * English and Vietnamese layouts holds two symbols (so { } [ ] \ | ` ~ are all reachable) and shows
 * both on the key. Called from {@code SoftKeyView.s} (through GboardAddSymbolsSoftKeyRuntime) with
 * each key's definition before it is drawn.
 *
 * <p>Gboard only puts a symbol on a letter key (and shows it small on the key) when its own "Long
 * press for symbols" setting is on; keys without that hint are left alone, so the setting still
 * hides the small characters.
 */
public final class GboardLongPressKeysRuntime {
    private static final String TAG = "GbKeys";

    /**
     * The two symbols of each letter, the same set as the patched SwiftKey (+13): its stock symbol
     * first, then the added one. C V B N keep one. X keeps Gboard's own.
     */
    static final Map<String, String[]> SYMBOLS = new HashMap<>();

    static {
        String[] pairs = {
                "q1`", "w2^", "e3~", "r4|", "t5[", "y6]", "u7<", "i8>", "o9{", "p0}",
                "a@`", "s#\\", "d&%", "f*?", "g-_", "h+×", "j=÷", "k([", "l)]",
                "z_-", "c\"", "v'", "b:", "n;", "m/\\"};
        for (String pair : pairs) {
            String[] symbols = new String[pair.length() - 1];
            for (int i = 1; i < pair.length(); i++) symbols[i - 1] = pair.substring(i, i + 1);
            SYMBOLS.put(pair.substring(0, 1), symbols);
        }
    }

    private static volatile int generation;
    private static final Map<Object, Object[]> patchedByDef = new WeakHashMap<>();
    /** Views and the definition Gboard last gave them, to rebind when an option changes. */
    private static final Map<View, Object> originals = new WeakHashMap<>();
    private static volatile Handles handles;
    private static volatile Options options;
    private static int logged;

    private GboardLongPressKeysRuntime() {}

    static final class Options {
        final int generation;
        final boolean enabled, symbolsFirst, noAccents;
        final String language;

        Options(int generation, boolean enabled, boolean symbolsFirst, boolean noAccents,
                String language) {
            this.generation = generation;
            this.enabled = enabled;
            this.symbolsFirst = symbolsFirst;
            this.noAccents = noAccents;
            this.language = language;
        }
    }

    public static Object patch(Object softKeyView, Object metadata) {
        if (!(softKeyView instanceof View view) || metadata == null) return metadata;
        try {
            synchronized (originals) {
                originals.put(view, metadata);
            }
            Options current = options(view.getContext());
            if (!current.enabled) return metadata;
            synchronized (patchedByDef) {
                Object[] cached = patchedByDef.get(metadata);
                if (cached != null && cached[0] == current) return cached[1];
            }
            Object patched = patchKey(handles(view.getClass().getClassLoader()), metadata, current);
            synchronized (patchedByDef) {
                patchedByDef.put(metadata, new Object[] {current, patched});
            }
            return patched;
        } catch (Throwable error) {
            if (logged++ < 5) Log.w(TAG, "Could not change the long-press keys", error);
            return metadata;
        }
    }

    /** Options and keyboard language; read again after {@link #refresh} or a language change. */
    private static Options options(Context context) {
        Options current = options;
        String language = language(context);
        if (current != null && current.generation == generation
                && current.language.equals(language)) {
            return current;
        }
        current = new Options(generation,
                GboardLongPressKeysSettings.read(context, GboardLongPressKeysSettings.KEY_ENABLED),
                GboardLongPressKeysSettings.read(context,
                        GboardLongPressKeysSettings.KEY_SYMBOLS_FIRST),
                GboardLongPressKeysSettings.read(context,
                        GboardLongPressKeysSettings.KEY_NO_ACCENTS),
                language);
        options = current;
        return current;
    }

    private static String cachedLanguage = "";
    private static long languageReadAt;

    /** Language of the active Gboard subtype ("en", "vi"…), read at most every half second. */
    static synchronized String language(Context context) {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - languageReadAt < 500 && languageReadAt != 0) return cachedLanguage;
        languageReadAt = now;
        try {
            InputMethodManager manager = context.getSystemService(InputMethodManager.class);
            InputMethodSubtype subtype = manager == null ? null
                    : manager.getCurrentInputMethodSubtype();
            if (subtype != null) {
                String tag = subtype.getLanguageTag();
                if (tag == null || tag.isEmpty()) tag = subtype.getLocale();
                cachedLanguage = tag == null ? ""
                        : tag.replace('_', '-').toLowerCase(Locale.ROOT);
            }
        } catch (RuntimeException ignored) {
        }
        return cachedLanguage;
    }

    static boolean supportedLanguage(String language) {
        return language.isEmpty() || language.startsWith("en") || language.startsWith("vi");
    }

    /** Called after an option changed: rebuild the keys Gboard has drawn. */
    public static void refresh(Context context) {
        generation++;
        Runnable rebind = () -> {
            List<Map.Entry<View, Object>> views;
            synchronized (originals) {
                views = new ArrayList<>(originals.entrySet());
            }
            int count = 0;
            for (Map.Entry<View, Object> entry : views) {
                try {
                    View view = entry.getKey();
                    if (view == null) continue;
                    Method bind = handles(view.getClass().getClassLoader()).bind;
                    bind.invoke(view, entry.getValue());
                    count++;
                } catch (Throwable error) {
                    if (logged++ < 5) Log.w(TAG, "Could not rebuild a key", error);
                }
            }
            Log.i(TAG, "rebuilt " + count + " keys");
        };
        if (Looper.myLooper() == Looper.getMainLooper()) rebind.run();
        else new Handler(Looper.getMainLooper()).post(rebind);
    }

    // ---- One key ----

    /** Put between a symbol and a tone mark on the key, so the mark stands alone. */
    static final String TONE_SPACER = "\u2004\u200A";

    static Object patchKey(Handles h, Object def, Options current) throws Throwable {
        Object press = h.action.invoke(def, h.press);
        String pressed = h.firstData(press);
        if (pressed == null || pressed.isEmpty()) return def;
        if (!supportedLanguage(current.language)) return def;
        if (pressed.length() == 1 && isCurrency(pressed)) return currencyKey(h, def, current);
        if (pressed.length() != 1) return def;
        char c = pressed.charAt(0);
        if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z'))) return def;
        Object longPress = h.action.invoke(def, h.longPress);
        if (longPress == null) return def;

        List<?> labels = (List<?>) h.labels.get(def);
        int[] locations = (int[]) h.labelLocations.get(def);
        List<?> entries = (List<?>) h.entries.get(longPress);
        if (labels == null || locations == null || entries == null || entries.isEmpty()) return def;
        if (dump(def)) log(current.language + " " + def + " labels=" + quote(labels));

        // The small characters on the key: a label other than the letter itself. Without it
        // Gboard's "Long press for symbols" is off; leave the key alone then.
        int hint = -1;
        for (int i = 0; i < labels.size() && i < locations.length; i++) {
            String text = labels.get(i) == null ? "" : labels.get(i).toString();
            if (!text.trim().isEmpty() && !text.equalsIgnoreCase(pressed)) {
                hint = i;
                break;
            }
        }
        if (hint < 0) return def;

        List<Item> stock = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            stock.add(new Item(entries.get(i), h.data(entries.get(i)),
                    label(h, (List<?>) h.popupLabels.get(longPress), entries, i),
                    iconAt((int[]) h.popupIcons.get(longPress), i)));
        }
        boolean vietnamese = current.language.startsWith("vi");
        String stockHint = labels.get(hint).toString();
        Arranged changed = arrange(h, stock, String.valueOf(Character.toLowerCase(c)),
                current.symbolsFirst, vietnamese && current.noAccents, current.language,
                stockHint);
        if (changed == null) return def;
        List<CharSequence> keyLabels = new ArrayList<>();
        for (Object label : labels) keyLabels.add(label == null ? "" : label.toString());
        keyLabels.set(hint, changed.hint);

        Object action = h.buildAction(longPress, changed.items);
        Object builder = h.keyBuilder.newInstance();
        h.copyKey.invoke(builder, def);
        h.putAction.invoke(builder, action);
        h.setLabels.invoke(builder, locations.clone(), keyLabels);
        Object patched = h.buildKey.invoke(builder);
        return patched != null ? patched : def;
    }

    static final class Item {
        final Object entry;
        final String data, label;
        /** Drawable shown instead of the label (Copy, Paste, Undo…), 0 for none. */
        final int icon;

        Item(Object entry, String data, String label) {
            this(entry, data, label, 0);
        }

        Item(Object entry, String data, String label, int icon) {
            this.entry = entry;
            this.data = data;
            this.label = label;
            this.icon = icon;
        }

        /**
         * Nothing to draw. Gboard cannot show such a popup cell: its empty text measures 0 by 0,
         * and sliding the finger onto or off it sets a NaN scale, which crashes the keyboard.
         */
        boolean blank() {
            return icon == 0 && (label == null || label.isEmpty());
        }

        boolean action() {
            return data == null || data.isEmpty();
        }

        /**
         * A Vietnamese tone: a combining mark, or (the patched Vietnamese layout) a Telex letter
         * typed through DECODE whose popup shows the mark on a dotted circle.
         */
        boolean mark() {
            if (action()) return false;
            if (isMark(data)) return true;
            String shown = label == null ? "" : label.replace("\u25cc", "");
            return isMark(shown);
        }

        boolean letter() {
            return !action() && !mark() && Character.isLetter(data.codePointAt(0));
        }

        boolean symbol() {
            return !action() && !mark() && !letter();
        }
    }

    static final class Arranged {
        final List<Item> items;
        final String hint;

        Arranged(List<Item> items, String hint) {
            this.items = items;
            this.hint = hint;
        }
    }

    /**
     * The new long-press list and small characters, or null to keep the key.
     * <ul>
     *   <li>Keys without a tone mark get the SwiftKey pair (the stock symbol and one more).</li>
     *   <li>Vietnamese G H J K L (a tone and one symbol): the tone first, as the key shows it; with
     *   {@code symbolsFirst} the symbol first and the small characters swapped; with
     *   {@code noTones} no tone and the pair, as in English.</li>
     * </ul>
     * Accented letters and Gboard's editing shortcuts (no text) stay after them.
     */
    static Arranged arrange(Handles h, List<Item> stock, String letter, boolean symbolsFirst,
            boolean noTones, String language, String stockHint)
            throws ReflectiveOperationException {
        List<Item> marks = new ArrayList<>(), symbols = new ArrayList<>(),
                letters = new ArrayList<>(), actions = new ArrayList<>();
        for (Item item : stock) {
            if (item.action()) actions.add(item);
            else if (item.mark()) marks.add(item);
            else if (item.letter()) letters.add(item);
            else symbols.add(item);
        }
        if (symbols.isEmpty() && marks.isEmpty()) return null;
        boolean tones = !marks.isEmpty();
        if (noTones) marks.clear();
        String[] wanted = SYMBOLS.get(letter);
        List<Item> newSymbols = new ArrayList<>();
        if (marks.isEmpty() && wanted != null && !symbols.isEmpty() && h != null) {
            for (String symbol : wanted) {
                newSymbols.add(new Item(h.entry(symbols.get(0).entry, symbol), symbol, symbol));
            }
        } else {
            newSymbols.addAll(symbols);
        }
        // The currency on X follows the keyboard's language, not the phone's.
        for (int i = 0; i < newSymbols.size(); i++) {
            Item item = newSymbols.get(i);
            if (item.data.length() == 1 && isCurrency(item.data) && h != null) {
                String currency = currencySymbol(language);
                if (currency != null && !currency.equals(item.data)) {
                    newSymbols.set(i, new Item(h.entry(item.entry, currency), currency, currency));
                }
            }
        }
        List<Item> result = new ArrayList<>();
        if (!symbolsFirst) result.addAll(marks);
        result.addAll(newSymbols);
        if (symbolsFirst) result.addAll(marks);
        result.addAll(letters);
        result.addAll(actions);

        String hint;
        if (!marks.isEmpty() && !newSymbols.isEmpty()) {
            String symbol = newSymbols.get(0).data;
            String glyph = toneGlyph(stockHint, symbol, marks.get(0));
            hint = symbolsFirst ? symbol + " " + glyph : stockHint;
        } else {
            hint = hintText(visible(result));
            if (!tones && hint.equals(hintText(visible(stock)))) hint = stockHint;
        }
        if (sameData(result, stock) && hint.equals(stockHint)) return null;
        return new Arranged(result, hint);
    }

    /**
     * The tone as the key shows it ("`", "~", "´"…): the stock small characters without the
     * symbol, or the mark on a no-break space when they do not hold it.
     */
    static String toneGlyph(String stockHint, String symbol, Item tone) {
        if (stockHint != null) {
            String rest = stockHint;
            if (rest.endsWith(symbol)) rest = rest.substring(0, rest.length() - symbol.length());
            else if (rest.startsWith(symbol)) rest = rest.substring(symbol.length());
            while (rest.endsWith(" ")) rest = rest.substring(0, rest.length() - 1);
            while (rest.startsWith(" ")) rest = rest.substring(1);
            if (!rest.isEmpty()) return rest;
        }
        String mark = tone.label == null ? "" : tone.label.replace("\u25cc", "");
        if (!isMark(mark)) mark = tone.data;
        return "\u00a0" + mark;
    }

    private static boolean sameData(List<Item> a, List<Item> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (a.get(i).entry != b.get(i).entry) return false;
        }
        return true;
    }

    /** The first two characters of the list: what the key shows small. */
    static List<String> visible(List<Item> items) {
        List<String> result = new ArrayList<>();
        for (Item item : items) {
            if (result.size() == 2) break;
            if (item.action() || item.letter()) continue;
            result.add(item.data);
        }
        return result;
    }

    static String hintText(List<String> items) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            String item = items.get(i);
            // A tone mark right after a symbol would sit on it; after a space it stands alone.
            if (isMark(item)) text.append(TONE_SPACER);
            text.append(item);
        }
        return text.toString();
    }

    static boolean isMark(String text) {
        if (text == null || text.isEmpty()) return false;
        int type = Character.getType(text.codePointAt(0));
        return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK;
    }

    static boolean isCurrency(String text) {
        return text != null && !text.isEmpty()
                && Character.getType(text.codePointAt(0)) == Character.CURRENCY_SYMBOL;
    }

    /** The currency of the keyboard's language: đồng for Vietnamese, dollar for English (US). */
    static String currencySymbol(String language) {
        try {
            if (language == null || language.isEmpty()) return null;
            Locale locale = Locale.forLanguageTag(language);
            String country = locale.getCountry();
            if (country.isEmpty()) {
                switch (locale.getLanguage()) {
                    case "vi": country = "VN"; break;
                    case "en": country = "US"; break;
                    default: return null;
                }
                locale = new Locale(locale.getLanguage(), country);
            }
            java.util.Currency currency = java.util.Currency.getInstance(locale);
            return currency == null ? null : currency.getSymbol(locale);
        } catch (RuntimeException error) {
            return null;
        }
    }

    /**
     * A key typing the phone's currency (the ?123 page): type the keyboard language's currency
     * instead, and offer the phone's one in its place in the long-press list.
     */
    static Object currencyKey(Handles h, Object def, Options current) throws Throwable {
        String phone = currencySymbol(Locale.getDefault().toLanguageTag());
        String wanted = currencySymbol(current.language);
        Object press = h.action.invoke(def, h.press);
        String pressed = h.firstData(press);
        if (dump(def)) log(current.language + " currency " + def + " labels="
                + quote((List<?>) h.labels.get(def)));
        if (phone == null || wanted == null || phone.equals(wanted) || !phone.equals(pressed)) {
            return def;
        }
        Object builder = h.keyBuilder.newInstance();
        h.copyKey.invoke(builder, def);
        h.putAction.invoke(builder, swapCurrency(h, press, phone, wanted));
        Object longPress = h.action.invoke(def, h.longPress);
        if (longPress != null) h.putAction.invoke(builder, swapCurrency(h, longPress, phone, wanted));
        List<?> labels = (List<?>) h.labels.get(def);
        int[] locations = (int[]) h.labelLocations.get(def);
        if (labels != null && locations != null) {
            List<CharSequence> keyLabels = new ArrayList<>();
            for (Object label : labels) {
                String text = label == null ? "" : label.toString();
                keyLabels.add(text.equals(phone) ? wanted : text.equals(wanted) ? phone : text);
            }
            h.setLabels.invoke(builder, locations.clone(), keyLabels);
        }
        Object patched = h.buildKey.invoke(builder);
        return patched != null ? patched : def;
    }

    /** The icon of a popup entry; as in Gboard, a single icon belongs to every entry. */
    static int iconAt(int[] icons, int index) {
        if (icons == null || icons.length == 0) return 0;
        if (icons.length == 1) return icons[0];
        return index < icons.length ? icons[index] : 0;
    }

    /** The entries that can be drawn, or all of them when none can. */
    static List<Item> drawable(List<Item> items) {
        List<Item> result = new ArrayList<>();
        for (Item item : items) {
            if (!item.blank()) result.add(item);
        }
        return result.isEmpty() ? items : result;
    }

    private static Object swapCurrency(Handles h, Object action, String phone, String wanted)
            throws Throwable {
        List<?> entries = (List<?>) h.entries.get(action);
        List<Item> items = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            Object entry = entries.get(i);
            String data = h.data(entry);
            String label = label(h, (List<?>) h.popupLabels.get(action), entries, i);
            String swapped = phone.equals(data) ? wanted : wanted.equals(data) ? phone : null;
            int icon = iconAt((int[]) h.popupIcons.get(action), i);
            items.add(swapped != null ? new Item(h.entry(entry, swapped), swapped, swapped, icon)
                    : new Item(entry, data, label, icon));
        }
        return h.buildAction(action, items);
    }

    private static String label(Handles h, List<?> popupLabels, List<?> entries, int index)
            throws IllegalAccessException {
        if (popupLabels != null && popupLabels.size() == entries.size()) {
            Object label = popupLabels.get(index);
            if (label != null) return label.toString();
        }
        String data = h.data(entries.get(index));
        return data == null ? "" : data;
    }

    private static final java.util.Set<String> dumped = new java.util.HashSet<>();

    /** Diagnostics: each distinct key once. */
    private static boolean dump(Object def) {
        synchronized (dumped) {
            return dumped.size() < 300 && dumped.add(String.valueOf(def));
        }
    }

    private static String quote(List<?> labels) {
        if (labels == null) return "null";
        StringBuilder text = new StringBuilder("[");
        for (Object label : labels) {
            text.append('<');
            String value = String.valueOf(label);
            for (int i = 0; i < value.length(); i++) {
                char ch = value.charAt(i);
                if (ch < 0x20 || ch > 0x7e) text.append(String.format("\\u%04x", (int) ch));
                else text.append(ch);
            }
            text.append('>');
        }
        return text.append(']').toString();
    }

    private static java.io.File logFile;

    /** Appends to Android/data/&lt;package&gt;/files/long-press-keys.log (logcat drops it fast). */
    static synchronized void log(String line) {
        Log.i(TAG, line.length() > 300 ? line.substring(0, 300) : line);
        try {
            if (logFile == null) {
                Context app = (Context) Class.forName("android.app.ActivityThread")
                        .getMethod("currentApplication").invoke(null);
                if (app == null || app.getExternalFilesDir(null) == null) return;
                logFile = new java.io.File(app.getExternalFilesDir(null), "long-press-keys.log");
            }
            if (logFile.length() > 2_000_000) return;
            try (java.io.FileWriter writer = new java.io.FileWriter(logFile, true)) {
                writer.write(line + "\n");
            }
        } catch (Throwable ignored) {
        }
    }

    // ---- Reflection on Gboard 18.5.4 ----

    static Handles handles(ClassLoader loader) throws ReflectiveOperationException {
        Handles current = handles;
        if (current == null || current.loader != loader) {
            current = new Handles(loader);
            handles = current;
        }
        return current;
    }

    static final class Handles {
        final ClassLoader loader;
        final Object press, longPress;
        final Method action, bind;
        final Field labels, labelLocations;
        final Field entries, popupLabels, popupIcons;
        /** ActionDef's marker for "no label", compared by identity. */
        final String noLabel;
        final Field keycode, intention, data, extra;
        final Constructor<?> entryConstructor;
        final Class<?> entryClass;
        final Constructor<?> actionBuilder;
        final Method copyAction, setEntries, setPopupLabels, buildAction;
        final Field actionBuilderIcons;
        final Constructor<?> keyBuilder;
        final Method copyKey, putAction, setLabels, buildKey;

        @SuppressWarnings({"rawtypes", "unchecked"})
        Handles(ClassLoader loader) throws ReflectiveOperationException {
            this.loader = loader;
            Class<?> softKeyDef = Class.forName(
                    "com.google.android.libraries.inputmethod.metadata.SoftKeyDef", false, loader);
            Class<?> actionDef = Class.forName(
                    "com.google.android.libraries.inputmethod.metadata.ActionDef", false, loader);
            Class<?> actionType = Class.forName("qae", false, loader);
            entryClass = Class.forName("qbc", false, loader);
            Class<?> intentionClass = Class.forName("qbb", false, loader);
            Class<?> actionBuilderClass = Class.forName("qaf", false, loader);
            Class<?> keyBuilderClass = Class.forName("qcv", false, loader);
            Class<?> softKeyView = Class.forName(
                    "com.google.android.libraries.inputmethod.widgets.SoftKeyView", false, loader);

            press = Enum.valueOf((Class<? extends Enum>) actionType.asSubclass(Enum.class), "PRESS");
            longPress = Enum.valueOf((Class<? extends Enum>) actionType.asSubclass(Enum.class),
                    "LONG_PRESS");
            action = method(softKeyDef, "g", actionType);
            bind = method(softKeyView, "c", softKeyDef);
            labels = field(softKeyDef, "i");
            labelLocations = field(softKeyDef, "j");
            entries = field(actionDef, "f");
            popupLabels = field(actionDef, "p");
            popupIcons = field(actionDef, "q");
            noLabel = (String) field(actionDef, "c").get(null);
            keycode = field(entryClass, "c");
            intention = field(entryClass, "d");
            data = field(entryClass, "e");
            extra = field(entryClass, "g");
            entryConstructor = entryClass.getDeclaredConstructor(
                    int.class, intentionClass, Object.class, int.class);
            entryConstructor.setAccessible(true);
            actionBuilder = actionBuilderClass.getDeclaredConstructor();
            actionBuilder.setAccessible(true);
            copyAction = method(actionBuilderClass, "i", actionDef);
            setEntries = method(actionBuilderClass, "n",
                    Array.newInstance(entryClass, 0).getClass());
            setPopupLabels = method(actionBuilderClass, "t", String[].class);
            buildAction = method(actionBuilderClass, "c");
            actionBuilderIcons = field(actionBuilderClass, "d");
            keyBuilder = keyBuilderClass.getDeclaredConstructor();
            keyBuilder.setAccessible(true);
            copyKey = method(keyBuilderClass, "k", softKeyDef);
            putAction = method(keyBuilderClass, "t", actionDef);
            setLabels = method(keyBuilderClass, "w", int[].class, List.class);
            buildKey = method(keyBuilderClass, "b");
        }

        String firstData(Object action) throws IllegalAccessException {
            if (action == null) return null;
            List<?> list = (List<?>) entries.get(action);
            return list == null || list.isEmpty() ? null : data(list.get(0));
        }

        String data(Object entry) throws IllegalAccessException {
            Object value = entry == null ? null : data.get(entry);
            return value instanceof CharSequence ? value.toString() : null;
        }

        Object entry(Object template, String text) throws ReflectiveOperationException {
            return entryConstructor.newInstance(keycode.getInt(template), intention.get(template),
                    text, extra.getInt(template));
        }

        Object buildAction(Object template, List<Item> wanted)
                throws ReflectiveOperationException {
            List<Item> items = drawable(wanted);
            Object builder = actionBuilder.newInstance();
            copyAction.invoke(builder, template);
            Object array = Array.newInstance(entryClass, items.size());
            String[] labels = new String[items.size()];
            int[] icons = new int[items.size()];
            for (int i = 0; i < items.size(); i++) {
                Item item = items.get(i);
                Array.set(array, i, item.entry);
                icons[i] = item.icon;
                // Gboard draws the icon only when the label is this very String object.
                labels[i] = item.icon != 0 && (item.label == null || item.label.isEmpty())
                        ? noLabel : item.label;
            }
            setEntries.invoke(builder, array);
            setPopupLabels.invoke(builder, (Object) labels);
            actionBuilderIcons.set(builder, icons);
            return buildAction.invoke(builder);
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
    }
}
