package cn.salasasa.local;

import static cn.salasasa.local.Wire.obj;
import static java.util.concurrent.TimeUnit.*;
import static org.junit.jupiter.api.Assertions.*;

import cn.salasasa.platform.RegionalGamePackets;
import cn.salasasa.platform.SalasasaProtocol;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RoundCheckpointTest {
    final LocalTestClock clock = new LocalTestClock();
    final Gson gson = new Gson();
    RoundCheckpoint saved;

    @AfterEach void close() { clock.shutdownNow(); }

    LocalMatch create(String preset) {
        var players = new LinkedHashMap<UUID, String>();
        for (int i = 0; i < 4; i++) players.put(new UUID(0, i), "麻友" + i);
        var game = new LocalMatch(clock, ignored -> {}, preset, players,
                Map.of(new UUID(0, 2), 2, new UUID(0, 3), 0),
                obj("game_round", 4, "random_seed", "fffe", "bot_speed", "fast",
                        "use_flowers", false, "detailed_config", obj("open_tanyao", true)), () -> clock.now);
        game.checkpoints = checkpoint -> saved = checkpoint;
        game.start();
        return game;
    }

    LocalMatch restart(LocalMatch old) {
        old.suspendForSave();
        var copy = gson.fromJson(gson.toJson(saved), RoundCheckpoint.class);
        assertEquals(saved, copy);
        var game = LocalMatch.restore(clock, ignored -> {}, copy, () -> clock.now, false);
        game.checkpoints = checkpoint -> saved = checkpoint;
        game.start();
        assertTrue(game.emptyTablePaused());
        assertTrue(game.alarms.isEmpty());
        return game;
    }

    @Test void redealUsesOpeningBalancesAndOriginalWindsAndContinuesThroughSettlement() throws Exception {
        var game = create("majsoul");
        game.adjust(new int[]{3000, -3000, 0, 0});
        game.sticks = 2;
        game.honba = 3;
        game.round = 3;
        game.serial = 7;
        Collections.rotate(game.seats, -1);
        game.riichiFlow.restorePenalty(game.seats.get(2), 20);
        game.beginRound();
        var opening = saved;
        var hands = game.seats.stream().map(s -> List.copyOf(s.hand)).toList();
        var config = opening.options();
        config.getAsJsonObject("detailed_config").addProperty("open_tanyao", false);
        assertNotEquals(config, opening.options());
        game.adjust(new int[]{-1000, 0, 0, 0});
        game.sticks++;
        game.seats.getFirst().hand.clear();
        assertNull(saved.settlement());
        var resumed = restart(game);
        assertEquals(game.id, resumed.id);
        assertEquals(game.config, resumed.config);
        assertEquals(game.seed, resumed.seed);
        assertEquals(7, resumed.serial);
        assertEquals(3, resumed.round);
        assertEquals(2, resumed.sticks);
        assertEquals(3, resumed.honba);
        assertEquals(20, resumed.riichiFlow.resultPenalty(resumed.seats.get(2)));
        assertEquals(opening.seats(), saved.seats());
        assertEquals(hands, resumed.seats.stream().map(s -> List.copyOf(s.hand)).toList());
        var humans = resumed.seats.stream().filter(s -> s.bot < 0).toList();
        resumed.connection(humans.getFirst().id, true);
        assertTrue(resumed.frozen());
        resumed.connection(humans.getLast().id, true);
        assertFalse(resumed.frozen());
        int tick = resumed.tick;
        clock.until(() -> resumed.phase == LocalMatch.Phase.READY, HOURS.toNanos(1));
        assertTrue(resumed.tick > tick);
        assertNotNull(saved.settlement());
        assertEquals(1, saved.seats().getFirst().history().size());
    }

    @Test void readyAdvancesExactlyOnceAndASecondRestartKeepsTheNewHand() {
        var game = create("sichuan");
        game.dealer = 2;
        game.firstNextDealer = 3;
        game.teamRoundDifferences.add(28);
        game.adjust(new int[]{-8, -8, -8, 24});
        game.finishRound("win");
        var paid = saved.seats().stream().map(RoundCheckpoint.Seat::score).toList();
        assertEquals(List.of(-8, -8, -8, 24), paid);
        var resumed = restart(game);
        assertEquals(LocalMatch.Phase.READY, resumed.phase);
        assertEquals(2, resumed.dealer);
        assertEquals(paid, resumed.seats.stream().map(s -> s.score).toList());
        var human = resumed.seats.stream().filter(s -> s.bot < 0).findFirst().orElseThrow();
        resumed.connection(human.id, true);
        assertEquals(2, resumed.round);
        assertEquals(2, resumed.serial);
        assertEquals(3, resumed.dealer);
        assertNull(saved.settlement());
        var again = restart(resumed);
        assertEquals(List.of(28), again.teamRoundDifferences);
        assertEquals(3, again.dealer);
        assertEquals(2, again.serial);
        assertEquals(paid, again.seats.stream().map(s -> s.score).toList());
        for (var s : again.seats) assertEquals(List.of(1), s.rounds);
    }

    @Test void finalReadySurvivesTheFirstReturnAndProvidesStandaloneStandingsToBothPlayers() throws Exception {
        var game = create("beginner");
        game.round = 4 * game.maxRound;
        game.adjust(new int[]{-12, 30, -8, -10});
        game.finishRound("win");
        game.suspendForSave();
        var checkpoint = gson.fromJson(gson.toJson(saved), RoundCheckpoint.class);
        var events = new ArrayList<JsonObject>();
        var restored = LocalMatch.restore(clock, events::add, checkpoint, () -> clock.now, false);
        restored.checkpoints = c -> saved = c;
        restored.start();
        var humans = restored.seats.stream().filter(p -> p.bot < 0).toList();
        restored.connection(humans.getFirst().id, true);
        clock.advance(clock.now + SECONDS.toNanos(59));
        assertEquals(LocalMatch.Phase.READY, restored.phase);
        assertEquals(checkpoint, saved);
        assertTrue(restored.frozen());
        assertEquals(2, restored.asks.size());
        assertTrue(events.stream().noneMatch(e -> e.has("packet") && e.getAsJsonObject("packet").has("game_end_info")));
        restored.connection(humans.getLast().id, true);
        for (var human : humans) {
            var snapshot = events.stream().filter(e -> e.has("player")
                            && e.get("player").getAsString().equals(human.id.toString()))
                    .map(e -> e.getAsJsonObject("packet")).filter(j -> j.has("game_info")).findFirst().orElseThrow();
            var info = snapshot.getAsJsonObject("game_info");
            var sync = snapshot.getAsJsonObject("settlement_sync");
            assertEquals("waiting_ready", sync.get("phase").getAsString());
            assertEquals(30, info.getAsJsonArray("players_info").get(1).getAsJsonObject().get("score").getAsInt());
            assertNotNull(saved);
            restored.action(human.id, SalasasaProtocol.action(restored.channel, restored.id, "ready",
                    0, 0, null, null, info.get("action_tick").getAsInt(), sync.get("result_id").getAsString()));
        }
        assertEquals(LocalMatch.Phase.FINISHED, restored.phase);
        assertNull(saved);
        var recipients = new HashSet<UUID>();
        for (var event : events) {
            if (!event.has("packet")) continue;
            var packet = event.getAsJsonObject("packet");
            if (!packet.has("game_end_info")) continue;
            assertTrue(recipients.add(UUID.fromString(event.get("player").getAsString())));
            assertFalse(packet.has("game_info"));
            var cold = RegionalGamePackets.coldStandings(packet);
            assertEquals(restored.id, cold.getAsJsonObject("game_info").get("gamestate_id").getAsString());
            assertEquals(4, cold.getAsJsonObject("game_info").getAsJsonArray("players_info").size());
            var ranks = RegionalGamePackets.standings(cold.getAsJsonObject("game_end_info")
                    .getAsJsonObject("player_final_data"));
            assertEquals(List.of(30, -8, -10, -12), ranks.stream().map(r -> r.get("score").getAsInt()).toList());
        }
        assertEquals(Set.of(humans.getFirst().id, humans.getLast().id), recipients);
    }

    @ParameterizedTest @ValueSource(booleans = {true, false})
    void fillingTheLastReadySeatCannotAdvanceDuringDisconnectFreeze(boolean allOffline) throws Exception {
        var game = create("beginner");
        var humans = game.seats.stream().filter(p -> p.bot < 0).toList();
        var vacancy = game.identities.get(new UUID(0, 3));
        game.kickBot(vacancy.id);
        game.finishRound("win");
        for (var human : humans) game.accept(human, obj("action", "ready"));
        assertEquals(Set.of(vacancy), game.asks.keySet());
        game.connection(humans.getFirst().id, false);
        if (allOffline) game.connection(humans.getLast().id, false);
        var bot = UUID.randomUUID();
        game.addBotAtSeat(vacancy.id, bot, "替补", 0);
        clock.advance(clock.now + SECONDS.toNanos(allOffline ? 600 : 59));
        assertTrue(game.frozen());
        assertTrue(game.alarms.isEmpty());
        assertSame(vacancy, game.identities.get(bot));
        assertEquals(Set.of(vacancy), game.asks.keySet());
        assertEquals(LocalMatch.Phase.READY, game.phase);
        assertNotNull(saved.settlement());
        assertEquals(1, game.serial);
        for (var human : humans) game.connection(human.id, true);
        assertFalse(game.frozen());
        clock.until(() -> game.serial == 2, SECONDS.toNanos(2));
        assertNull(saved.settlement());
    }

    @Test void removingAndReplacingBotRepublishesOwnershipWithoutSavingInterimPoints() {
        var game = create("beginner");
        var bot = game.identities.get(new UUID(0, 3));
        int index = game.seats.indexOf(bot);
        bot.score += 500;
        game.kickBot(bot.id);
        assertEquals(-1, saved.seats().get(index).bot());
        var newId = new UUID(0, 10);
        game.addBotAtSeat(bot.id, newId, "新电脑", 3);
        var again = restart(game);
        assertEquals(newId, again.seats.get(index).id);
        assertEquals(3, again.seats.get(index).bot);
        assertEquals(0, again.seats.get(index).score);
    }
}
