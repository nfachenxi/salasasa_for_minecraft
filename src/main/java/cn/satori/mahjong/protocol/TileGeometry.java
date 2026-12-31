package cn.satori.mahjong.protocol;

import org.joml.Matrix4f;

/** Physical tile bounds in block units, shared by layout and the native model. */
public final class TileGeometry {
    public static final float WIDTH = 1.82f / 16;
    public static final float HEIGHT = WIDTH * 1.34f;
    // Match Unity Salasasa 3DCardNew thickness ratio (0.65 vs width) instead of bloated 0.83
    public static final float THICKNESS = WIDTH * .65f;
    public static final float GAP = .0015f;
    public static final float PITCH = WIDTH + GAP;
    public static final int RIVER_COLUMNS = 6;
    public static final int RIVER_ROWS = 4;
    public static final float RIVER_SCALE = .82f;
    public static final float WALL_SCALE = .92f;
    // A lateral tilt foreshortens the spacing between projection slots in their own plane.
    public static final float GLASSMAP_SCALE = .93f;
    public static final float GLASSMAP_TILT = 20f;
    public static final float DARK_PROJECTION_THICKNESS = .55f;
    public static final float WALL_AWAY = 1.025f;
    public static final float HAND_PITCH = WIDTH * ReferenceHandProjection.step();
    // MahjongBoard3D aligns six normal discards with each edge of the center panel.
    public static final float CENTER_HALF =
            (RIVER_COLUMNS * WIDTH + (RIVER_COLUMNS - 1) * GAP) * RIVER_SCALE / 2;

    private TileGeometry() {}

    /** Hidden faces (-1) still have a physical body. Only -2 denotes a riichi stick. */
    public static boolean isTileBody(TableScene.Tile tile) {
        return tile.face() != -2;
    }

    /** Tile local coordinates to world coordinates relative to the center block. */
    public static Matrix4f transform(TableScene.Tile tile, float tableDegrees) {
        return new Matrix4f()
                .translate(.5f, 0, .5f)
                .rotateY((float) Math.toRadians(tableDegrees))
                .mul(localTransform(tile));
    }

    public static Matrix4f localTransform(TableScene.Tile tile) {
        var transform = (tile.viewTransform() == null ? new Matrix4f() : tile.viewTransform().matrix())
                .translate(tile.x(), tile.y(), tile.z());
        if (tile.tiltTowardSeat() >= 0) {
            // Table-space axis = up × direction to the viewing seat. Apply before the printed face's yaw.
            double heading = Math.toRadians(tile.tiltTowardSeat() * 90);
            transform.rotate((float) Math.toRadians(GLASSMAP_TILT),
                    (float) Math.cos(heading), 0, -(float) Math.sin(heading));
        }
        return transform
                .rotateY((float) Math.toRadians(tile.yaw()))
                .rotateX((float) Math.toRadians(tile.pitch()))
                .rotateZ((float) Math.toRadians(tile.roll()))
                .scale(tile.scale(), tile.scale(),
                        tile.scale() * (isDarkProjection(tile) ? DARK_PROJECTION_THICKNESS : 1));
    }

    public static boolean isProjection(TableScene.Tile tile) {
        return tile.key().startsWith("glassmap-");
    }

    public static boolean isDarkProjection(TableScene.Tile tile) {
        return isProjection(tile) && tile.face() == -1;
    }

    public static float flatWidth(boolean sideways) {
        return sideways ? HEIGHT : WIDTH;
    }

    public static float scale(String key) {
        if (key.startsWith("river-") || key.startsWith("world-river-") || key.startsWith("flower-"))
            return RIVER_SCALE;
        if (key.startsWith("wall-")) return WALL_SCALE;
        if (key.startsWith("glassmap-")) return GLASSMAP_SCALE;
        return 1;
    }
}
