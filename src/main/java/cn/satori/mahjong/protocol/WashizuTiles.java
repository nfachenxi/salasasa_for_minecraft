package cn.satori.mahjong.protocol;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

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

    public static int publicTile(int tile) {
        return isTransparent(tile) ? tile : 0;
    }

    public static List<Integer> publicHand(List<Integer> hand, boolean drawn) {
        var tiles = new ArrayList<Integer>(hand.size());
        for (int tile : hand) tiles.add(publicTile(tile));
        sortPublicHand(tiles, drawn);
        return tiles;
    }

    /** Keep masked standing tiles together and leave the separated draw in its own slot. */
    public static void sortPublicHand(List<Integer> hand, boolean drawn) {
        int standing = drawn && !hand.isEmpty() ? hand.size() - 1 : hand.size();
        hand.subList(0, standing).sort(Comparator.comparingInt(tile -> tile == 0 ? Integer.MAX_VALUE : tile));
    }

    public static int publicRemovalIndex(List<Integer> hand, int tile, boolean drawn, boolean fromDraw) {
        int visible = publicTile(tile);
        int last = hand.size() - 1;
        if (drawn && fromDraw && last >= 0 && hand.get(last) == visible) return last;
        return hand.subList(0, drawn && last >= 0 ? last : hand.size()).indexOf(visible);
    }
}
