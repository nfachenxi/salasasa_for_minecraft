package cn.satori.mahjong.protocol;

import java.util.List;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Shared visual rules for Washizu transparent tiles: which tiles use the ice-blue glass pass,
 * the embedded face quad geometry (including its back-view UV correction), and the glass colours.
 */
public final class TileGlass {
    /** Opaque, depth-writing print inside the translucent shell. */
    public static final float INNER_ALPHA = 1.0f;
    public static final int INNER_ALPHA_BYTE = Math.round(INNER_ALPHA * 255f);

    /** Only real tile faces (0..36) are glass; the 37 back/mask placeholder stays opaque. */
    public static final int LAST_GLASS_FACE = 36;

    /** Inset embedded face relative to the full rounded tile. */
    public static final float INNER_SCALE = 0.95f;
    // RoundedTileMesh face 4 spans local x ±0.47071066 and y ±0.64071065 in width units.
    public static final float INNER_HALF_WIDTH = 0.47071066f * TileGeometry.WIDTH * INNER_SCALE;
    public static final float INNER_HALF_HEIGHT = 0.64071065f * TileGeometry.WIDTH * INNER_SCALE;
    /** The embedded print sits close to the viewer-facing surface, inside the glass. */
    public static final float INNER_Z = TileGeometry.THICKNESS * 0.30f;

    public record Vertex(float x, float y, float z, float u, float v,
                         float nx, float ny, float nz) {}

    private static final List<Vertex> INNER_QUADS = buildInnerQuads();
    private static final List<Vertex> FRONT_INNER = INNER_QUADS.subList(0, 4);
    private static final List<Vertex> BACK_INNER = INNER_QUADS.subList(4, 8);
    private static final List<Integer> SHELL_ORDER = List.of(4, 0, 1, 2, 3, 5, 4);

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

    /** A single mesh order works for both camera orientations by skipping unused print faces. */
    public static List<Integer> shellOrder() {
        return SHELL_ORDER;
    }

    public static boolean shellSlotVisible(int slot, boolean viewedFromBack) {
        return switch (slot) {
            case 0, 5 -> viewedFromBack;
            case 6 -> !viewedFromBack;
            default -> true;
        };
    }

    /** Schlick-style edge response with a broader, dimmer reflection on rough surfaces. */
    public static int shellColor(int side, float normalDotView, float roughness, float coating) {
        return shellColor(side, normalDotView, roughness, coating, 0);
    }

    public static int shellColor(int side, float normalDotView, float roughness, float coating, float highlight) {
        float grazing = 1f - Math.clamp(Math.abs(normalDotView), 0f, 1f);
        float gloss = 1f - Math.clamp(roughness, 0f, 1f);
        float fresnel = grazing * grazing;
        float reflection = Math.clamp(coating * (fresnel * (.55f + .45f * gloss)
                + .12f * (1f - gloss) * grazing + highlight * (.12f + .36f * fresnel)), 0, 1);
        float alpha = switch (side) {
            case 4, 5 -> .16f + .02f * reflection;
            default -> .45f + .13f * reflection;
        };
        float ice = side < 4 ? .50f + .50f * reflection : reflection;
        int red = Math.round(194 + 49 * ice);
        int green = Math.round(225 + 23 * ice);
        return Math.round(alpha * 255) << 24 | red << 16 | green << 8 | 0xFF;
    }

    public static final int DARK_PROJECTION_SIDE_TINT = 0xFF2D3C4B;

    public static int innerLitColor(int tint, boolean projection, float facing, float ambient, float direct) {
        // Add diffuse fill to the print before sRGB conversion, preserving the ink texture and alpha.
        return TileLighting.resinTint(innerColor(tint), 1f, facing, ambient, direct, projection ? .075f : 0f);
    }

    /** Retain selection cues while keeping the white paper and ink legible from either side. */
    public static int innerColor(int tint) {
        int r = 215 + (tint >> 16 & 255) * 40 / 255;
        int g = 215 + (tint >> 8 & 255) * 40 / 255;
        int b = 215 + (tint & 255) * 40 / 255;
        return INNER_ALPHA_BYTE << 24 | r << 16 | g << 8 | b;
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
        return viewedFromBack ? BACK_INNER : FRONT_INNER;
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
