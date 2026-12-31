package cn.satori.mahjong.protocol;

import cn.salasasa.platform.LobbyRules;
import cn.satori.mahjong.protocol.TableScene.Tile;

import com.google.gson.*;

import java.util.*;

/** Geometry derived only from the current authorized projection. */
public final class TableLayout {
    static final float HAND_LEFT = -1.12f;
    static final float HAND_AWAY =
            1.342f - Math.max(.015f + TileGeometry.HEIGHT / 2, .055f + TileGeometry.THICKNESS / 2);
    private static final float MELD_RIGHT = 1.22f;
    private static final float RIVER_LEFT = -TileGeometry.CENTER_HALF;
    private static final float RIVER_AWAY =
            TileGeometry.CENTER_HALF + .045f + TileGeometry.HEIGHT * TileGeometry.RIVER_SCALE / 2;

    /** Washizu center draw-hole geometry shared by the table model, layout and transitions. */
    public static final float HOLE_HALF = .11f;
    public static final float HOLE_RIM = .010f;
    public static final float HOLE_FLOOR_Y = .908f;
    public static final float HOLE_LIP_Y = 1.014f;
    public static final float HOLE_SURFACE_Y = 1.012f;
    public static final float HOLE_TILE_SCALE = .82f;
    private static final float GLASSMAP_AWAY = HAND_AWAY - TileGeometry.THICKNESS / 2
            - .007f - TileGeometry.HEIGHT * TileGeometry.GLASSMAP_SCALE / 2;
    /** The dora rack sits on the felt between the compact score ring and the first river row. */
    public static final float DORA_RACK_AWAY = .272f;
    public static final float DORA_RACK_SCALE = .62f;

    private TableLayout() {}

    /** A seat-specific board snapshot for layout and animation. */
    public interface View {
        UUID gameId();
        long version();
        int viewerSeat();
        String ruleMode();
        String status();
        JsonObject publicData();
        List<Integer> hand(int seat);
        OptionalInt winningTile(int seat);
        boolean tableObserver();
        boolean revealed(int seat);
        boolean hasDrawn(int seat);
        int drawnFace(int seat);
        int voidSuit(int seat);
        int decisionSeat();
        String reactionDiscard();
        TableWall wall();
    }

    public static int handOrder(int id) {
        return switch (id) {
            case 34 -> 4 * 2 + 1;
            case 35 -> 13 * 2 + 1;
            case 36 -> 22 * 2 + 1;
            default -> id * 2;
        };
    }

    public static String tileName(int id) {
        if (id >= 0 && id < 27) return (id % 9 + 1) + new String[] {"m", "p", "s"}[id / 9];
        return switch (id) {
            case 27 -> "E";
            case 28 -> "S";
            case 29 -> "W";
            case 30 -> "N";
            case 31 -> "P";
            case 32 -> "F";
            case 33 -> "C";
            case 34 -> "5mr";
            case 35 -> "5pr";
            case 36 -> "5sr";
            default -> "?";
        };
    }

    static int tileId(String name) {
        for (int id = 0; id <= 37; id++) if (tileName(id).equals(name)) return id;
        throw new IllegalArgumentException("invalid_action_tile");
    }

    public static List<Tile> layout(View view) {
        List<Tile> tiles = new ArrayList<>();
        JsonObject p = view.publicData();
        boolean washizu = washizu(p);
        boolean hole = washizu || (view.wall() != null && view.wall().hole);
        int viewer = view.viewerSeat();
        boolean deskProjection = publicGlassProjection(p) && "playing".equals(view.status());
        for (int seat = 0; seat < 4; seat++) {
            List<Integer> hand = new ArrayList<>(view.hand(seat));
            var winning = view.winningTile(seat);
            if (winning.isPresent()) {
                int hiddenOrFace =
                        view.tableObserver() || seat == view.viewerSeat() || view.revealed(seat)
                                ? winning.getAsInt()
                                : 37;
                if (!hand.remove((Integer) hiddenOrFace))
                    throw new IllegalArgumentException("winning_tile_missing_from_hand");
            }
            boolean drawn = view.hasDrawn(seat);
            int drawnFace = drawn ? view.drawnFace(seat) : -1;
            if (drawn && !hand.remove((Integer) drawnFace))
                throw new IllegalArgumentException("drawn_tile_missing_from_hand");
            int voidSuit = view.voidSuit(seat);
            if (!washizu || seat == view.viewerSeat()) hand.sort(Comparator.comparingInt(TableLayout::handOrder));
            float scale = 1;
            Map<Integer, Integer> occurrences = new HashMap<>();
            List<HandFace> handDisplay = new ArrayList<>();
            for (int face : hand)
                handDisplay.add(
                        new HandFace(
                                "hand-"
                                        + seat
                                        + "-"
                                        + face
                                        + "-"
                                        + occurrences.merge(face, 1, Integer::sum),
                                face,
                                false));
            // Sort presentation only; keys continue identifying the original physical copies.
            if (voidSuit >= 0)
                handDisplay.sort(
                        Comparator.comparingInt(
                                tile -> tile.face < 27 && tile.face / 9 == voidSuit ? 1 : 0));
            if (drawn) handDisplay.add(new HandFace("hand-" + seat + "-drawn", drawnFace, true));
            boolean project = deskProjection && seat != viewer;
            for (int i = 0; i < handDisplay.size(); i++) {
                HandFace tile = handDisplay.get(i);
                int shownFace = WashizuTiles.baseFace(tile.face);
                tiles.add(
                        handTile(
                                        tile.key,
                                        seat,
                                        shownFace,
                                        i,
                                        scale,
                                        tile.drawn,
                                        view.tableObserver() || view.revealed(seat))
                                .withTransparent(WashizuTiles.isTransparent(tile.face)));
                if (project) tiles.add(glassMapTile(seat, viewer, tile.face, i, tile.drawn));
            }
            if (winning.isPresent()) {
                int winningFace = WashizuTiles.baseFace(winning.getAsInt());
                tiles.add(
                        handTile(
                                        "win-" + seat,
                                        seat,
                                        winningFace,
                                        hand.size(),
                                        scale,
                                        true,
                                        true)
                                .withTransparent(WashizuTiles.isTransparent(winning.getAsInt())));
            }
            if (p.has("discards")) {
                JsonArray river = p.getAsJsonArray("discards").get(seat).getAsJsonArray();
                int visible = 0, row = 0;
                float edge = RIVER_LEFT;
                for (int i = 0; i < river.size(); i++) {
                    JsonObject d = river.get(i).getAsJsonObject();
                    if (d.has("was_called") && d.get("was_called").getAsBoolean()) continue;
                    int nextRow =
                            Math.min(
                                    visible / TileGeometry.RIVER_COLUMNS,
                                    TileGeometry.RIVER_ROWS - 1);
                    if (nextRow != row) {
                        row = nextRow;
                        edge = RIVER_LEFT;
                    }
                    boolean sideways =
                            d.has("is_riichi_marker") && d.get("is_riichi_marker").getAsBoolean();
                    float width = TileGeometry.flatWidth(sideways) * TileGeometry.RIVER_SCALE;
                    int riverTile = d.get("tile").getAsInt();
                    tiles.add(
                            tile(
                                            "river-" + seat + "-" + i,
                                            seat,
                                            WashizuTiles.baseFace(riverTile),
                                            edge + width / 2,
                                            RIVER_AWAY
                                                    + row
                                                            * (TileGeometry.HEIGHT + TileGeometry.GAP)
                                                            * TileGeometry.RIVER_SCALE,
                                            false,
                                            sideways)
                                    .withTransparent(WashizuTiles.isTransparent(riverTile)));
                    edge += width + TileGeometry.GAP * TileGeometry.RIVER_SCALE;
                    visible++;
                }
            }
            if (p.has("melds")) {
                JsonArray melds = p.getAsJsonArray("melds").get(seat).getAsJsonArray();
                float edge = MELD_RIGHT;
                for (int m = 0; m < melds.size(); m++) {
                    JsonObject meld = melds.get(m).getAsJsonObject();
                    JsonArray faces = meld.getAsJsonArray("tiles");
                    boolean addedKan = meld.get("type").getAsString().equals("kakan");
                    boolean closedKan = meld.get("type").getAsString().equals("ankan");
                    int baseCount = addedKan ? 3 : faces.size();
                    boolean called = meld.has("target") && !meld.get("target").isJsonNull();
                    int direction =
                            called ? Math.floorMod(meld.get("target").getAsInt() - seat, 4) : 0;
                    // Groups are packed from right to left. Upstream (seat - 1) is on the left.
                    int calledPosition = direction == 3 ? baseCount - 1 : direction == 2 ? 1 : 0;
                    int consumed = 0;
                    for (int display = 0; display < baseCount; display++) {
                        boolean sideways = called && display == calledPosition;
                        float width = TileGeometry.flatWidth(sideways);
                        // Closed kan faces arrive left to right; packing walks right to left.
                        int original =
                                closedKan
                                        ? baseCount - 1 - display
                                        : sideways ? baseCount - 1 : consumed++;
                        int rawMeldTile = faces.get(original).getAsInt();
                        Tile base =
                                tile(
                                                "meld-" + seat + "-" + m + "-" + original,
                                                seat,
                                                WashizuTiles.baseFace(rawMeldTile),
                                                edge - width / 2,
                                                HAND_AWAY,
                                                false,
                                                sideways)
                                        .withTransparent(WashizuTiles.isTransparent(rawMeldTile));
                        if (closedKan && (original == 0 || original == 3))
                            base = base.pose(base.x(), base.y(), base.z(), base.yaw(), 90, 37);
                        tiles.add(base);
                        if (addedKan && sideways) {
                            int rawAdded = faces.get(3).getAsInt();
                            tiles.add(
                                    new Tile(
                                                    "meld-" + seat + "-" + m + "-3",
                                                    seat,
                                                    WashizuTiles.baseFace(rawAdded),
                                                    base.x(),
                                                    base.y() + TileGeometry.THICKNESS,
                                                    base.z(),
                                                    base.yaw(),
                                                    false,
                                                    true,
                                                    base.pitch())
                                            .withTransparent(WashizuTiles.isTransparent(rawAdded)));
                        }
                        edge -= width;
                    }
                    edge -= TileGeometry.GAP * 5;
                }
            }
        }
        if (!Set.of("waiting_players", "ready", "cancelled").contains(view.status())) {
            if (hole) {
                int index = 0;
                for (var indicator : view.wall().indicators)
                    tiles.add(
                            doraRackTile(
                                    "wall-" + indicator.slot(),
                                    WashizuTiles.baseFace(indicator.face()),
                                    WashizuTiles.isTransparent(indicator.face()),
                                    index++, view.wall().indicators.size(), view.viewerSeat()));
            } else {
                for (int i : view.wall().visibleSlots) {
                    Tile wall = view.wall().tile(i);
                    for (var indicator : view.wall().indicators)
                        if (i == indicator.slot())
                            wall =
                                    wall.pose(
                                                    wall.x(),
                                                    wall.y(),
                                                    wall.z(),
                                                    wall.yaw(),
                                                    -90,
                                                    indicator.face())
                                            .withTransparent(WashizuTiles.isTransparent(indicator.face()));
                    tiles.add(wall);
                }
            }
        }
        if (p.has("riichi_accepted"))
            for (int seat = 0; seat < 4; seat++) {
                if (p.getAsJsonArray("riichi_accepted").get(seat).getAsBoolean())
                    tiles.add(riichiStick("stick-" + seat, seat, hole));
            }
        return List.copyOf(tiles);
    }

    private record HandFace(String key, int face, boolean drawn) {}

    private static boolean washizu(JsonObject p) {
        if (p.has("washizu_layouts")
                && !p.get("washizu_layouts").isJsonNull()
                && p.get("washizu_layouts").getAsBoolean()) return true;
        return p.has("sub_rule")
                && !p.get("sub_rule").isJsonNull()
                && "riichi/washizu".equals(p.get("sub_rule").getAsString());
    }

    public static boolean washizuDeskProjection(JsonObject p) {
        var value = p.get(LobbyRules.WASHIZU_DESK_PROJECTION);
        return washizu(p) && (value == null || !value.isJsonPrimitive()
                || !value.getAsJsonPrimitive().isBoolean() || value.getAsBoolean());
    }

    public static final String GLASS_PROJECTION_STATE = "washizu_projection_state";
    public static final String GLASS_PROJECTION_UPDATE = "gamestate/local_washizu_projection";

    public static boolean publicGlassProjection(JsonObject p) {
        return washizuDeskProjection(p) && glassProjectionPlaying(p);
    }

    /** Legacy snapshots omit the state. */
    public static boolean glassProjectionPlaying(JsonObject p) {
        var state = p.get(GLASS_PROJECTION_STATE);
        return state == null || state.isJsonPrimitive() && "playing".equals(state.getAsString());
    }

    /** One copy per displayed hand slot. An opaque code can only become a face-down blank. */
    public static Tile glassMapTile(int seat, int viewer, int raw, int slot, boolean drawn) {
        int face = WashizuTiles.isTransparent(raw) ? TableWall.face(raw) : -1;
        boolean transparent = face >= 0 && face <= TileGlass.LAST_GLASS_FACE;
        if (!transparent) face = -1;
        float scale = TileGeometry.GLASSMAP_SCALE;
        Tile tile = tile("glassmap-" + seat + "-" + slot, seat, face,
                handAlong(slot, 1, drawn), GLASSMAP_AWAY, false, false);
        float y = 1.003f + TileGeometry.THICKNESS * scale / 2;
        // The local +Z printed face points up at -90; the local -Z tile back points up at +90.
        return tile.pose(tile.x(), y, tile.z(), glassMapYaw(seat, viewer), transparent ? -90 : 90, face)
                .withTransparent(transparent);
    }

    public static float glassMapYaw(int seat, int viewer) {
        return (viewer >= 0 && viewer < 4 && Math.floorMod(seat - viewer, 4) == 2 ? viewer : seat) * 90f;
    }

    /** Revealed dora indicator resting face-up on the table dora rack (hole wall mode). */
    public static Tile doraRackTile(String key, int face, boolean transparent, int index, int count, int viewer) {
        float step = TileGeometry.WIDTH * DORA_RACK_SCALE + TileGeometry.GAP;
        float along = (index - (count - 1) * .5f) * step;
        int heading = viewer >= 0 && viewer < 4 ? viewer : 0;
        Tile base = tile(key, heading, face, along, DORA_RACK_AWAY, false, false);
        float y = 1.003f + TileGeometry.THICKNESS * DORA_RACK_SCALE / 2;
        return base.pose(base.x(), y, base.z(), base.yaw(), -90, face)
                .scaled(DORA_RACK_SCALE)
                .withTransparent(transparent && face >= 0 && face <= TileGlass.LAST_GLASS_FACE);
    }

    public static Tile holeTile(String key, int seat, int face, float lift) {
        return new Tile(
                key,
                seat,
                face,
                0f,
                HOLE_SURFACE_Y + lift,
                0f,
                seat * 90f,
                false,
                false,
                90,
                HOLE_TILE_SCALE);
    }

    public static Tile holeTile(String key, int seat, float lift) {
        return holeTile(key, seat, -1, lift);
    }

    public static Tile handTile(
            String key, int seat, int face, int index, float scale, boolean drawn, boolean faceUp) {
        float pitch = faceUp ? -90 : 0;
        Tile tile = tile(key, seat, face, handAlong(index, scale, drawn), HAND_AWAY, true, false);
        float rad = (float) Math.toRadians(pitch);
        float halfHeight =
                scale
                        * (TileGeometry.HEIGHT * (float) Math.cos(rad)
                                + TileGeometry.THICKNESS * Math.abs((float) Math.sin(rad)))
                        / 2;
        return tile.pose(tile.x(), 1.003f + halfHeight, tile.z(), tile.yaw(), pitch, face)
                .scaled(scale);
    }

    private static float handAlong(int slot, float scale, boolean drawn) {
        return HAND_LEFT + (TileGeometry.WIDTH / 2 + slot * TileGeometry.HAND_PITCH
                + (drawn ? TileGeometry.WIDTH * .4f : 0)) * scale;
    }

    public static Tile wall(int i, float lift) {
        return wall(i, lift, false);
    }

    static Tile wall(int i, float lift, boolean shortWall) {
        return wall(i, i, lift, shortWall);
    }

    static Tile wall(int slot, int i, float lift, boolean shortWall) {
        // A 108-tile wall alternates 14 and 13 two-tile stacks.
        int half = shortWall ? 54 : 68;
        int firstSide = shortWall ? 28 : 34;
        int withinHalf = i % half;
        boolean second = withinHalf >= firstSide;
        int seat = 2 * (i / half) + (second ? 1 : 0);
        int pair = (withinHalf - (second ? firstSide : 0)) / 2;
        int stacks = (second ? half - firstSide : firstSide) / 2;
        Tile tile =
                tile(
                        "wall-" + slot,
                        seat,
                        -1,
                        (pair - (stacks - 1) * .5f) * TileGeometry.PITCH * TileGeometry.WALL_SCALE,
                        TileGeometry.WALL_AWAY,
                        false,
                        false);
        return tile.pose(
                tile.x(),
                tile.y()
                        + (i % 2 == 0
                                ? (TileGeometry.THICKNESS + TileGeometry.GAP)
                                        * TileGeometry.WALL_SCALE
                                : 0)
                        + lift,
                tile.z(),
                tile.yaw(),
                90,
                -1);
    }

    public static Tile riichiStick(String key, int seat) {
        return riichiStick(key, seat, false);
    }

    public static Tile riichiStick(String key, int seat, boolean hole) {
        // Leave room for the score glyphs while keeping the stick inside the panel.
        float belowScore = hole ? TableCenter.HOLE_STICK_RADIUS : TableCenter.SCORE_RADIUS + 41 * TableCenter.UNIT;
        var tile = tile(key, seat, -2, 0, belowScore, false, false);
        // Rest the ivory body's bottom on the score surface.
        float height = TableCenter.RIICHI_STICK_BASE_Y + TableCenter.RIICHI_STICK_HALF_MODEL_HEIGHT / 16;
        return tile.pose(tile.x(), height, tile.z(), tile.yaw(), 0, -2);
    }

    public static Tile tile(
            String key,
            int seat,
            int face,
            float along,
            float away,
            boolean standing,
            boolean sideways) {
        float angle = -seat * (float) Math.PI / 2,
                cos = (float) Math.cos(angle),
                sin = (float) Math.sin(angle);
        return new Tile(
                key,
                seat,
                face,
                along * cos - away * sin,
                standing ? 1.081f : 1.002f + TileGeometry.THICKNESS * TileGeometry.scale(key) / 2,
                along * sin + away * cos,
                seat * 90f,
                standing,
                sideways);
    }

    public static Tile rotateSeat(Tile tile, int displayedSeat) {
        int shift = Math.floorMod(displayedSeat - tile.seat(), 4);
        return switch (shift) {
            case 1 -> tile.pose(tile.z(), tile.y(), -tile.x(), tile.yaw() + 90, tile.pitch(), tile.face());
            case 2 -> tile.pose(-tile.x(), tile.y(), -tile.z(), tile.yaw() + 180, tile.pitch(), tile.face());
            case 3 -> tile.pose(-tile.z(), tile.y(), tile.x(), tile.yaw() + 270, tile.pitch(), tile.face());
            default -> tile;
        };
    }
}
