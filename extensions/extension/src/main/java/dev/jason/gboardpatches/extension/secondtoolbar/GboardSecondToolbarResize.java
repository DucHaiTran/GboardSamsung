package dev.jason.gboardpatches.extension.secondtoolbar;

import android.graphics.Rect;
import android.view.View;
import android.view.WindowInsets;

/**
 * Lets Gboard's resize overlay count the second toolbar row. Gboard takes the overlay's height as
 * one toolbar row plus the keys, so without this the row's height went to the keys and the
 * keyboard jumped up by one row when the finger was lifted.
 */
public final class GboardSecondToolbarResize {
    private GboardSecondToolbarResize() {
    }

    /** Height of the overlay without the second row, which is what Gboard expects. */
    public static int heightWithoutRow(Object keyboardView, int overlayHeight) {
        return overlayHeight - rowHeight(keyboardView);
    }

    /**
     * Gboard's lowest and highest overlay heights leave out the second row too. Returns how much
     * to add to both, and moves the top edge of the drag area up by the same amount.
     */
    public static int extendLimits(Object keyboardView, Object dragArea) {
        int row = rowHeight(keyboardView);
        if (row > 0 && dragArea instanceof Rect area) {
            area.top = extendedTop(area.top, row, topInset((View) keyboardView));
        }
        return row;
    }

    /** The drag area may not grow under the status bar. */
    static int extendedTop(int top, int row, int topInset) {
        return Math.max(top - row, Math.min(top, topInset));
    }

    private static int rowHeight(Object keyboardView) {
        try {
            View row = keyboardView instanceof View view
                    ? view.findViewWithTag(GboardSecondToolbarRuntime.TOOLBAR_TAG) : null;
            return row != null && row.isShown() ? row.getHeight() : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static int topInset(View view) {
        try {
            WindowInsets insets = view.getRootWindowInsets();
            return insets != null ? insets.getStableInsetTop() : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
