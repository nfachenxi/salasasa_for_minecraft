package cn.salasasa.local;

import static cn.salasasa.local.Wire.obj;
import static org.junit.jupiter.api.Assertions.*;

import cn.satori.mahjong.protocol.*;
import com.google.gson.*;
import java.math.BigInteger;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RiichiOpeningTest {
    private final LocalTestClock clock = new LocalTestClock();
    private final List<JsonObject> events = new ArrayList<>();
    private RoundCheckpoint saved;

    @AfterEach void close() { clock.shutdownNow(); }

    private LocalMatch open(int count) {
        var players = new LinkedHashMap<UUID, String>();
        for (int i = 0; i < count; i++) players.put(new UUID(0, i), "玩家" + i);
        var game = new LocalMatch(clock, events::add, count == 3 ? "riichi_sanma" : "majsoul",
                players, Map.of(), obj("random_seed", "12345", "game_round", 2), () -> clock.now);
        game.checkpoints = checkpoint -> saved = checkpoint;
        game.start();
        return game;
    }

    private TableWall frame(JsonObject info) {
        var wall = new TableWall(info.getAsJsonObject("wall"), true, List.of(), 0);
        assertEquals(info.get("wall_count").getAsInt(), wall.visibleSlots.size());
        return wall;
    }

    @ParameterizedTest @ValueSource(ints = {3, 4})
    void initialRotationIsStableThroughDisconnectAndCheckpoint(int count) {
        var game = open(count);
        assertEquals(count, events.stream().filter(e -> e.has("packet")
                && e.getAsJsonObject("packet").has("match_opening")).count());
        assertEquals(2, saved.openingDice().size());
        var first = saved.openingDice().getFirst();
        int k = (first.getFirst() + first.getLast() - 1) % count;
        assertEquals(0, game.dealer);
        for (int i = 0; i < count; i++) {
            var p = game.seats.get(i);
            assertEquals((k + i) % count, p.original);
            assertEquals(new UUID(0, p.original), p.id);
            assertEquals(i == 0 ? 14 : 13, p.hand.size());
        }
        var east = game.seats.getFirst();
        var info = game.snapshot(east).getAsJsonObject("game_info");
        assertEquals(game.publicSnapshot().get("wall"), info.get("wall"));
        var wall = frame(info);
        assertEquals(saved.openingDice(), wall.openingDice);
        assertEquals(0, wall.roller);
        assertEquals(wall.openingDice.getLast(), wall.dice);
        assertEquals(wall.firstDraw, wall.drawnSlot(0));
        assertEquals(count == 3 ? 54 : 69, info.get("tile_count").getAsInt());
        var hands = game.seats.stream().map(p -> List.copyOf(p.hand)).toList();
        game.connection(east.id, false);
        game.connection(east.id, true);
        assertEquals(1, events.stream().filter(e -> e.get("event").getAsString().equals("seating")).count());
        assertTrue(events.stream().anyMatch(e -> e.has("packet")
                && e.getAsJsonObject("packet").has("restore_hand")));
        assertEquals(count, events.stream().filter(e -> e.has("packet")
                && e.getAsJsonObject("packet").has("match_opening")).count());
        assertEquals(wall.openingDice, game.wall.openingDice);
        game.suspendForSave();
        var gson = new Gson();
        var copy = gson.fromJson(gson.toJson(saved), RoundCheckpoint.class);
        var resumed = LocalMatch.restore(clock, events::add, copy, () -> clock.now, false);
        resumed.checkpoints = checkpoint -> saved = checkpoint;
        resumed.start();
        assertEquals(count, events.stream().filter(e -> e.has("packet")
                && e.getAsJsonObject("packet").has("match_opening")).count());
        assertEquals(copy.seats(), saved.seats());
        assertEquals(hands, resumed.seats.stream().map(p -> List.copyOf(p.hand)).toList());
        assertEquals(info.get("wall"), resumed.publicSnapshot().get("wall"));
        resumed.end();
        assertNull(saved);
        assertTrue(resumed.alarms.isEmpty());
    }

    @ParameterizedTest @ValueSource(ints = {3, 4})
    void bothRepeatAndDealerChangeOnlyBreakOnce(int count) {
        var game = open(count);
        var first = List.copyOf(game.seats);
        game.roundWinners.add(0);
        game.finishRound("win");
        game.nextRound();
        assertEquals(1, game.round);
        assertEquals(1, game.honba);
        assertEquals(first, game.seats);
        assertEquals(1, game.wall.openingDice.size());
        game.roundWinners.add(1);
        game.finishRound("win");
        game.nextRound();
        assertEquals(2, game.round);
        assertEquals(0, game.honba);
        assertSame(first.get(1), game.seats.getFirst());
        assertEquals(1, game.wall.openingDice.size());
    }

    @ParameterizedTest @ValueSource(ints = {3, 4})
    void everyBreakDealsExactlyOnceAndReplenishesWithoutConsumingIndicators(int count) {
        int size = count == 3 ? 108 : 136;
        for (int sum = 2; sum <= 12; sum++) {
            int a = Math.min(6, sum - 1);
            var rolls = List.of(List.of(a, sum - a));
            var wall = new LocalWall("riichi", count, false, false, true, new TableRandom(BigInteger.TEN), rolls);
            int side = (sum - 1) % count;
            int end = (count == 3 ? new int[]{28, 54, 82}[side] : 34 * (side + 1)) - sum * 2;
            assertEquals(size, new HashSet<>(wall.slots).size());
            assertEquals(end, wall.rinshanSlots.getFirst());
            assertEquals((end + 4) % size, wall.indicatorSlots.getFirst());
            assertEquals(count * 13, wall.deal.size());
            var used = new HashSet<Integer>();
            for (int i = 0; i < wall.deal.size(); i++) {
                var d = wall.deal.get(i);
                int packet = i < 12 * count ? i / 4 : 3 * count + i - 12 * count;
                assertEquals(packet, d.packet());
                assertEquals(packet % count, d.seat());
                assertEquals(i < 12 * count ? i / (4 * count) * 4 + i % 4 : 12, d.index());
                assertEquals(Math.floorMod(end - 2 - i / 2 * 2, size) + i % 2, d.slot());
                assertTrue(used.add(d.slot()));
                assertEquals(d.slot(), wall.slots.getFirst());
                wall.draw(false);
            }
            assertEquals(wall.firstDraw, wall.slots.getFirst());
            assertTrue(used.add(wall.firstDraw));
            wall.draw(false, 0);
            var snapshot = new JsonObject();
            wall.addSnapshot(snapshot, true);
            var initial = frame(snapshot);
            assertEquals(14, initial.deadWall.size());
            assertEquals(14, new HashSet<>(initial.deadWall).size());
            for (int i = 0; i < 14; i++) assertEquals((end + i) % size, initial.deadWall.get(i));
            for (int slot : initial.visibleSlots) assertTrue(used.add(slot));
            assertEquals(size, used.size());
            for (int i = 0; i < (count == 3 ? 8 : 4); i++) {
                int before = wall.remaining();
                int slot = wall.rinshanSlots.get(i);
                int tile = wall.tiles.get(wall.slots.indexOf(slot));
                assertEquals(tile, wall.draw(true, 1));
                if (i < 4) wall.revealIndicator();
                wall.addSnapshot(snapshot, false);
                var next = frame(snapshot);
                assertEquals(slot, next.drawnSlot(1));
                assertFalse(next.visibleSlots.contains(slot));
                assertEquals(before - 1, next.remaining.size());
                assertEquals(14, next.deadWall.size());
                assertEquals(Math.min(5, i + 2), next.indicators.size());
                for (int j = 0; j < 5; j++) {
                    int top = wall.indicatorSlots.get(j);
                    assertTrue(next.deadWall.contains(top) && next.deadWall.contains(top + 1));
                    assertEquals(wall.dora.get(j), wall.tiles.get(wall.slots.indexOf(top)));
                    assertEquals(wall.ura.get(j), wall.tiles.get(wall.slots.indexOf(top + 1)));
                }
            }
            assertThrows(IllegalStateException.class, () -> wall.draw(true));
            while (wall.remaining() > 1) wall.draw(false);
            assertEquals(15, wall.tiles.size());
            wall.draw(false);
            assertEquals(14, wall.tiles.size());
            assertThrows(IllegalStateException.class, () -> wall.draw(false));
        }
    }

    @ParameterizedTest @ValueSource(ints = {3, 4})
    void liveOpeningKeepsAllStacksAndTimesBothThrowsBeforeDealing(int count) {
        var game = open(count);
        for (int rolls : List.of(2, 1)) {
            if (rolls == 1) {
                game.honba++;
                game.serial++;
                game.beginRound();
            }
            var wall = frame(game.publicSnapshot());
            var target = new ArrayList<TableScene.Tile>();
            for (int i : wall.visibleSlots) target.add(wall.displayTile(i, List.of()));
            for (var d : wall.deal)
                target.add(TableLayout.handTile("hand-" + d.seat() + "-" + d.index(),
                        d.seat(), 1, d.index(), 1, false, false));
            target.add(TableLayout.handTile("hand-0-drawn", 0, 2, 13, 1, true, false));
            var scene = new TableScene();
            var cues = JsonParser.parseString("[{type:start_kyoku}]").getAsJsonArray();
            scene.updateProjected(UUID.randomUUID(), 1, target, null, null, wall, cues, 0, true);
            long delay = rolls == 2 ? 1_200_000_000L : 0;
            long end = delay + 3_900_000_000L;
            assertEquals(wall.openingDice.getFirst(), scene.dice(2_010_000_000L).stream().map(TableDice.Die::top).toList());
            assertEquals(wall.dice, scene.dice(delay + 2_010_000_000L).stream().map(TableDice.Die::top).toList());
            var all = scene.sample(delay + 2_100_000_000L);
            assertEquals(wall.wallSize, all.size());
            assertTrue(all.stream().allMatch(t -> t.key().startsWith("wall-") && t.face() < 0));
            if (count == 3) assertEquals(28, all.stream().filter(t -> t.seat() == 0).count());
            var mid = scene.sample(delay + 3_000_000_000L);
            assertEquals(wall.wallSize, mid.stream().map(TableScene.Tile::key).distinct().count());
            assertTrue(scene.openingDealPending(end - 1));
            assertFalse(scene.openingDealPending(end));
            assertEquals(target, scene.sample(end));
            assertTrue(scene.dice(end).isEmpty());
        }
    }
}
