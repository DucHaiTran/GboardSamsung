package dev.jason.gboardpatches.extension.swiftkeyskin;

/** Height of the key area under the SwiftKey look. */
final class GboardSwiftKeySkinSize {
    /**
     * Gboard's default key area (244 dp, 641 px on the S25) becomes 583 px: SwiftKey's four rows
     * of 125 px keys and 16 px gaps. That is the size at the resize bar's default (its Reset
     * button); Gboard multiplies it by the level the user drags to.
     */
    private static final float BODY_SCALE = 583f / 641f;
    /** Lower than any key area in portrait, higher than any toolbar or suggestion row. */
    private static final int MIN_BODY_DP = 180;

    private GboardSwiftKeySkinSize() {
    }

    static int scaledHeight(int height, float density, boolean portrait, boolean numberRow) {
        if (!portrait || numberRow || height < MIN_BODY_DP * density) {
            return height;
        }
        return Math.round(height * BODY_SCALE);
    }
}
