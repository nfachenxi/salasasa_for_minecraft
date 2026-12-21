package cn.salasasa.local;

import static cn.salasasa.local.Wire.obj;
import static java.util.concurrent.TimeUnit.MINUTES;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

import java.util.LinkedHashMap;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LocalVacantTableTest {
    private static final UUID HUMAN = new UUID(0, 1);
    private static final UUID REPLACEMENT = new UUID(0, 5);
    private final LocalTestClock clock = new LocalTestClock();

    @AfterEach
    void close() {
        clock.shutdownNow();
    }

    private LocalMatch start(String preset, String mode) {
        var names = new LinkedHashMap<UUID, String>();
        var bots = new LinkedHashMap<UUID, Integer>();
        for (int seat = 1; seat <= 4; seat++) {
            var id = new UUID(0, seat);
            names.put(id, "Seat " + seat);
            if (seat > 1) bots.put(id, 0);
        }
        var game = new LocalMatch(clock, ignored -> {}, preset, names, bots, obj(
                "local_mode", mode, "game_round", 4, "step_timer", 0, "round_timer", 0,
                "random_seed", "%064x".formatted(20261206), "bot_speed", "fast",
                "use_flowers", false), () -> clock.now);
        game.start();
        return game;
    }

    private static void kickOriginalBots(LocalMatch game) {
        for (int seat = 2; seat <= 4; seat++) game.kickBot(new UUID(0, seat));
    }

    @Test
    void anEmptyTableDoesNotAdvanceAndAReplacementBotRestartsIt() throws Exception {
        var game = start("beginner", "casual");
        game.connection(HUMAN, false);
        game.addBotAtSeat(HUMAN, REPLACEMENT, "Replacement", 0);
        kickOriginalBots(game);
        game.kickBot(REPLACEMENT);
        int tick = game.tick;
        int wall = game.wall.remaining();
        clock.advance(clock.now + MINUTES.toNanos(10));
        assertEquals(tick, game.tick);
        assertEquals(wall, game.wall.remaining());
        assertEquals(1, game.round);
        assertTrue(game.emptyTablePaused());

        game.addBotAtSeat(REPLACEMENT, HUMAN, "Replacement", 0);
        assertFalse(game.emptyTablePaused());
        clock.until(() -> game.round == 2, MINUTES.toNanos(5));
        assertNotEquals(LocalMatch.Phase.FINISHED, game.phase);
    }

    @Test
    void theReturningHumanCanUseTheSamePendingDecision() throws Exception {
        var game = start("beginner", "casual");
        var player = game.identities.get(HUMAN);
        clock.until(() -> game.asks.containsKey(player), MINUTES.toNanos(4));
        int tick = game.tick;
        var pending = game.asks.get(player);
        game.connection(HUMAN, false);
        kickOriginalBots(game);
        clock.advance(clock.now + MINUTES.toNanos(5));
        assertEquals(tick, game.tick);
        game.connection(HUMAN, true);
        assertFalse(game.emptyTablePaused());
        assertSame(pending, game.asks.get(player));
        game.accept(player, game.automatic(player));
        clock.until(() -> game.tick > tick, SECONDS.toNanos(5));
    }

    @Test
    void theEmptyTableDoesNotFinishAnExchangeAnimation() throws Exception {
        var game = start("sichuan_exchange", "casual");
        clock.until(() -> game.asks.size() == 1, SECONDS.toNanos(5));
        var player = game.identities.get(HUMAN);
        game.accept(player, game.automatic(player));
        assertEquals(LocalMatch.Phase.EXCHANGE_ANIMATION, game.phase);
        game.connection(HUMAN, false);
        kickOriginalBots(game);
        int tick = game.tick;
        clock.advance(clock.now + MINUTES.toNanos(5));
        assertEquals(tick, game.tick);
        assertEquals(LocalMatch.Phase.EXCHANGE_ANIMATION, game.phase);

        game.humanTakeOver(HUMAN, REPLACEMENT, "New player");
        clock.until(() -> game.phase == LocalMatch.Phase.VOID, SECONDS.toNanos(5));
        assertTrue(game.asks.containsKey(game.identities.get(REPLACEMENT)));
    }

    @Test
    void competitiveDepartureFreezesEvenWhenBotsArePresent() throws Exception {
        var game = start("beginner", "competitive");
        game.connection(HUMAN, false);
        int tick = game.tick;
        clock.advance(clock.now + MINUTES.toNanos(20));
        assertTrue(game.emptyTablePaused());
        assertEquals(tick, game.tick);
        assertNotEquals(LocalMatch.Phase.FINISHED, game.phase);
        game.connection(HUMAN, true);
        assertFalse(game.frozen());
        clock.until(() -> game.asks.containsKey(game.identities.get(HUMAN)), SECONDS.toNanos(30));
    }

    @Test
    void anOccupiedBotTableFinishesAllSixteenHands() throws Exception {
        var game = start("beginner", "casual");
        game.connection(HUMAN, false);
        game.addBotAtSeat(HUMAN, REPLACEMENT, "Replacement", 0);
        clock.until(() -> game.phase == LocalMatch.Phase.FINISHED, MINUTES.toNanos(30));
        assertEquals(16, game.round);
    }
}
