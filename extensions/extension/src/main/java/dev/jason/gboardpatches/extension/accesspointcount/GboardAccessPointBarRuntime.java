package dev.jason.gboardpatches.extension.accesspointcount;

import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Space;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import dev.jason.gboardpatches.extension.flagsettings.GboardFlagRuntimeContext;

/**
 * Left/centre/right alignment of Gboard's main toolbar (AccessPointsBar). Runs at the end of its
 * onLayout: the buttons get one slot each, sized as on a full bar, and the block is moved.
 */
public final class GboardAccessPointBarRuntime {
    private GboardAccessPointBarRuntime() {
    }

    public static void afterLayout(View bar) {
        try {
            if (!(bar instanceof ViewGroup group) || group.getWidth() <= 0) {
                return;
            }
            SharedPreferences preferences = GboardFlagRuntimeContext.preferencesOrNull();
            String alignment = GboardAccessPointCountSettings.readAlignment(preferences);
            if (GboardAccessPointCountSettings.ALIGNMENT_DEFAULT.equals(alignment)
                    || isCustomizing(group)) {
                // While the buttons are being dragged, Gboard's own slot positions are needed.
                return;
            }
            List<View> shown = new ArrayList<>();
            for (int index = 0; index < group.getChildCount(); index++) {
                View child = group.getChildAt(index);
                if (!(child instanceof Space) && child.getVisibility() == View.VISIBLE
                        && child.getWidth() > 0) {
                    shown.add(child);
                }
            }
            if (shown.isEmpty()) {
                return;
            }
            Collections.sort(shown, (a, b) -> Integer.compare(a.getLeft(), b.getLeft()));
            int[] widths = new int[shown.size()];
            for (int index = 0; index < widths.length; index++) {
                widths[index] = shown.get(index).getWidth();
            }
            int max = maxCount(group);
            int slot = GboardAccessPointCountSettings.ALIGNMENT_SPREAD.equals(alignment)
                    ? group.getWidth() / widths.length
                    : group.getWidth() / Math.max(max, widths.length);
            // Centre is within the bar: the second toolbar's header balance already puts the bar
            // itself on the keyboard's centre line.
            int[] lefts = positions(group.getWidth(), widths, max, alignment);
            for (int index = 0; index < widths.length; index++) {
                View child = shown.get(index);
                int width = Math.min(widths[index], slot);
                if (width != child.getWidth()) {
                    child.measure(
                            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(child.getHeight(),
                                    View.MeasureSpec.EXACTLY));
                }
                child.layout(lefts[index], child.getTop(), lefts[index] + width,
                        child.getBottom());
            }
        } catch (Throwable ignored) {
            // The stock layout stays.
        }
    }

    /** Left edge of each button: none wider than a slot, the block aligned within the bar. */
    static int[] positions(int barWidth, int[] widths, int maxCount, String alignment) {
        if (GboardAccessPointCountSettings.ALIGNMENT_SPREAD.equals(alignment)) {
            return spread(barWidth, widths);
        }
        int slot = barWidth / Math.max(maxCount, widths.length);
        int block = 0;
        for (int width : widths) {
            block += Math.min(width, slot);
        }
        int left = 0;
        if (GboardAccessPointCountSettings.ALIGNMENT_RIGHT.equals(alignment)) {
            left = barWidth - block;
        } else if (GboardAccessPointCountSettings.ALIGNMENT_CENTER.equals(alignment)) {
            left = (barWidth - block) / 2;
        }
        int[] lefts = new int[widths.length];
        for (int index = 0; index < widths.length; index++) {
            lefts[index] = left;
            left += Math.min(widths[index], slot);
        }
        return lefts;
    }

    /** Each button centred in an equal share of the bar, so the gaps stay even when it is short. */
    static int[] spread(int barWidth, int[] widths) {
        int[] lefts = new int[widths.length];
        if (widths.length == 0) {
            return lefts;
        }
        float share = barWidth / (float) widths.length;
        for (int index = 0; index < widths.length; index++) {
            int width = Math.min(widths[index], (int) share);
            lefts[index] = Math.round(index * share + (share - width) / 2f);
        }
        return lefts;
    }

    /** AccessPointsBar.m: how many buttons Gboard lets the bar hold. */
    private static int maxCount(View bar) {
        try {
            Field field = bar.getClass().getDeclaredField("m");
            field.setAccessible(true);
            int value = field.getInt(bar);
            return value > 0 ? value : GboardAccessPointCountSettings.MAX_COUNT;
        } catch (Throwable ignored) {
            return GboardAccessPointCountSettings.MAX_COUNT;
        }
    }

    /** Gboard 18.5.4: AccessPointsBar.o (mzb) .c is true while its buttons can be dragged. */
    private static boolean isCustomizing(View bar) {
        try {
            Field owner = bar.getClass().getDeclaredField("o");
            owner.setAccessible(true);
            Object value = owner.get(bar);
            if (value == null) {
                return false;
            }
            Field flag = owner.getType().getDeclaredField("c");
            flag.setAccessible(true);
            return flag.getBoolean(value);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
