package cn.satori.mahjong.protocol;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;

import org.junit.jupiter.api.*;

import java.nio.charset.StandardCharsets;
import java.util.*;

class ProtocolTest {
    private static final UUID OWNER = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID GAME = UUID.fromString("00000000-0000-4000-8000-000000000002");
    static TableWall wall() {
        var raw = projection(0).getAsJsonObject("display").getAsJsonObject("wall");
        raw.add("drawn_slots", JsonParser.parseString("[54,54,54,54]"));
        return new TableWall(raw);
    }

    static JsonObject projection(int seat) {
        var result =
                JsonParser.parseString(
                                """
{"game_id":"%s","owner_user_id":"%s","status":"playing","viewer_seat":%d,
"view_version":1,"cursor":"cursor-1","decision":null,
"rules":{"rule_mode":"riichi","n_players":4,"game_length_mode":"hanchan"},
"display":{"reaction_discard":null,"seat_names":[null,null,null,null],"decision_seat":null,"drawn_seats":[false,false,false,false]},
"public":{"oya":0,"bakaze":27,"kyoku":1,"tiles_left":70,"honba":0,"kyotaku":0,
"scores":[25000,25000,25000,25000],"riichi_accepted":[false,false,false,false],
"hand_counts":[13,13,13,13],"revealed_hands":[null,null,null,null],
"discards":[[],[],[],[]],"melds":[[],[],[],[]],"dora_indicators":[4]},
"private":{"hand":[{"slot_id":"h-1","tile":"5mr","tile_id":34}]}}
"""
                                        .formatted(GAME, OWNER, seat))
                        .getAsJsonObject();
        try (var input = ProtocolTest.class.getResourceAsStream("/cloud-view.json")) {
            var fixture =
                    JsonParser.parseReader(
                                    new java.io.InputStreamReader(input, StandardCharsets.UTF_8))
                            .getAsJsonObject();
            result.getAsJsonObject("display")
                    .add("wall", fixture.getAsJsonObject("display").get("wall").deepCopy());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        if (seat < 4) result.getAsJsonObject("display").add("standing_hint", JsonNull.INSTANCE);
        return result;
    }

    @Test
    void everyViewerOnlyGetsTheirOwnConcealedFacesIndependentOfCoordinates() {
        for (int viewer = 0; viewer < 4; viewer++) {
            JsonObject raw = projection(viewer);
            BoardFixture view = new BoardFixture(raw, GAME, viewer);
            raw.getAsJsonObject("private")
                    .getAsJsonArray("hand")
                    .get(0)
                    .getAsJsonObject()
                    .addProperty("tile_id", 9);
            assertEquals(List.of(34), view.hand(viewer)); // No mutable JSON aliases.
            for (int other = 0; other < 4; other++)
                if (other != viewer) assertEquals(Collections.nCopies(13, 37), view.hand(other));
            for (TableScene.Tile tile : TableScene.layout(view))
                if (tile.key().startsWith("hand") && tile.seat() != viewer)
                    assertEquals(37, tile.face());
            assertThrows(
                    IllegalArgumentException.class, () -> new BoardFixture(projection(0), GAME, 1));
        }
    }

    @Test
    void onlyExplicitRevelationShowsOtherHands() {
        JsonObject raw = projection(0);
        raw.getAsJsonObject("public")
                .getAsJsonArray("revealed_hands")
                .set(2, JsonParser.parseString("[1,2,3]"));
        BoardFixture view = new BoardFixture(raw, GAME, 0);
        assertEquals(List.of(1, 2, 3), view.hand(2));
        assertEquals(Collections.nCopies(13, 37), view.hand(1));
    }

    @Test
    void animationConvergesExactlyToLatestProjection() {
        TableScene scene = new TableScene();
        BoardFixture view = new BoardFixture(projection(0), GAME, 0);
        scene.update(view, true, 1_000_000_000L);
        assertEquals(TableScene.layout(view), scene.sample(1_400_000_000L));
        for (TableScene.Tile tile : scene.sample(1_100_000_000L))
            if (tile.key().startsWith("hand") && tile.seat() != 0) assertEquals(37, tile.face());
    }

    @Test
    void calledTileAndAddedKanUseSameSidewaysStackGeometry() {
        JsonObject raw = projection(0);
        raw.getAsJsonObject("public")
                .getAsJsonArray("melds")
                .get(0)
                .getAsJsonArray()
                .add(
                        JsonParser.parseString(
                                "{\"type\":\"kakan\",\"tiles\":[4,4,34,4],\"called_tile\":34,\"target\":3}"));
        List<TableScene.Tile> tiles = TableScene.layout(new BoardFixture(raw, GAME, 0));
        TableScene.Tile called =
                tiles.stream().filter(t -> t.key().equals("meld-0-0-2")).findFirst().orElseThrow();
        TableScene.Tile added =
                tiles.stream().filter(t -> t.key().equals("meld-0-0-3")).findFirst().orElseThrow();
        assertTrue(called.sideways());
        assertTrue(added.sideways());
        assertEquals(called.x(), added.x());
        assertEquals(called.z(), added.z());
        assertEquals(TileGeometry.THICKNESS, added.y() - called.y(), .0001f);
        assertEquals(34, called.face());
        assertEquals(4, added.face());
    }

}
