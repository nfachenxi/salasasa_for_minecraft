package cn.satori.mahjong.protocol;

import java.util.List;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Shared visual rules for Washizu transparent tiles: which tiles use the ice-blue glass pass,
 * the embedded face quad geometry (including its back-view UV correction), and the glass colours.
 */
public final class TileGlass {
    /**
     * Translucent ice-blue glass shell. Alphas 0.50 / 0.60 / 0.75 separate the transparent
     * glass tile from the fully opaque ivory solid tile while keeping faces readable.
     */
    public static final int FRONT_COLOR = 0x80A8DCF5;
    public static final int BACK_COLOR = 0x9987CDEB;
    public static final int EDGE_COLOR = 0xBFB4E4FA;

    /** Embedded face alpha: 0.66 keeps the face readable while showing the glass backing. */
    public static final float INNER_ALPHA = .66f;
    public static final int INNER_ALPHA_BYTE = Math.round(INNER_ALPHA * 255f);

    /** Only real tile faces (0..36) are glass; the 37 back/mask placeholder stays opaque. */
    public static final int LAST_GLASS_FACE = 36;

    /** Inset embedded face relative to the full rounded tile. */
    public static final float INNER_SCALE = 0.84f;
    // RoundedTileMesh face 4 spans local x ±0.47071066 and y ±0.64071065 in width units.
    public static final float INNER_HALF_WIDTH = 0.47071066f * TileGeometry.WIDTH * INNER_SCALE;
    public static final float INNER_HALF_HEIGHT = 0.64071065f * TileGeometry.WIDTH * INNER_SCALE;
    /** Front/back embedded quads sit a hair apart so depth testing picks the camera-facing card. */
    public static final float INNER_Z = TileGeometry.THICKNESS * 0.04f;

    public record Vertex(float x, float y, float z, float u, float v,
                         float nx, float ny, float nz) {}

    private static final List<Vertex> INNER_QUADS = buildInnerQuads();

    private TileGlass() {}

    public static boolean isGlass(TableScene.Tile tile) {
        if (tile == null || !tile.transparent()) return false;
        int face = WashizuTiles.baseFace(tile.face());
        return face >= 0 && face <= LAST_GLASS_FACE;
    }

    /** Horizontal UV for the embedded face; viewed from the back the texture must not mirror. */
    public static float faceU(boolean viewedFromBack, float u) {
        return viewedFromBack ? 1f - u : u;
    }

    /**
     * True when the camera sits behind the tile's front (+Z) face and therefore looks through
     * the back shell at the embedded face.
     */
    public static boolean viewedFromBack(TableScene.Tile tile, Vector3f cameraRelativeToTable) {
        Matrix4f localToTable = TileGeometry.localTransform(tile);
        Vector3f localCamera = localToTable.invert().transformPosition(new Vector3f(cameraRelativeToTable));
        return localCamera.z < 0f;
    }

    public static int shellSide(boolean viewedFromBack, boolean near) {
        return near == viewedFromBack ? 5 : 4;
    }

    public static int shellColor(int side) {
        return side == 4 ? FRONT_COLOR : side == 5 ? BACK_COLOR : EDGE_COLOR;
    }

    /** Apply the translucent embedded-face alpha to a presentation style tint. */
    public static int innerColor(int tint) {
        return (tint & 0x00FFFFFF) | (INNER_ALPHA_BYTE << 24);
    }

    /** GUI tile lookup strips the transparency flag so flagged codes never index past the face atlas. */
    public static int guiFace(int tile) {
        return WashizuTiles.baseFace(tile);
    }

    public static boolean isTransparentGui(int tile) {
        return WashizuTiles.isTransparent(tile);
    }

    /**
     * Four front vertices (normal +Z) followed by four back vertices (normal -Z, horizontally
     * flipped UVs so the face reads upright when seen through the back shell). UV v=0 is the
     * texture top, matching RoundedTileMesh face 4.
     */
    public static List<Vertex> innerFaceQuads() {
        return INNER_QUADS;
    }

    public static List<Vertex> innerFaceQuads(boolean viewedFromBack) {
        return viewedFromBack ? INNER_QUADS.subList(4, 8) : INNER_QUADS.subList(0, 4);
    }

    private static List<Vertex> buildInnerQuads() {
        float w = INNER_HALF_WIDTH, h = INNER_HALF_HEIGHT, z = INNER_Z;
        return List.of(
                // Front: faces +Z, u increases toward local +X (screen right from the front).
                new Vertex(-w, -h, z, 0f, 1f, 0f, 0f, 1f),
                new Vertex(w, -h, z, 1f, 1f, 0f, 0f, 1f),
                new Vertex(w, h, z, 1f, 0f, 0f, 0f, 1f),
                new Vertex(-w, h, z, 0f, 0f, 0f, 0f, 1f),
                // Back: faces -Z. From behind, screen-left is local +X, so u=0 starts at +X.
                new Vertex(w, -h, -z, faceU(true, 1f), 1f, 0f, 0f, -1f),
                new Vertex(-w, -h, -z, faceU(true, 0f), 1f, 0f, 0f, -1f),
                new Vertex(-w, h, -z, faceU(true, 0f), 0f, 0f, 0f, -1f),
                new Vertex(w, h, -z, faceU(true, 1f), 0f, 0f, 0f, -1f));
    }
}
