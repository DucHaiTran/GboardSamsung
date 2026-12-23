package dev.jason.gboardpatches.extension.swiftkeyskin;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * SwiftKey look for the letter keys: the small long-press characters centred at the top and a
 * little larger, the letter lower on the key, both in the plain system font. Only moves and
 * scales the label views after Gboard lays the key out, so the key layouts stay stock.
 */
public final class GboardSwiftKeySkinRuntime {
    /** Measured on SwiftKey (S25, 1080 px wide): hint about 1.3x Gboard's, letter about 1.08x. */
    static final float HINT_SCALE = 1.25f;
    static final float LETTER_SCALE = 1.08f;
    /** Letter centre moves from half the key height to about 65 % (share of the key view). */
    static final float LETTER_SHIFT = 0.12f;
    /** The landscape keys are low: more shift would cut off the tails of g, j, p and y. */
    static final float LETTER_SHIFT_LANDSCAPE = 0.13f;
    static final float HINT_SHIFT = 0.02f;
    /** Language name on the space bar: "Tiếng Việt" is 184 px wide on SwiftKey, 151 px on Gboard. */
    static final float SPACE_LABEL_SCALE = 184f / 151f;
    /** Gboard ids: the space bar, and the optional number row above the letters. */
    private static final int ID_SPACE = 0x7f0b05b5;
    private static final int ID_NUMBER_ROW = 0x7f0b06b1;
    private static final int TAG_ATTACHED = 0x7e5c1001;
    private static final int TAG_CHANGED = 0x7e5c1002;
    private static final Typeface PLAIN = Typeface.create("sans-serif", Typeface.NORMAL);

    private static volatile Boolean enabled;

    private GboardSwiftKeySkinRuntime() {
    }

    /** Called each time Gboard binds a key (SoftKeyView.s). */
    public static void attach(Object softKeyView) {
        if (!(softKeyView instanceof ViewGroup view)) {
            return;
        }
        try {
            if (view.getTag(TAG_ATTACHED) == null) {
                view.setTag(TAG_ATTACHED, Boolean.TRUE);
                view.addOnLayoutChangeListener(
                        (v, l, t, r, b, ol, ot, or, ob) -> apply((ViewGroup) v));
            }
            view.post(() -> apply(view));
        } catch (Throwable ignored) {
            // The stock key stays.
        }
    }

    /** Re-reads the option; the keys pick it up when Gboard rebinds them. */
    public static void refresh(Context context) {
        enabled = GboardSwiftKeySkinSettings.isEnabled(context);
    }

    private static boolean enabled(Context context) {
        Boolean value = enabled;
        if (value == null) {
            value = GboardSwiftKeySkinSettings.isEnabled(context);
            enabled = value;
            if (value) {
                GboardSwiftKeySkinSettings.updateThemeInBackground(context);
            }
        }
        return value;
    }

    /**
     * Called where Gboard reads the default height of a keyboard part (SoftKeyboardView.x/y).
     * Only the default changes: the user's resize ratio still multiplies it, so the resize bar and
     * the "Keyboard height" setting keep working. A keyboard with a number row stays as it is
     * (five rows in the four-row height would be too low), and so does landscape.
     */
    public static int defaultHeight(Object keyboardView, int height) {
        try {
            if (height <= 0 || !(keyboardView instanceof View view) || !enabled(view.getContext())) {
                return height;
            }
            View numberRow = view.findViewById(ID_NUMBER_ROW);
            return GboardSwiftKeySkinSize.scaledHeight(height,
                    view.getResources().getDisplayMetrics().density,
                    isPortrait(view),
                    numberRow != null && numberRow.getVisibility() == View.VISIBLE);
        } catch (Throwable ignored) {
            return height;
        }
    }

    private static boolean isPortrait(View view) {
        return view.getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_PORTRAIT;
    }

    /**
     * The scales above were measured at resize level 1; this makes up for the owner's lower level.
     * Landscape keys are too low for that; there the letter keeps Gboard's own size.
     */
    private static float levelScale(View key) {
        return isPortrait(key) ? 1f / GboardSwiftKeySkinSize.OWNER_LEVEL : 1f / LETTER_SCALE;
    }

    static void apply(ViewGroup key) {
        try {
            List<TextView> labels = new ArrayList<>();
            collect(key, labels);
            if (key.getId() == ID_SPACE) {
                float scale = enabled(key.getContext())
                        ? SPACE_LABEL_SCALE * levelScale(key) : 1f;
                for (TextView label : labels) {
                    label.setPivotX(label.getWidth() / 2f);
                    label.setPivotY(label.getHeight() / 2f);
                    label.setScaleX(scale);
                    label.setScaleY(scale);
                }
                return;
            }
            TextView letter = null;
            TextView hint = null;
            if (labels.size() == 2 && enabled(key.getContext())) {
                TextView a = labels.get(0);
                TextView b = labels.get(1);
                letter = a.getTextSize() >= b.getTextSize() ? a : b;
                hint = letter == a ? b : a;
                // Letters only: on the phone pad the second label (ABC, DEF) sits beside the digit.
                if (letter.getText().length() != 1
                        || !Character.isLetter(letter.getText().charAt(0))
                        || top(hint, key) > top(letter, key)) {
                    letter = null;
                    hint = null;
                }
            }
            if (letter == null) {
                if (key.getTag(TAG_CHANGED) != null) {
                    key.setTag(TAG_CHANGED, null);
                    for (TextView label : labels) {
                        reset(label);
                    }
                }
                return;
            }
            key.setTag(TAG_CHANGED, Boolean.TRUE);
            int height = key.getHeight();
            // Gboard centres the letter on the visible key; the view itself can be wider (the
            // edge keys A and L reach the screen edge), so the letter gives the centre line.
            float centre = left(letter, key) + textCentreX(letter);
            float level = levelScale(key);
            place(hint, key, centre, HINT_SCALE * level, HINT_SHIFT * height);
            place(letter, key, centre, LETTER_SCALE * level,
                    (isPortrait(key) ? LETTER_SHIFT : LETTER_SHIFT_LANDSCAPE) * height);
        } catch (Throwable ignored) {
            // Leave the key as it is.
        }
    }

    /** Centres the text of label on centreX (in key coordinates), scales it and moves it down. */
    private static void place(TextView label, ViewGroup key, float centreX, float scale,
            float down) {
        if (label.getTypeface() != PLAIN) {
            label.setTypeface(PLAIN);
        }
        float textCentre = textCentreX(label);
        float left = left(label, key);
        label.setPivotX(textCentre);
        label.setPivotY(label.getHeight() / 2f);
        label.setScaleX(scale);
        label.setScaleY(scale);
        label.setTranslationX(centreX - (left + textCentre));
        label.setTranslationY(down);
    }

    private static void reset(TextView label) {
        label.setScaleX(1f);
        label.setScaleY(1f);
        label.setTranslationX(0f);
        label.setTranslationY(0f);
    }

    /** Horizontal centre of the drawn text inside the label view. */
    static float textCentreX(TextView label) {
        Layout layout = label.getLayout();
        if (layout == null || layout.getLineCount() == 0) {
            return label.getWidth() / 2f;
        }
        float lineLeft = layout.getLineLeft(0);
        float lineRight = layout.getLineRight(0);
        return label.getTotalPaddingLeft() + (lineLeft + lineRight) / 2f;
    }

    private static void collect(View view, List<TextView> out) {
        if (view instanceof TextView text) {
            if (text.getVisibility() == View.VISIBLE && text.getText() != null
                    && text.getText().length() > 0) {
                out.add(text);
            }
            return;
        }
        if (view instanceof ViewGroup group) {
            for (int index = 0; index < group.getChildCount(); index++) {
                collect(group.getChildAt(index), out);
            }
        }
    }

    private static float left(View view, View ancestor) {
        float left = 0f;
        View current = view;
        while (current != null && current != ancestor) {
            left += current.getLeft();
            current = current.getParent() instanceof View parent ? parent : null;
        }
        return left;
    }

    private static float top(View view, View ancestor) {
        float top = 0f;
        View current = view;
        while (current != null && current != ancestor) {
            top += current.getTop();
            current = current.getParent() instanceof View parent ? parent : null;
        }
        return top + view.getHeight() / 2f;
    }
}
