package cn.satori.mahjong.protocol;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;

import org.joml.Matrix3f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

class TableWallTest {
    @Test
    void realDrawAndKanFixturesConsumeTheExactRustSource() throws IOException {
        JsonObject examples;
        try (var input = TableWallTest.class.getResourceAsStream("/electric-examples.json")) {
            examples =
                    JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8))
                            .getAsJsonObject();
        }
        for (var entry : examples.entrySet()) {
            var example = entry.getValue().getAsJsonObject();
            if (!example.has("before") || !example.has("update")) continue;
            var before = example.getAsJsonObject("before");
            var update = example.getAsJsonObject("update");
            var after = update.getAsJsonObject("view");
            var id = UUID.fromString(after.get("game_id").getAsString());
            var scene = new TableScene();
            scene.update(new BoardFixture(before, id, 0), false, 0);
            var target = new BoardFixture(after, id, 0);
            assertDoesNotThrow(
                    () -> scene.update(target, update.getAsJsonArray("events"), 0), entry.getKey());
            for (long time = 0; time <= 5_000_000_000L; time += 100_000_000L) {
                var tiles = scene.sample(time);
                assertEquals(
                        tiles.size(),
                        tiles.stream().map(TableScene.Tile::key).distinct().count(),
                        entry.getKey());
            }
            assertEquals(TableScene.layout(target), scene.sample(6_000_000_000L), entry.getKey());
        }
    }

    private static JsonObject opening() throws IOException {
        try (var input = TableWallTest.class.getResourceAsStream("/electric-examples.json")) {
            return JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8))
                    .getAsJsonObject()
                    .getAsJsonObject("start_kyoku")
                    .getAsJsonObject("update");
        }
    }

    @Test
    void dealerExtraOpeningTileLeavesTheWallAndJoinsTheStandingHand() throws IOException {
        var update = opening();
        var raw = update.getAsJsonObject("view");
        var view = new BoardFixture(raw, UUID.fromString(raw.get("game_id").getAsString()), 0);
        var target = new ArrayList<>(TableScene.layout(view));
        var existingDraw = target.stream().filter(tile -> tile.key().endsWith("-drawn")).findFirst().orElseThrow();
        var standing = TableLayout.handTile("hand-dealer-opening-extra", existingDraw.seat(), existingDraw.face(),
                13, 1, false, false);
        target.set(target.indexOf(existingDraw), standing);
        var events = update.getAsJsonArray("events").deepCopy();
        for (var event : events) if ("start_kyoku".equals(event.getAsJsonObject().get("type").getAsString())) {
            event.getAsJsonObject().addProperty("jump_deal", true);
        }
        var animation = new TableTransition(List.of(), target, events, 0, view.wall);
        String source = "wall-" + view.wall.firstDraw;
        var beforeDeal = animation.sample(3_700_000_000L);
        assertTrue(beforeDeal.stream().anyMatch(tile -> tile.key().equals(source)));
        var midDeal = animation.sample(4_900_000_000L);
        assertTrue(midDeal.stream().anyMatch(tile -> tile.key().equals(standing.key())));
        assertFalse(midDeal.stream().anyMatch(tile -> tile.key().equals(source)));
        assertEquals(target, animation.sample(6_000_000_000L));
    }

    @Test
    void diceSettleBeforeDealingWithTheAuthoritativeTopFaceInEveryDirection() {
        Vector3f[] normals = {
            new Vector3f(0, 1, 0),
            new Vector3f(0, 0, 1),
            new Vector3f(1, 0, 0),
            new Vector3f(-1, 0, 0),
            new Vector3f(0, 0, -1),
            new Vector3f(0, -1, 0)
        };
        for (int dealer = 0; dealer < 4; dealer++)
            for (int value = 1; value <= 6; value++) {
                var settled = TableDice.sample(dealer, List.of(value, 7 - value), 2.01f);
                assertEquals(settled, TableDice.sample(dealer, List.of(value, 7 - value), 3.8f));
                for (var die : settled) {
                    var rotation =
                            new Matrix3f()
                                    .rotateY((float) Math.toRadians(die.yaw()))
                                    .rotateX((float) Math.toRadians(die.pitch()))
                                    .rotateZ((float) Math.toRadians(die.roll()));
                    var top = rotation.transform(new Vector3f(normals[die.top() - 1]));
                    assertEquals(1, top.y, .00001);
                    assertEquals(1.055f, die.y(), .00001);
                }
                var thrown = TableDice.sample(dealer, List.of(value, 7 - value), 1.45f).getFirst();
                assertTrue(Math.hypot(thrown.x(), thrown.z()) > 1.1);
            }
        assertTrue(TableDice.sample(0, List.of(1, 6), 1.44f).isEmpty());
        assertTrue(TableDice.sample(0, List.of(1, 6), 3.9f).isEmpty());
    }

    @Test
    void openingConsumesOnlyTheRustDealSlotsAndAllTilesConverge() throws IOException {
        var update = opening();
        var raw = update.getAsJsonObject("view");
        var view = new BoardFixture(raw, UUID.fromString(raw.get("game_id").getAsString()), 0);
        var scene = new TableScene();
        scene.update(view, update.getAsJsonArray("events"), 0);
        assertEquals(136, scene.sample(2_000_000_000L).size());
        assertEquals(view.wall.dice.getFirst(), scene.dice(2_010_000_000L).getFirst().top());
        var first = view.wall.deal.getFirst();
        var firstWall = TableLayout.wall(first.slot(), 0);
        var frame = scene.sample(3_851_000_000L);
        assertEquals(136, frame.size());
        assertFalse(frame.stream().anyMatch(t -> t.key().equals("wall-" + first.slot())));
        var hand =
                frame.stream()
                        .filter(t -> t.key().startsWith("hand-" + first.seat() + "-"))
                        .findFirst()
                        .orElseThrow();
        assertEquals(firstWall.x(), hand.x(), .001);
        assertEquals(firstWall.z(), hand.z(), .001);
        assertEquals(TableScene.layout(view), scene.sample(6_000_000_000L));
        var slots =
                TableScene.layout(view).stream()
                        .filter(t -> t.key().startsWith("wall-"))
                        .map(t -> Integer.parseInt(t.key().substring(5)))
                        .toList();
        assertEquals(new HashSet<>(view.wall.remaining), new HashSet<>(slots));
        for (var indicator : view.wall.indicators) {
            var tile =
                    TableScene.layout(view).stream()
                            .filter(t -> t.key().equals("wall-" + indicator.slot()))
                            .findFirst()
                            .orElseThrow();
            assertEquals(indicator.face(), tile.face());
            assertEquals(-90, tile.pitch());
        }
    }

    private static JsonObject openingWall(long openingMillis, boolean twoThrows) throws IOException {
        var wall = opening().getAsJsonObject("view")
                .getAsJsonObject("display").getAsJsonObject("wall").deepCopy();
        if (twoThrows) {
            wall.add("opening_dice", JsonParser.parseString("[[1,2],[3,4]]"));
            wall.add("dice", JsonParser.parseString("[3,4]"));
        } else if (wall.has("opening_dice")) {
            wall.remove("opening_dice");
        }
        if (openingMillis >= 0) wall.addProperty("opening_millis", openingMillis);
        return wall;
    }

    @Test
    void openingTimelineHoldsBetweenThrowsAndFadesAtDealStart() throws IOException {
        assertEquals(5600L, TableDice.openingMillis(1));
        assertEquals(7600L, TableDice.openingMillis(2));
        assertTrue(TableDice.FIRST_HOLD >= 1.2f && TableDice.FIRST_HOLD <= 1.5f);
        assertTrue(TableDice.FINAL_HOLD >= 1.8f && TableDice.FINAL_HOLD <= 2.2f);
        assertEquals(2000L, TableDice.openingMillis(2) - TableDice.openingMillis(1));
        var doubleWall = new TableWall(openingWall(-1, true), true);
        assertEquals(2000L, doubleWall.extraRollMillis());
        assertTrue(TableDice.sample(doubleWall, 1.44f).isEmpty());
        var first = TableDice.sample(doubleWall, TableDice.FIRST_ROLL_SETTLE + .01f);
        assertEquals(List.of(1, 2), first.stream().map(TableDice.Die::top).toList());
        assertEquals(first, TableDice.sample(doubleWall, TableDice.SECOND_ROLL_START - .001f));
        var second = TableDice.sample(doubleWall, TableDice.SECOND_ROLL_SETTLE + .01f);
        assertEquals(List.of(3, 4), second.stream().map(TableDice.Die::top).toList());
        assertEquals(second, TableDice.sample(doubleWall, TableDice.DOUBLE_DEAL_START - .001f));
        assertTrue(second.stream().allMatch(die -> die.scale() == 1f));
        double separation = Math.hypot(second.get(1).x() - second.get(0).x(),
                second.get(1).z() - second.get(0).z());
        assertTrue(separation > .35, "Dice are too close: " + separation);
        var fading = TableDice.sample(doubleWall, TableDice.DOUBLE_DEAL_START + TableDice.FADE_TIME / 2);
        assertEquals(2, fading.size());
        assertTrue(fading.stream().allMatch(die -> die.scale() > 0f && die.scale() < 1f));
        assertTrue(TableDice.sample(doubleWall,
                TableDice.DOUBLE_DEAL_START + TableDice.FADE_TIME + .001f).isEmpty());

        var singleWall = new TableWall(openingWall(-1, false), true);
        assertEquals(0L, singleWall.extraRollMillis());
        var settled = TableDice.sample(singleWall, TableDice.FIRST_ROLL_SETTLE + .01f);
        assertEquals(singleWall.dice, settled.stream().map(TableDice.Die::top).toList());
        assertEquals(settled, TableDice.sample(singleWall, TableDice.SINGLE_DEAL_START - .001f));
        assertTrue(TableDice.sample(singleWall,
                TableDice.SINGLE_DEAL_START + TableDice.FADE_TIME + .001f).isEmpty());
    }

    @Test
    void openingRemainingMillisClampsAndAlignsTheTransitionTimeline() throws IOException {
        assertEquals(0L, new TableWall(openingWall(-50, true), true).openingRemainingMillis);
        assertEquals(7600L, new TableWall(openingWall(999_999, true), true).openingRemainingMillis);
        var malformed = openingWall(0, true);
        malformed.addProperty("opening_millis", "not-a-number");
        assertEquals(0L, new TableWall(malformed, true).openingRemainingMillis);
        assertEquals(0L, new TableWall(openingWall(-1, true), true).openingRemainingMillis);
        var wall = new TableWall(openingWall(3000, true), true);
        assertEquals(3000L, wall.openingRemainingMillis);
        var cues = JsonParser.parseString("[{type:start_kyoku}]").getAsJsonArray();
        var aligned = new TableTransition(List.of(), List.of(), cues, 0, wall);
        assertEquals(-4_600_000_000L, aligned.startsAt());
        assertEquals(3_000_000_000L, aligned.endsAt());
        assertEquals(List.of(3, 4), aligned.dice(0).stream().map(TableDice.Die::top).toList());
        var full = new TableTransition(List.of(), List.of(), cues, 0,
                new TableWall(openingWall(-1, true), true));
        assertEquals(0L, full.startsAt());
        assertEquals(7_600_000_000L, full.endsAt());
        assertTrue(full.dice(0).isEmpty());
    }
}
