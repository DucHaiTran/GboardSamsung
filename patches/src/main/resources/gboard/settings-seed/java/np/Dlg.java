package np;

import android.app.AlertDialog;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.Button;

public final class Dlg {
    private Dlg() {}

    /** Button colour picked from the dialog's real theme, not from the system night mode. */
    public static void tint(AlertDialog dialog) {
        try {
            int primary = Color.BLACK;
            TypedArray a = dialog.getContext().obtainStyledAttributes(
                    new int[] { android.R.attr.textColorPrimary });
            try {
                primary = a.getColor(0, Color.BLACK);
            } finally {
                a.recycle();
            }
            // The theme's own primary text colour: white on dark dialogs, black on light ones.
            int color = (primary & 0x00FFFFFF) | 0xFF000000;
            int[] ids = { AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE,
                    AlertDialog.BUTTON_NEUTRAL };
            for (int id : ids) {
                Button b = dialog.getButton(id);
                if (b != null) {
                    b.setTextColor(color);
                    b.setTypeface(b.getTypeface(), Typeface.BOLD);
                }
            }
        } catch (Throwable ignored) {
        }
    }

}
