package dev.jason.gboardpatches.extension.advancedvoice;

import android.content.Context;
import android.content.SharedPreferences;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import dev.jason.gboardpatches.extension.R;
import dev.jason.gboardpatches.extension.settings.GboardPatchesSettingsContract;
import dev.jason.gboardpatches.extension.settings.GboardSettingsText;

/** Voice language key, spoken punctuation and header balance key rows of the voice page. */
final class GboardVoiceExtrasRows {
    private GboardVoiceExtrasRows() {}

    static void add(GboardPatchesSettingsContract.FeatureHost host,
            Context context, SharedPreferences preferences,
            List<GboardPatchesSettingsContract.Row> rows) {
        boolean languageKey = GboardVoiceExtrasSettings.readLanguageKey(preferences);
        boolean punctuation = GboardVoiceExtrasSettings.readPunctuation(preferences);
        boolean capitalize = GboardVoiceExtrasSettings.readCapitalize(preferences);
        int delay = GboardVoiceExtrasSettings.readDelay(preferences);
        rows.add(new GboardPatchesSettingsContract.ToggleRow(
                GboardSettingsText.get(context, R.string.gboard_patches_voice_language_key_title),
                GboardSettingsText.get(context, R.string.gboard_patches_voice_language_key_summary),
                true,
                languageKey,
                value -> GboardVoiceExtrasSettings.write(context,
                        GboardVoiceExtrasSettings.PREF_KEY_LANGUAGE_KEY_ENABLED, value)));
        addBalanceKeyRow(host, context, preferences, rows);
        rows.add(new GboardPatchesSettingsContract.ToggleRow(
                GboardSettingsText.get(context,
                        R.string.gboard_patches_voice_spoken_punctuation_title),
                GboardSettingsText.get(context,
                        R.string.gboard_patches_voice_spoken_punctuation_summary),
                true,
                punctuation,
                value -> {
                    GboardVoiceExtrasSettings.write(context,
                            GboardVoiceExtrasSettings.PREF_KEY_SPOKEN_PUNCTUATION_ENABLED, value);
                    GboardPatchesSettingsContract.refresh(host);
                }));
        rows.add(new GboardPatchesSettingsContract.NavigationRow(
                GboardSettingsText.get(context,
                        R.string.gboard_patches_voice_punctuation_rules_title),
                GboardSettingsText.get(context,
                        R.string.gboard_patches_voice_punctuation_rules_summary),
                punctuation,
                () -> GboardPatchesSettingsContract.openFeature(host,
                        new GboardVoicePunctuationRulesFeature(context))));
        String title = GboardSettingsText.get(context,
                R.string.gboard_patches_voice_spoken_punctuation_delay_title);
        List<String> labels = new ArrayList<>();
        List<String> values = new ArrayList<>();
        for (int ms = GboardVoiceExtrasSettings.MIN_DELAY_MS;
                ms <= GboardVoiceExtrasSettings.MAX_DELAY_MS;
                ms += GboardVoiceExtrasSettings.DELAY_STEP_MS) {
            labels.add(secondsLabel(context, ms));
            values.add(Integer.toString(ms));
        }
        rows.add(new GboardPatchesSettingsContract.SelectorRow(
                title,
                GboardSettingsText.get(context,
                        R.string.gboard_patches_voice_spoken_punctuation_delay_summary),
                secondsLabel(context, delay),
                punctuation,
                () -> GboardPatchesSettingsContract.showChoiceDialog(
                        host,
                        title,
                        labels.toArray(new String[0]),
                        values.toArray(new String[0]),
                        Integer.toString(delay),
                        null,
                        null,
                        selected -> {
                            GboardVoiceExtrasSettings.write(context,
                                    GboardVoiceExtrasSettings.PREF_KEY_SPOKEN_PUNCTUATION_DELAY_MS,
                                    GboardVoiceExtrasSettings.sanitizeDelay(
                                            Integer.parseInt(selected)));
                            GboardPatchesSettingsContract.refresh(host);
                        })));
        rows.add(new GboardPatchesSettingsContract.ToggleRow(
                GboardSettingsText.get(context, R.string.gboard_patches_voice_auto_capitalize_title),
                GboardSettingsText.get(context,
                        R.string.gboard_patches_voice_auto_capitalize_summary),
                true,
                capitalize,
                value -> GboardVoiceExtrasSettings.write(context,
                        GboardVoiceExtrasSettings.PREF_KEY_AUTO_CAPITALIZE, value)));
    }

    private static void addBalanceKeyRow(GboardPatchesSettingsContract.FeatureHost host,
            Context context, SharedPreferences preferences,
            List<GboardPatchesSettingsContract.Row> rows) {
        String current = GboardVoiceExtrasSettings.readBalanceKey(preferences);
        String[] tokens = GboardVoiceExtrasSettings.BALANCE_KEY_TOKENS;
        String[] labels = new String[tokens.length];
        for (int index = 0; index < tokens.length; index++) {
            labels[index] = balanceKeyLabel(context, tokens[index]);
        }
        String title = GboardSettingsText.get(context,
                R.string.gboard_patches_header_balance_key_title);
        rows.add(new GboardPatchesSettingsContract.SelectorRow(
                title,
                GboardSettingsText.get(context,
                        R.string.gboard_patches_header_balance_key_summary),
                balanceKeyLabel(context, current),
                true,
                () -> GboardPatchesSettingsContract.showChoiceDialog(
                        host,
                        title,
                        labels,
                        tokens,
                        current,
                        null,
                        null,
                        selected -> {
                            GboardVoiceExtrasSettings.write(context,
                                    GboardVoiceExtrasSettings.PREF_KEY_HEADER_BALANCE_KEY,
                                    GboardVoiceExtrasSettings.sanitizeBalanceKey(selected));
                            GboardPatchesSettingsContract.refresh(host);
                        })));
    }

    static String balanceKeyLabel(Context context, String token) {
        int resId = switch (token) {
            case "text_edit_paste" -> R.string.gboard_edit_ap_label_paste;
            case "text_edit_undo" -> R.string.gboard_edit_ap_label_undo;
            case "text_edit_delete_word" -> R.string.gboard_edit_ap_label_delete_word;
            case "text_edit_select_all" -> R.string.gboard_edit_ap_label_select_all;
            case "text_edit_copy" -> R.string.gboard_edit_ap_label_copy;
            case "text_edit_switch_keyboard" -> R.string.gboard_edit_ap_label_switch_keyboard;
            default -> R.string.gboard_patches_header_balance_key_none;
        };
        return GboardSettingsText.get(context, resId);
    }

    static String secondsLabel(Context context, int ms) {
        String seconds = BigDecimal.valueOf(ms).movePointLeft(3).stripTrailingZeros()
                .toPlainString();
        String tag = GboardSettingsText.languageTag(context);
        if (tag != null && tag.startsWith("vi")) seconds = seconds.replace('.', ',');
        try {
            return String.format(Locale.ROOT,
                    GboardSettingsText.get(context, R.string.gboard_patches_voice_seconds_format),
                    seconds);
        } catch (Throwable ignored) {
            return seconds + " s";
        }
    }
}
