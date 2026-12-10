package np;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.widget.EditText;
import android.widget.TextView;

/** Text cursor that always uses the field's current text colour, so it contrasts with the theme. */
public final class Cursor extends Drawable {
    private final TextView view;
    private final Paint paint = new Paint();
    private final int width;

    private Cursor(TextView view) {
        this.view = view;
        this.width = Math.max(2, Math.round(2f * view.getResources().getDisplayMetrics().density));
    }

    public static void fix(EditText editText) {
        try {
            if (editText != null && Build.VERSION.SDK_INT >= 29) {
                editText.setTextCursorDrawable(new Cursor(editText));
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void draw(Canvas canvas) {
        paint.setColor(view.getCurrentTextColor());
        canvas.drawRect(getBounds(), paint);
    }

    @Override public int getIntrinsicWidth() { return width; }
    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter colorFilter) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
