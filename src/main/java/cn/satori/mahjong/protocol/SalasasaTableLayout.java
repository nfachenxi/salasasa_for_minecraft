package cn.satori.mahjong.protocol;

import static cn.satori.mahjong.protocol.TableLayout.FELT_EDGE;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

/** World-space placement of Salasasa's recorded and live combination masks, relative to each seat. */
public final class SalasasaTableLayout {
    private static final float GROUP_GAP = .014f;

    private SalasasaTableLayout() {}

    // Masks run left to right from the caller's view. A record without a prior
    // discard keeps its historical first-slot fallback.
    public static int claimedTileSlot(int actor, int source, int groupSize) {
        return claimedTileSlot(actor, source, groupSize, 4);
    }

    public static int claimedTileSlot(int actor, int source, int groupSize, int players) {
        if (source < 0) return 0;
        return switch (TableOrientation.relativeSeat(actor, source, players)) {
            case 1 -> groupSize - 1;
            case 2 -> 1;
            default -> 0;
        };
    }

    /** Move the flagged tile as a pair with its exact tile ID, including red fives. */
    public static List<Integer> orientChiMask(List<Integer> mask, int actor, int source) {
        if (mask.size() != 6 || actor < 0 || actor > 3 || source < 0 || source > 3 || source == actor)
            return mask;
        int claimed = -1;
        for (int i = 0; i < mask.size(); i += 2) {
            int flag = mask.get(i);
            if (flag == 1) {
                if (claimed >= 0) return mask;
                claimed = i;
            } else if (flag != 0) {
                return mask;
            }
        }
        int desired = 2 * claimedTileSlot(actor, source, 3);
        if (claimed < 0 || claimed == desired) return mask;
        var result = new ArrayList<>(mask);
        int tile = result.remove(claimed + 1);
        result.remove(claimed);
        result.addAll(desired, List.of(1, tile));
        return result;
    }

    public static void melds(List<TableScene.Tile> output, int seat, List<List<Integer>> melds, IntUnaryOperator face) {
        melds(output, seat, melds, face, false);
    }

    public static void melds(List<TableScene.Tile> output, int seat, List<List<Integer>> melds,
            IntUnaryOperator face, boolean ownPrivateView) {
        melds(output, seat, melds, face, ownPrivateView, false);
    }

    public static void melds(List<TableScene.Tile> output, int seat, List<List<Integer>> melds,
            IntUnaryOperator face, boolean ownPrivateView, boolean uprightMelds) {
        melds(output, seat, melds, face, ownPrivateView, uprightMelds, false);
    }

    public static void melds(List<TableScene.Tile> output, int seat, List<List<Integer>> melds,
            IntUnaryOperator face, boolean ownPrivateView, boolean uprightMelds, boolean stackAddedKan) {
        float edge = 0;
        for (int group = 0; group < melds.size(); group++) {
            List<Integer> mask = melds.get(group);
            String key = "meld-" + seat + "-" + group + "-";
            TableScene.Tile claimed = null;
            float claimedAlong = 0;
            int added = -1;
            boolean addedTransparent = false;
            int slot = 0;
            // Pack from the right before the shared seat row sets the final horizontal offset.
            for (int i = mask.size() - 2; i >= 0; i -= 2) {
                int flag = mask.get(i);
                if (flag == 3) {
                    int rawAdded = mask.get(i + 1);
                    added = WashizuTiles.baseFace(face.applyAsInt(rawAdded));
                    addedTransparent = WashizuTiles.isTransparent(rawAdded);
                    continue;
                }
                if (flag == 4) continue;
                boolean side = flag == 1 && !uprightMelds;
                float width = TileGeometry.flatWidth(side);
                float along = edge - width / 2;
                float depth = side ? TileGeometry.WIDTH : TileGeometry.HEIGHT;
                int raw = mask.get(i + 1);
                int shown = WashizuTiles.baseFace(face.applyAsInt(raw));
                boolean transparent = WashizuTiles.isTransparent(raw);
                var tile = TableLayout.tile(key + slot++, seat, shown, along,
                        FELT_EDGE - depth / 2, false, side).withTransparent(transparent);
                if (raw == 0 || flag == 2 && !transparent) {
                    output.add(tile.concealedMeld(ownPrivateView && raw > 0 ? tile.face() : 37));
                } else {
                    output.add(flag == 2 ? tile.pose(tile.x(), tile.y(), tile.z(), tile.yaw(), 90, shown) : tile);
                }
                edge -= width + TileGeometry.GAP;
                if (side) {
                    claimed = tile;
                    claimedAlong = along;
                }
            }
            if (claimed != null && added >= 0) {
                // Stack the added tile in Washizu so it uses the claimed tile's footprint.
                var extra = TableLayout.tile(key + "added", seat, added, claimedAlong,
                        FELT_EDGE - TileGeometry.WIDTH * (stackAddedKan ? .5f : 1.5f), false, true);
                if (stackAddedKan)
                    extra = extra.pose(extra.x(), claimed.y() + TileGeometry.THICKNESS + TileGeometry.GAP,
                            extra.z(), extra.yaw(), extra.pitch(), added);
                output.add(extra.withTransparent(addedTransparent));
            }
            edge -= GROUP_GAP;
        }
    }

    /** Pack flowers against the right end of the seat row, in the lanes inside the wall. */
    public static void flowers(List<TableScene.Tile> output, int seat, List<Integer> flowers, IntUnaryOperator face) {
        if (flowers.isEmpty()) return;
        // Guobiao has eight flowers. Shanghai can expose honor tiles in the same two lanes.
        int columns = flowers.size() <= 8 ? Math.min(flowers.size(), 4) : (flowers.size() + 1) / 2;
        float scale = TileGeometry.RIVER_SCALE * Math.min(1, 4f / columns);
        float y = 1.002f + TileGeometry.THICKNESS * scale / 2;
        for (int i = 0; i < flowers.size(); i++) {
            float along = -(columns - 1 - i % columns) * TileGeometry.PITCH * scale - TileGeometry.WIDTH * scale / 2;
            var tile = TableLayout.tile("flower-" + seat + "-" + i, seat, face.applyAsInt(flowers.get(i)),
                    along, flowerAway(i / columns), false, false);
            output.add(tile.pose(tile.x(), y, tile.z(), tile.yaw(), tile.pitch(), tile.face()).scaled(scale));
        }
    }

    private static float flowerAway(int row) {
        float s = TileGeometry.RIVER_SCALE;
        float outerWallClearance = TileGeometry.WALL_AWAY - TileGeometry.HEIGHT * TileGeometry.WALL_SCALE / 2
                - TileGeometry.WIDTH * s - TileGeometry.GAP * s;
        return outerWallClearance - TileGeometry.HEIGHT * s / 2
                + (row - 1) * (TileGeometry.HEIGHT + TileGeometry.GAP) * s;
    }

    public static TableScene.Tile sichuanWinTile(int seat, int index, int face, boolean selfDraw) {
        float along = .445f + (index % 4) * TileGeometry.PITCH * TileGeometry.RIVER_SCALE;
        var slot = TableLayout.tile("flower-" + seat + "-" + index, seat, face, along, flowerAway(index / 4), false, false);
        return new TableScene.Tile("sichuan-win-" + seat, seat, face, slot.x(), slot.y(), slot.z(),
                slot.yaw(), false, false, selfDraw ? 90 : -90, slot.scale());
    }
}
