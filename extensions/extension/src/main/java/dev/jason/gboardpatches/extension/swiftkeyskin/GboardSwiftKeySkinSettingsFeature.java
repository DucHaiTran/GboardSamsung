package dev.jason.gboardpatches.extension.swiftkeyskin;

import android.content.Context;

import java.util.Collections;

import dev.jason.gboardpatches.extension.R;
import dev.jason.gboardpatches.extension.settings.GboardPatchesIcons;
import dev.jason.gboardpatches.extension.settings.GboardPatchesSettingsContract;
import dev.jason.gboardpatches.extension.settings.GboardSettingsText;

/** Keyboard Tools entry: one switch for the SwiftKey look (theme + key labels). */
public final class GboardSwiftKeySkinSettingsFeature
        implements GboardPatchesSettingsContract.Feature {
    private final Context context;

    public GboardSwiftKeySkinSettingsFeature(Context context) {
        this.context = context;
    }

    @Override
    public String getEntryTitle() {
        return text(context, R.string.gboard_patches_swiftkey_skin_title);
    }

    @Override
    public String getEntrySummary() {
        return text(context, R.string.gboard_patches_swiftkey_skin_summary);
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
        String title = text(ctx, R.string.gboard_patches_swiftkey_skin_title);
        return new GboardPatchesSettingsContract.Screen(
                title,
                text(ctx, R.string.gboard_patches_header_badge),
                title,
                text(ctx, R.string.gboard_patches_swiftkey_skin_summary),
                Collections.emptyList(),
                Collections.singletonList(new GboardPatchesSettingsContract.Section(
                        title,
                        Collections.singletonList(new GboardPatchesSettingsContract.ToggleRow(
                                title,
                                text(ctx, R.string.gboard_patches_swiftkey_skin_toggle_summary),
                                true,
                                GboardSwiftKeySkinSettings.isEnabled(ctx),
                                value -> GboardSwiftKeySkinSettings.write(ctx, value))))));
    }

    private static String text(Context context, int resId) {
        return GboardSettingsText.get(context, resId);
    }
}
