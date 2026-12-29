package cn.satori.mahjong.protocol;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;

import org.junit.jupiter.api.Test;

import java.util.*;

class TableContactSoundTest {
    @Test
    void supplementAndNorthUseTheirOwnVoicesAndSilentExecutionDoesNotRepeatAClaim() {
        var events = JsonParser.parseString("""
                [{"type":"bupai","actor":0},{"type":"tsumo","actor":0},
                 {"type":"voice","voice":"call.nuki","actor":1},{"type":"buhua","voice":"call.nuki","actor":1,"silent":true},
                 {"type":"voice","voice":"call.chi","actor":3},{"type":"voice","voice":"call.chi","actor":1},
                 {"type":"chi","actor":1,"silent":true}]
                """).getAsJsonArray();
        var motion = new TableTransition(List.of(), List.of(), events, 1_000_000_000L, ProtocolTest.wall());
        assertEquals(List.of("call.bupai", "tile.draw", "call.nuki", "call.chi", "call.chi"),
                motion.sounds().stream().map(TableScene.Sound::name).toList());
        assertEquals(List.of(0, 0, 1, 3, 1), motion.sounds().stream().map(TableScene.Sound::actor).toList());
    }

    @Test
    void openingFirstDrawLandsWithItsContactInsteadOfUsingTheDealingArc() {
        var raw = ProtocolTest.projection(0);
        raw.getAsJsonObject("display")
                .getAsJsonArray("drawn_seats")
                .set(0, new JsonPrimitive(true));
        raw.getAsJsonObject("private").addProperty("last_tsumo_tile", 34);
        var view = new BoardFixture(raw, UUID.fromString(raw.get("game_id").getAsString()), 0);
        var target = TableScene.layout(view);
        var drawn =
                target.stream().filter(t -> t.key().endsWith("-drawn")).findFirst().orElseThrow();
        var events =
                JsonParser.parseString(
                                "[{\"type\":\"start_kyoku\"},{\"type\":\"tsumo\",\"actor\":0}]")
                        .getAsJsonArray();
        var motion = new TableTransition(List.of(), target, events, 1_000_000_000L, view.wall);
        long drawnAt = 1_000_000_000L + Math.round(
                (TableDice.SINGLE_DEAL_START + 1.75f + .060f) * 1_000_000_000.0);
        assertTrue(
                motion.sample(4_900_000_000L).stream().noneMatch(t -> t.key().equals(drawn.key())));
        var origin = TableLayout.wall(view.wall.firstDraw, 0);
        var middle =
                motion.sample(drawnAt).stream()
                        .filter(t -> t.key().equals(drawn.key()))
                        .findFirst()
                        .orElseThrow();
        assertEquals((origin.x() + drawn.x()) / 2, middle.x(), .00001f);
        assertEquals((origin.y() + drawn.y()) / 2, middle.y(), .00001f);
        var contact =
                motion.sample(motion.sounds().getLast().at()).stream()
                        .filter(t -> t.key().equals(drawn.key()))
                        .findFirst()
                        .orElseThrow();
        assertEquals(drawn.x(), contact.x(), .00001f);
        assertEquals(drawn.y(), contact.y(), .00001f);
        assertEquals(drawn.z(), contact.z(), .00001f);
    }

    @Test
    void holeWallOpeningHasNoPrelaidWallAndDrawContactMatchesTheHoleOrigin() {
        var raw = ProtocolTest.projection(0);
        raw.getAsJsonObject("public").addProperty("washizu_layouts", true);
        raw.getAsJsonObject("display")
                .getAsJsonArray("drawn_seats")
                .set(0, new JsonPrimitive(true));
        raw.getAsJsonObject("private").addProperty("last_tsumo_tile", 34 | WashizuTiles.TRANSPARENT_BIT);
        raw.getAsJsonObject("private").getAsJsonArray("hand")
                .get(0).getAsJsonObject()
                .addProperty("tile_id", 34 | WashizuTiles.TRANSPARENT_BIT);
        var view = new BoardFixture(raw, UUID.fromString(raw.get("game_id").getAsString()), 0);
        assertTrue(view.wall.hole);
        var target = TableScene.layout(view);
        var drawn = target.stream().filter(t -> t.key().endsWith("-drawn")).findFirst().orElseThrow();
        var events = JsonParser.parseString(
                "[{\"type\":\"start_kyoku\"},{\"type\":\"tsumo\",\"actor\":0}]").getAsJsonArray();
        var motion = new TableTransition(List.of(), target, events, 1_000_000_000L, view.wall);
        var preDeal = motion.sample(2_000_000_000L);
        assertTrue(preDeal.stream().noneMatch(t -> t.key().startsWith("wall-") && t.face() < 0));
        long contactAt = motion.sounds().stream()
                .filter(s -> s.name().equals("tile.draw"))
                .mapToLong(TableScene.Sound::at).max().orElseThrow();
        var contact = motion.sample(contactAt).stream()
                .filter(t -> t.key().equals(drawn.key()))
                .findFirst();
        if (contact.isPresent()) {
            assertEquals(drawn.x(), contact.get().x(), .00001f);
            assertEquals(drawn.y(), contact.get().y(), .00001f);
            assertEquals(drawn.z(), contact.get().z(), .00001f);
        }
        assertEquals(target, motion.sample(8_000_000_000L));
    }

    @Test
    void contactsWaitForLandingAndRemainConsumableAfterFrameCompletion() {
        var raw = ProtocolTest.projection(0);
        var game = UUID.fromString(raw.get("game_id").getAsString());
        var scene = new TableScene();
        scene.update(new BoardFixture(raw, game, 0), false, 1_000_000_000L);
        assertTrue(scene.sounds(0, 1_000_000_000L).isEmpty());
        raw.addProperty("view_version", 2);
        scene.update(
                new BoardFixture(raw, game, 0),
                JsonParser.parseString(
                                "[{\"type\":\"tsumo\",\"actor\":1},{\"type\":\"dahai\",\"actor\":1}]")
                        .getAsJsonArray(),
                2_000_000_000L);
        assertTrue(scene.sounds(0, 2_119_000_000L).isEmpty());
        var draw = scene.sounds(0, 2_120_000_000L);
        assertEquals(1, draw.size());
        assertEquals("tile.draw", draw.getFirst().name());
        assertEquals(1, draw.getFirst().actor());
        scene.sample(3_000_000_000L);
        var discard = scene.sounds(draw.getFirst().id(), 3_000_000_000L);
        assertEquals(1, discard.size());
        assertEquals("tile.discard", discard.getFirst().name());
        assertTrue(scene.sounds(discard.getFirst().id(), 3_000_000_000L).isEmpty());
        raw.addProperty("view_version", 3);
        scene.append(new BoardFixture(raw, game, 0), new JsonArray(), 3_050_000_000L);
        assertEquals(discard, scene.sounds(draw.getFirst().id(), 3_050_000_000L));
        raw.addProperty("view_version", 4);
        scene.update(new BoardFixture(raw, game, 0), false, 3_100_000_000L);
        assertTrue(scene.sounds(0, 3_100_000_000L).isEmpty());
    }

    @Test
    void drawHasUniformTravelAndStopsAtTheSoundContact() {
        var a = new TableScene.Tile("hand-0-drawn", 0, 0, 0, 1, 0, 0, true, false);
        var b = a.pose(1, 1, 0, 0, 0, 0);
        var events = JsonParser.parseString("[{\"type\":\"tsumo\",\"actor\":0}]").getAsJsonArray();
        var motion =
                new TableTransition(
                        List.of(a), List.of(b), events, 1_000_000_000L, ProtocolTest.wall());
        assertEquals(.25f, motion.sample(1_030_000_000L).getFirst().x(), .0001f);
        assertEquals(.5f, motion.sample(1_060_000_000L).getFirst().x(), .0001f);
        assertEquals(.75f, motion.sample(1_090_000_000L).getFirst().x(), .0001f);
        assertEquals(120_000_000L, motion.sounds().getFirst().at() - 1_000_000_000L, 2_000L);
        assertEquals(1, motion.sample(motion.sounds().getFirst().at()).getFirst().x(), .0001f);
    }
}
