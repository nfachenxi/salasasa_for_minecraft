package cn.salasasa.local;

import static cn.salasasa.local.Wire.*;
import static java.util.concurrent.TimeUnit.*;
import static org.junit.jupiter.api.Assertions.*;

import cn.salasasa.local.bot.BotStrategy;
import cn.salasasa.platform.ProjectedWall;
import cn.salasasa.platform.RegionalGamePackets;
import cn.salasasa.platform.SalasasaProtocol;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.math.BigInteger;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

class ShanxiTableFlowTest {
    private final LocalTestClock clock = new LocalTestClock();
    private RoundCheckpoint saved;

    @AfterEach void close() { clock.shutdownNow(); }

    private LocalMatch start(JsonObject options) {
        var players = new LinkedHashMap<UUID, String>();
        for (int i = 0; i < 4; i++) players.put(new UUID(0, i), "P" + i);
        options.addProperty("random_seed", "%064x".formatted(123));
        var game = new LocalMatch(clock, ignored -> {}, "shanxi", players, Map.of(), options, () -> clock.now);
        game.checkpoints = checkpoint -> saved = checkpoint;
        game.start();
        return game;
    }

    private LocalMatch controlled() {
        var game = start(obj("shanxi_joker_mode", "none"));
        game.clearWindow();
        for (var p : game.seats) {
            p.hand.clear();
            p.drawn = false;
        }
        return game;
    }

    private LocalMatch restart(LocalMatch game) {
        game.suspendForSave();
        var gson = new Gson();
        var checkpoint = gson.fromJson(gson.toJson(saved), RoundCheckpoint.class);
        var resumed = LocalMatch.restore(clock, ignored -> {}, checkpoint, () -> clock.now, false);
        resumed.checkpoints = next -> saved = next;
        resumed.start();
        return resumed;
    }

    @ParameterizedTest
    @CsvSource({"true,random,136", "false,random,108", "true,wind_only,136", "false,none,108"})
    void openingAndRedealPreserveWallIndicatorAndAllOptions(boolean winds, String mode, int size) {
        var wall = new LocalWall("shanxi", 4, false, false, winds, new TableRandom(BigInteger.ONE));
        assertEquals(size, wall.remaining());
        assertEquals(winds ? 28 : 0, wall.tiles.stream().filter(t -> t >= 41).count());
        var game = start(obj("shanxi_winds", winds, "shanxi_joker_mode", mode, "shanxi_threshold", "min_6",
                "shanxi_big_hand_stack", true, "shanxi_pao_not_ready", false, "shanxi_dealer_bonus", "double"));
        var frame = game.snapshot(game.seats.getFirst()).getAsJsonObject("game_info");
        var info = RegionalGamePackets.info(frame, "shanxi");
        assertEquals(size, num(info, "wall_size", 0));
        assertEquals(size - 53 - (mode.equals("random") ? 1 : 0), game.wall.remaining());
        assertEquals(game.wall.remaining(), num(frame, "tile_count", -1));
        int joker = num(info, "joker", 0);
        assertEquals(mode.equals("random"), info.has("indicator"));
        if (mode.equals("random")) assertEquals(WildcardShapes.successor(num(info, "indicator", 0)), joker);
        if (mode.equals("wind_only")) assertTrue(joker >= 41 && joker <= 44);
        if (!winds) assertTrue(joker < 40);
        assertEquals(mode.equals("none") ? List.of() : List.of(joker), RegionalGamePackets.jokerFaces("shanxi", info));
        var projected = new ProjectedWall();
        var rule = ProjectedWall.Replacement.forRule("shanxi", 4);
        assertEquals(ProjectedWall.Replacement.PAIRED_TAIL, rule);
        projected.restore(rule, game.wall.remaining(), 0, num(info, "wall_size", 0));
        var view = projected.frame(game.wall.remaining());
        assertEquals(size - 2, view.deal.getFirst().slot());
        assertEquals(size - 54, view.firstDraw);
        assertEquals(52, view.deal.size());
        int[] sides = new int[4];
        for (int i = 0; i < size; i++) sides[view.tile(i).seat()]++;
        assertArrayEquals(winds ? new int[]{34,34,34,34} : new int[]{28,26,28,26}, sides);
        assertEquals(game.wall.remaining(), view.remaining.size());
        var hands = game.seats.stream().map(p -> List.copyOf(p.hand)).toList();
        var resumed = restart(game);
        assertTrue(resumed.frozen());
        assertEquals(game.config, resumed.config);
        assertEquals(info, resumed.shanxiFlow.info());
        assertEquals(game.wall.tiles, resumed.wall.tiles);
        assertEquals(hands, resumed.seats.stream().map(p -> List.copyOf(p.hand)).toList());
    }

    private static List<Integer> waiting(int face) {
        return List.of(11,12,13,21,22,23,31,32,33,37,38,39,face);
    }

    @Test void declarationComesThroughRiichiCutAndLocksThePhysicalDrawAcrossPauseAndGrace() throws Exception {
        var game = controlled();
        var actor = game.seats.getFirst();
        actor.hand.addAll(waiting(16));
        actor.hand.add(45);
        actor.drawn = true;
        game.handWindow();
        var ask = game.asks.get(actor);
        assertTrue(ask.getAsJsonObject("riichi_candidate_cuts").has("45"));
        assertFalse(LocalMatch.choices(ask).contains("hu_self"));
        game.action(actor.id, SalasasaProtocol.declareRiichi(game.id, 45, 13, true, game.tick));
        assertTrue(actor.riichi);
        assertTrue(actor.sideways.getLast());
        game.wall.tiles.addFirst(16);
        game.draw(0, "deal_tile");
        assertTrue(LocalMatch.choices(game.asks.get(actor)).contains("hu_self"));
        assertFalse(game.canCut(actor, 16, 12));
        assertTrue(game.canCut(actor, 16, 13));
        assertThrows(IllegalArgumentException.class, () -> game.action(actor.id,
                SalasasaProtocol.cut("shanxi", game.id, 16, 12, false, game.tick)));
        var pending = game.asks.get(actor);
        game.vote(actor, "gamestate/vote_start", obj("vote_type", "pause"));
        for (var p : game.seats) game.vote(p, "gamestate/vote_response", obj("vote", "agree"));
        assertTrue(game.frozen());
        game.vote(actor, "gamestate/vote_resume", obj());
        for (var p : game.seats) game.vote(p, "gamestate/vote_response", obj("vote", "agree"));
        clock.advance(clock.now + SECONDS.toNanos(5));
        assertFalse(game.frozen());
        game.connection(actor.id, false);
        clock.advance(clock.now + SECONDS.toNanos(60) - 1);
        assertTrue(game.frozen());
        assertSame(pending, game.asks.get(actor));
        clock.advance(clock.now + 1);
        assertFalse(game.frozen());
        assertEquals(50, game.alarms.get(actor).getDelay(MILLISECONDS));
        game.connection(actor.id, true);
        assertSame(pending, game.asks.get(actor));
        assertTrue(actor.riichi);
        game.accept(actor, obj("action", "hu_self"));
        assertEquals(33, actor.score);
        var resumed = restart(game);
        assertEquals(LocalMatch.Phase.READY, resumed.phase);
        resumed.connection(actor.id, true);
        assertEquals(actor.id, resumed.seats.getFirst().id);
        assertEquals(1, resumed.round);
        assertEquals(2, resumed.serial);
        assertEquals(33, resumed.seats.getFirst().score);
        assertEquals(List.of(33), resumed.seats.getFirst().history);
        assertFalse(resumed.seats.getFirst().riichi);
    }

    @Test void kongMustConsumeDrawAndPreserveWaitsIncludingFourthCopy() {
        var game = controlled();
        var p = game.seats.getFirst();
        p.hand.addAll(List.of(41,41,41,21,22,23,31,32,33,37,38,39,16));
        game.shanxiFlow.declare(p);
        p.drawn = true;
        p.hand.add(41);
        assertTrue(game.shanxiFlow.kongPreserves(p, "angang", 41));
        assertFalse(game.shanxiFlow.kongPreserves(p, "gang", 41));
        var changed = game.seats.get(1);
        changed.hand.addAll(List.of(16,16,16,17,18,21,22,23,31,32,33,41,41));
        game.shanxiFlow.declare(changed);
        changed.drawn = true;
        changed.hand.add(16);
        assertFalse(game.shanxiFlow.kongPreserves(changed, "angang", 16));
        var added = game.seats.get(2);
        added.melds.add(List.of(1,41,0,41,0,41));
        added.hand.addAll(List.of(21,22,23,31,32,33,37,38,39,16));
        game.shanxiFlow.declare(added);
        added.drawn = true;
        added.hand.add(41);
        assertTrue(game.shanxiFlow.kongPreserves(added, "jiagang", 41));
        added.hand.set(10, 42);
        assertFalse(game.shanxiFlow.kongPreserves(added, "jiagang", 41));
    }

    @Test void passedRonExpiresAtOwnDrawAndUndeclaredDiscarderCoversAllThreeShares() {
        var game = controlled();
        var p = game.seats.get(2);
        p.hand.addAll(waiting(16));
        assertFalse(game.offeredWin(p, 16, false));
        game.shanxiFlow.declare(p);
        game.source = 0;
        game.lastTile = 16;
        game.claimWindow(false);
        assertTrue(LocalMatch.choices(game.asks.get(p)).contains("hu_second"));
        game.accept(p, obj("action", "pass"));
        assertFalse(game.offeredWin(p, 16, false));
        game.wall.tiles.addFirst(16);
        game.draw(2, "deal_tile");
        assertTrue(game.offeredWin(p, 16, true));
        p.hand.removeLast();
        p.drawn = false;
        assertTrue(game.offeredWin(p, 16, false));
        game.source = 1;
        game.lastTile = 16;
        game.claimWindow(false);
        game.accept(p, obj("action", "hu_first"));
        assertEquals(List.of(0,-23,23,0), game.seats.stream().map(s -> s.score).toList());
        assertEquals(2, saved.settlement().lastWinner());
        var resumed = restart(game);
        resumed.connection(p.id, true);
        assertEquals(2, resumed.round);
        assertEquals(game.seats.get(1).id, resumed.seats.getFirst().id);
        assertEquals(23, resumed.identities.get(p.id).score);
    }

    @ParameterizedTest
    @CsvSource({"true,false,true", "false,false,false", "true,true,false"})
    void exposedKongHasNoChowAndKeepsItsLedgerOnDraw(boolean enabled, boolean ready, boolean covered) {
        var game = controlled();
        game.config.addProperty("shanxi_pao_not_ready", enabled);
        var source = game.seats.getFirst();
        source.riichi = ready;
        source.river.add(16);
        source.sideways.add(false);
        var p = game.seats.get(1);
        p.hand.addAll(List.of(14,15,16,16,16,21,22,23,31,32,33,41,41));
        game.source = 0;
        game.lastTile = 16;
        game.claimWindow(false);
        assertEquals(List.of("peng","gang","pass"), LocalMatch.choices(game.asks.get(p)));
        game.accept(p, obj("action", "gang"));
        assertEquals(1, game.wall.replacements());
        var changes = covered ? List.of(-18,18,0,0) : List.of(-6,18,-6,-6);
        assertEquals(changes, game.seats.stream().map(s -> s.score).toList());
        assertArrayEquals(covered ? new int[]{-23,23,0,0} : new int[]{-11,23,-6,-6},
                game.shanxiFlow.payments(1, 6, 0));
        game.drawEnd("liuju");
        assertEquals(changes, saved.seats().stream().map(RoundCheckpoint.Seat::score).toList());
        var result = game.settlements.getLast().getAsJsonObject("show_result_info");
        assertEquals(1, result.getAsJsonObject("shanxi_info").getAsJsonArray("kongs").size());
    }

    @Test void concealedKongDoublesAndAddedKongChargesOnce() {
        var game = controlled();
        game.shanxiFlow.kong(0, 47, "angang", 0, obj());
        assertEquals(List.of(60,-20,-20,-20), game.seats.stream().map(p -> p.score).toList());
        game.shanxiFlow.kong(0, 17, "jiagang", 0, obj());
        assertEquals(List.of(81,-27,-27,-27), game.seats.stream().map(p -> p.score).toList());
    }

    @Test void botKeepsJokerDefendsAndDeclaresThenDrawDiscards() {
        var view = obj("rule", "shanxi", "joker", 11, "hand", List.of(11,12,16,19,42),
                "seat", 0, "opponent_riichi", List.of(false,true,false,false), "actions", List.of("cut"));
        assertEquals(12, num(BotStrategy.choose(3, view), "TileId", 0));
        view.add("actions", obj("v", List.of("riichi_cut","cut")).get("v"));
        view.add("riichi_candidate_cuts", obj("v", List.of(11,16)).get("v"));
        var move = BotStrategy.choose(2, view);
        assertEquals("riichi_cut", str(move, "action_type", ""));
        assertEquals(16, num(move, "TileId", 0));
        view.getAsJsonArray("opponent_riichi").set(0, new com.google.gson.JsonPrimitive(true));
        view.add("actions", obj("v", List.of("cut")).get("v"));
        assertEquals(4, num(BotStrategy.choose(0, view), "cutIndex", -1));
    }

    @Test void undeclaredAutoPlayOnlyDiscardsLastTileOrPasses() {
        var cutView = obj("rule", "shanxi", "joker", 11, "hand", List.of(11,12,16,19,42),
                "seat", 0, "has_draw_slot", true, "actions", List.of("riichi_cut","cut"),
                "riichi_candidate_cuts", obj("v", List.of(11,16)).get("v"));
        var cut = BotStrategy.choose(0, cutView);
        assertEquals("cut", str(cut, "action_type", ""));
        assertEquals(42, num(cut, "TileId", 0));
        assertEquals(4, num(cut, "cutIndex", -1));
        var claimView = obj("rule", "shanxi", "joker", 11, "hand", List.of(11,12,16,19,42),
                "seat", 0, "offered_tile", 16, "actions", List.of("peng","gang","pass"));
        var claim = BotStrategy.choose(0, claimView);
        assertEquals("pass", str(claim, "action_type", ""));
    }
}
