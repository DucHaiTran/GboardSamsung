package dev.jason.gboardpatches.extension.advancedvoice;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import dev.jason.gboardpatches.extension.R;
import dev.jason.gboardpatches.extension.settings.GboardPatchesSettingsContract;
import dev.jason.gboardpatches.extension.settings.GboardSettingsText;

/** Spoken punctuation phrases: turn each one on or off, edit it, or add your own. */
final class GboardVoicePunctuationRulesFeature implements GboardPatchesSettingsContract.Feature {
    private static final String NEWLINE_SYMBOL = "↵";
    private static final String SPACE_SYMBOL = "␣";
    private static final String[] QUICK_MARKS = {
            ".", ",", "?", "!", ":", ";", "…", "(", ")", "\"", "-", "/", NEWLINE_SYMBOL,
            SPACE_SYMBOL, VoicePunctuationRules.DELETE_WORD_MARK};

    private final Context context;

    GboardVoicePunctuationRulesFeature(Context context) {
        this.context = context;
    }

    @Override
    public String getEntryTitle() {
        return text(context, R.string.gboard_patches_voice_punctuation_rules_title);
    }

    @Override
    public String getEntrySummary() {
        return text(context, R.string.gboard_patches_voice_punctuation_rules_summary);
    }

    @Override
    public GboardPatchesSettingsContract.Screen buildScreen(
            GboardPatchesSettingsContract.FeatureHost host) {
        Context ctx = host.getContext();
        List<VoicePunctuationRules.Rule> rules = GboardVoiceExtrasSettings.readRules(ctx);

        List<GboardPatchesSettingsContract.Row> controlRows = new ArrayList<>();
        controlRows.add(new GboardPatchesSettingsContract.CommandRow(
                text(ctx, R.string.gboard_patches_voice_punctuation_rules_add_title),
                text(ctx, R.string.gboard_patches_voice_punctuation_rules_add_summary),
                true,
                () -> showEditor(host, -1)));
        controlRows.add(new GboardPatchesSettingsContract.DangerRow(
                text(ctx, R.string.gboard_patches_voice_punctuation_rules_reset_title),
                text(ctx, R.string.gboard_patches_voice_punctuation_rules_reset_summary),
                true,
                () -> {
                    GboardVoiceExtrasSettings.writeRules(ctx, null);
                    GboardPatchesSettingsContract.refresh(host);
                },
                text(ctx, R.string.gboard_patches_voice_punctuation_rules_reset_title),
                text(ctx, R.string.gboard_patches_voice_punctuation_rules_reset_confirm)));

        List<GboardPatchesSettingsContract.Row> ruleRows = new ArrayList<>();
        for (int index = 0; index < rules.size(); index++) {
            VoicePunctuationRules.Rule rule = rules.get(index);
            int position = index;
            String state = text(ctx, rule.enabled
                    ? R.string.gboard_patches_voice_punctuation_rules_state_on
                    : R.string.gboard_patches_voice_punctuation_rules_state_off);
            String origin = text(ctx, rule.builtIn
                    ? R.string.gboard_patches_voice_punctuation_rules_builtin
                    : R.string.gboard_patches_voice_punctuation_rules_custom);
            ruleRows.add(new GboardPatchesSettingsContract.CommandRow(
                    "“" + rule.phrase + "”  →  " + markLabel(ctx, rule.mark),
                    state + " · " + origin,
                    true,
                    () -> showEditor(host, position)));
        }

        List<GboardPatchesSettingsContract.Section> sections = new ArrayList<>();
        sections.add(new GboardPatchesSettingsContract.Section(
                null, null, GboardPatchesSettingsContract.SectionStyle.DEFAULT, controlRows));
        sections.add(new GboardPatchesSettingsContract.Section(
                text(ctx, R.string.gboard_patches_voice_punctuation_rules_list_section)
                        + " (" + rules.size() + ")",
                null,
                GboardPatchesSettingsContract.SectionStyle.DEFAULT,
                ruleRows));
        return new GboardPatchesSettingsContract.Screen(
                getEntryTitle(),
                text(ctx, R.string.gboard_patches_header_badge),
                getEntryTitle(),
                getEntrySummary(),
                Collections.emptyList(),
                sections);
    }

    static String markLabel(Context ctx, String mark) {
        if ("\n".equals(mark)) {
            return NEWLINE_SYMBOL + " "
                    + text(ctx, R.string.gboard_patches_voice_punctuation_rules_newline);
        }
        if (" ".equals(mark)) {
            return SPACE_SYMBOL + " "
                    + text(ctx, R.string.gboard_patches_voice_punctuation_rules_space);
        }
        if (VoicePunctuationRules.DELETE_WORD_MARK.equals(mark)) {
            return mark + " "
                    + text(ctx, R.string.gboard_patches_voice_punctuation_rules_delete_word);
        }
        return mark;
    }

    private static String markToField(String mark) {
        if ("\n".equals(mark)) return NEWLINE_SYMBOL;
        if (" ".equals(mark)) return SPACE_SYMBOL;
        return mark;
    }

    private static String fieldToMark(String field) {
        if (field == null) return "";
        if (field.contains(NEWLINE_SYMBOL)) return "\n";
        if (field.equals(SPACE_SYMBOL) || (!field.isEmpty() && field.trim().isEmpty())) return " ";
        return field.trim();
    }

    private static void showEditor(GboardPatchesSettingsContract.FeatureHost host, int position) {
        Context ctx = host.getContext();
        List<VoicePunctuationRules.Rule> rules =
                new ArrayList<>(GboardVoiceExtrasSettings.readRules(ctx));
        VoicePunctuationRules.Rule existing =
                position >= 0 && position < rules.size() ? rules.get(position) : null;
        GboardPatchesSettingsContract.showManagedDialog(host, onDismiss -> {
            LinearLayout container = new LinearLayout(ctx);
            container.setOrientation(LinearLayout.VERTICAL);
            int pad = dp(ctx, 20);
            container.setPadding(pad, dp(ctx, 12), pad, dp(ctx, 4));

            container.addView(label(ctx,
                    text(ctx, R.string.gboard_patches_voice_punctuation_rules_field_phrase)));
            EditText phraseInput = new EditText(ctx);
            phraseInput.setSingleLine(true);
            phraseInput.setInputType(InputType.TYPE_CLASS_TEXT);
            phraseInput.setHint(
                    text(ctx, R.string.gboard_patches_voice_punctuation_rules_field_phrase_hint));
            if (existing != null) {
                phraseInput.setText(existing.phrase);
                phraseInput.setSelection(existing.phrase.length());
            }
            container.addView(phraseInput);

            TextView markLabel = label(ctx,
                    text(ctx, R.string.gboard_patches_voice_punctuation_rules_field_mark));
            LinearLayout.LayoutParams markLabelParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            markLabelParams.topMargin = dp(ctx, 12);
            container.addView(markLabel, markLabelParams);
            EditText markInput = new EditText(ctx);
            markInput.setSingleLine(true);
            markInput.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            markInput.setHint(
                    text(ctx, R.string.gboard_patches_voice_punctuation_rules_field_mark_hint));
            if (existing != null) markInput.setText(markToField(existing.mark));
            container.addView(markInput);

            HorizontalScrollView quickScroll = new HorizontalScrollView(ctx);
            quickScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout quickRow = new LinearLayout(ctx);
            quickRow.setOrientation(LinearLayout.HORIZONTAL);
            for (String quick : QUICK_MARKS) {
                Button chip = new Button(ctx, null, android.R.attr.buttonStyleSmall);
                chip.setText(quick);
                chip.setAllCaps(false);
                chip.setMinWidth(dp(ctx, 40));
                chip.setMinimumWidth(dp(ctx, 40));
                chip.setOnClickListener(view -> {
                    markInput.setText(quick);
                    markInput.setSelection(quick.length());
                });
                quickRow.addView(chip, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));
            }
            quickScroll.addView(quickRow);
            container.addView(quickScroll);

            CheckBox enabledBox = new CheckBox(ctx);
            enabledBox.setText(
                    text(ctx, R.string.gboard_patches_voice_punctuation_rules_field_enabled));
            enabledBox.setChecked(existing == null || existing.enabled);
            // The dialog theme leaves the box dark on a dark dialog: tint it like the text.
            int textColor = phraseInput.getCurrentTextColor();
            enabledBox.setTextColor(textColor);
            enabledBox.setButtonTintList(android.content.res.ColorStateList.valueOf(textColor));
            LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            boxParams.topMargin = dp(ctx, 8);
            container.addView(enabledBox, boxParams);

            AlertDialog.Builder builder = new AlertDialog.Builder(ctx)
                    .setTitle(text(ctx, existing == null
                            ? R.string.gboard_patches_voice_punctuation_rules_add_title
                            : R.string.gboard_patches_voice_punctuation_rules_edit_title))
                    .setView(container)
                    .setPositiveButton(
                            text(ctx, R.string.gboard_patches_voice_punctuation_rules_save),
                            (dialog, which) -> {
                                String phrase = phraseInput.getText() == null
                                        ? "" : phraseInput.getText().toString();
                                String mark = fieldToMark(markInput.getText() == null
                                        ? "" : markInput.getText().toString());
                                if (!VoicePunctuationRules.isValidPhrase(phrase)
                                        || !VoicePunctuationRules.isValidMark(mark)) {
                                    GboardPatchesSettingsContract.showMessage(host, text(ctx,
                                            R.string.gboard_patches_voice_punctuation_rules_invalid));
                                    return;
                                }
                                VoicePunctuationRules.Rule updated = new VoicePunctuationRules.Rule(
                                        phrase, mark, enabledBox.isChecked(),
                                        existing != null && existing.builtIn
                                                && VoicePunctuationRules.normalize(phrase)
                                                        .equals(existing.key));
                                if (existing != null) {
                                    rules.set(position, updated);
                                } else {
                                    rules.add(0, updated);
                                }
                                GboardVoiceExtrasSettings.writeRules(ctx, rules);
                                GboardPatchesSettingsContract.refresh(host);
                            })
                    .setNegativeButton(android.R.string.cancel, null);
            if (existing != null) {
                builder.setNeutralButton(
                        text(ctx, R.string.gboard_patches_voice_punctuation_rules_delete),
                        (dialog, which) -> {
                            rules.remove(position);
                            GboardVoiceExtrasSettings.writeRules(ctx,
                                    rules.isEmpty() ? null : rules);
                            GboardPatchesSettingsContract.refresh(host);
                        });
            }
            Dialog dialog = builder.create();
            dialog.setOnDismissListener(d -> {
                if (onDismiss != null) onDismiss.run();
            });
            Window window = dialog.getWindow();
            if (window != null) {
                window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            }
            dialog.show();
            phraseInput.requestFocus();
            return true;
        });
    }

    private static TextView label(Context ctx, String value) {
        TextView label = new TextView(ctx);
        label.setText(value);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        label.setGravity(Gravity.START);
        return label;
    }

    private static int dp(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    private static String text(Context context, int resId) {
        return GboardSettingsText.get(context, resId);
    }
}
