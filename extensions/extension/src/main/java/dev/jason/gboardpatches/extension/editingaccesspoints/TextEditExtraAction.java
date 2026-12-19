package dev.jason.gboardpatches.extension.editingaccesspoints;

import android.inputmethodservice.InputMethodService;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.inputmethod.InputConnection;

/** Toolbar buttons that edit text directly: delete word, delete all, undo, redo, cursor keys. */
public enum TextEditExtraAction {
    DELETE_WORD("text_edit_delete_word"),
    DELETE_ALL("text_edit_delete_all"),
    UNDO("text_edit_undo"),
    REDO("text_edit_redo"),
    SWITCH_KEYBOARD("text_edit_switch_keyboard"),
    WORD_LEFT("text_edit_word_left"),
    CHAR_LEFT("text_edit_arrow_left"),
    CHAR_RIGHT("text_edit_arrow_right"),
    WORD_RIGHT("text_edit_word_right");

    public final String token;

    TextEditExtraAction(String token) {
        this.token = token;
    }

    public static TextEditExtraAction fromToken(String token) {
        for (TextEditExtraAction action : values()) {
            if (action.token.equals(token)) return action;
        }
        return null;
    }

    /** Buttons that keep acting while held down, like the backspace key. */
    public static boolean repeatable(String token) {
        TextEditExtraAction action = fromToken(token);
        return action == DELETE_WORD || action == UNDO || action == REDO
                || action == WORD_LEFT || action == CHAR_LEFT || action == CHAR_RIGHT
                || action == WORD_RIGHT;
    }

    public boolean perform(InputMethodService service) {
        if (this == SWITCH_KEYBOARD) {
            return GboardKeyboardSwitch.switchKeyboard(service);
        }
        InputConnection connection = service == null ? null : service.getCurrentInputConnection();
        return perform(connection);
    }

    public boolean perform(InputConnection connection) {
        if (connection == null) return false;
        try {
            switch (this) {
                case DELETE_WORD:
                    return deleteWord(connection);
                case DELETE_ALL:
                    return deleteAll(connection);
                case UNDO:
                    connection.finishComposingText();
                    return sendChord(connection, KeyEvent.KEYCODE_Z, false);
                case REDO:
                    connection.finishComposingText();
                    return sendChord(connection, KeyEvent.KEYCODE_Z, true);
                case CHAR_LEFT:
                case CHAR_RIGHT:
                    connection.finishComposingText();
                    return sendKey(connection, this == CHAR_LEFT
                            ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT);
                case WORD_LEFT:
                case WORD_RIGHT:
                    // Ctrl+arrow: a word at a time in text fields, browsers and terminals.
                    connection.finishComposingText();
                    return sendChord(connection, this == WORD_LEFT
                            ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT, false);
                default:
                    return false;
            }
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean deleteWord(InputConnection connection) {
        connection.beginBatchEdit();
        try {
            connection.finishComposingText();
            CharSequence selected = connection.getSelectedText(0);
            if (selected != null && selected.length() > 0) {
                return connection.commitText("", 1);
            }
            CharSequence before = connection.getTextBeforeCursor(256, 0);
            int count = wordDeleteLength(before);
            return count > 0 && connection.deleteSurroundingText(count, 0);
        } finally {
            connection.endBatchEdit();
        }
    }

    static boolean deleteAll(InputConnection connection) {
        connection.beginBatchEdit();
        try {
            connection.finishComposingText();
            boolean selected = connection.performContextMenuAction(android.R.id.selectAll);
            boolean done = selected && connection.commitText("", 1);
            CharSequence before = connection.getTextBeforeCursor(100_000, 0);
            CharSequence after = connection.getTextAfterCursor(100_000, 0);
            int b = before == null ? 0 : before.length();
            int a = after == null ? 0 : after.length();
            if (b > 0 || a > 0) {
                CharSequence chosen = connection.getSelectedText(0);
                if (chosen != null && chosen.length() > 0) connection.commitText("", 1);
                done |= connection.deleteSurroundingText(b, a);
            }
            return done;
        } finally {
            connection.endBatchEdit();
        }
    }

    /**
     * Characters to remove for one "delete word" step: trailing whitespace, then either a run of
     * letters/digits (with combining marks, for Vietnamese) or a run of other symbols.
     */
    public static int wordDeleteLength(CharSequence before) {
        if (before == null) return 0;
        int end = before.length();
        int index = end;
        while (index > 0 && Character.isWhitespace(before.charAt(index - 1))) index--;
        if (index == 0) return end;
        int last = Character.codePointBefore(before, index);
        boolean word = isWordCodePoint(last);
        while (index > 0) {
            int cp = Character.codePointBefore(before, index);
            if (Character.isWhitespace(cp) || isWordCodePoint(cp) != word) break;
            index -= Character.charCount(cp);
        }
        return end - index;
    }

    private static boolean isWordCodePoint(int cp) {
        if (Character.isLetterOrDigit(cp) || cp == '_') return true;
        int type = Character.getType(cp);
        return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
    }

    static boolean sendKey(InputConnection connection, int keyCode) {
        long now = SystemClock.uptimeMillis();
        boolean handled = connection.sendKeyEvent(
                new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0));
        return connection.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
                && handled;
    }

    static boolean sendChord(InputConnection connection, int keyCode, boolean shift) {
        long now = SystemClock.uptimeMillis();
        int meta = KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
        if (shift) meta |= KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;
        boolean handled = connection.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN,
                KeyEvent.KEYCODE_CTRL_LEFT, 0, KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON));
        if (shift) {
            connection.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN,
                    KeyEvent.KEYCODE_SHIFT_LEFT, 0, meta));
        }
        try {
            handled &= connection.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, meta));
            handled &= connection.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, meta));
        } finally {
            if (shift) {
                connection.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP,
                        KeyEvent.KEYCODE_SHIFT_LEFT, 0, KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON));
            }
            connection.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP,
                    KeyEvent.KEYCODE_CTRL_LEFT, 0));
        }
        return handled;
    }
}
