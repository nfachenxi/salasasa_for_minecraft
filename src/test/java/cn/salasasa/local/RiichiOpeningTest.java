package cn.salasasa.local;

import static cn.salasasa.local.Wire.num;
import static cn.salasasa.local.Wire.obj;
import static cn.salasasa.local.Wire.str;
import static org.junit.jupiter.api.Assertions.*;

import cn.satori.mahjong.protocol.*;
import com.google.gson.*;
import java.math.BigInteger;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RiichiOpeningTest {
    private final LocalTestClock clock = new LocalTestClock();
    private final List<JsonObject> events = new ArrayList<>();
    private RoundCheckpoint saved;

    @AfterEach void close() { clock.shutdownNow(); }

    private LocalMatch open(int count) {
        return open(count, Map.of(), false);
    }

    private LocalMatch open(int count, Map<UUID, Integer> bots, boolean realClock) {
        var players = new LinkedHashMap<UUID, String>();
        for (int i = 0; i < count; i++) players.put(new UUID(0, i), "玩家" + i);
        var game = new LocalMatch(clock, events::add, count == 3 ? "riichi_sanma" : "majsoul",
                players, bots, obj("random_seed", "12345", "game_round", 2), () -> clock.now, realClock);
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
            long delay = wall.extraRollMillis() * 1_000_000L;
            long end = TableDice.openingMillis(wall.openingDice.size()) * 1_000_000L;
            long dealStart = TableDice.dealStartMillis(wall.openingDice.size()) * 1_000_000L;
            assertEquals(delay, rolls == 2 ? 2_000_000_000L : 0L);
            assertEquals(TableDice.openingMillis(rolls), end / 1_000_000L);
            assertEquals(rolls == 2 ? 5_850 : 3_850, dealStart / 1_000_000L);
            assertEquals(wall.openingDice.getFirst(), scene.dice(2_010_000_000L).stream().map(TableDice.Die::top).toList());
            assertEquals(wall.dice, scene.dice(delay + 2_010_000_000L).stream().map(TableDice.Die::top).toList());
            var all = scene.sample(delay + 2_100_000_000L);
            assertEquals(wall.wallSize, all.size());
            assertTrue(all.stream().allMatch(t -> t.key().startsWith("wall-") && t.face() < 0));
            if (count == 3) assertEquals(28, all.stream().filter(t -> t.seat() == 0).count());
            // The second throw must wait for the first throw's settled hold, and the deal must
            // wait for the final throw's settled hold instead of overlapping it.
            long secondStart = delay + Math.round(TableDice.ROLL_START * 1_000_000_000f);
            if (rolls == 2) {
                assertEquals(wall.openingDice.getFirst(),
                        scene.dice(secondStart - 1_000_000L).stream().map(TableDice.Die::top).toList());
                assertTrue(scene.dice(secondStart - 1_000_000L).stream().allMatch(d -> d.scale() == 1f));
            }
            long finalSettle = (rolls == 2 ? 4_000_000_000L : 2_000_000_000L);
            var settled = scene.dice(finalSettle + 10_000_000L);
            assertEquals(wall.dice, settled.stream().map(TableDice.Die::top).toList());
            assertEquals(settled, scene.dice(dealStart - 1_000_000L));
            var beforeDeal = scene.sample(dealStart - 1_000_000L);
            assertEquals(wall.wallSize, beforeDeal.size());
            assertTrue(beforeDeal.stream().allMatch(t -> t.key().startsWith("wall-")));
            var dealing = scene.sample(dealStart + 200_000_000L);
            assertTrue(dealing.stream().anyMatch(t -> t.key().startsWith("hand-")));
            var fading = scene.dice(dealStart + 150_000_000L);
            assertEquals(2, fading.size());
            assertTrue(fading.stream().allMatch(d -> d.scale() > 0f && d.scale() < 1f));
            assertTrue(scene.dice(dealStart + 310_000_000L).isEmpty());
            var mid = scene.sample(dealStart + 850_000_000L);
            assertEquals(wall.wallSize, mid.stream().map(TableScene.Tile::key).distinct().count());
            assertTrue(scene.openingDealPending(end - 1));
            assertFalse(scene.openingDealPending(end));
            assertEquals(target, scene.sample(end));
            assertTrue(scene.dice(end).isEmpty());
        }
    }

    @Test
    void openingSnapshotPublishesRemainingMillisAndExpiresAfterTheHold() throws Exception {
        var game = open(4, Map.of(), true);
        long hold = TableDice.openingMillis(game.wall.openingDice.size());
        assertEquals(TableDice.openingMillis(2), hold);
        var world = events.stream()
                .filter(e -> "worldView".equals(e.has("event") ? e.get("event").getAsString() : ""))
                .map(e -> e.getAsJsonObject("packet"))
                .findFirst().orElseThrow();
        assertTrue(world.get("opening_deal").getAsBoolean());
        assertEquals(hold, world.get("opening_millis").getAsLong());
        assertEquals(hold, world.getAsJsonObject("wall").get("opening_millis").getAsLong());
        clock.advance(clock.now + TimeUnit.SECONDS.toNanos(3));
        var p = game.seats.getFirst();
        var info = game.snapshot(p).getAsJsonObject("game_info");
        assertEquals(hold - 3000, info.get("opening_millis").getAsLong());
        assertEquals(hold - 3000, info.getAsJsonObject("wall").get("opening_millis").getAsLong());
        var wall = new TableWall(info.getAsJsonObject("wall"), true, List.of(), 0);
        assertEquals(hold - 3000, wall.openingRemainingMillis);
        clock.advance(clock.now + TimeUnit.MILLISECONDS.toNanos(hold - 3000));
        var expired = game.snapshot(p).getAsJsonObject("game_info");
        assertFalse(expired.has("opening_millis"));
        assertFalse(expired.getAsJsonObject("wall").has("opening_millis"));
        assertEquals(0L, new TableWall(expired.getAsJsonObject("wall"), true, List.of(), 0).openingRemainingMillis);
    }

    @Test
    void openingHoldKeepsHumanAndBotDecisionTimersOffDuringTheThrows() throws Exception {
        var human = open(4, Map.of(), true);
        long hold = TableDice.openingMillis(human.wall.openingDice.size());
        var dealer = human.seats.getFirst();
        assertTrue(dealer.bot < 0);
        var ask = human.asks.get(dealer);
        assertNotNull(ask);
        long humanBase = Math.max(300L, (dealer.bank + human.stepTime) * 1000L);
        assertEquals(hold + humanBase, TimeUnit.NANOSECONDS.toMillis(human.deadlines.get(dealer) - clock.now));
        assertEquals(TimeUnit.MILLISECONDS.toNanos(hold + humanBase),
                human.alarms.get(dealer).getDelay(TimeUnit.NANOSECONDS));
        clock.advance(clock.now + TimeUnit.MILLISECONDS.toNanos(hold) - 1);
        assertSame(ask, human.asks.get(dealer));
        assertTrue(human.seats.getFirst().consecutiveTimeouts == 0);
    }

    @Test
    void gbHumanOpeningHoldDefersDeadlineAndReportsTheDeferredAskTime() throws Exception {
        var players = new LinkedHashMap<UUID, String>();
        for (int i = 0; i < 4; i++) players.put(new UUID(0, i), "玩家" + i);
        var game = new LocalMatch(clock, events::add, "beginner", players, Map.of(),
                obj("random_seed", "12345"), () -> clock.now, true);
        game.start();
        long hold = TableDice.openingMillis(0);
        assertTrue(hold > 0);
        var player = game.asks.keySet().stream().filter(p -> p.bot < 0).findFirst().orElseThrow();
        long base = Math.max(300L, (player.bank + game.stepTime) * 1000L);
        assertEquals(hold + base, TimeUnit.NANOSECONDS.toMillis(game.deadlines.get(player) - clock.now));
        assertEquals(TimeUnit.MILLISECONDS.toNanos(hold + base),
                game.alarms.get(player).getDelay(TimeUnit.NANOSECONDS));
        var packet = events.stream()
                .filter(e -> e.has("packet") && player.id.toString().equals(str(e, "player", "")))
                .map(e -> e.getAsJsonObject("packet"))
                .filter(p -> p.has("ask_hand_action_info") || p.has("ask_other_action_info"))
                .reduce((first, second) -> second)
                .orElseThrow();
        var ask = packet.has("ask_hand_action_info")
                ? packet.getAsJsonObject("ask_hand_action_info")
                : packet.getAsJsonObject("ask_other_action_info");
        long reported = num(ask, "remaining_time_ms", -1) + num(ask, "step_remaining_ms", -1);
        assertEquals(hold + base, reported, "Initial ask must not spend the bank during the dice hold");
        clock.advance(clock.now + TimeUnit.MILLISECONDS.toNanos(hold + 1_000L));
        assertEquals(base - 1_000L, TimeUnit.NANOSECONDS.toMillis(game.deadlines.get(player) - clock.now));
    }

    @Test
    void openingHoldKeepsBotDecisionTimersOffDuringTheThrows() throws Exception {
        var players = new LinkedHashMap<UUID, String>();
        for (int i = 0; i < 4; i++) players.put(new UUID(0, i), "玩家" + i);
        var bots = new HashMap<UUID, Integer>();
        for (int i = 0; i < 3; i++) bots.put(new UUID(0, i), 0);
        var game = new LocalMatch(clock, events::add, "majsoul", players, bots,
                obj("random_seed", "12345", "game_round", 2), () -> clock.now, true);
        game.start();
        var bot = game.seats.stream().filter(p -> p.bot >= 0).findFirst().orElseThrow();
        game.ask(bot, List.of("pass"), new JsonObject());
        long hold = TableDice.openingMillis(game.wall.openingDice.size());
        long expected = hold + game.delay;
        assertEquals(expected, TimeUnit.NANOSECONDS.toMillis(game.deadlines.get(bot) - clock.now));
        assertEquals(TimeUnit.MILLISECONDS.toNanos(expected),
                game.alarms.get(bot).getDelay(TimeUnit.NANOSECONDS));
        clock.advance(clock.now + TimeUnit.MILLISECONDS.toNanos(hold) - 1);
        assertTrue(game.asks.containsKey(bot));
    }
}
