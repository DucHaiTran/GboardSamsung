package dev.jason.gboardpatches.extension.secondtoolbar;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import dev.jason.gboardpatches.extension.R;
import dev.jason.gboardpatches.extension.settings.GboardPatchesFeatureAvailability;
import dev.jason.gboardpatches.extension.settings.GboardPatchesSettingsContract;
import dev.jason.gboardpatches.extension.settings.GboardPatchesSettings;
import dev.jason.gboardpatches.extension.settings.GboardSettingsText;

/**
 * Settings screen for the persistent Second Toolbar Row feature.
 */
public final class GboardSecondToolbarSettingsFeature
        implements GboardPatchesSettingsContract.Feature {
    private final String entryTitle;
    private final String entrySummary;
    private final String headerBadge;

    public GboardSecondToolbarSettingsFeature(Context context) {
        this.entryTitle = GboardSettingsText.get(
                context, R.string.gboard_patches_second_toolbar_title);
        this.entrySummary = GboardSettingsText.get(
                context, R.string.gboard_patches_second_toolbar_summary);
        this.headerBadge = GboardSettingsText.get(context, R.string.gboard_patches_header_badge);
    }

    @Override
    public String getEntryTitle() {
        return entryTitle;
    }

    @Override
    public String getEntrySummary() {
        return entrySummary;
    }

    @Override
    public boolean isAvailable(Context context) {
        return GboardPatchesFeatureAvailability.hasFeature(
                context,
                GboardPatchesFeatureAvailability.FEATURE_SECOND_TOOLBAR);
    }

    @Override
    public GboardPatchesSettingsContract.Screen buildScreen(
            GboardPatchesSettingsContract.FeatureHost host) {
        if (host == null || host.getContext() == null) {
            return new GboardPatchesSettingsContract.Screen(
                    entryTitle, headerBadge, entryTitle, entrySummary, Collections.emptyList());
        }
        Context context = host.getContext();
        SharedPreferences preferences = GboardPatchesSettings.preferencesOrNull(context);
        GboardSecondToolbarSettings.ensureDefaults(preferences);
        GboardSecondToolbarSettings.Snapshot snapshot =
                GboardSecondToolbarSettings.read(preferences);

        String posAboveLabel = GboardSettingsText.get(
                context, R.string.gboard_patches_second_toolbar_position_above);
        String posBelowLabel = GboardSettingsText.get(
                context, R.string.gboard_patches_second_toolbar_position_below);
        String currentPositionLabel = snapshot.positionAbove ? posAboveLabel : posBelowLabel;

        String alignLeftLabel = GboardSettingsText.get(
                context, R.string.gboard_patches_second_toolbar_alignment_left);
        String alignCenterLabel = GboardSettingsText.get(
                context, R.string.gboard_patches_second_toolbar_alignment_center);
        String alignEvenLabel = GboardSettingsText.get(
                context, R.string.gboard_patches_second_toolbar_alignment_even);
        String currentAlignmentLabel = alignmentLabel(
                snapshot.alignment, alignLeftLabel, alignCenterLabel, alignEvenLabel);

        String resetLabel = GboardSettingsText.get(
                context, R.string.gboard_patches_second_toolbar_editor_reset);

        boolean configureEnabled = snapshot.enabled || snapshot.toolbarToggleEnabled;
        List<GboardPatchesSettingsContract.Row> generalRows = Arrays.asList(
                new GboardPatchesSettingsContract.ToggleRow(
                        GboardSettingsText.get(
                                context, R.string.gboard_patches_second_toolbar_enabled_title),
                        "",
                        true,
                        snapshot.enabled,
                        value -> {
                            GboardSecondToolbarSettings.writeEnabled(context, value);
                            GboardPatchesSettingsContract.refresh(host);
                        }),
                new GboardPatchesSettingsContract.ToggleRow(
                        GboardSettingsText.get(
                                context, R.string.gboard_patches_second_toolbar_toggle_ap_title),
                        GboardSettingsText.get(
                                context, R.string.gboard_patches_second_toolbar_toggle_ap_summary),
                        true,
                        snapshot.toolbarToggleEnabled,
                        value -> {
                            GboardSecondToolbarSettings.writeToolbarToggleEnabled(context, value);
                            GboardPatchesSettingsContract.refresh(host);
                        }).setRestartRequired(
                        GboardSecondToolbarConfig.PREF_KEY_TOOLBAR_TOGGLE_ENABLED),
                new GboardPatchesSettingsContract.NavigationRow(
                        GboardSettingsText.get(
                                context, R.string.gboard_patches_second_toolbar_edit_buttons_title),
                        "",
                        String.valueOf(snapshot.selectedTokens.size()),
                        configureEnabled,
                        () -> {
                            if (context instanceof Activity activity) {
                                GboardSecondToolbarEditorDialog.show(
                                        activity,
                                        snapshot.selectedTokens,
                                        snapshot.catalog,
                                        updatedTokens -> {
                                            GboardSecondToolbarSettings.writeSelectedTokens(
                                                    context, updatedTokens);
                                            GboardPatchesSettingsContract.refresh(host);
                                        });
                            }
                        }));

        List<GboardPatchesSettingsContract.Row> layoutRows = Arrays.asList(
                new GboardPatchesSettingsContract.SelectorRow(
                        GboardSettingsText.get(
                                context, R.string.gboard_patches_second_toolbar_position_title),
                        GboardSettingsText.get(
                                context, R.string.gboard_patches_second_toolbar_position_summary),
                        currentPositionLabel,
                        configureEnabled,
                        () -> GboardPatchesSettingsContract.showChoiceDialog(
                                host,
                                GboardSettingsText.get(
                                        context, R.string.gboard_patches_second_toolbar_position_title),
                                new String[] {posAboveLabel, posBelowLabel},
                                new String[] {
                                        GboardSecondToolbarConfig.POSITION_ABOVE,
                                        GboardSecondToolbarConfig.POSITION_BELOW
                                },
                                snapshot.position,
                                null,
                                null,
                                selected -> {
                                    GboardSecondToolbarSettings.writePosition(context, selected);
                                    GboardPatchesSettingsContract.refresh(host);
                                })),
                new GboardPatchesSettingsContract.SelectorRow(
                        GboardSettingsText.get(
                                context, R.string.gboard_patches_second_toolbar_alignment_title),
                        GboardSettingsText.get(
                                context, R.string.gboard_patches_second_toolbar_alignment_summary),
                        currentAlignmentLabel,
                        configureEnabled,
                        () -> GboardPatchesSettingsContract.showChoiceDialog(
                                host,
                                GboardSettingsText.get(
                                        context, R.string.gboard_patches_second_toolbar_alignment_title),
                                new String[] {alignLeftLabel, alignCenterLabel, alignEvenLabel},
                                new String[] {
                                        GboardSecondToolbarConfig.ALIGNMENT_LEFT,
                                        GboardSecondToolbarConfig.ALIGNMENT_CENTER,
                                        GboardSecondToolbarConfig.ALIGNMENT_EVEN
                                },
                                snapshot.alignment,
                                null,
                                null,
                                selected -> {
                                    GboardSecondToolbarSettings.writeAlignment(context, selected);
                                    GboardPatchesSettingsContract.refresh(host);
                                })),
                percentRow(host, context,
                        R.string.gboard_patches_second_toolbar_icon_size_title,
                        R.string.gboard_patches_second_toolbar_icon_size_summary,
                        GboardSecondToolbarConfig.MIN_ICON_SCALE_PERCENT,
                        GboardSecondToolbarConfig.MAX_ICON_SCALE_PERCENT,
                        GboardSecondToolbarConfig.DEFAULT_ICON_SCALE_PERCENT,
                        snapshot.iconScalePercent,
                        configureEnabled,
                        value -> GboardSecondToolbarSettings.writeIconScalePercent(context, value)),
                percentRow(host, context,
                        R.string.gboard_patches_second_toolbar_row_height_title,
                        R.string.gboard_patches_second_toolbar_row_height_summary,
                        GboardSecondToolbarConfig.MIN_ROW_HEIGHT_PERCENT,
                        GboardSecondToolbarConfig.MAX_ROW_HEIGHT_PERCENT,
                        GboardSecondToolbarConfig.DEFAULT_ROW_HEIGHT_PERCENT,
                        snapshot.rowHeightPercent,
                        configureEnabled,
                        value -> GboardSecondToolbarSettings.writeRowHeightPercent(context, value)),
                visibleButtonsRow(host, context, configureEnabled));

        return new GboardPatchesSettingsContract.Screen(
                entryTitle,
                headerBadge,
                entryTitle,
                entrySummary,
                Collections.emptyList(),
                Arrays.asList(
                        new GboardPatchesSettingsContract.Section(
                                GboardSettingsText.get(
                                        context, R.string.gboard_patches_second_toolbar_section),
                                generalRows),
                        new GboardPatchesSettingsContract.Section(
                                GboardSettingsText.get(
                                        context,
                                        R.string.gboard_patches_second_toolbar_layout_section),
                                layoutRows)));
    }

    /** How many buttons fit the row's width before it scrolls; 0 follows the main toolbar. */
    private static GboardPatchesSettingsContract.Row visibleButtonsRow(
            GboardPatchesSettingsContract.FeatureHost host, Context context, boolean enabled) {
        String title = GboardSettingsText.get(
                context, R.string.gboard_patches_second_toolbar_visible_buttons_title);
        String auto = GboardSettingsText.get(
                context, R.string.gboard_patches_second_toolbar_visible_buttons_auto);
        int current = GboardSecondToolbarConfig.readVisibleButtons(context);
        java.util.List<String> labels = new java.util.ArrayList<>();
        java.util.List<String> values = new java.util.ArrayList<>();
        labels.add(auto);
        values.add("0");
        for (int count = GboardSecondToolbarConfig.MIN_VISIBLE_BUTTONS;
                count <= GboardSecondToolbarConfig.MAX_VISIBLE_BUTTONS; count++) {
            labels.add(Integer.toString(count));
            values.add(Integer.toString(count));
        }
        return new GboardPatchesSettingsContract.SelectorRow(
                title,
                GboardSettingsText.get(
                        context, R.string.gboard_patches_second_toolbar_visible_buttons_summary),
                current == 0 ? auto : Integer.toString(current),
                enabled,
                () -> GboardPatchesSettingsContract.showChoiceDialog(
                        host, title, labels.toArray(new String[0]),
                        values.toArray(new String[0]), Integer.toString(current), null, null,
                        selected -> {
                            GboardSecondToolbarConfig.writeVisibleButtons(
                                    context, Integer.parseInt(selected));
                            GboardPatchesSettingsContract.refresh(host);
                        }));
    }

    /** GboardSamsung has no slider row: the percentages are offered as a choice list. */
    private static GboardPatchesSettingsContract.Row percentRow(
            GboardPatchesSettingsContract.FeatureHost host, Context context,
            int titleRes, int summaryRes, int min, int max, int defaultPercent,
            int current, boolean enabled, java.util.function.IntConsumer writer) {
        String title = GboardSettingsText.get(context, titleRes);
        java.util.List<String> labels = new java.util.ArrayList<>();
        java.util.List<String> values = new java.util.ArrayList<>();
        for (int percent = min; percent <= max; percent += 10) {
            labels.add(scaleLabel(context, percent, defaultPercent));
            values.add(Integer.toString(percent));
        }
        return new GboardPatchesSettingsContract.SelectorRow(
                title,
                GboardSettingsText.get(context, summaryRes),
                scaleLabel(context, current, defaultPercent),
                enabled,
                () -> GboardPatchesSettingsContract.showChoiceDialog(
                        host,
                        title,
                        labels.toArray(new String[0]),
                        values.toArray(new String[0]),
                        Integer.toString(current),
                        null,
                        null,
                        selected -> {
                            writer.accept(Integer.parseInt(selected));
                            GboardPatchesSettingsContract.refresh(host);
                        }));
    }

    private static String scaleLabel(Context context, int percent, int defaultPercent) {
        return percent == defaultPercent
                ? GboardSettingsText.format(
                        context,
                        R.string.gboard_patches_second_toolbar_scale_auto,
                        percent)
                : GboardSettingsText.format(
                        context,
                        R.string.gboard_patches_second_toolbar_scale_percent,
                        percent);
    }

    private static String alignmentLabel(
            String alignment, String leftLabel, String centerLabel, String evenLabel) {
        if (GboardSecondToolbarConfig.ALIGNMENT_CENTER.equals(alignment)) {
            return centerLabel;
        }
        if (GboardSecondToolbarConfig.ALIGNMENT_EVEN.equals(alignment)) {
            return evenLabel;
        }
        return leftLabel;
    }
}
