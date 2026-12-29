package cn.satori.mahjong.protocol;

/**
 * Washizu (transparent) tile encoding. The transparency flag lives in a high bit so it never
 * collides with red fives (105/205/305), dark-kong/rainbow encodings (1000+), the 0 unknown
 * placeholder or the 37 tile back.
 */
public final class WashizuTiles {
    public static final int TRANSPARENT_BIT = 1 << 16;

    private WashizuTiles() {}

    /** Strip only the transparency flag, keeping red-five and other tile codes intact. */
    public static int baseFace(int tile) {
        return tile & ~TRANSPARENT_BIT;
    }

    public static boolean isTransparent(int tile) {
        return (tile & TRANSPARENT_BIT) != 0;
    }

    public static int withTransparent(int tile, boolean transparent) {
        int base = baseFace(tile);
        return transparent ? base | TRANSPARENT_BIT : base;
    }

    public static boolean isRed(int tile) {
        int base = baseFace(tile);
        return base == 105 || base == 205 || base == 305;
    }
}
