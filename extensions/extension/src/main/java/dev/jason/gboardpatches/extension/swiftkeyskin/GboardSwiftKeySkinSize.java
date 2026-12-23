package dev.jason.gboardpatches.extension.swiftkeyskin;

/** Height of the key area under the SwiftKey look. */
final class GboardSwiftKeySkinSize {
    /**
     * Resize bar level of the owner's S25. The sizes below give SwiftKey's look at this level;
     * Gboard multiplies both the key area and the key text by it.
     */
    static final float OWNER_LEVEL = 0.8954758f;
    /**
     * Gboard's default key area (244 dp, 641 px on the S25) becomes 651 px, which is 583 px at
     * the owner's level: SwiftKey's four rows of 125 px keys and 16 px gaps.
     */
    private static final float BODY_SCALE = 583f / OWNER_LEVEL / 641f;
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
