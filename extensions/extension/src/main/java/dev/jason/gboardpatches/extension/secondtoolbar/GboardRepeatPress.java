package dev.jason.gboardpatches.extension.secondtoolbar;

import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * Hold-to-repeat for toolbar keys (delete word, undo, redo): a tap acts once through the
 * view's click listener; holding it acts again after the long-press delay and then keeps
 * repeating, a little faster each time, until the finger lifts.
 */
final class GboardRepeatPress {
    private static final long FIRST_INTERVAL_MS = 220L;
    private static final long MIN_INTERVAL_MS = 70L;

    private GboardRepeatPress() {}

    static void install(View view, Runnable action) {
        Handler handler = new Handler(Looper.getMainLooper());
        long[] interval = {FIRST_INTERVAL_MS};
        boolean[] held = {false};
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            if (!held[0] || !view.isAttachedToWindow()) {
                held[0] = false;
                return;
            }
            try {
                action.run();
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            } catch (Throwable ignored) {
            }
            interval[0] = Math.max(MIN_INTERVAL_MS, (long) (interval[0] * 0.85f));
            handler.postDelayed(tick[0], interval[0]);
        };
        view.setOnLongClickListener(pressed -> {
            held[0] = true;
            interval[0] = FIRST_INTERVAL_MS;
            handler.removeCallbacks(tick[0]);
            tick[0].run();
            return true;
        });
        view.setOnTouchListener((touched, event) -> {
            int type = event.getActionMasked();
            if (type == MotionEvent.ACTION_UP || type == MotionEvent.ACTION_CANCEL) {
                held[0] = false;
                handler.removeCallbacks(tick[0]);
            }
            return false; // the view still handles the press, the click and the long press
        });
    }
}
