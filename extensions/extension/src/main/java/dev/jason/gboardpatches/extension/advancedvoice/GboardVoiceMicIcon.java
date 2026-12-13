package dev.jason.gboardpatches.extension.advancedvoice;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import java.lang.reflect.Field;

/**
 * The voice typing mic in the keyboard header, drawn as on SwiftKey: a round button holding four
 * dots that ripple while it listens, turning into four bars that follow the voice while the user
 * speaks.
 *
 * <p>Hook at the start of VoiceSolidPulsatingAnimationView.onDraw. Gboard shows that view (tag
 * ".voice-active-mic-circle") behind the mic glyph only while voice typing listens, and pulses its
 * radius with the sound level. Fields of this Gboard build: c the sound level (0 to 100), f the
 * resting radius, i the colour. The mic glyph on top (tag ".icon.for-voice-animation-icon") is
 * hidden while this draws.
 */
public final class GboardVoiceMicIcon {
    private static final String GLYPH_TAG = "for-voice-animation-icon";
    private static final int ITEMS = 4;
    /** Bars move at different speeds so they do not rise and fall together. */
    private static final float[] SPEED = {11f, 15f, 9f, 13f};
    private static final float[] PHASE = {0f, 1.7f, 3.1f, 4.4f};
    private static final long SPEECH_HOLD_MS = 700L;
    private static final long LOUD_HOLD_MS = 350L;

    private static final Paint PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF RECT = new RectF();

    private static Field levelField;
    private static Field radiusField;
    private static Field colorField;
    private static boolean lookedUp;

    private static View lastView;
    private static long lastFrame;
    /** 0 shows dots, 1 bars; eased between the two. */
    private static float mix;
    /** Smoothed loudness above the noise floor, 0 to 1. */
    private static float energy;
    private static float noiseFloor;
    private static int firstLevel;
    private static boolean levelMoved;
    private static long loudAt;
    private static long loggedAt;

    private GboardVoiceMicIcon() {}

    public static boolean draw(View view, Canvas canvas) {
        try {
            if (view == null || canvas == null || !lookUp(view)) return false;
            long now = SystemClock.uptimeMillis();
            if (view != lastView) {
                lastView = view;
                lastFrame = now;
                mix = 0f;
                energy = 0f;
                noiseFloor = 100f;
                firstLevel = levelField.getInt(view);
                levelMoved = false;
                loudAt = 0L;
            }
            float seconds = Math.min(0.1f, Math.max(0f, (now - lastFrame) / 1000f));
            lastFrame = now;
            hideGlyph(view);

            int level = levelField.getInt(view);
            if (level != firstLevel) levelMoved = true;
            // Gboard starts at 100 before the first sound level arrives.
            float sound = levelMoved ? Math.max(0, Math.min(100, level)) : 0f;
            noiseFloor = Math.min(noiseFloor + seconds * 4f, sound);
            float above = sound - noiseFloor;
            if (above > 14f) loudAt = now;
            long heard = GboardVoicePunctuationRuntime.lastHypothesisAt();
            boolean speaking = (loudAt > 0 && now - loudAt < LOUD_HOLD_MS)
                    || (heard > 0 && now - heard < SPEECH_HOLD_MS);
            mix = approach(mix, speaking ? 1f : 0f, seconds / 0.18f);
            float target = speaking ? Math.max(0.35f, Math.min(1f, above / 45f)) : 0f;
            energy += (target - energy) * Math.min(1f, seconds * 10f);

            float width = view.getWidth();
            float height = view.getHeight();
            float centerX = width / 2f;
            float centerY = height / 2f;
            float radius = radiusField.getFloat(view);
            float maxRadius = Math.min(width, height) / 2f;
            if (radius <= 0f || radius > maxRadius) radius = maxRadius * 0.8f;
            int color = colorField.getInt(view) | 0xFF000000;
            if (now - loggedAt > 5000L) {
                loggedAt = now;
                GboardVoicePunctuationRuntime.log("mic icon level=" + level + " floor="
                        + Math.round(noiseFloor) + " speaking=" + speaking + " radius="
                        + Math.round(radius) + " color=" + Integer.toHexString(color));
            }

            PAINT.setStyle(Paint.Style.FILL);
            PAINT.setColor((color & 0x00FFFFFF) | 0x4D000000);
            canvas.drawCircle(centerX, centerY, radius, PAINT);

            PAINT.setColor(color);
            float dot = radius * 0.115f;
            float gap = radius * 0.36f;
            float time = now / 1000f;
            for (int index = 0; index < ITEMS; index++) {
                float x = centerX + (index - (ITEMS - 1) / 2f) * gap;
                float wave = (float) Math.sin(time * 2f * Math.PI / 1.1f - index * 0.95f);
                float dotY = centerY + radius * 0.13f * wave;
                float swing = 0.55f + 0.45f
                        * (float) Math.sin(time * SPEED[index] + PHASE[index]);
                float barHeight = radius * (0.38f + 0.67f * energy * swing);
                float itemHeight = lerp(dot * 2f, Math.max(dot * 2f, barHeight), mix);
                float itemY = lerp(dotY, centerY, mix);
                RECT.set(x - dot, itemY - itemHeight / 2f, x + dot, itemY + itemHeight / 2f);
                canvas.drawRoundRect(RECT, dot, dot, PAINT);
            }
            if (view.isShown()) view.postInvalidateOnAnimation();
            return true;
        } catch (Throwable failure) {
            return false;
        }
    }

    private static boolean lookUp(View view) {
        if (levelField != null) return true;
        if (lookedUp) return false;
        lookedUp = true;
        try {
            Class<?> type = view.getClass();
            levelField = field(type, "c", int.class);
            radiusField = field(type, "f", float.class);
            colorField = field(type, "i", int.class);
            return true;
        } catch (Throwable failure) {
            levelField = null;
            GboardVoicePunctuationRuntime.log("mic icon lookup failed " + failure);
            return false;
        }
    }

    private static Field field(Class<?> type, String name, Class<?> wanted) throws Exception {
        Field field = type.getDeclaredField(name);
        if (field.getType() != wanted) throw new NoSuchFieldException(name);
        field.setAccessible(true);
        return field;
    }

    /** The mic glyph Gboard puts over the circle; the dots and bars replace it. */
    private static void hideGlyph(View view) {
        ViewParent container = view.getParent();
        if (!(container instanceof View holder)) return;
        ViewParent key = holder.getParent();
        if (!(key instanceof ViewGroup group)) return;
        for (int index = 0; index < group.getChildCount(); index++) {
            View child = group.getChildAt(index);
            Object tag = child.getTag();
            if (tag instanceof String text && text.contains(GLYPH_TAG) && child.getAlpha() != 0f) {
                child.setAlpha(0f);
            }
        }
    }

    private static float approach(float value, float target, float step) {
        if (value < target) return Math.min(target, value + step);
        return Math.max(target, value - step);
    }

    private static float lerp(float from, float to, float amount) {
        return from + (to - from) * amount;
    }
}
