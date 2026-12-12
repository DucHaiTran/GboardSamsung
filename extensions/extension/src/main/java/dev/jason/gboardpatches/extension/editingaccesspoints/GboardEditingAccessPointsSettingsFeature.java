package dev.jason.gboardpatches.extension.editingaccesspoints;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import dev.jason.gboardpatches.extension.R;
import dev.jason.gboardpatches.extension.settings.GboardPatchesSettingsContract;
import dev.jason.gboardpatches.extension.settings.GboardPatchesSettings;
import dev.jason.gboardpatches.extension.settings.GboardPatchesFeatureAvailability;
import dev.jason.gboardpatches.extension.settings.GboardSettingsText;

public final class GboardEditingAccessPointsSettingsFeature
        implements GboardPatchesSettingsContract.Feature {
    private static final String PREVIEW_IMAGE_ENABLED =
            "settings-previews/editingaccesspoints/01_toolbar_editing_buttons.png";
    private final Context context;

    public GboardEditingAccessPointsSettingsFeature(Context context) { this.context = context; }

    @Override public String getEntryTitle() { return text(R.string.gboard_edit_ap_title); }
    @Override public String getEntrySummary() { return text(R.string.gboard_edit_ap_summary); }
    @Override public boolean isAvailable(Context host) {
        return GboardPatchesFeatureAvailability.hasFeature(host,
                GboardPatchesFeatureAvailability.FEATURE_EDITING_ACCESS_POINTS);
    }

    @Override public GboardPatchesSettingsContract.Screen buildScreen(
            GboardPatchesSettingsContract.FeatureHost host) {
        try {
            return buildSettingsScreen(host);
        } catch (Throwable ignored) {
            return new GboardPatchesSettingsContract.Screen(
                    getEntryTitle(), text(R.string.gboard_patches_header_badge), getEntryTitle(),
                    "", List.of(new GboardPatchesSettingsContract.StatusBlock(
                            getEntryTitle(), text(R.string.gboard_edit_ap_error),
                            GboardPatchesSettingsContract.StatusTone.WARNING)), List.of());
        }
    }

    private GboardPatchesSettingsContract.Screen buildSettingsScreen(
            GboardPatchesSettingsContract.FeatureHost host) {
        Context owner = host.getContext();
        SharedPreferences preferences = GboardPatchesSettings.preferences(owner);
        boolean enabled = GboardEditingAccessPointsSettings.read(preferences,
                GboardEditingAccessPointsSettings.ENABLED);
        List<GboardPatchesSettingsContract.Row> rows = new ArrayList<>();
        rows.add(new GboardPatchesSettingsContract.ToggleRow(
                getEntryTitle(), text(R.string.gboard_edit_ap_restart), true, enabled,
                value -> write(owner, GboardEditingAccessPointsSettings.ENABLED, value),
                new GboardPatchesSettingsContract.PreviewSpec(
                        getEntryTitle(),
                        "",
                        new GboardPatchesSettingsContract.PreviewImage(
                                PREVIEW_IMAGE_ENABLED, "")))
                .setRestartRequired(GboardEditingAccessPointsSettings.ENABLED)
                .setMasterToggle(true));
        for (EditorAction action : EditorAction.values()) {
            String key = GboardEditingAccessPointsSettings.key(action);
            rows.add(new GboardPatchesSettingsContract.ToggleRow(
                    text(label(action)), "", enabled,
                    GboardEditingAccessPointsSettings.read(preferences, key),
                    value -> write(owner, key, value))
                    .setRestartRequired(key));
        }
        rows.add(new GboardPatchesSettingsContract.SwitchRow(
                text(R.string.gboard_edit_ap_select_all_unselected_title),
                text(R.string.gboard_edit_ap_select_all_unselected_summary), enabled,
                GboardEditingAccessPointsSettings.read(preferences,
                        GboardEditingAccessPointsSettings.SELECT_ALL_WHEN_UNSELECTED),
                value -> write(owner,
                        GboardEditingAccessPointsSettings.SELECT_ALL_WHEN_UNSELECTED, value)));
        rows.add(switchKeyboardRow(host, owner, preferences, enabled));
        return new GboardPatchesSettingsContract.Screen(
                getEntryTitle(), text(R.string.gboard_patches_header_badge), getEntryTitle(),
                getEntrySummary(), List.of(),
                List.of(new GboardPatchesSettingsContract.Section(
                        text(R.string.gboard_edit_ap_section_feature), rows)),
                GboardPatchesSettingsContract.RefreshPolicy.none(),
                GboardPatchesSettingsContract.PanelStyle.FLAT);
    }

    private GboardPatchesSettingsContract.Row switchKeyboardRow(
            GboardPatchesSettingsContract.FeatureHost host, Context owner,
            SharedPreferences preferences, boolean enabled) {
        String title = text(R.string.gboard_edit_ap_switch_keyboard_target_title);
        List<String[]> choices = GboardKeyboardSwitch.choices(owner);
        String current = preferences.getString(GboardKeyboardSwitch.PREF_KEY_TARGET,
                GboardKeyboardSwitch.DEFAULT_TARGET);
        String currentLabel = null;
        for (String[] choice : choices) {
            if (choice[0].equals(current)) currentLabel = choice[1];
        }
        if (currentLabel == null) {
            currentLabel = choices.isEmpty()
                    ? text(R.string.gboard_edit_ap_switch_keyboard_none)
                    : GboardKeyboardSwitch.DEFAULT_TARGET.equals(current)
                            ? "MorpheSwiftKey" : current;
        }
        String[] labels = new String[choices.size()];
        String[] values = new String[choices.size()];
        for (int index = 0; index < choices.size(); index++) {
            values[index] = choices.get(index)[0];
            labels[index] = choices.get(index)[1];
        }
        return new GboardPatchesSettingsContract.SelectorRow(
                title,
                text(R.string.gboard_edit_ap_switch_keyboard_target_summary),
                currentLabel,
                enabled && !choices.isEmpty(),
                () -> GboardPatchesSettingsContract.showChoiceDialog(
                        host, title, labels, values, current, null, null,
                        selected -> {
                            if (!preferences.edit()
                                    .putString(GboardKeyboardSwitch.PREF_KEY_TARGET, selected)
                                    .commit()) {
                                throw new IllegalStateException("Unable to save keyboard");
                            }
                            GboardPatchesSettingsContract.refresh(host);
                        }));
    }

    @SuppressLint("ApplySharedPref")
    private static void write(Context context, String key, boolean value) {
        if (!GboardPatchesSettings.preferences(context).edit().putBoolean(key, value).commit()) {
            throw new IllegalStateException("Unable to save editing buttons");
        }
    }

    private int label(EditorAction action) {
        return switch (action) {
            case SELECT_ALL -> R.string.gboard_edit_ap_select_all;
            case COPY -> R.string.gboard_edit_ap_copy;
            case CUT -> R.string.gboard_edit_ap_cut;
            case PASTE -> R.string.gboard_edit_ap_paste;
        };
    }

    private String text(int id) { return GboardSettingsText.get(context, id); }
}
