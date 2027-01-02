package cn.salasasa.local;

import static cn.salasasa.local.Wire.*;
import static org.junit.jupiter.api.Assertions.*;

import cn.salasasa.platform.SalasasaProtocol;
import cn.satori.mahjong.protocol.TableLayout;
import cn.satori.mahjong.protocol.WashizuTiles;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** End-to-end local riichi_washizu coverage with a virtual clock and no external services. */
class WashizuMatchIntegrationTest {
    private final LocalTestClock loop = new LocalTestClock();
    private final List<JsonObject> events = new ArrayList<>();
    private final List<RoundCheckpoint> checkpoints = new ArrayList<>();

    @AfterEach
    void close() {
        loop.shutdownNow();
    }

    private static UUID playerId(int seat) {
        return new UUID(0x57, seat);
    }

    private static Map<UUID, Integer> botTable() {
        var bots = new LinkedHashMap<UUID, Integer>();
        bots.put(playerId(1), 0);
        bots.put(playerId(2), 2);
        bots.put(playerId(3), 3);
        return bots;
    }

    private LocalMatch create(boolean redOpaque, Map<UUID, Integer> bots, int rounds) {
        return create(redOpaque, bots, rounds, new JsonObject());
    }

    private LocalMatch create(boolean redOpaque, Map<UUID, Integer> bots, int rounds, JsonObject overrides) {
        events.clear();
        checkpoints.clear();
        var people = new LinkedHashMap<UUID, String>();
        for (int i = 0; i < 4; i++) people.put(playerId(i), "player" + i);
        var options =
                obj(
                        "random_seed", "5c".repeat(32),
                        "game_round", rounds,
                        "washizu_red_opaque", redOpaque,
                        "bot_speed", "instant",
                        "round_timer", 0,
                        "step_timer", 0,
                        "local_mode", "competitive",
                        "open_tobi", false,
                        "open_xiru", false);
        overrides.entrySet().forEach(entry -> options.add(entry.getKey(), entry.getValue()));
        // Reuse a server checkpoint for deterministic rule scenarios. The competitive creation
        // path, exercised separately below, never accepts a configured wall seed.
        var practiceOptions = options.deepCopy();
        practiceOptions.addProperty("local_mode", "casual");
        var practice = new LocalMatch(loop, ignored -> {}, "riichi_washizu", people, bots, practiceOptions, () -> loop.now);
        practice.start();
        var opening = RoundCheckpoint.capture(practice, false);
        practice.suspendForSave();
        options.remove("random_seed");
        var checkpoint = new RoundCheckpoint(opening.matchId(), opening.preset(), options, opening.seed(),
                opening.round(), opening.serial(), opening.dealer(), opening.honba(), opening.sticks(), opening.tick(),
                opening.seats(), opening.teamRoundDifferences(), opening.previousGold(), opening.withdrawalRevision(),
                null, opening.openingDice());
        var game = LocalMatch.restore(loop, events::add, checkpoint, () -> loop.now, false);
        game.checkpoints = checkpoints::add;
        game.start();
        for (var p : game.seats) if (p.bot < 0) game.connection(p.id, true);
        return game;
    }

    static List<Integer> expectedPublicHand(List<Integer> hand, boolean drawn) {
        int standing = drawn ? hand.size() - 1 : hand.size();
        var visible = new ArrayList<>(hand.subList(0, standing).stream()
                .filter(WashizuTiles::isTransparent).sorted().toList());
        visible.addAll(java.util.Collections.nCopies(standing - visible.size(), 0));
        if (drawn) visible.add(WashizuTiles.isTransparent(hand.getLast()) ? hand.getLast() : 0);
        return visible;
    }

    private static void assertNoSeed(JsonObject packet) {
        String json = packet.toString();
        for (String field : List.of("wallSeed", "random_seed", "master_seed"))
            assertFalse(json.contains("\"" + field + "\""), field);
    }

    @Test
    void competitiveStartAndEndKeepWallSeedOnServer() {
        var people = new LinkedHashMap<UUID, String>();
        for (int i = 0; i < 4; i++) people.put(playerId(i), "player" + i);
        String fixed = "5c".repeat(32);
        var options = obj("random_seed", fixed, "wallSeed", fixed, "master_seed", fixed);
        var game = new LocalMatch(loop, events::add, "riichi_washizu", people, Map.of(), options, () -> loop.now);
        var another = new LocalMatch(loop, ignored -> {}, "riichi_washizu", people, Map.of(), options, () -> loop.now);
        assertNotEquals(new java.math.BigInteger(fixed, 16), game.seed);
        assertNotEquals(game.seed, another.seed);
        game.checkpoints = checkpoints::add;
        game.start();
        assertEquals(game.seed, checkpoints.getLast().seed());
        assertNoSeed(checkpoints.getLast().options());
        assertPrivacy(game);
        game.end();
        assertNotNull(gameEnd(events));
        events.forEach(WashizuMatchIntegrationTest::assertNoSeed);
    }

    // ------------------------------------------------------------------ invariants

    private static List<Integer> tileCodes(LocalMatch game) {
        var all = new ArrayList<Integer>();
        all.addAll(game.wall.tiles);
        for (var p : game.seats) {
            all.addAll(p.hand);
            all.addAll(p.river);
            for (var meld : p.melds)
                for (int i = 1; i < meld.size(); i += 2) all.add(meld.get(i));
        }
        return all;
    }

    private static void assertInvariants(LocalMatch game, boolean redOpaque) {
        assertNotNull(game.wall, "wall missing");
        var all = tileCodes(game);
        assertEquals(136, all.size(), "total physical tile conservation");
        int transparent = 0, opaque = 0;
        Map<Integer, Integer> transparentFaces = new TreeMap<>();
        Map<Integer, Integer> opaqueFaces = new TreeMap<>();
        for (int raw : all) {
            int base = WashizuTiles.baseFace(raw);
            assertTrue(base != 0, "placeholder leaked into physical state");
            boolean valid =
                    base >= 11 && base <= 19
                            || base >= 21 && base <= 29
                            || base >= 31 && base <= 39
                            || base >= 41 && base <= 47
                            || base == 105 || base == 205 || base == 305;
            assertTrue(valid, "invalid tile code " + raw);
            int face = normal(raw);
            if (WashizuTiles.isTransparent(raw)) {
                transparent++;
                transparentFaces.merge(face, 1, Integer::sum);
            } else {
                opaque++;
                opaqueFaces.merge(face, 1, Integer::sum);
            }
        }
        assertEquals(102, transparent, "transparent tile conservation");
        assertEquals(34, opaque, "opaque tile conservation");
        for (int suit = 1; suit <= 3; suit++)
            for (int rank = 1; rank <= 9; rank++)
                assertFaceDistribution(10 * suit + rank, transparentFaces, opaqueFaces);
        for (int honor = 41; honor <= 47; honor++)
            assertFaceDistribution(honor, transparentFaces, opaqueFaces);
        for (int red : List.of(105, 205, 305)) {
            long redTransparent = all.stream()
                    .filter(t -> WashizuTiles.baseFace(t) == red && WashizuTiles.isTransparent(t))
                    .count();
            long redOpaqueCount = all.stream()
                    .filter(t -> WashizuTiles.baseFace(t) == red && !WashizuTiles.isTransparent(t))
                    .count();
            if (redOpaque) {
                assertEquals(0, redTransparent, "red five must be the opaque copy");
                assertEquals(1, redOpaqueCount, "red five opaque copy");
            } else {
                assertEquals(1, redTransparent, "red five must be transparent");
                assertEquals(0, redOpaqueCount, "red five transparent copy");
                long plainOpaque = all.stream()
                        .filter(t -> normal(t) == red / 100 * 10 + 5)
                        .filter(t -> !WashizuTiles.isRed(t) && !WashizuTiles.isTransparent(t))
                        .count();
                assertEquals(1, plainOpaque, "plain five opaque copy");
            }
        }
        for (int raw : game.wall.indicators(false)) {
            assertTrue(game.wall.tiles.contains(raw), "dora indicator missing from dead wall: " + raw);
            assertTrue(WashizuTiles.baseFace(raw) != 0, "invalid dora indicator " + raw);
        }
        for (int raw : game.wall.indicators(true)) {
            assertTrue(game.wall.tiles.contains(raw), "ura indicator missing from dead wall: " + raw);
            assertTrue(WashizuTiles.baseFace(raw) != 0, "invalid ura indicator " + raw);
        }
        for (int i = 0; i < game.wall.indicators(false).size(); i++)
            assertEquals(
                    WashizuTiles.isTransparent(game.wall.indicators(false).get(i)),
                    WashizuTiles.isTransparent(game.wall.dora.get(i)),
                    "dora flag mismatch " + i);
    }

    private static void assertFaceDistribution(
            int face, Map<Integer, Integer> transparentFaces, Map<Integer, Integer> opaqueFaces) {
        assertEquals(3, transparentFaces.getOrDefault(face, 0), "transparent face " + face);
        assertEquals(1, opaqueFaces.getOrDefault(face, 0), "opaque face " + face);
    }

    private static List<Integer> washizuMask(List<Integer> mask) {
        if (mask.size() != 8 || mask.get(0) != 2 || mask.get(6) != 2) return mask;
        var result = new ArrayList<Integer>(mask.size());
        for (int i = 0; i < mask.size(); i += 2) {
            int flag = mask.get(i);
            int raw = mask.get(i + 1);
            if (!WashizuTiles.isTransparent(raw)) raw = 0;
            result.add(flag);
            result.add(raw);
        }
        return result;
    }

    private static List<List<Integer>> expectedMaskedMelds(List<List<Integer>> melds) {
        var result = new ArrayList<List<Integer>>();
        for (var mask : melds) result.add(washizuMask(mask));
        return result;
    }

    private static void assertRows(LocalMatch game, JsonArray rows, int viewer, boolean publicView) {
        boolean casual = game.casual;
        for (int seat = 0; seat < 4; seat++) {
            var player = game.seats.get(seat);
            var row = rows.get(seat).getAsJsonObject();
            assertEquals(player.hand.size(), row.get("hand_tiles_count").getAsInt(), "hand count");
            var hand = ints(row.getAsJsonArray("hand_tiles"));
            assertEquals(player.hand.size(), hand.size(), "hand_tiles size");
            var expected = seat == viewer ? player.hand : expectedPublicHand(player.hand, player.drawn);
            if (seat != viewer && casual) {
                int standing = player.hand.size() - (player.drawn && !player.hand.isEmpty() ? 1 : 0);
                expected = new ArrayList<>(player.hand.subList(0, standing).stream().sorted().toList());
                if (standing < player.hand.size()) expected.add(player.hand.getLast());
            }
            assertEquals(expected, hand, (publicView ? "public" : "viewer " + viewer) + " seat " + seat);
            if (!publicView && !casual && seat != viewer && player.drawn && !player.hand.isEmpty()) {
                int drawn = player.hand.getLast();
                assertEquals(WashizuTiles.isTransparent(drawn) ? drawn : 0, hand.getLast(),
                        "14th drawn tile must stay masked when opaque");
            }
            boolean ownRow = !publicView && seat == viewer;
            assertEquals(ownRow, row.has("local_hand_layout"));
            var masks = new ArrayList<List<Integer>>();
            for (var m : row.getAsJsonArray("combination_mask")) masks.add(ints(m.getAsJsonArray()));
            if (ownRow) {
                assertEquals(player.melds, masks, "own combination_mask");
            } else if (publicView || !casual) {
                assertEquals(expectedMaskedMelds(player.melds), masks, "masked combination_mask");
                for (var mask : masks)
                    for (int i = 0; i < mask.size(); i += 2)
                        if (mask.get(i) == 2)
                            assertTrue(mask.get(i + 1) == 0
                                            || WashizuTiles.isTransparent(mask.get(i + 1)),
                                    "face-down opaque meld tile leaked: " + mask);
            }
        }
    }

    private static List<Integer> visibleIndicators(JsonObject info) {
        var result = new ArrayList<Integer>(ints(info.getAsJsonArray("dora_indicators")));
        result.addAll(ints(info.getAsJsonArray("kan_dora_indicators")));
        return result;
    }

    private static void assertPrivacy(LocalMatch game) {
        assertNotNull(game.wall);
        var expectedDora = game.wall.indicators(false);
        for (int viewer = 0; viewer < 4; viewer++) {
            var info = game.snapshot(game.seats.get(viewer)).getAsJsonObject("game_info");
            assertNoSeed(info);
            assertEquals(visibleIndicators(info), expectedDora, "viewer dora flags");
            assertRows(game, info.getAsJsonArray("players_info"), viewer, false);
        }
        var pub = game.publicSnapshot();
        assertNoSeed(pub);
        assertEquals(visibleIndicators(pub), expectedDora, "public dora flags");
        assertRows(game, pub.getAsJsonArray("players_info"), -1, true);
    }

    /** Runs the in-seat client's packet entry point without starting Minecraft. */
    private void assertSeatedClient(JsonObject snapshot, TablePlayer recipient, LocalMatch game)
            throws ReflectiveOperationException {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var boardClass = Class.forName("cn.satori.mahjong.client.PlayBoard");
        var constructor = boardClass.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        var board = constructor.newInstance((Object) null);
        var accept = boardClass.getDeclaredMethod("accept", JsonObject.class);
        accept.setAccessible(true);
        accept.invoke(board, snapshot);
        for (var event : events) {
            if (!recipient.id.toString().equals(str(event, "player", ""))) continue;
            var packet = event.getAsJsonObject("packet");
            if (packet.has("do_action_info")) accept.invoke(board, packet);
        }
        var seats = boardClass.getDeclaredField("seats");
        seats.setAccessible(true);
        var projected = (Object[]) seats.get(board);
        for (int i = 0; i < projected.length; i++) {
            var player = game.seats.get(i);
            if (player == recipient) continue;
            var hand = projected[i].getClass().getDeclaredField("hand");
            hand.setAccessible(true);
            var draw = projected[i].getClass().getDeclaredField("draw");
            draw.setAccessible(true);
            assertEquals(expectedPublicHand(player.hand, player.drawn), hand.get(projected[i]), "client hand seat " + i);
            assertEquals(player.drawn, draw.getBoolean(projected[i]), "client draw slot seat " + i);
        }
    }

    @Test
    void seatedClientReceivesAndRemovesTransparentDrawAndOpaqueDrawIndependently()
            throws ReflectiveOperationException {
        var game = create(true, Map.of(), 1);
        var recipient = game.seats.get(0);
        var actor = game.seats.get(1);
        game.clearWindow();
        for (boolean transparent : List.of(true, false)) {
            int index = java.util.stream.IntStream.range(0, game.wall.remaining())
                    .filter(i -> WashizuTiles.isTransparent(game.wall.tiles.get(i)) == transparent)
                    .findFirst().orElseThrow();
            java.util.Collections.swap(game.wall.tiles, 0, index);
            events.clear();
            var beforeDraw = game.snapshot(recipient);
            game.draw(1, "deal_tile");
            var packet = events.stream().filter(e -> recipient.id.toString().equals(str(e, "player", "")))
                    .map(e -> e.getAsJsonObject("packet")).filter(e -> e.has("do_action_info")).findFirst().orElseThrow();
            var draw = packet.getAsJsonObject("do_action_info");
            assertEquals(transparent ? actor.hand.getLast() : 0, num(draw, "deal_tile", -1));
            assertFalse(draw.has("local_hand_tiles"));
            assertSeatedClient(beforeDraw, recipient, game);
            cutAt(game, actor, actor.hand.size() - 1);
            assertSeatedClient(beforeDraw, recipient, game);
            if (game.phase == LocalMatch.Phase.CLAIM) passClaims(game);
            game.clearWindow();
        }
    }

    // -------------------------------------------------------------- action helpers

    private static JsonObject actionPacket(LocalMatch game, String action) {
        return SalasasaProtocol.action("riichi", game.id, action, 0, 0, null, null, game.tick, null);
    }

    @Test
    void kokushiCanRobAnOpaqueAnkanWithoutReceivingItsRawTile() {
        var game = create(true, Map.of(), 1);
        game.clearWindow();
        game.detail.addProperty("kokushi_ankan_ron", true);
        var owner = game.seats.get(0);
        var claimant = game.seats.get(1);
        int tile = findFaceWithAllCopiesInPool(game, 41, 47);
        var orphans = List.of(11, 19, 21, 29, 31, 39, 41, 42, 43, 44, 45, 46, 47).stream()
                .filter(face -> face != tile).map(WashizuMatchIntegrationTest::any)
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        orphans.add(any(11));
        arrangeHands(game, Map.of(owner, List.of(op(tile), tr(tile), tr(tile), tr(tile)), claimant, orphans), 0);
        java.util.Collections.swap(owner.hand, 0, owner.hand.size() - 1);
        game.turn = 0;
        game.handWindow();
        events.clear();
        sendAction(game, owner, "angang", tile);
        assertTrue(LocalMatch.choices(game.asks.get(claimant)).contains("hu_first"));
        var offer = events.stream().filter(e -> claimant.id.toString().equals(str(e, "player", "")))
                .map(e -> e.getAsJsonObject("packet")).filter(e -> e.has("ask_other_action_info"))
                .findFirst().orElseThrow().getAsJsonObject("ask_other_action_info");
        assertEquals(0, num(offer, "cut_tile", -1));
        sendAction(game, claimant, "hu_first", 0);
        if (game.phase == LocalMatch.Phase.CLAIM) passClaims(game);
        var win = resultWithClass(events, "hu_first");
        assertNotNull(win);
        assertEquals(0, num(win, "hepai_tile", -1));
        assertEquals(0, ints(win.getAsJsonArray("hepai_player_hand")).getLast());
    }

    private static void sendAction(LocalMatch game, TablePlayer player, String action, int target) {
        var packet = actionPacket(game, action);
        if (target != 0) packet.addProperty("targetTile", target);
        game.action(player.id, packet);
    }

    private static JsonObject cutPacket(LocalMatch game, TablePlayer player, int index) {
        int raw = player.hand.get(index);
        boolean fromDraw = player.drawn && index == player.hand.size() - 1;
        var packet = SalasasaProtocol.cut("riichi", game.id, raw, index, fromDraw, game.tick);
        packet.addProperty("local_hand_index", index);
        return packet;
    }

    private static JsonObject riichiPacket(LocalMatch game, TablePlayer player, int index) {
        int raw = player.hand.get(index);
        boolean fromDraw = player.drawn && index == player.hand.size() - 1;
        var packet = SalasasaProtocol.declareRiichi(game.id, raw, index, fromDraw, game.tick);
        packet.addProperty("local_hand_index", index);
        return packet;
    }

    private static void cutAt(LocalMatch game, TablePlayer player, int index) {
        game.action(player.id, cutPacket(game, player, index));
    }

    private static void riichiCutAt(LocalMatch game, TablePlayer player, int index) {
        game.action(player.id, riichiPacket(game, player, index));
    }

    private static int findIndex(TablePlayer player, int face) {
        for (int i = player.hand.size() - 1; i >= 0; i--)
            if (normal(player.hand.get(i)) == face) return i;
        throw new AssertionError("tile " + face + " not in hand " + player.hand);
    }

    private static void cutFace(LocalMatch game, TablePlayer player, int face) {
        cutAt(game, player, findIndex(player, face));
    }

    private static void passClaims(LocalMatch game) {
        for (var p : List.copyOf(game.asks.keySet())) {
            if (!game.asks.containsKey(p)) continue;
            var choices = LocalMatch.choices(game.asks.get(p));
            if (!choices.contains("pass"))
                throw new AssertionError("no pass choice for " + p + " " + choices);
            sendAction(game, p, "pass", 0);
        }
    }

    private JsonObject decide(LocalMatch game, TablePlayer player, JsonObject ask) {
        var choices = LocalMatch.choices(ask);
        if (game.phase == LocalMatch.Phase.READY) return actionPacket(game, "ready");
        if (game.phase == LocalMatch.Phase.CLAIM) {
            for (String preferred :
                    List.of("hu_first", "hu_second", "hu_third", "gang", "peng",
                            "chi_left", "chi_mid", "chi_right"))
                if (choices.contains(preferred)) return actionPacket(game, preferred);
            return actionPacket(game, "pass");
        }
        if (choices.contains("hu_self")) return actionPacket(game, "hu_self");
        if (choices.contains("riichi_cut") && !player.riichi) {
            var candidates = ask.get("riichi_candidate_cuts");
            if (candidates != null && candidates.isJsonObject()) {
                for (var key : candidates.getAsJsonObject().keySet()) {
                    int raw = Integer.parseInt(key);
                    for (int i = 0; i < player.hand.size(); i++)
                        if (player.hand.get(i) == raw) return riichiPacket(game, player, i);
                }
            }
        }
        if (choices.contains("cut")) {
            var forbidden = ints(ask.getAsJsonArray("forbidden_cut_tiles"));
            for (int i = player.hand.size() - 1; i >= 0; i--)
                if (!forbidden.contains(normal(player.hand.get(i))))
                    return cutPacket(game, player, i);
            return cutPacket(game, player, player.hand.size() - 1);
        }
        if (choices.contains("pass")) return actionPacket(game, "pass");
        return actionPacket(game, choices.getFirst());
    }

    private boolean step(LocalMatch game, UUID human) throws Exception {
        var p = game.identities.get(human);
        var ask = game.asks.get(p);
        if (ask != null) {
            game.action(human, decide(game, p, ask));
            return true;
        }
        return loop.stepTo(loop.now);
    }

    private void drive(LocalMatch game, UUID human, boolean redOpaque, BooleanSupplier stop)
            throws Exception {
        int guard = 0;
        while (!stop.getAsBoolean() && game.phase != LocalMatch.Phase.FINISHED) {
            assertTrue(guard++ < 40000, "match did not converge");
            assertInvariants(game, redOpaque);
            assertPrivacy(game);
            assertTrue(step(game, human), "no progress while waiting for " + game.phase);
        }
    }

    private static List<JsonObject> results(List<JsonObject> events) {
        var result = new ArrayList<JsonObject>();
        for (var event : events) {
            if (!event.has("packet")) continue;
            var packet = event.getAsJsonObject("packet");
            if (packet.has("show_result_info"))
                result.add(packet.getAsJsonObject("show_result_info").deepCopy());
        }
        return result;
    }

    private static JsonObject gameEnd(List<JsonObject> events) {
        for (int i = events.size() - 1; i >= 0; i--) {
            var event = events.get(i);
            if (!event.has("packet")) continue;
            var packet = event.getAsJsonObject("packet");
            if (packet.has("game_end_info")) return packet.getAsJsonObject("game_end_info");
        }
        throw new AssertionError("game_end_info missing");
    }

    private static JsonObject resultWithClass(List<JsonObject> events, String huClass) {
        for (var result : results(events))
            if (str(result, "hu_class", "").equals(huClass)) return result;
        return null;
    }

    // -------------------------------------------------------------- tile setup

    private record Want(int face, Boolean transparent) {}

    private static Want any(int face) {
        return new Want(face, null);
    }

    private static Want tr(int face) {
        return new Want(face, true);
    }

    private static Want op(int face) {
        return new Want(face, false);
    }

    private static boolean matches(int raw, Want want) {
        return want == null
                || normal(raw) == want.face
                        && (want.transparent == null
                                || WashizuTiles.isTransparent(raw) == want.transparent);
    }

    private static int take(List<Integer> pool, Want want) {
        for (int i = 0; i < pool.size(); i++)
            if (matches(pool.get(i), want)) return pool.remove(i);
        throw new AssertionError("missing tile " + want + " in pool of " + pool.size());
    }

    private static void arrangeHands(
            LocalMatch game, Map<TablePlayer, List<Want>> wanted, int drawnSeat) {
        arrangeHands(game, wanted, Map.of(), drawnSeat);
    }

    /**
     * Rearrange selected hands and the live wall while preserving every raw tile code and the
     * dead wall. Selected hands are padded to their target size from the remaining pool;
     * unspecified seats keep their exact existing tiles.
     */
    private static void arrangeHands(
            LocalMatch game,
            Map<TablePlayer, List<Want>> wanted,
            Map<TablePlayer, Integer> targetSizes,
            int drawnSeat) {
        int liveCount = game.wall.remaining();
        var old = new ArrayList<List<Integer>>();
        var pool = new ArrayList<Integer>();
        for (var p : game.seats) {
            var hand = new ArrayList<>(p.hand);
            old.add(hand);
            pool.addAll(hand);
        }
        for (int i = 0; i < liveCount; i++) pool.add(game.wall.tiles.get(i));
        int oldTotal = old.stream().mapToInt(List::size).sum();
        int newTotal = 0;
        var hands = new ArrayList<List<Integer>>();
        for (int seat = 0; seat < 4; seat++) {
            var p = game.seats.get(seat);
            int target = targetSizes.getOrDefault(p, old.get(seat).size());
            var hand = new ArrayList<Integer>();
            if (wanted.containsKey(p)) {
                for (var want : wanted.get(p)) hand.add(take(pool, want));
            } else {
                for (int raw : old.get(seat)) {
                    if (hand.size() >= target) break;
                    if (pool.remove(Integer.valueOf(raw))) hand.add(raw);
                    else hand.add(take(pool, null));
                }
            }
            while (hand.size() < target) hand.add(take(pool, null));
            if (hand.size() != target)
                throw new AssertionError("hand " + seat + " size " + hand.size() + " != " + target);
            hands.add(hand);
            newTotal += hand.size();
        }
        assertEquals(oldTotal, newTotal, "total hand tile count must stay constant");
        assertEquals(liveCount, pool.size(), "live wall size changed");
        for (int seat = 0; seat < 4; seat++) {
            var p = game.seats.get(seat);
            p.hand.clear();
            p.hand.addAll(hands.get(seat));
            p.drawn = seat == drawnSeat;
        }
        for (int i = 0; i < liveCount; i++) game.wall.tiles.set(i, pool.get(i));
    }

    private static int findFaceWithAllCopiesInPool(LocalMatch game) {
        return findFaceWithAllCopiesInPool(game, 11, 47);
    }

    private static int findFaceWithAllCopiesInPool(LocalMatch game, int first, int last) {
        int liveCount = game.wall.remaining();
        var pool = new ArrayList<Integer>();
        for (var p : game.seats) pool.addAll(p.hand);
        for (int i = 0; i < liveCount; i++) pool.add(game.wall.tiles.get(i));
        for (int face = first; face <= last; face++) {
            int rank = face % 10;
            if (rank < 1 || rank > 9) continue;
            final int f = face;
            long count = pool.stream().filter(t -> normal(t) == f).count();
            long transparent = pool.stream()
                    .filter(t -> normal(t) == f && WashizuTiles.isTransparent(t))
                    .count();
            if (count == 4 && transparent == 3) return face;
        }
        throw new AssertionError("no full face available outside the dead wall");
    }

    /** Replace a dead-wall indicator with a real flagged tile from the live wall or a hand. */
    private static int setIndicator(LocalMatch game, int index, boolean ura, int face) {
        int topSlot = game.wall.indicatorSlots.get(index);
        int deadIndex = game.wall.slots.indexOf(ura ? topSlot + 1 : topSlot);
        assertTrue(deadIndex >= 0);
        int liveCount = game.wall.remaining();
        int sourceSeat = -2;
        int sourceIndex = -1;
        int chosen = 0;
        for (int pass = 0; pass < 2 && sourceIndex < 0; pass++) {
            boolean preferTransparent = pass == 0;
            for (int i = 0; i < liveCount && sourceIndex < 0; i++) {
                int raw = game.wall.tiles.get(i);
                if (normal(raw) != face) continue;
                if (preferTransparent && !WashizuTiles.isTransparent(raw)) continue;
                sourceSeat = -1;
                sourceIndex = i;
                chosen = raw;
            }
            for (int s = 0; s < 4 && sourceIndex < 0; s++) {
                var hand = game.seats.get(s).hand;
                for (int i = 0; i < hand.size(); i++) {
                    int raw = hand.get(i);
                    if (normal(raw) != face) continue;
                    if (preferTransparent && !WashizuTiles.isTransparent(raw)) continue;
                    sourceSeat = s;
                    sourceIndex = i;
                    chosen = raw;
                    break;
                }
            }
        }
        assertTrue(sourceIndex >= 0, "indicator tile face " + face + " not found");
        int old = game.wall.tiles.get(deadIndex);
        if (sourceSeat == -1) {
            game.wall.tiles.set(sourceIndex, old);
        } else {
            game.seats.get(sourceSeat).hand.set(sourceIndex, old);
        }
        game.wall.tiles.set(deadIndex, chosen);
        if (ura) game.wall.ura.set(index, chosen);
        else game.wall.dora.set(index, chosen);
        return chosen;
    }

    private static List<Want> waitingRiichiHand() {
        return List.of(
                any(12), any(13), any(14),
                any(22), any(23), any(24),
                any(33), any(34), any(35),
                any(36), any(37),
                any(28), any(28));
    }

    // --------------------------------------------------------------- tests

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void fullWashizuMatchOnVirtualClockKeepsConservationPrivacyAndRedOpaqueDistribution(
            boolean redOpaque) throws Exception {
        var game = create(redOpaque, botTable(), 1);
        assertEquals(2, game.wall.openingDice.size(), "opening dice roll");
        assertEquals(83, game.wall.tiles.size());
        assertEquals(69, game.wall.remaining());
        assertEquals(14, game.seats.get(0).hand.size());
        assertEquals(13, game.seats.get(1).hand.size());
        assertTrue(game.seats.get(0).drawn);

        drive(game, playerId(0), redOpaque, () -> false);
        assertEquals(LocalMatch.Phase.FINISHED, game.phase);
        assertInvariants(game, redOpaque);
        assertTrue(events.stream().anyMatch(e -> e.has("packet")
                && e.getAsJsonObject("packet").has("game_end_info")), "game_end_info missing");
        assertTrue(events.stream()
                .filter(e -> e.has("packet"))
                .map(e -> e.getAsJsonObject("packet"))
                .anyMatch(p -> p.has("show_result_info")
                        && (str(p.getAsJsonObject("show_result_info"), "hu_class", "").startsWith("hu_")
                                || str(p.getAsJsonObject("show_result_info"), "hu_class", "")
                                        .equals("ryuukyoku"))),
                "at least one completed hand");
    }

    @Test
    void chiAndPonThroughRealClaimsPreserveFlagsAndHideOpaqueHands() throws ReflectiveOperationException {
        // Chi from the left seat.
        var chi = create(true, Map.of(), 1);
        chi.clearWindow();
        var discarder = chi.seats.get(0);
        var caller = chi.seats.get(1);
        var wants = new LinkedHashMap<TablePlayer, List<Want>>();
        wants.put(discarder, List.of(tr(23)));
        wants.put(caller, List.of(tr(21), op(22)));
        arrangeHands(chi, wants, 0);
        chi.turn = 0;
        chi.handWindow();
        var chiViewer = chi.seats.get(3);
        var beforeChi = chi.snapshot(chiViewer);
        events.clear();
        int discardedRaw = discarder.hand.get(0);
        cutAt(chi, discarder, 0);
        assertEquals(LocalMatch.Phase.CLAIM, chi.phase);
        assertInvariants(chi, true);
        assertPrivacy(chi);
        assertTrue(chi.asks.containsKey(caller), "chi prompt missing");
        for (var p : List.copyOf(chi.asks.keySet()))
            sendAction(chi, p, p == caller ? "chi_left" : "pass", 0);
        assertEquals(1, caller.melds.size());
        var chiMask = caller.melds.getFirst();
        assertEquals(6, chiMask.size());
        var chiTiles = new ArrayList<Integer>();
        for (int i = 1; i < chiMask.size(); i += 2) chiTiles.add(chiMask.get(i));
        assertEquals(List.of(21, 22, 23), chiTiles.stream().map(Wire::normal).sorted().toList());
        assertTrue(chiTiles.stream().anyMatch(WashizuTiles::isTransparent));
        assertTrue(chiTiles.stream().anyMatch(t -> !WashizuTiles.isTransparent(t)));
        assertTrue(chiTiles.contains(discardedRaw), "claimed discard keeps its exact flag");
        assertFalse(discarder.river.contains(discardedRaw));
        assertTrue(discarder.oldRiver.contains(discardedRaw));
        assertInvariants(chi, true);
        assertPrivacy(chi);
        assertSeatedClient(beforeChi, chiViewer, chi);
        chi.clearWindow();

        // Pon keeps mixed physical copies from both hands.
        var pon = create(true, Map.of(), 1);
        pon.clearWindow();
        var source = pon.seats.get(0);
        var ponCaller = pon.seats.get(2);
        var ponWants = new LinkedHashMap<TablePlayer, List<Want>>();
        ponWants.put(source, List.of(op(38)));
        ponWants.put(ponCaller, List.of(tr(38), tr(38)));
        arrangeHands(pon, ponWants, 0);
        pon.turn = 0;
        pon.handWindow();
        var ponViewer = pon.seats.get(3);
        var beforePon = pon.snapshot(ponViewer);
        events.clear();
        int ponDiscard = source.hand.get(0);
        cutAt(pon, source, 0);
        assertTrue(pon.asks.containsKey(ponCaller), "pon prompt missing");
        for (var p : List.copyOf(pon.asks.keySet()))
            sendAction(pon, p, p == ponCaller ? "peng" : "pass", 0);
        assertEquals(1, ponCaller.melds.size());
        var ponMask = ponCaller.melds.getFirst();
        var ponTiles = new ArrayList<Integer>();
        for (int i = 1; i < ponMask.size(); i += 2) ponTiles.add(ponMask.get(i));
        assertTrue(ponTiles.stream().allMatch(t -> normal(t) == 38));
        assertTrue(ponTiles.contains(ponDiscard));
        assertTrue(ponTiles.stream().anyMatch(WashizuTiles::isTransparent));
        assertTrue(ponTiles.stream().anyMatch(t -> !WashizuTiles.isTransparent(t)));
        assertInvariants(pon, true);
        assertPrivacy(pon);
        assertSeatedClient(beforePon, ponViewer, pon);
        pon.clearWindow();
    }

    @Test
    void mingGangAnGangAndAddedKongThroughRealActionsKeepFlagsAndMaskConcealedKong()
            throws ReflectiveOperationException {
        // Daiminkan claim, replacement draw and dora flip.
        var ming = create(true, Map.of(), 1);
        ming.clearWindow();
        var source = ming.seats.get(0);
        var caller = ming.seats.get(1);
        int mingFace = findFaceWithAllCopiesInPool(ming);
        var wants = new LinkedHashMap<TablePlayer, List<Want>>();
        wants.put(source, List.of(tr(mingFace)));
        wants.put(caller, List.of(tr(mingFace), tr(mingFace), op(mingFace)));
        arrangeHands(ming, wants, 0);
        ming.turn = 0;
        ming.handWindow();
        var mingViewer = ming.seats.get(3);
        var beforeMing = ming.snapshot(mingViewer);
        events.clear();
        cutAt(ming, source, 0);
        assertTrue(ming.asks.containsKey(caller), "gang prompt missing");
        for (var p : List.copyOf(ming.asks.keySet()))
            sendAction(ming, p, p == caller ? "gang" : "pass", 0);
        assertEquals(1, caller.melds.size());
        var gangMask = caller.melds.getFirst();
        var gangTiles = new ArrayList<Integer>();
        for (int i = 1; i < gangMask.size(); i += 2) gangTiles.add(gangMask.get(i));
        assertEquals(4, gangTiles.size());
        assertTrue(gangTiles.stream().allMatch(t -> normal(t) == mingFace));
        assertEquals(3, gangTiles.stream().filter(WashizuTiles::isTransparent).count());
        assertEquals(1, gangTiles.stream().filter(t -> !WashizuTiles.isTransparent(t)).count());
        assertEquals(1, ming.wall.replacements());
        assertInvariants(ming, true);
        assertPrivacy(ming);
        assertSeatedClient(beforeMing, mingViewer, ming);
        ming.clearWindow();

        // Ankan: even an opaque middle tile stays hidden, while a transparent draw is consumed.
        var ankan = create(true, Map.of(), 1);
        ankan.clearWindow();
        int ankanFace = findFaceWithAllCopiesInPool(ankan);
        var owner = ankan.seats.get(0);
        arrangeHands(
                ankan,
                Map.of(owner, List.of(tr(ankanFace), op(ankanFace), tr(ankanFace), tr(ankanFace))),
                0);
        java.util.Collections.swap(owner.hand, 3, owner.hand.size() - 1);
        ankan.turn = 0;
        ankan.handWindow();
        var ask = ankan.asks.get(owner);
        assertNotNull(ask);
        assertTrue(LocalMatch.choices(ask).contains("angang"));
        var ankanViewer = ankan.seats.get(2);
        var beforeAnkan = ankan.snapshot(ankanViewer);
        events.clear();
        sendAction(ankan, owner, "angang", ankanFace);
        assertEquals(1, owner.melds.size());
        var ankanMask = owner.melds.getFirst();
        assertEquals(8, ankanMask.size());
        assertEquals(List.of(2, 0, 0, 2),
                List.of(ankanMask.get(0), ankanMask.get(2), ankanMask.get(4), ankanMask.get(6)));
        assertFalse(WashizuTiles.isTransparent(ankanMask.get(3)),
                "middle hand copy was opaque: " + ankanMask);
        assertTrue(WashizuTiles.isTransparent(ankanMask.get(7)),
                "fourth hand copy was transparent: " + ankanMask);
        assertInvariants(ankan, true);
        assertPrivacy(ankan);
        var ownerInfo = ankan.snapshot(owner).getAsJsonObject("game_info");
        var ownerMask = ints(ownerInfo.getAsJsonArray("players_info").get(0).getAsJsonObject()
                .getAsJsonArray("combination_mask").get(0).getAsJsonArray());
        assertEquals(ankanMask, ownerMask, "owner sees the complete ankan");
        for (int viewer = 1; viewer < 4; viewer++) {
            var info = ankan.snapshot(ankan.seats.get(viewer)).getAsJsonObject("game_info");
            var opponentMask = ints(info.getAsJsonArray("players_info").get(0).getAsJsonObject()
                    .getAsJsonArray("combination_mask").get(0).getAsJsonArray());
            assertEquals(washizuMask(ankanMask), opponentMask, "masked ankan for viewer " + viewer);
            assertEquals(2, opponentMask.get(0));
            assertEquals(2, opponentMask.get(6));
            assertEquals(ankanMask.get(7), opponentMask.get(7),
                    "transparent ankan tile stays visible");
        }
        var pubMask = ints(ankan.publicSnapshot().getAsJsonArray("players_info").get(0).getAsJsonObject()
                .getAsJsonArray("combination_mask").get(0).getAsJsonArray());
        assertEquals(washizuMask(ankanMask), pubMask, "masked ankan for bystanders");
        assertEquals(ankanMask.get(7), pubMask.get(7));
        boolean sawMaskedActivity = false;
        for (var event : events) {
            if (!event.has("packet")) continue;
            var packet = event.getAsJsonObject("packet");
            if (!packet.has("do_action_info")) continue;
            var action = packet.getAsJsonObject("do_action_info");
            if (!action.has("combination_mask")) continue;
            var mask = ints(action.getAsJsonArray("combination_mask"));
            if (mask.size() != 8) continue;
            if (event.get("player").getAsString().equals(owner.id.toString())) {
                assertEquals(ankanMask, mask, "actor activity keeps full mask");
                assertEquals("G" + ankanFace, action.get("combination_target").getAsString());
            } else {
                assertEquals(washizuMask(ankanMask), mask, "masked ankan activity");
                assertFalse(action.has("combination_target"));
                assertFalse(action.has("local_hand_tiles"));
                sawMaskedActivity = true;
            }
        }
        assertTrue(sawMaskedActivity, "no opponent angang activity observed");
        assertSeatedClient(beforeAnkan, ankanViewer, ankan);
        ankan.clearWindow();

        // Added kong upgrades a real pung and keeps every raw copy.
        var kakan = create(true, Map.of(), 1);
        kakan.clearWindow();
        var ponSource = kakan.seats.get(0);
        var upgrade = kakan.seats.get(1);
        var kWants = new LinkedHashMap<TablePlayer, List<Want>>();
        kWants.put(ponSource, List.of(tr(31)));
        kWants.put(upgrade, List.of(tr(31), op(31)));
        arrangeHands(kakan, kWants, 0);
        kakan.turn = 0;
        kakan.handWindow();
        cutAt(kakan, ponSource, 0);
        assertTrue(kakan.asks.containsKey(upgrade), "pung prompt missing");
        for (var p : List.copyOf(kakan.asks.keySet()))
            sendAction(kakan, p, p == upgrade ? "peng" : "pass", 0);
        assertEquals(1, upgrade.melds.size());
        var pungTiles = new ArrayList<Integer>();
        for (int i = 1; i < upgrade.melds.getFirst().size(); i += 2)
            pungTiles.add(upgrade.melds.getFirst().get(i));
        assertEquals(3, pungTiles.size());
        // A real post-claim discard clears the kuikae lock and returns to a normal draw turn.
        assertTrue(kakan.asks.containsKey(upgrade), "post-peng discard prompt missing");
        cutAt(kakan, upgrade, 0);
        if (kakan.phase == LocalMatch.Phase.CLAIM) passClaims(kakan);
        kakan.clearWindow();
        arrangeHands(kakan, Map.of(upgrade, List.of(any(31))),
                Map.of(upgrade, 11, kakan.seats.get(2), 13), 1);
        java.util.Collections.swap(upgrade.hand, 0, upgrade.hand.size() - 1);
        kakan.turn = 1;
        kakan.handWindow();
        var kakanAsk = kakan.asks.get(upgrade);
        assertNotNull(kakanAsk);
        assertTrue(LocalMatch.choices(kakanAsk).contains("jiagang"), kakanAsk.toString());
        var kakanViewer = kakan.seats.get(3);
        var beforeKakan = kakan.snapshot(kakanViewer);
        events.clear();
        sendAction(kakan, upgrade, "jiagang", 31);
        for (var p : List.copyOf(kakan.asks.keySet())) {
            if (p == upgrade) continue;
            var choices = LocalMatch.choices(kakan.asks.get(p));
            if (choices.contains("pass")) sendAction(kakan, p, "pass", 0);
            else sendAction(kakan, p, choices.getFirst(), 0);
        }
        assertEquals(1, upgrade.melds.size());
        var upgradedMask = upgrade.melds.getFirst();
        assertEquals(8, upgradedMask.size());
        assertTrue(upgradedMask.stream().anyMatch(v -> v == 3), "added tile flag 3");
        var upgradedTiles = new ArrayList<Integer>();
        for (int i = 1; i < upgradedMask.size(); i += 2) upgradedTiles.add(upgradedMask.get(i));
        assertTrue(upgradedTiles.stream().allMatch(t -> normal(t) == 31));
        assertTrue(upgradedTiles.containsAll(pungTiles), "added kong retained original raw copies");
        assertEquals(3, upgradedTiles.stream().filter(WashizuTiles::isTransparent).count());
        assertEquals(1, upgradedTiles.stream().filter(t -> !WashizuTiles.isTransparent(t)).count());
        assertEquals(1, kakan.wall.replacements());
        assertInvariants(kakan, true);
        assertPrivacy(kakan);
        assertSeatedClient(beforeKakan, kakanViewer, kakan);
        kakan.clearWindow();
    }

    @Test
    void riichiWinWithDoraAndUraMatchesStandardScoringAndKeepsFlags() {
        var game = create(true, Map.of(), 1);
        game.clearWindow();
        // Indicator 36 => dora 37 (in the waiting hand); ura indicator 27 => ura dora 28 (pair).
        int doraIndicator = setIndicator(game, 0, false, 36);
        int uraIndicator = setIndicator(game, 0, true, 27);
        assertTrue(WashizuTiles.isTransparent(doraIndicator));
        assertTrue(WashizuTiles.isTransparent(uraIndicator));
        var declarer = game.seats.get(1);
        var discarder = game.seats.get(0);
        var wants = new LinkedHashMap<TablePlayer, List<Want>>();
        var riichiWants = new ArrayList<>(waitingRiichiHand());
        riichiWants.add(any(11));
        wants.put(declarer, riichiWants);
        wants.put(discarder, List.of(op(38)));
        arrangeHands(game, wants, Map.of(declarer, 14, discarder, 13), 1);
        game.turn = 1;
        game.handWindow();
        var ask = game.asks.get(declarer);
        assertNotNull(ask);
        assertTrue(LocalMatch.choices(ask).contains("riichi_cut"), ask.toString());
        int cutIndex = findIndex(declarer, 11);
        riichiCutAt(game, declarer, cutIndex);
        if (game.phase == LocalMatch.Phase.CLAIM) passClaims(game);
        assertTrue(declarer.riichi, "riichi declaration accepted");
        assertEquals(1, game.sticks);
        assertEquals(24000, declarer.score);
        assertInvariants(game, true);
        assertPrivacy(game);
        game.clearWindow();

        // Seat 0 discards 38; seat 1 rons with riichi + table dora + ura dora.
        arrangeHands(game, Map.of(discarder, List.of(op(38))),
                Map.of(discarder, 14, game.seats.get(2), 13), 0);
        game.turn = 0;
        game.handWindow();
        cutAt(game, discarder, 0);
        assertTrue(game.asks.containsKey(declarer), "ron prompt missing");
        var ronChoices = LocalMatch.choices(game.asks.get(declarer));
        var hu = ronChoices.stream().filter(a -> a.startsWith("hu_")).findFirst().orElse(null);
        assertNotNull(hu, ronChoices.toString());
        for (var p : List.copyOf(game.asks.keySet()))
            sendAction(game, p, p == declarer ? hu : "pass", 0);
        assertEquals(LocalMatch.Phase.READY, game.phase);
        var result = results(events).getLast();
        assertEquals("hu_first", str(result, "hu_class", ""));
        assertEquals(doraIndicator, result.getAsJsonArray("dora_indicators").get(0).getAsInt());
        assertEquals(uraIndicator, result.getAsJsonArray("ura_dora_indicators").get(0).getAsInt());
        assertEquals(1, num(result, "dora_count", -1), "table dora counted");
        assertEquals(2, num(result, "ura_dora_count", -1), "ura dora counted from the pair");
        assertTrue(result.getAsJsonArray("hu_fan").toString().contains("立直"));
        assertEquals(1, num(result, "riichi_sticks_collected", -1));
        var winningHand = ints(result.getAsJsonArray("hepai_player_hand"));
        assertEquals(14, winningHand.size());
        assertTrue(winningHand.stream().anyMatch(WashizuTiles::isTransparent));
        // Compare the displayed score with a direct standard riichi scoring call using raw flags.
        var ctx = game.context(declarer, 38, false);
        ctx.addProperty("riichi", true);
        var score = cn.salasasa.local.riichi.Riichi.score(ctx);
        assertEquals(num(score, "fan", -1), num(result, "han", -1));
        assertEquals(num(score, "fu", -1), num(result, "fu", -1));
        assertInvariants(game, true);
        assertPrivacy(game);
    }

    @Test
    void riichiDepositAtBloodLimitWaitsForHandSettlement() {
        var game = create(true, Map.of(), 1);
        game.adjust(new int[] {19000, -19000, 0, 0});
        game.drawEnd("four_wind_abort");
        game.nextRound();
        game.clearWindow();
        var declarer = game.seats.get(1);
        var hand = new ArrayList<>(waitingRiichiHand());
        hand.add(any(11));
        arrangeHands(game, Map.of(declarer, hand), Map.of(game.seats.getFirst(), 13, declarer, 14), 1);
        game.turn = 1;
        game.handWindow();
        riichiCutAt(game, declarer, findIndex(declarer, 11));
        if (game.phase == LocalMatch.Phase.CLAIM) passClaims(game);

        assertTrue(declarer.riichi);
        assertEquals(1, game.sticks);
        assertEquals(5000, declarer.score);
        assertEquals(1900, declarer.bloodCc);
        var row = game.snapshot(declarer).getAsJsonObject("game_info")
                .getAsJsonArray("players_info").get(1).getAsJsonObject();
        assertEquals(1900, row.get("blood_cc").getAsInt());
        assertFalse(game.riichiFlow.bloodLimitReached());
        assertNotEquals(LocalMatch.Phase.FINISHED, game.phase);

        game.drawEnd("four_wind_abort");
        assertEquals(2000, declarer.bloodCc);
        assertEquals(100, declarer.bloodDeltaCc);
        assertTrue(game.riichiFlow.bloodLimitReached());
        game.nextRound();
        assertEquals(LocalMatch.Phase.FINISHED, game.phase);
    }

    @Test
    void multiRonChomboPaysAndSavesTheSameBloodBeforeEndingTheMatch() {
        var game = create(true, Map.of(), 1, obj("open_cuohe", true, "hepai_way", "multi_ron",
                "detailed_config", obj("open_tanyao", false, "chombo_penalty", "fixed_9000")));
        var source = game.seats.get(0);
        var winner = game.seats.get(1);
        var offender = game.seats.get(2);
        var deposited = game.seats.get(3);
        var hands = new LinkedHashMap<TablePlayer, List<Want>>();
        hands.put(source, List.of(any(38)));
        hands.put(winner, waitingRiichiHand());
        hands.put(offender, List.of(any(12), any(13), any(14), any(22), any(23), any(24),
                any(33), any(34), any(35), any(36), any(37), any(16), any(16)));
        game.clearWindow();
        arrangeHands(game, hands, 0);
        offender.melds.add(openPungOrChow(offender, 12, 13, 14));
        game.called = true;
        game.adjust(new int[] {14500, 0, -14500, -1000});
        deposited.riichi = true;
        game.sticks = 1;
        game.handWindow();
        cutFace(game, source, 38);
        for (var p : List.copyOf(game.asks.keySet()))
            sendAction(game, p, p == winner ? "hu_first" : p == offender ? "hu_second" : "pass", 0);

        assertEquals(LocalMatch.Phase.READY, game.phase);
        var first = results(events).getLast();
        assertEquals("hu_first", str(first, "hu_class", ""));
        assertBloodMatchesResult(game, first);
        assertFalse(first.has("match_end_reason"));
        var projected = checkpoints.getLast();
        assertEquals("cuohe", projected.settlement().outcome());
        assertEquals(List.of(1), projected.settlement().winners());
        assertEquals(2350, projected.seats().get(2).bloodCc());
        assertEquals(0, projected.sticks());

        for (var p : List.copyOf(game.asks.keySet())) sendAction(game, p, "ready", 0);
        var chombo = results(events).getLast();
        assertEquals("cuohe", str(chombo, "hu_class", ""));
        assertBloodMatchesResult(game, chombo);
        assertEquals(2350, offender.bloodCc);
        assertEquals(2350, chombo.getAsJsonObject("blood_delta_cc").get("2").getAsInt());
        assertEquals("washizu_blood_limit", str(chombo, "match_end_reason", ""));
        var finalSave = checkpoints.getLast();
        // The chombo result delivered after READY advances the per-seat blood event metadata,
        // while scores and blood totals must already match the projected READY checkpoint.
        assertEquals(withoutBloodEvents(projected.seats()), withoutBloodEvents(finalSave.seats()));
        assertTrue(finalSave.seats().stream().anyMatch(s -> s.bloodEventSeq() > 0
                && "limit".equals(s.bloodEventType())));
        assertEquals(projected.settlement(), finalSave.settlement());
        assertEquals(100000, game.seats.stream().mapToInt(p -> p.score).sum());

        for (var p : List.copyOf(game.asks.keySet())) sendAction(game, p, "ready", 0);
        assertEquals(LocalMatch.Phase.FINISHED, game.phase);
        assertEquals("washizu_blood_limit", str(gameEnd(events), "match_end_reason", ""));
    }

    @Test
    void dragonResponsibilityPaymentIsReflectedInBloodAndCheckpoint() {
        var game = create(true, Map.of(), 1, obj("detailed_config", obj("pao", true)));
        var winner = game.seats.get(1);
        var payer = game.seats.get(2);
        game.clearWindow();
        arrangeHands(game, Map.of(
                winner, List.of(any(45), any(45), any(45), any(46), any(46), any(46),
                        any(47), any(47), any(21), any(22), any(24), any(24), any(29)),
                payer, List.of(any(47), any(23))),
                Map.of(game.seats.getFirst(), 13, payer, 14), 2);
        winner.melds.add(openPungOrChow(winner, 45, 45, 45));
        winner.melds.add(openPungOrChow(winner, 46, 46, 46));
        game.called = true;
        game.turn = 2;
        game.handWindow();
        cutFace(game, payer, 47);
        for (var p : List.copyOf(game.asks.keySet())) sendAction(game, p, p == winner ? "peng" : "pass", 0);
        cutFace(game, winner, 29);
        if (game.phase == LocalMatch.Phase.CLAIM) passClaims(game);
        assertEquals(2, game.turn);
        cutFace(game, payer, 23);
        for (var p : List.copyOf(game.asks.keySet())) sendAction(game, p, p == winner ? "hu_third" : "pass", 0);

        var result = results(events).getLast();
        assertTrue(result.getAsJsonArray("hu_fan").toString().contains("大三元"));
        assertBloodMatchesResult(game, result);
        assertEquals(3200, payer.bloodCc);
        assertEquals(3200, checkpoints.getLast().seats().get(2).bloodCc());
        assertEquals("washizu_blood_limit", str(result, "match_end_reason", ""));
    }

    @Test
    void spectatorsAndSeatedPlayersReceiveProjectionStateOnReconnectPauseResumeAndBloodlessEnd() throws Exception {
        var game = create(true, Map.of(), 1, obj("washizu_blood_rules", false));
        assertWorldProjection("playing", true);
        var seated = game.identities.get(playerId(0));
        var snapshotBeforeDisconnect = game.snapshot(seated);
        assertEquals("playing", str(snapshotBeforeDisconnect.getAsJsonObject("game_info"),
                TableLayout.GLASS_PROJECTION_STATE, ""));
        int disconnectStart = events.size();
        game.connection(playerId(1), false);
        assertWorldProjection("frozen", false);
        assertSeatedProjectionUpdates(disconnectStart, game.id, "frozen", Set.of(playerId(0), playerId(2), playerId(3)));
        game.sendNow(seated, snapshotBeforeDisconnect);
        assertEquals("frozen", str(events.getLast().getAsJsonObject("packet").getAsJsonObject("game_info"),
                TableLayout.GLASS_PROJECTION_STATE, ""), "a delayed snapshot must not reopen the projection");
        int reconnectStart = events.size();
        game.connection(playerId(1), true);
        assertWorldProjection("playing", true);
        assertSeatedProjectionUpdates(reconnectStart, game.id, "playing",
                Set.of(playerId(0), playerId(1), playerId(2), playerId(3)));

        game.action(playerId(0), SalasasaProtocol.vote(game.id, "pause"));
        for (int i = 1; i < 4; i++) game.action(playerId(i), SalasasaProtocol.vote(game.id, "agree"));
        assertEquals("paused", game.votePhase);
        assertWorldProjection("frozen", false);
        game.action(playerId(0), SalasasaProtocol.vote(game.id, "resume"));
        for (int i = 1; i < 4; i++) game.action(playerId(i), SalasasaProtocol.vote(game.id, "agree"));
        loop.until(() -> game.votePhase.equals("idle"), java.util.concurrent.TimeUnit.SECONDS.toNanos(6));
        assertWorldProjection("playing", true);

        game.action(playerId(0), SalasasaProtocol.vote(game.id, "end"));
        for (int i = 1; i < 4; i++) game.action(playerId(i), SalasasaProtocol.vote(game.id, "agree"));
        assertWorldProjection("frozen", false);
        loop.until(() -> game.phase == LocalMatch.Phase.FINISHED, java.util.concurrent.TimeUnit.SECONDS.toNanos(6));
        assertWorldProjection("finished", false);
    }

    private void assertSeatedProjectionUpdates(int start, String gameId, String state, Set<UUID> expectedRecipients) {
        var recipients = new HashSet<UUID>();
        for (var event : events.subList(start, events.size())) {
            if (!"packet".equals(str(event, "event", ""))) continue;
            var packet = event.getAsJsonObject("packet");
            if (!TableLayout.GLASS_PROJECTION_UPDATE.equals(str(packet, "type", ""))) continue;
            assertEquals(gameId, str(packet, "gamestate_id", ""));
            assertEquals(state, str(packet, TableLayout.GLASS_PROJECTION_STATE, ""));
            assertTrue(recipients.add(UUID.fromString(str(event, "player", ""))));
        }
        assertEquals(expectedRecipients, recipients);
    }

    private void assertWorldProjection(String state, boolean visible) {
        var packet = events.reversed().stream().filter(e -> "worldView".equals(str(e, "event", "")))
                .findFirst().orElseThrow().getAsJsonObject("packet");
        assertEquals(state, packet.get(TableLayout.GLASS_PROJECTION_STATE).getAsString());
        assertTrue(TableLayout.washizuDeskProjection(packet), "room preference stays enabled");
        assertEquals(visible, TableLayout.publicGlassProjection(packet));
    }

    @Test
    void votedEndPublishesBloodAfterPayingTheRemainingRiichiDeposits() throws Exception {
        var game = create(true, Map.of(), 1, obj("detailed_config", obj("end_deposits", "winner")));
        game.adjust(new int[] {-900, -1100, -1000, -1000});
        game.sticks = 4;
        game.drawEnd("four_riichi_abort");
        game.nextRound();
        assertEquals(90, game.seats.getFirst().bloodCc);

        game.action(playerId(0), SalasasaProtocol.vote(game.id, "end"));
        for (int i = 1; i < 4; i++) game.action(playerId(i), SalasasaProtocol.vote(game.id, "agree"));
        assertEquals("end_countdown", game.votePhase);
        loop.until(() -> game.phase == LocalMatch.Phase.FINISHED, java.util.concurrent.TimeUnit.SECONDS.toNanos(6));

        var finalRows = gameEnd(events).getAsJsonObject("player_final_data");
        var world = events.stream().filter(e -> "worldView".equals(str(e, "event", "")))
                .map(e -> e.getAsJsonObject("packet")).toList().getLast();
        assertEquals(0, num(world, "riichi_sticks", -1));
        assertEquals(28100, finalRows.getAsJsonObject("0").get("score").getAsInt());
        assertEquals(-90, finalRows.getAsJsonObject("0").get("blood_delta_cc").getAsInt());
        for (int i = 0; i < 4; i++) {
            var finalSeat = finalRows.getAsJsonObject(Integer.toString(i));
            var worldSeat = world.getAsJsonArray("players_info").get(i).getAsJsonObject();
            assertEquals(finalSeat.get("score"), worldSeat.get("score"));
            assertEquals(finalSeat.get("blood_cc"), worldSeat.get("blood_cc"));
            assertEquals(TablePlayer.bloodLoss(25000, finalSeat.get("score").getAsInt()),
                    worldSeat.get("blood_cc").getAsInt());
        }
    }

    private static List<Integer> openPungOrChow(TablePlayer player, int first, int second, int third) {
        return new ArrayList<>(List.of(1, player.take(first), 0, player.take(second), 0, player.take(third)));
    }

    private static List<RoundCheckpoint.Seat> withoutBloodEvents(List<RoundCheckpoint.Seat> seats) {
        return seats.stream().map(s -> new RoundCheckpoint.Seat(s.id(), s.uid(), s.name(), s.bot(),
                s.original(), s.score(), s.bank(), s.history(), s.rounds(), s.penalty(), s.withdrawn(),
                s.bloodCc(), s.bloodLimitCc(), s.bloodDeltaCc(), s.handOrder(), 0, 0, null)).toList();
    }

    private static void assertBloodMatchesResult(LocalMatch game, JsonObject result) {
        for (int i = 0; i < game.seats.size(); i++) {
            String key = Integer.toString(i);
            int score = result.getAsJsonObject("player_to_score").get(key).getAsInt();
            assertEquals(game.seats.get(i).score, score);
            assertEquals(TablePlayer.bloodLoss(game.washizuStartingScore, score),
                    result.getAsJsonObject("blood_cc").get(key).getAsInt());
        }
    }

    @Test
    void midHandDisconnectReconnectReplaysSnapshotAndCompletesMatch() throws Exception {
        var game = create(true, botTable(), 1);
        int played = 0;
        while (played < 12) {
            assertInvariants(game, true);
            assertPrivacy(game);
            var human = game.identities.get(playerId(0));
            if (game.asks.containsKey(human)) {
                game.action(playerId(0), decide(game, human, game.asks.get(human)));
                played++;
            } else if (loop.stepTo(loop.now)) {
                played++;
            } else {
                fail("stalled before disconnect");
            }
        }
        assertNotEquals(LocalMatch.Phase.FINISHED, game.phase);
        assertTrue(game.seats.stream().anyMatch(p -> !p.river.isEmpty()), "no discard yet");

        var human = game.identities.get(playerId(0));
        game.connection(human.id, false);
        assertTrue(game.frozen());
        assertFalse(loop.stepTo(loop.now), "frozen table must not advance");
        assertInvariants(game, true);
        events.clear();
        game.connection(human.id, true);
        assertFalse(game.frozen());
        assertInvariants(game, true);
        assertPrivacy(game);
        JsonObject reconnect = null;
        for (var event : events) {
            if (!event.has("packet")) continue;
            var packet = event.getAsJsonObject("packet");
            if (packet.has("game_info")) {
                reconnect = packet;
                break;
            }
        }
        assertNotNull(reconnect, "reconnect snapshot missing");
        assertTrue(flag(reconnect, "restore_hand", false));
        var info = reconnect.getAsJsonObject("game_info");
        int viewer = game.seats.indexOf(human);
        assertRows(game, info.getAsJsonArray("players_info"), viewer, false);
        var ownHand = ints(info.getAsJsonArray("players_info").get(viewer).getAsJsonObject()
                .getAsJsonArray("hand_tiles"));
        assertEquals(List.copyOf(human.hand), ownHand, "reconnect replays own hand with flags");
        int opponent = (viewer + 1) % 4;
        var opponentHand = ints(info.getAsJsonArray("players_info").get(opponent).getAsJsonObject()
                .getAsJsonArray("hand_tiles"));
        var other = game.seats.get(opponent);
        assertEquals(expectedPublicHand(other.hand, other.drawn), opponentHand);

        drive(game, playerId(0), true, () -> false);
        assertEquals(LocalMatch.Phase.FINISHED, game.phase);
        assertInvariants(game, true);
        assertTrue(events.stream().anyMatch(e -> e.has("packet")
                && e.getAsJsonObject("packet").has("game_end_info")));
    }

    @Test
    void checkpointRestoreContinuesWashizuMatchWithSameFlagsPrivacyAndScoring() throws Exception {
        var control = create(true, botTable(), 1);
        drive(control, playerId(0), true, () -> false);
        var controlResults = results(events);
        var controlEnd = gameEnd(events);

        var savedGame = create(true, botTable(), 1);
        BooleanSupplier readyAfterSettlement = () -> savedGame.phase == LocalMatch.Phase.READY
                && savedGame.asks.containsKey(savedGame.identities.get(playerId(0)))
                && !checkpoints.isEmpty()
                && checkpoints.getLast().settlement() != null
                && checkpoints.getLast().settlement().winners().size() <= 1;
        drive(savedGame, playerId(0), true, readyAfterSettlement);
        assertTrue(readyAfterSettlement.getAsBoolean());
        var firstHandResults = results(events);
        assertFalse(firstHandResults.isEmpty(), "first hand produced no result");
        var saved = checkpoints.getLast();
        assertNotNull(saved.settlement());
        assertTrue(saved.options().has("washizu_red_opaque"));
        assertTrue(saved.options().get("washizu_red_opaque").getAsBoolean());
        int firstHandResultCount = firstHandResults.size();
        savedGame.suspendForSave();

        var gson = new Gson();
        var copy = gson.fromJson(gson.toJson(saved), RoundCheckpoint.class);
        assertEquals(saved, copy);
        events.clear();
        var restored = LocalMatch.restore(loop, events::add, copy, () -> loop.now, false);
        restored.checkpoints = checkpoints::add;
        restored.start();
        assertEquals(savedGame.id, restored.id);
        assertTrue(restored.washizu);
        assertTrue(restored.washizuRedOpaque);
        assertEquals(LocalMatch.Phase.READY, restored.phase);
        assertTrue(restored.seats.stream().filter(p -> p.bot < 0).allMatch(p -> p.disconnected));
        assertEquals(25000 * 4, restored.seats.stream().mapToInt(p -> p.score).sum());

        // Returning the human resumes from the settled hand into the next hand.
        restored.connection(playerId(0), true);
        assertFalse(restored.frozen());
        assertNotEquals(LocalMatch.Phase.READY, restored.phase);
        assertInvariants(restored, true);
        assertPrivacy(restored);
        drive(restored, playerId(0), true, () -> false);
        assertEquals(LocalMatch.Phase.FINISHED, restored.phase);
        assertInvariants(restored, true);
        var restoredResults = results(events);
        assertEquals(controlResults.size() - firstHandResultCount, restoredResults.size(),
                "remaining result count after restore");
        for (int i = firstHandResultCount; i < controlResults.size(); i++) {
            var expected = controlResults.get(i);
            var actual = restoredResults.get(i - firstHandResultCount);
            assertEquals(str(expected, "hu_class", ""), str(actual, "hu_class", ""), "outcome " + i);
            assertEquals(expected.get("score_changes"), actual.get("score_changes"), "score changes " + i);
            assertEquals(expected.get("hu_fan"), actual.get("hu_fan"), "fan " + i);
            assertEquals(expected.get("hu_score"), actual.get("hu_score"), "score " + i);
            assertEquals(expected.get("hepai_tile"), actual.get("hepai_tile"), "winning tile " + i);
            assertEquals(expected.get("dora_indicators"), actual.get("dora_indicators"), "dora " + i);
            assertEquals(expected.get("ura_dora_indicators"), actual.get("ura_dora_indicators"), "ura " + i);
            if (expected.has("hepai_player_hand"))
                assertEquals(expected.get("hepai_player_hand"), actual.get("hepai_player_hand"),
                        "flagged hand " + i);
        }
        assertEquals(controlEnd.get("player_final_data"), gameEnd(events).get("player_final_data"));
    }

    @Test
    void nagashiManganAndFourWindsExhaustiveDrawsFinishCleanly() {
        // Nagashi mangan plus a tenpai reveal that preserves the opaque placeholders.
        var nagashi = create(true, Map.of(), 1);
        nagashi.clearWindow();
        var winner = nagashi.seats.get(0);
        var tenpai = nagashi.seats.get(1);
        arrangeHands(nagashi, Map.of(tenpai, waitingRiichiHand()), -1);

        int liveCount = nagashi.wall.remaining();
        var wallSources = new ArrayList<Integer>();
        for (int i = 0; i < liveCount; i++)
            if (isTerminalOrHonor(normal(nagashi.wall.tiles.get(i)))) wallSources.add(i);
        var handSources = new ArrayList<Integer>();
        for (int s : new int[] {2, 3}) {
            var p = nagashi.seats.get(s);
            for (int raw : p.hand)
                if (isTerminalOrHonor(normal(raw))) handSources.add(raw);
        }
        // Prefer hand sources first, then swap live-wall tiles with winner hand tiles.
        int produced = 0;
        for (int raw : handSources) {
            if (produced >= 13) break;
            for (int s : new int[] {2, 3}) {
                if (nagashi.seats.get(s).hand.remove(Integer.valueOf(raw))) {
                    winner.river.add(raw);
                    winner.oldRiver.add(raw);
                    winner.sideways.add(false);
                    produced++;
                    break;
                }
            }
        }
        for (int wallIndex : wallSources) {
            if (produced >= 13) break;
            int raw = nagashi.wall.tiles.get(wallIndex);
            int replacement = winner.hand.removeLast();
            nagashi.wall.tiles.set(wallIndex, replacement);
            winner.river.add(raw);
            winner.oldRiver.add(raw);
            winner.sideways.add(false);
            produced++;
        }
        assertEquals(13, produced, "need 13 terminals or honors for nagashi");
        nagashi.turn = 0;
        events.clear();
        nagashi.drawEnd("liuju");
        assertEquals(LocalMatch.Phase.READY, nagashi.phase);
        var drawResult = resultWithClass(events, "ryuukyoku");
        assertNotNull(drawResult);
        assertEquals(List.of(0), ints(drawResult.getAsJsonArray("nagashi_mangan_winners")));
        assertTrue(drawResult.getAsJsonObject("tenpai_hands").has("1"));
        var revealed = ints(drawResult.getAsJsonObject("tenpai_hands").getAsJsonArray("1"));
        assertEquals(expectedPublicHand(tenpai.hand, false), revealed);
        assertFalse(drawResult.getAsJsonObject("tenpai_tiles").has("1"));
        var change = drawResult.getAsJsonObject("score_changes");
        assertEquals(12000, change.get("" + winner.original).getAsInt());
        for (var p : nagashi.seats) {
            if (p == winner) continue;
            assertEquals(-4000, change.get("" + p.original).getAsInt());
            assertEquals(400, p.bloodDeltaCc);
        }
        assertInvariants(nagashi, true);
        assertPrivacy(nagashi);
        var pub = nagashi.publicSnapshot().getAsJsonArray("players_info").get(1).getAsJsonObject()
                .getAsJsonArray("hand_tiles");
        assertEquals(expectedPublicHand(tenpai.hand, tenpai.drawn), ints(pub));

        // Four-winds abort through four real first discards of the same wind.
        var winds = create(true, Map.of(), 1);
        winds.clearWindow();
        int windFace = findFaceWithAllCopiesInPool(winds, 41, 44);
        var windWants = new LinkedHashMap<TablePlayer, List<Want>>();
        for (var p : winds.seats) windWants.put(p, List.of(any(windFace)));
        arrangeHands(winds, windWants, 0);
        winds.turn = 0;
        winds.handWindow();
        events.clear();
        for (int seat = 0; seat < 4; seat++) {
            cutFace(winds, winds.seats.get(seat), windFace);
            if (winds.phase == LocalMatch.Phase.CLAIM) passClaims(winds);
            if (seat < 3) {
                assertEquals(LocalMatch.Phase.HAND, winds.phase);
                assertEquals(seat + 1, winds.turn);
            }
        }
        assertEquals(LocalMatch.Phase.READY, winds.phase);
        var abort = resultWithClass(events, "four_wind_abort");
        assertNotNull(abort);
        assertEquals(-1, num(abort, "hepai_player_index", 0));
        assertInvariants(winds, true);
        assertPrivacy(winds);
    }

    private static boolean isTerminalOrHonor(int face) {
        int rank = face % 10;
        return face >= 41 || rank == 1 || rank == 9;
    }
}
