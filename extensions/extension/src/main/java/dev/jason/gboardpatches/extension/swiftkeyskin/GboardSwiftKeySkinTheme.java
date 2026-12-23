package dev.jason.gboardpatches.extension.swiftkeyskin;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Gboard theme archive that copies SwiftKey's dark look (MorpheSwiftKey 9.13, measured on an S25):
 * keyboard #141414, every key #232323 (function keys too), white letters, grey #777777 small
 * characters, toolbar #212121, keys rounded about 6 dp with SwiftKey's gaps.
 */
public final class GboardSwiftKeySkinTheme {
    /**
     * Raise when the style sheet changes, so that installed copies are replaced. Change the id in
     * METADATA too: Gboard caches built keyboards by theme id and would keep the old style.
     */
    static final int VERSION = 3;
    private static final String ID = "gboard_patches_swiftkey_dark";
    static final String BACKGROUND = "#141414FF";
    static final String KEY = "#232323FF";
    static final String KEY_PRESSED = "#3A3A3AFF";
    static final String TOOLBAR = "#212121FF";
    static final String LABEL = "#FFFFFFFF";
    static final String HINT = "#777777FF";
    static final String POPUP = "#2C2C2CFF";
    static final String POPUP_SELECTED = "#4A4A4AFF";

    static final String METADATA = """
            {
              "format_version": 3,
              "id": "gboard_patches_swiftkey_dark_v3",
              "name": "SwiftKey",
              "prefer_key_border": true,
              "lock_key_border": true,
              "is_light_theme": false,
              "style_sheets": ["style_sheet_md2.css"],
              "flavors": [
                {"type": "BORDER", "style_sheets": ["style_sheet_md2.css"]}
              ]
            }
            """;

    // No comments inside: Gboard's parser drops the rule after one.
    // .for-bottom-key: Gboard adds 4 dp under the bottom row on phones with gesture navigation.
    // 0.95 leaves 14 px under the last row on the S25, as on SwiftKey.
    static final String CSS = """
            @def color_base %BG%;
            @def color_header %TOOLBAR%;
            @def color_label %LABEL%;
            @def color_label_secondary %HINT%;
            @def color_state_key %KEY%;
            @def color_state_key_pressed %KEYP%;
            @def color_state_key_dark %KEY%;
            @def color_state_key_dark_pressed %KEYP%;
            @def color_state_key_transparent #00000000;
            @def color_state_key_transparent_pressed %KEYP%;
            @def color_popup %POPUP%;
            @def color_popup_selected %POPUPSEL%;
            @def default_background_corner_radius 6;
            @def square_key_corner_radius 6;
            @def default_bordered_key_color @color_state_key;
            @def default_bordered_key_color_pressed @color_state_key_pressed;
            @def default_bordered_key_dark_color @color_state_key_dark;
            @def default_bordered_key_dark_color_pressed @color_state_key_dark_pressed;
            @def default_pill_shaped_key_color @color_state_key_dark;
            @def default_pill_shaped_key_color_pressed @color_state_key_dark_pressed;
            @def default_pill_shaped_key_label_color @color_label;
            @def default_pill_shaped_key_label_color_pressed @color_label;
            @def default_borderless_space_bar_color @color_state_key;
            @def default_borderless_space_bar_color_pressed @color_state_key_pressed;
            @def default_action_key_background_color @color_state_key_dark;
            @def default_action_key_background_color_pressed @color_state_key_dark_pressed;
            @def default_label_color @color_label;

            .keyboard-body-area,
            .keyboard-body-area.for-non-prime-body,
            .tab.in-keyboard-header-area {
                background_color: @color_base;
            }
            .keyboard-header-area,
            .keyboard-base-area,
            .candidates-area,
            .candidates-area.expanded {
                background_color: @color_header;
            }
            .label,
            .label.for-dashboard-key,
            .label.for-extension,
            .icon,
            .icon.active,
            .icon.header.inactive,
            .label.for-function-key,
            .icon.for-function-key,
            .icon.for-action-key,
            .icon.for-action-key.for-action-default-key,
            .label.in-left-panel,
            .label.for-popup-item,
            .label.for-candidate-key,
            .label.for-candidate-key:selected {
                color: @color_label;
                alpha: 1;
            }
            .label.secondary,
            .label.dynamic,
            .label.for-space-key {
                color: @color_label_secondary;
            }
            .keytop {
                shadow_color: #00000000;
                elevation: 0;
                edge_width: 0;
                padding_ratio_left: 1.1;
                padding_ratio_right: 1.1;
                padding_ratio_top: 1.0;
                padding_ratio_bottom: 1.0;
                background_shape: rectangle;
                background_corner_radius: @default_background_corner_radius;
                background_color: @color_state_key;
            }
            .keytop.for-bottom-key {
                padding_bottom: 0;
                padding_ratio_bottom: 0.95;
            }
            .keytop:pressed {
                background_color: @color_state_key_pressed;
            }
            .keytop.dark,
            .keytop.dark.pill-colored,
            .keytop.for-action-key,
            .keytop.for-action-key.for-action-default-key,
            .keytop.for-space-bar {
                background_shape: rectangle;
                background_corner_radius: @default_background_corner_radius;
                background_color: @color_state_key_dark;
            }
            .keytop.dark:pressed,
            .keytop.dark.pill-colored:pressed,
            .keytop.for-action-key:pressed,
            .keytop.for-action-key.for-action-default-key:pressed,
            .keytop.for-space-bar:pressed {
                background_color: @color_state_key_dark_pressed;
            }
            .keytop.for-action-key-holder,
            .background-icon.for-action-key {
                background_color: #00000000;
                color: #00000000;
            }
            .keytop.for-candidate-key,
            .keytop.for-dashboard-key,
            .keytop.for-category-key,
            .keytop.transparent,
            .keytop.for-prime-header-tab {
                background_shape: "";
                background_color: @color_state_key_transparent;
            }
            .keytop.for-candidate-key:pressed,
            .keytop.transparent:pressed {
                background_color: @color_state_key_transparent_pressed;
            }
            .popup,
            .popup.for-popup-content-inner {
                background_color: @color_popup;
            }
            .popup-item {
                background_color: #00000000;
            }
            .popup-item:pressed,
            .popup-item.for-action-popup:pressed {
                background_color: @color_popup_selected;
            }
            .popup-item.for-action-popup {
                background_color: @color_popup;
            }
            .divider.horizontal.top.for-keyboard-base-area,
            .divider.vertical.for-candidate-key,
            .divider.vertical.for-candidate-side-panel {
                color: #00000000;
            }
            .access-points-panel,
            .background-icon.access-points-menu {
                background_color: @color_header;
                color: @color_header;
            }
            .track.for-gesture {
                color: #FFFFFFB0;
            }
            """
            .replace("%BG%", BACKGROUND)
            .replace("%TOOLBAR%", TOOLBAR)
            .replace("%LABEL%", LABEL)
            .replace("%HINT%", HINT)
            .replace("%KEYP%", KEY_PRESSED)
            .replace("%KEY%", KEY)
            .replace("%POPUPSEL%", POPUP_SELECTED)
            .replace("%POPUP%", POPUP);

    private GboardSwiftKeySkinTheme() {
    }

    /** Writes the theme archive (metadata.json + style sheet) to target. */
    public static void write(File target) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(target, false))) {
            put(zip, "metadata.json", METADATA);
            put(zip, "style_sheet_md2.css", CSS);
        }
    }

    /** Whether file is a copy of this theme (any version). */
    static boolean isOurs(File file) {
        try (ZipFile zip = new ZipFile(file)) {
            ZipEntry entry = zip.getEntry("metadata.json");
            if (entry == null) return false;
            try (InputStream input = zip.getInputStream(entry);
                 Scanner text = new Scanner(input, "UTF-8")) {
                return text.findWithinHorizon(ID, 0) != null;
            }
        } catch (IOException error) {
            return false;
        }
    }

    private static void put(ZipOutputStream zip, String name, String text) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
