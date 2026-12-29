package cn.satori.mahjong.protocol;

import cn.satori.mahjong.protocol.TableScene.Tile;

/** Presentation only. The end tile keeps its wall slot until a replacement is actually drawn. */
public final class Rinshan {
    public static final float START = TableDice.SINGLE_DEAL_START + 1.45f;
    public static final float DURATION = .25f;
    public static final long CONTACT_NS = Math.round((double) (START + DURATION) * 1_000_000_000);

    private Rinshan() {}

    public static Tile tile(int slot, float progress) {
        return tile(TableLayout.wall(slot, 0), progress);
    }

    /** Washizu hole-wall replacement origin; no wall slot exists, so the tile rises from the hole. */
    public static Tile holeOrigin(String key, int seat, int face) {
        return TableLayout.holeTile(key, seat, face, 0f);
    }

    public static Tile hole(int seat, float progress) {
        return holeOrigin("hole-rinshan-" + seat, seat, -1);
    }

    static Tile tile(Tile top, float progress) {
        if (progress <= 0) return top;
        // Slide clear of the lower tile before descending, including at a corner break.
        float slide = TableTransition.ease(progress / .56f);
        float drop = TableTransition.ease((progress - .56f) / .44f);
        float step = TileGeometry.PITCH * TileGeometry.WALL_SCALE * slide;
        double yaw = Math.toRadians(top.yaw());
        return top.pose(top.x() - step * (float) Math.cos(yaw),
                top.y() - (TileGeometry.THICKNESS + TileGeometry.GAP) * TileGeometry.WALL_SCALE * drop,
                top.z() + step * (float) Math.sin(yaw), top.yaw(), top.pitch(), top.face());
    }

    public static Tile opening(Tile target, int slot, float progress) {
        return opening(target, slot, progress, null);
    }

    static Tile opening(Tile target, int slot, float progress, TableWall wall) {
        if (progress >= 1) return target;
        int size = wall == null ? 136 : wall.wallSize;
        if (target.key().equals("wall-" + slot)) return wall == null ? tile(slot, progress) : tile(wall.openingTile(slot, 0), progress);
        if (target.face() < 0 || !target.key().equals("wall-" + ((slot + 4) % size))) return target;
        float turn = TableTransition.ease(progress);
        float lift = (float) Math.sin(turn * Math.PI) * TileGeometry.HEIGHT * target.scale() * .48f;
        return target.pose(target.x(), target.y() + lift, target.z(), target.yaw(),
                90 - turn * 180, turn < .5f ? -1 : target.face());
    }
}
