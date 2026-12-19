package dev.jason.gboardpatches.extension.longpresskeys;

import android.content.Context;

import java.util.Arrays;
import java.util.Collections;

import dev.jason.gboardpatches.extension.R;
import dev.jason.gboardpatches.extension.settings.GboardPatchesIcons;
import dev.jason.gboardpatches.extension.settings.GboardPatchesSettingsContract;
import dev.jason.gboardpatches.extension.settings.GboardSettingsText;

/** Keyboard Tools entry: two long-press symbols per letter key, Vietnamese options. */
public final class GboardLongPressKeysSettingsFeature
        implements GboardPatchesSettingsContract.Feature {
    private final Context context;

    public GboardLongPressKeysSettingsFeature(Context context) {
        this.context = context;
    }

    @Override
    public String getEntryTitle() {
        return text(context, R.string.gboard_patches_long_press_keys_title);
    }

    @Override
    public String getEntrySummary() {
        return text(context, R.string.gboard_patches_long_press_keys_summary);
    }

    @Override
    public int getEntryIcon() {
        return GboardPatchesIcons.KEYBOARD;
    }

    @Override
    public String getEntryTone() {
        return "blue";
    }

    @Override
    public boolean isAvailable(Context context) {
        return true;
    }

    @Override
    public GboardPatchesSettingsContract.Screen buildScreen(
            GboardPatchesSettingsContract.FeatureHost host) {
        Context ctx = host.getContext();
        return new GboardPatchesSettingsContract.Screen(
                text(ctx, R.string.gboard_patches_long_press_keys_title),
                text(ctx, R.string.gboard_patches_header_badge),
                text(ctx, R.string.gboard_patches_long_press_keys_title),
                text(ctx, R.string.gboard_patches_long_press_keys_summary),
                Collections.emptyList(),
                Collections.singletonList(new GboardPatchesSettingsContract.Section(
                        text(ctx, R.string.gboard_patches_long_press_keys_title),
                        Arrays.asList(
                                toggle(ctx, GboardLongPressKeysSettings.KEY_ENABLED,
                                        R.string.gboard_patches_long_press_keys_two_title,
                                        R.string.gboard_patches_long_press_keys_two_summary),
                                toggle(ctx, GboardLongPressKeysSettings.KEY_SYMBOLS_FIRST,
                                        R.string.gboard_patches_long_press_keys_symbols_first_title,
                                        R.string.gboard_patches_long_press_keys_symbols_first_summary),
                                toggle(ctx, GboardLongPressKeysSettings.KEY_NO_ACCENTS,
                                        R.string.gboard_patches_long_press_keys_no_accents_title,
                                        R.string.gboard_patches_long_press_keys_no_accents_summary)))));
    }

    private static GboardPatchesSettingsContract.ToggleRow toggle(Context context, String key,
            int title, int summary) {
        return new GboardPatchesSettingsContract.ToggleRow(
                text(context, title),
                text(context, summary),
                true,
                GboardLongPressKeysSettings.read(context, key),
                value -> GboardLongPressKeysSettings.write(context, key, value));
    }

    private static String text(Context context, int resId) {
        return GboardSettingsText.get(context, resId);
    }
}
