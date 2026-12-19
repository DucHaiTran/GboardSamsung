package dev.jason.gboardpatches.extension.editingaccesspoints;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Icon;
import android.util.DisplayMetrics;
import dev.jason.gboardpatches.extension.settings.GboardPatchesIcons;

/**
 * Self-contained vector icon renderer for toolbar editing access points.
 * Renders white glyphs onto transparent bitmaps so Gboard's toolbar theme tint applies naturally,
 * without referencing version-specific target APK drawable IDs.
 */
public final class GboardEditingAccessPointIcons {
    private static final float ICON_SIZE_DP = 24f;
    private static final float VIEWPORT_960 = 960f;
    private static final float VIEWPORT_24 = 24f;


    // Samsung Gboard style (viewport 24): select all is a thin frame with a square handle at each
    // corner and an A inside; copy is a sheet with C; paste is a clipboard with P. Letters are strokes.
    private static final String PATH_SELECT_ALL_HANDLES =
            "M2.4,2.4h3.2v3.2h-3.2zM18.4,2.4h3.2v3.2h-3.2zM2.4,18.4h3.2v3.2h-3.2zM18.4,18.4h3.2v3.2h-3.2z";
    private static final String STROKE_SELECT_ALL_FRAME = "M5.6,4H18.4M20,5.6V18.4M18.4,20H5.6M4,18.4V5.6";
    private static final String STROKE_SELECT_ALL_A = "M9,16.2L12,7.8L15,16.2M10.1,13.2H13.9";
    private static final String PATH_COPY_SHEET =
            "M16,1H4c-1.1,0 -2,0.9 -2,2v14h2V3h12V1zM19,5H8c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h11"
                    + "c1.1,0 2,-0.9 2,-2V7c0,-1.1 -0.9,-2 -2,-2zM19,21H8V7h11v14z";
    private static final String STROKE_COPY_C = "M15.9,11.6A3.3,3.3 0 1 0 15.9,16.4";
    private static final String PATH_PASTE_BOARD =
            "M19,2h-4.18C14.4,0.84 13.3,0 12,0c-1.3,0 -2.4,0.84 -2.82,2H5c-1.1,0 -2,0.9 -2,2v16"
                    + "c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM12,2c0.55,0 1,0.45 1,1"
                    + "s-0.45,1 -1,1 -1,-0.45 -1,-1 0.45,-1 1,-1zM19,20H5V4h2v3h10V4h2v16z";
    private static final String STROKE_PASTE_P = "M10.2,18.5V9.5H13.2A2.25,2.25 0 0 1 13.2,14H10.2";
    private static final String PATH_SCISSORS =
            "M9.64,7.64c0.23,-0.5 0.36,-1.05 0.36,-1.64 0,-2.21 -1.79,-4 -4,-4S2,3.79 2,6s1.79,4 4,4"
                    + "c0.59,0 1.14,-0.13 1.64,-0.36L10,12l-2.36,2.36C7.14,14.13 6.59,14 6,14c-2.21,0 -4,1.79 -4,4"
                    + "s1.79,4 4,4 4,-1.79 4,-4c0,-0.59 -0.13,-1.14 -0.36,-1.64L12,14l7,7h3v-1L9.64,7.64z"
                    + "M6,8c-1.1,0 -2,-0.89 -2,-2s0.9,-2 2,-2 2,0.89 2,2 -0.9,2 -2,2z"
                    + "M6,20c-1.1,0 -2,-0.89 -2,-2s0.9,-2 2,-2 2,0.89 2,2 -0.9,2 -2,2z"
                    + "M12,12.5c-0.28,0 -0.5,-0.22 -0.5,-0.5s0.22,-0.5 0.5,-0.5 0.5,0.22 0.5,0.5 -0.22,0.5 -0.5,0.5z"
                    + "M19,3l-6,6 2,2 7,-7L22,3z";
    // Cursor keys: one character (single chevron) or one word (double chevron).
    private static final String PATH_CHAR_LEFT = "M15.41,7.41L14,6l-6,6 6,6 1.41,-1.41L10.83,12z";
    private static final String PATH_CHAR_RIGHT = "M10,6L8.59,7.41 13.17,12l-4.58,4.59L10,18l6,-6z";
    private static final String PATH_WORD_LEFT =
            "M17.59,18L19,16.59 14.42,12 19,7.41 17.59,6l-6,6zM11,18l1.41,-1.41L7.83,12l4.58,-4.59L11,6l-6,6z";
    private static final String PATH_WORD_RIGHT =
            "M6.41,6L5,7.41 9.58,12 5,16.59 6.41,18l6,-6zM13,6l-1.41,1.41L16.17,12l-4.58,4.59L13,18l6,-6z";



    private static final String PATH_PASTE =
            "M200,840q-33,0-56.5-23.5T120,760V200q0-33 23.5-56.5T200,120H367"
                    + "q11-35 43-57.5T480,40q40,0 71.5,22.5T594,120H760q33,0 56.5,23.5"
                    + "T840,200V760q0,33-23.5,56.5T760,840H200Zm0-80H760V200H680V320H280"
                    + "V200H200V760ZM508.5,188.5Q520,177 520,160t-11.5-28.5T480,120"
                    + "t-28.5,11.5T440,160t11.5,28.5T480,200t28.5-11.5Z";

    // Mirrored horizontally at draw time to form a right-pointing delete glyph matching Gboard's style.
    private static final String PATH_FORWARD_DELETE =
            "M557.23,526.31l83.26,83.21q9.31,9.31 23.05,9.38t23.2-9.38t9.46-23.29"
                    + "t-9.46-23.29L603.54,480l82.92-82.92q9.31-9.31 9.38-23.08t-9.38-23.23"
                    + "t-23.29-9.46t-23.29,9.46l-82.64,82.92l-83.21-83.21q-9.37-9.31-23.11-9.38"
                    + "t-23.2,9.38t-9.46,23.29t9.46,23.29L510.92,480l-83.21,82.92"
                    + "q-9.31,9.31-9.38,23.08t9.38,23.23t23.29,9.46t23.29-9.46l82.92-82.92Z"
                    + "M358.41,792q-16.85,0-31.95-7.46t-24.82-20.8L120.08,522.72"
                    + "q-14.31-18.77-14.31-42.66t14.31-42.77L301.36,196.26"
                    + "q9.72-13.34 24.82-20.8T358.13,168H801.31q29.32,0 50.14,20.85"
                    + "t20.83,50.13V721.02q0,29.28-20.83,50.12T801.31,792H358.41Z"
                    + "m0-66.05h442.9q2.15,0 3.54-1.38t1.38-3.54V238.98q0-2.15-1.38-3.54"
                    + "t-3.54-1.38H358.41q-1.23,0-2.23,0.46t-1.77,1.38L172.9,476.92"
                    + "q-1.08,1.38-1.08,3.08t1.08,3.08L354.41,724.1q0.77,0.92 1.77,1.38"
                    + "t2.23,0.46Z";

    // Clipboard outline with a centered rounded "T" glyph for plain-text paste.
    private static final String PATH_PASTE_PLAIN_TEXT =
            PATH_PASTE
                    + "M480,692q-16,0-27-11t-11-27V476H368q-16,0-27-11t-11-27t11-27t27-11"
                    + "H592q16,0 27,11t11,27t-11,27t-27,11H518V654q0,16-11,27t-27,11Z";

    private static final String PATH_HOME =
            "M251.5,708.5Q240,697 240,680V280q0-17 11.5-28.5T280,240t28.5,11.5"
                    + "T320,280V680q0,17-11.5,28.5T280,720t-28.5-11.5ZM552,480L708,636"
                    + "q11,11 11,28t-11,28t-28,11t-28-11L468,508q-6-6-8.5-13T457,480"
                    + "t2.5-15t8.5-13L652,268q11-11 28-11t28,11t11,28t-11,28L552,480Z";

    private static final String PATH_END =
            "M408,480L252,324q-11-11-11-28t11-28t28-11t28,11L492,452q6,6 8.5,13"
                    + "t2.5,15t-2.5,15T492,508L308,692q-11,11-28,11t-28-11t-11-28t11-28"
                    + "L408,480ZM708.5,251.5Q720,263 720,280V680q0,17-11.5,28.5T680,720"
                    + "t-28.5-11.5T640,680V280q0-17 11.5-28.5T680,240t28.5,11.5Z";

    private static final String PATH_TAB =
            "M11.59,7.41L15.17,11H1v2h14.17l-3.59,3.59L13,18l6,-6 -6,-6 -1.41,1.41z"
                    + "M20,6v12h2V6h-2z";



    private static final String PATH_ARROW_UP =
            "M480,432L324,588q-11,11-28,11t-28-11t-11-28t11-28L452,348q12-12 28-12"
                    + "t28,12L692,532q11,11 11,28t-11,28t-28,11t-28-11L480,432Z";

    private static final String PATH_ARROW_DOWN =
            "M465,596.5q-7-2.5-13-8.5L268,404q-11-11-11-28t11-28t28-11t28,11L480,504"
                    + "L636,348q11-11 28-11t28,11t11,28t-11,28L508,588q-6,6-13,8.5"
                    + "T480,599t-15-2.5Z";

    // Material Symbols paths (viewBox 0 -960 960 960); shifted down by 960 when drawn.
    private static final String PATH_UNDO =
            "M280-200v-80h284q63 0 109.5-40T720-420q0-60-46.5-100T564-560H312l104 104-56 56"
                    + "-200-200 200-200 56 56-104 104h252q97 0 166.5 63T800-420q0 94-69.5 157"
                    + "T564-200H280Z";
    private static final String PATH_REDO =
            "M396-200q-97 0-166.5-63T160-420q0-94 69.5-157T396-640h252L544-744l56-56 200 200"
                    + "-200 200-56-56 104-104H396q-63 0-109.5 40T240-420q0 60 46.5 100T396-280"
                    + "h284v80H396Z";
    // Backspace key outline with a bar inside: removes one word.
    private static final String PATH_DELETE_WORD =
            "M360-160q-19 0-36-8.5T296-192L80-480l216-288q11-15 28-23.5t36-8.5h440q33 0 56.5"
                    + " 23.5T880-720v480q0 33-23.5 56.5T800-160H360ZM180-480l180 240h440v-480"
                    + "H360L180-480ZM400-440v-80h320v80H400Z";
    // Trash can with sweep lines: clears the whole field.
    private static final String PATH_DELETE_ALL =
            "M600-240v-80h160v80H600Zm0-320v-80h280v80H600Zm0 160v-80h240v80H600Z"
                    + "M120-680v-80h120v-40h120v40h160v80H120Zm40 80h360v320q0 33-23.5 56.5"
                    + "T440-200H240q-33 0-56.5-23.5T160-280v-320Zm80 80v240h200v-240H240Z";

    // Two opposite arrows over a keyboard: switch to another keyboard app. Outlines wind
    // clockwise, the keyboard's inner hole counter-clockwise.
    private static final String PATH_SWITCH_KEYBOARD =
            "M140,400H820A60,60 0 0 1 880,460V780A60,60 0 0 1 820,840H140A60,60 0 0 1 80,780"
                    + "V460A60,60 0 0 1 140,400Z"
                    + "M150,470V770H810V470Z"
                    + "M210,510H270V560H210Z M330,510H390V560H330Z M450,510H510V560H450Z"
                    + "M570,510H630V560H570Z M690,510H750V560H690Z"
                    + "M210,590H270V640H210Z M330,590H390V640H330Z M450,590H510V640H450Z"
                    + "M570,590H630V640H570Z M690,590H750V640H690Z"
                    + "M330,680H630V730H330Z"
                    + "M200,130H690V180H200Z M680,70L790,155L680,240Z"
                    + "M270,250H760V300H270Z M280,190L280,360L170,275Z";

    private GboardEditingAccessPointIcons() {
    }

    public static boolean hasIcon(String token) {
        return spec(token) != null;
    }

    public static Icon createIcon(Context context, String token) {
        if (context == null || token == null) {
            return null;
        }
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        int sizePx = Math.max(1, Math.round(ICON_SIZE_DP * metrics.density));
        Bitmap bitmap = renderBitmap(token, sizePx, metrics.densityDpi);
        return bitmap == null ? null : Icon.createWithBitmap(bitmap);
    }

    public static Bitmap renderBitmap(String token, int sizePx, int densityDpi) {
        IconSpec spec = spec(token);
        if (spec == null || sizePx <= 0) {
            return null;
        }
        try {
            Path source = GboardPatchesIcons.parsePathData(spec.pathData);
            Path scaled = new Path();
            Matrix matrix = new Matrix();
            float scale = sizePx / spec.viewport;
            if (spec.translateY != 0f) {
                Matrix shift = new Matrix();
                shift.setTranslate(0f, spec.translateY);
                source.transform(shift);
            }
            if (spec.flipHorizontal) {
                matrix.setScale(-scale, scale);
                matrix.postTranslate(sizePx, 0f);
            } else {
                matrix.setScale(scale, scale);
            }
            source.transform(matrix, scaled);

            Bitmap bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
            if (densityDpi > 0) {
                bitmap.setDensity(densityDpi);
            }
            Canvas canvas = new Canvas(bitmap);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawPath(scaled, paint);
            for (int i = 0; i < spec.strokes.length; i++) {
                Path stroke = GboardPatchesIcons.parsePathData(spec.strokes[i]);
                stroke.transform(matrix);
                Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
                line.setStyle(Paint.Style.STROKE);
                line.setColor(Color.WHITE);
                line.setStrokeWidth(spec.strokeWidths[i] * scale);
                line.setStrokeCap(Paint.Cap.ROUND);
                line.setStrokeJoin(Paint.Join.ROUND);
                canvas.drawPath(stroke, line);
            }
            return bitmap;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    static String pathData(String token) {
        IconSpec spec = spec(token);
        return spec == null ? null : spec.pathData;
    }

    private static IconSpec spec(String token) {
        if (token == null) {
            return null;
        }
        switch (token) {
            case "text_edit_select_all":
                return new IconSpec(PATH_SELECT_ALL_HANDLES, VIEWPORT_24,
                        new String[] {STROKE_SELECT_ALL_FRAME, STROKE_SELECT_ALL_A},
                        new float[] {1.2f, 1.7f});
            case "text_edit_copy":
                return new IconSpec(PATH_COPY_SHEET, VIEWPORT_24,
                        new String[] {STROKE_COPY_C}, new float[] {1.7f});
            case "text_edit_cut":
                return new IconSpec(PATH_SCISSORS, VIEWPORT_24, false);
            case "text_edit_paste":
                return new IconSpec(PATH_PASTE_BOARD, VIEWPORT_24,
                        new String[] {STROKE_PASTE_P}, new float[] {1.7f});
            case "text_edit_word_left":
                return new IconSpec(PATH_WORD_LEFT, VIEWPORT_24, false);
            case "text_edit_word_right":
                return new IconSpec(PATH_WORD_RIGHT, VIEWPORT_24, false);
            case "text_edit_forward_delete":
                return new IconSpec(PATH_FORWARD_DELETE, VIEWPORT_960, true);
            case "text_edit_paste_plain_text":
                return new IconSpec(PATH_PASTE_PLAIN_TEXT, VIEWPORT_960, false);
            case "text_edit_home":
                return new IconSpec(PATH_HOME, VIEWPORT_960, false);
            case "text_edit_end":
                return new IconSpec(PATH_END, VIEWPORT_960, false);
            case "text_edit_tab":
                return new IconSpec(PATH_TAB, VIEWPORT_24, false);
            case "text_edit_arrow_left":
                return new IconSpec(PATH_CHAR_LEFT, VIEWPORT_24, false);
            case "text_edit_arrow_right":
                return new IconSpec(PATH_CHAR_RIGHT, VIEWPORT_24, false);
            case "text_edit_arrow_up":
                return new IconSpec(PATH_ARROW_UP, VIEWPORT_960, false);
            case "text_edit_undo":
                return new IconSpec(PATH_UNDO, VIEWPORT_960, false, VIEWPORT_960);
            case "text_edit_redo":
                return new IconSpec(PATH_REDO, VIEWPORT_960, false, VIEWPORT_960);
            case "text_edit_delete_word":
                return new IconSpec(PATH_DELETE_WORD, VIEWPORT_960, false, VIEWPORT_960);
            case "text_edit_delete_all":
                return new IconSpec(PATH_DELETE_ALL, VIEWPORT_960, false, VIEWPORT_960);
            case "text_edit_switch_keyboard":
                return new IconSpec(PATH_SWITCH_KEYBOARD, VIEWPORT_960, false);
            case "text_edit_arrow_down":
                return new IconSpec(PATH_ARROW_DOWN, VIEWPORT_960, false);
            default:
                return null;
        }
    }

    private static final class IconSpec {
        final String pathData;
        final float viewport;
        final boolean flipHorizontal;
        final float translateY;
        final String[] strokes;
        final float[] strokeWidths;

        IconSpec(String pathData, float viewport, boolean flipHorizontal) {
            this(pathData, viewport, flipHorizontal, 0f);
        }

        IconSpec(String pathData, float viewport, String[] strokes, float[] strokeWidths) {
            this(pathData, viewport, false, 0f, strokes, strokeWidths);
        }

        IconSpec(String pathData, float viewport, boolean flipHorizontal, float translateY) {
            this(pathData, viewport, flipHorizontal, translateY, new String[0], new float[0]);
        }

        IconSpec(String pathData, float viewport, boolean flipHorizontal, float translateY,
                String[] strokes, float[] strokeWidths) {
            this.pathData = pathData;
            this.viewport = viewport;
            this.flipHorizontal = flipHorizontal;
            this.translateY = translateY;
            this.strokes = strokes;
            this.strokeWidths = strokeWidths;
        }
    }
}
