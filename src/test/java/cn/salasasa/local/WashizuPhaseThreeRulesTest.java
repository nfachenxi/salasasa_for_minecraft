package cn.salasasa.local;

import static cn.salasasa.local.Wire.*;
import static org.junit.jupiter.api.Assertions.*;

import cn.salasasa.local.riichi.RiichiPoints;
import cn.salasasa.platform.LobbyRules;
import cn.salasasa.platform.RoomRuleSummary;
import cn.satori.mahjong.protocol.WashizuTiles;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class WashizuPhaseThreeRulesTest {
    private final LocalTestClock loop = new LocalTestClock();
    private final List<JsonObject> packets = new ArrayList<>();
    private final List<RoundCheckpoint> checkpoints = new ArrayList<>();

    @AfterEach
    void close() {
        loop.shutdownNow();
    }

    private static int tr(int tile) {
        return WashizuTiles.withTransparent(tile, true);
    }

    private LocalMatch dealt(JsonObject options) {
        var people = new LinkedHashMap<UUID, String>();
        for (int i = 0; i < 4; i++) people.put(new UUID(7, i), "player" + i);
        if (!options.has("random_seed")) options.addProperty("random_seed", "5c".repeat(32));
        var game = new LocalMatch(loop, packets::add, "riichi_washizu", people, Map.of(), options, () -> loop.now);
        game.checkpoints = checkpoints::add;
        game.start();
        packets.clear();
        return game;
    }

    private static void clearHands(LocalMatch game) {
        game.clearWindow();
        for (var p : game.seats) {
            p.hand.clear();
            p.river.clear();
            p.oldRiver.clear();
            p.sideways.clear();
            p.drawn = false;
            p.declareTenpai = false;
        }
    }

    private static List<Integer> waitingHand() {
        return List.of(12, 13, 14, 22, 23, 24, 32, 33, 34, 36, 37, 28, 28);
    }

    private static void seedDiscards(LocalMatch game, int count) {
        for (int i = 0; i < count; i++) game.seats.get(i % game.playerCount).oldRiver.add(11);
    }

    @Test
    void washizuRoomDefaultsRankPointsAndCheckpointCompatibility() {
        var defaults = LobbyRules.tableConfig("riichi_washizu", new JsonObject());
        assertTrue(defaults.get(LobbyRules.WASHIZU_DESK_PROJECTION).getAsBoolean());
        assertTrue(defaults.get(LobbyRules.WASHIZU_DISCARD_DRAW_70).getAsBoolean());
        assertTrue(defaults.get(LobbyRules.WASHIZU_MC_HEALTH_LINK).getAsBoolean());
        assertFalse(defaults.get(LobbyRules.WASHIZU_LETHAL_BLOOD).getAsBoolean());
        assertEquals("none", defaults.getAsJsonObject("detailed_config").get("rank_points").getAsString());
        assertEquals("none", LobbyRules.defaults("riichi_washizu", "dongfeng")
                .getAsJsonObject("detailed_config").get("rank_points").getAsString());

        var switched = LobbyRules.tableConfig("riichi_washizu",
                obj("washizu_desk_projection", false, "washizu_discard_draw_70", false,
                        "washizu_mc_health_link", false, "washizu_lethal_blood", true,
                        "detailed_config", obj("rank_points", "5_15")));
        assertFalse(switched.get(LobbyRules.WASHIZU_DESK_PROJECTION).getAsBoolean());
        assertFalse(switched.get(LobbyRules.WASHIZU_DISCARD_DRAW_70).getAsBoolean());
        assertFalse(switched.get(LobbyRules.WASHIZU_MC_HEALTH_LINK).getAsBoolean());
        assertTrue(switched.get(LobbyRules.WASHIZU_LETHAL_BLOOD).getAsBoolean());
        assertEquals("5_15", switched.getAsJsonObject("detailed_config").get("rank_points").getAsString());

        var options = obj("washizu_desk_projection", false, "washizu_discard_draw_70", false,
                "washizu_mc_health_link", false, "washizu_lethal_blood", true,
                "detailed_config", obj("rank_points", "5_15"));
        var game = dealt(options);
        assertFalse(game.washizuDeskProjection);
        assertFalse(game.washizuDiscardDraw70);
        assertFalse(game.washizuMcHealthLink);
        assertTrue(game.washizuLethalBlood);
        assertEquals("5_15", game.config.getAsJsonObject("detailed_config").get("rank_points").getAsString());
        var saved = checkpoints.getLast();
        for (var key : List.of(LobbyRules.WASHIZU_DESK_PROJECTION, LobbyRules.WASHIZU_DISCARD_DRAW_70,
                LobbyRules.WASHIZU_MC_HEALTH_LINK, LobbyRules.WASHIZU_LETHAL_BLOOD))
            assertTrue(saved.options().has(key), key);
        var copy = new Gson().fromJson(new Gson().toJson(saved), RoundCheckpoint.class);
        var restored = LocalMatch.restore(loop, packets::add, copy, () -> loop.now, false);
        assertFalse(restored.washizuDeskProjection);
        assertFalse(restored.washizuDiscardDraw70);
        assertFalse(restored.washizuMcHealthLink);
        assertTrue(restored.washizuLethalBlood);
        assertEquals("5_15", restored.config.getAsJsonObject("detailed_config").get("rank_points").getAsString());

        // A pre-feature save has none of the new switches or layout fields.
        var fresh = dealt(new JsonObject());
        var legacyTree = new Gson().toJsonTree(checkpoints.getLast()).getAsJsonObject();
        for (var key : List.of(LobbyRules.WASHIZU_DESK_PROJECTION, LobbyRules.WASHIZU_DISCARD_DRAW_70,
                LobbyRules.WASHIZU_MC_HEALTH_LINK, LobbyRules.WASHIZU_LETHAL_BLOOD))
            legacyTree.getAsJsonObject("options").remove(key);
        for (var seat : legacyTree.getAsJsonArray("seats")) seat.getAsJsonObject().remove("hand_order");
        var legacy = LocalMatch.restore(loop, packets::add,
                new Gson().fromJson(legacyTree, RoundCheckpoint.class), () -> loop.now, false);
        assertTrue(legacy.washizuDeskProjection);
        assertTrue(legacy.washizuDiscardDraw70);
        assertTrue(legacy.washizuMcHealthLink);
        assertFalse(legacy.washizuLethalBlood);
        assertEquals("none", legacy.config.getAsJsonObject("detailed_config").get("rank_points").getAsString());
        assertTrue(legacy.options.get(LobbyRules.WASHIZU_DISCARD_DRAW_70).getAsBoolean());
        assertNotNull(fresh);
    }

    @Test
    void rankPointsSwitchChangesFinalSettlement() {
        int[] scores = {30000, 25000, 25000, 20000};
        var none = LobbyRules.tableConfig("riichi_washizu", new JsonObject());
        var uma = LobbyRules.tableConfig("riichi_washizu", obj("detailed_config", obj("rank_points", "5_15")));
        var without = RiichiPoints.finalScores(scores, 25000, 0, none).getAsJsonArray("points");
        var with = RiichiPoints.finalScores(scores, 25000, 0, uma).getAsJsonArray("points");
        assertEquals(List.of(5.0, 0.0, 0.0, -5.0),
                IntStream.range(0, 4).mapToDouble(i -> without.get(i).getAsDouble()).boxed().toList());
        assertEquals(List.of(20.0, 5.0, -5.0, -20.0),
                IntStream.range(0, 4).mapToDouble(i -> with.get(i).getAsDouble()).boxed().toList());
    }

    @Test
    void seventyDiscardsTriggerNormalRyuukyokuWithTenpaiPenaltyEvenAfterKans() {
        var game = dealt(new JsonObject());
        clearHands(game);
        var source = game.seats.get(0);
        source.hand.add(47);
        var waiting = game.seats.get(1);
        waiting.hand.addAll(waitingHand());
        waiting.declareTenpai = true;
        game.kongs = 2;
        game.seats.get(2).melds.add(new ArrayList<>(List.of(2, tr(31), 2, tr(31), 2, tr(31), 2, 31)));
        game.seats.get(3).melds.add(new ArrayList<>(List.of(0, tr(41), 0, tr(41), 0, tr(41))));
        seedDiscards(game, 69);
        game.turn = 0;
        game.source = 0;

        var before = game.snapshot(source).getAsJsonObject("game_info");
        assertEquals(70, before.get("washizu_discard_limit").getAsInt());
        assertEquals(69, before.get("washizu_discards").getAsInt());
        assertEquals(1, before.get("washizu_discards_left").getAsInt());
        assertEquals(1, before.get("washizu_draws_left").getAsInt());
        assertTrue(game.wall.remaining() > 0, "70-discard draw must not wait for wall exhaustion");

        game.discard(source, 0, 0, false);

        assertTrue(game.wall.remaining() > 0, "draw must trigger with live wall still present");
        assertEquals(70, game.washizuDiscards());
        var result = game.settlements.getLast().getAsJsonObject("show_result_info");
        assertEquals("ryuukyoku", result.get("hu_class").getAsString());
        assertTrue(result.get("exhaustive_penalty").getAsBoolean());
        assertTrue(result.getAsJsonObject("tenpai_hands").has("1"));
        var changes = result.getAsJsonObject("score_changes");
        assertEquals(3000, changes.get("" + waiting.original).getAsInt());
        assertEquals(-1000, changes.get("" + source.original).getAsInt());
        var after = game.snapshot(source).getAsJsonObject("game_info");
        assertEquals(0, after.get("washizu_discards_left").getAsInt());
        assertEquals(0, after.get("washizu_draws_left").getAsInt());
    }

    @Test
    void seventyDiscardRuleFallsBackToLiveWallWhenDisabled() {
        var game = dealt(obj("washizu_discard_draw_70", false));
        clearHands(game);
        var source = game.seats.get(0);
        source.hand.add(38);
        seedDiscards(game, 69);
        game.turn = 0;
        game.source = 0;
        var info = game.snapshot(source).getAsJsonObject("game_info");
        assertFalse(info.get("washizu_discard_draw_70").getAsBoolean());
        assertEquals(0, info.get("washizu_discard_limit").getAsInt());
        assertEquals(game.wall.remaining(), info.get("washizu_draws_left").getAsInt());

        game.discard(source, 0, 0, false);
        assertTrue(game.settlements.isEmpty(), "disabled 70 rule must not draw at 70 discards");
        assertNotEquals(LocalMatch.Phase.READY, game.phase);

        // With the switch off, exhausting the live wall still produces the existing draw.
        game.clearWindow();
        game.wall.reserve(game.wall.tiles.size());
        assertEquals(0, game.wall.remaining());
        game.draw(0, "deal_tile");
        var result = game.settlements.getLast().getAsJsonObject("show_result_info");
        assertEquals("ryuukyoku", result.get("hu_class").getAsString());
    }

    @Test
    void ronOnTheSeventiethDiscardTakesPrecedenceOverForcedDraw() {
        var game = dealt(new JsonObject());
        clearHands(game);
        var source = game.seats.get(0);
        source.hand.add(38);
        var winner = game.seats.get(1);
        winner.hand.addAll(waitingHand());
        seedDiscards(game, 69);
        game.turn = 0;
        game.source = 0;
        game.discard(source, 0, 0, false);
        assertTrue(game.asks.containsKey(winner), "the 70th discard must still offer ron");
        assertTrue(LocalMatch.choices(game.asks.get(winner)).stream().anyMatch(a -> a.startsWith("hu_")));
        game.action(winner.id, obj("type", "gamestate/riichi/send_action", "action", "hu_first",
                "action_tick", game.tick, "gamestate_id", game.id));
        var result = game.settlements.getLast().getAsJsonObject("show_result_info");
        assertNotEquals("ryuukyoku", result.get("hu_class").getAsString());
        assertTrue(result.get("hu_class").getAsString().startsWith("hu_"));
    }

    @Test
    void washizuBloodEventCarriesLethalAndBloodFields() {
        var game = dealt(new JsonObject());
        packets.clear();
        game.adjust(new int[] {-10000, 10000, 0, 0});
        game.drawEnd("four_wind_abort");
        var event = packets.stream().filter(e -> "washizuBlood".equals(str(e, "event", "")))
                .findFirst().orElseThrow();
        var rows = event.getAsJsonArray("rows");
        assertEquals(4, rows.size());
        var payer = game.seats.get(0);
        var row = IntStream.range(0, rows.size()).mapToObj(i -> rows.get(i).getAsJsonObject())
                .filter(r -> payer.id.toString().equals(r.get("id").getAsString()))
                .findFirst().orElseThrow();
        assertEquals(1000, row.get("blood_cc").getAsInt());
        assertEquals(2000, row.get("blood_limit_cc").getAsInt());
        assertFalse(row.get("lethal").getAsBoolean());
        assertFalse(event.toString().contains("wallSeed"));
    }

    @Test
    void humanTakeOverEmitsCurrentBloodForReplacementPlayer() {
        var game = dealt(new JsonObject());
        game.clearWindow();
        var replaced = game.seats.get(2);
        var oldId = replaced.id;
        replaced.bloodCc = 1500;
        replaced.bloodLimitCc = game.washizuBloodLimit;
        var replacement = new UUID(99, 1);
        packets.clear();
        game.humanTakeOver(oldId, replacement, "Replacement");
        assertEquals(replacement, game.seats.get(2).id);
        var event = packets.stream().filter(e -> "washizuBlood".equals(str(e, "event", "")))
                .findFirst().orElseThrow();
        var rows = event.getAsJsonArray("rows");
        assertEquals(4, rows.size());
        var row = IntStream.range(0, rows.size()).mapToObj(i -> rows.get(i).getAsJsonObject())
                .filter(r -> replacement.toString().equals(r.get("id").getAsString()))
                .findFirst().orElseThrow();
        assertEquals(1500, row.get("blood_cc").getAsInt());
        assertEquals(game.washizuBloodLimit, row.get("blood_limit_cc").getAsInt());
        assertTrue(packets.stream().noneMatch(e -> "washizuBlood".equals(str(e, "event", ""))
                && e.toString().contains(oldId.toString())));
    }

    @Test
    void manualLayoutPersistsThroughCheckpointAndReconnectWithoutLeaking() {
        var game = dealt(new JsonObject());
        game.clearWindow();
        var owner = game.seats.get(1);
        int ownerSeat = 1;
        var originalHand = List.copyOf(owner.hand);
        int revision = owner.hand.revision();
        var order = new ArrayList<>(IntStream.range(0, owner.hand.size()).boxed().toList());
        Collections.reverse(order);
        packets.clear();
        game.action(owner.id, obj("type", "gamestate/local_reorder_hand", "gamestate_id", game.id,
                "revision", revision, "slots", order));
        assertEquals(order, owner.hand.order());
        assertFalse(owner.hand.isAutomatic());
        var layout = owner.handLayout();
        assertFalse(layout.get("automatic").getAsBoolean());
        assertEquals(order, ints(layout.getAsJsonArray("order")));

        var ownInfo = game.snapshot(owner).getAsJsonObject("game_info");
        assertTrue(ownInfo.get("washizu_layouts").getAsBoolean());
        assertFalse(ownInfo.get("auto_sort_default").getAsBoolean());
        var ownRow = ownInfo.getAsJsonArray("players_info").get(ownerSeat).getAsJsonObject();
        assertEquals(order, ints(ownRow.getAsJsonObject("local_hand_layout").getAsJsonArray("order")));
        assertFalse(ownRow.getAsJsonObject("local_hand_layout").get("automatic").getAsBoolean());

        // Opponent game snapshot and public world snapshot never receive the manual order or opaque identity.
        for (int viewer = 0; viewer < 4; viewer++) {
            var info = game.snapshot(game.seats.get(viewer)).getAsJsonObject("game_info");
            for (int rowIndex = 0; rowIndex < 4; rowIndex++) {
                var row = info.getAsJsonArray("players_info").get(rowIndex).getAsJsonObject();
                if (rowIndex == viewer) assertTrue(row.has("local_hand_layout"));
                else assertFalse(row.has("local_hand_layout"), "viewer " + viewer + " row " + rowIndex);
            }
        }
        var pub = game.publicSnapshot();
        assertFalse(pub.toString().contains("local_hand_layout"));
        assertFalse(pub.toString().contains("copy_ids"));
        assertTrue(pub.get("washizu_layouts").getAsBoolean());

        // Reconnect keeps the manual order for the owner only.
        packets.clear();
        game.connection(owner.id, false);
        game.connection(owner.id, true);
        var reconnect = lastGameInfo(packets, owner.id);
        var reconnectRow = reconnect.getAsJsonArray("players_info").get(ownerSeat).getAsJsonObject();
        assertEquals(order, ints(reconnectRow.getAsJsonObject("local_hand_layout").getAsJsonArray("order")));

        // Checkpoints published after arrange carry the exact order and restore through JSON.
        var savedLayout = checkpoints.getLast();
        var ownerSeatRecord = savedLayout.seats().stream()
                .filter(s -> s.id().equals(owner.id)).findFirst().orElseThrow();
        assertEquals(order, ownerSeatRecord.handOrder());
        var copy = new Gson().fromJson(new Gson().toJson(savedLayout), RoundCheckpoint.class);
        assertEquals(savedLayout, copy);
        var restored = LocalMatch.restore(loop, packets::add, copy, () -> loop.now, false);
        restored.checkpoints = checkpoints::add;
        restored.start();
        var restoredOwner = restored.seats.get(ownerSeat);
        assertEquals(originalHand, List.copyOf(restoredOwner.hand));
        assertEquals(order, restoredOwner.hand.order());
        assertFalse(restoredOwner.hand.isAutomatic());
        var restoredInfo = restored.snapshot(restoredOwner).getAsJsonObject("game_info");
        assertEquals(order, ints(restoredInfo.getAsJsonArray("players_info").get(ownerSeat).getAsJsonObject()
                .getAsJsonObject("local_hand_layout").getAsJsonArray("order")));
        for (int rowIndex = 0; rowIndex < 4; rowIndex++) {
            if (rowIndex != ownerSeat)
                assertFalse(restoredInfo.getAsJsonArray("players_info").get(rowIndex).getAsJsonObject()
                        .has("local_hand_layout"));
        }

        // Drawing appends the drawn tile while preserving the standing manual order.
        game.draw(ownerSeat, "deal_tile");
        assertTrue(owner.hand.size() > order.size());
        assertEquals(order, owner.hand.order().subList(0, order.size()));
        assertEquals(owner.hand.size() - 1, owner.hand.order().getLast());
    }

    @Test
    void emptyHandAndInvalidLayoutsStaySafeAndDefaultIsManual() {
        var game = dealt(new JsonObject());
        game.clearWindow();
        var owner = game.seats.get(2);
        assertFalse(owner.hand.isAutomatic());
        assertEquals(IntStream.range(0, owner.hand.size()).boxed().toList(), owner.hand.order());
        assertFalse(owner.handLayout().get("automatic").getAsBoolean());
        var own = game.snapshot(owner).getAsJsonObject("game_info");
        assertFalse(own.getAsJsonArray("players_info").get(2).getAsJsonObject()
                .getAsJsonObject("local_hand_layout").get("automatic").getAsBoolean());

        // Invalid permutations are rejected without changing the hand.
        int revision = owner.hand.revision();
        game.action(owner.id, obj("type", "gamestate/local_reorder_hand", "gamestate_id", game.id,
                "revision", revision, "slots", List.of(0, 0)));
        assertFalse(owner.hand.isAutomatic());
        game.action(owner.id, obj("type", "gamestate/local_reorder_hand", "gamestate_id", game.id,
                "revision", revision, "slots", List.of(99)));
        assertFalse(owner.hand.isAutomatic());

        // Empty hand never creates a bogus manual arrangement.
        owner.hand.clear();
        owner.drawn = false;
        game.action(owner.id, obj("type", "gamestate/local_reorder_hand", "gamestate_id", game.id,
                "revision", owner.hand.revision(), "slots", List.of()));
        assertTrue(owner.hand.isAutomatic());
        assertTrue(owner.hand.order().isEmpty());
    }

    @Test
    void washizuCasualStillHidesManualOrderAndCopyIdsFromOthers() {
        var game = dealt(obj("local_mode", "casual"));
        game.clearWindow();
        var owner = game.seats.get(1);
        var order = new ArrayList<>(IntStream.range(0, owner.hand.size()).boxed().toList());
        Collections.reverse(order);
        game.action(owner.id, obj("type", "gamestate/local_reorder_hand", "gamestate_id", game.id,
                "revision", owner.hand.revision(), "slots", order));
        var publicSnapshot = game.publicSnapshot();
        assertFalse(publicSnapshot.toString().contains("local_hand_layout"));
        assertFalse(publicSnapshot.toString().contains("copy_ids"));
        for (int viewer = 0; viewer < 4; viewer++) {
            var info = game.snapshot(game.seats.get(viewer)).getAsJsonObject("game_info");
            for (int row = 0; row < 4; row++) {
                var rowObject = info.getAsJsonArray("players_info").get(row).getAsJsonObject();
                if (row == viewer) assertTrue(rowObject.has("local_hand_layout"));
                else assertFalse(rowObject.has("local_hand_layout"));
            }
        }
        assertTrue(publicSnapshot.get("washizu_layouts").getAsBoolean());
        packets.clear();
        game.action(owner.id, obj("type", "gamestate/local_drag_tile", "gamestate_id", game.id,
                "revision", owner.hand.revision(), "hand_index", 0, "slot", 1, "offset", 30, "depth", 0));
        game.action(owner.id, obj("type", "gamestate/local_hover_tile", "gamestate_id", game.id,
                "revision", owner.hand.revision(), "hand_index", 0));
        assertTrue(packets.stream().noneMatch(e -> str(e, "event", "").equals("worldHover")));
        game.activity(1, "cut", obj("cut_tile", owner.hand.getFirst(), "cut_tile_index", 0, "local_hand_index", 0));
        for (var event : packets) {
            var action = event.getAsJsonObject("packet").getAsJsonObject("do_action_info");
            if (action == null || owner.id.toString().equals(str(event, "player", ""))) continue;
            for (String key : List.of("local_hand_layout", "local_hand_tiles", "local_hand_index", "cut_tile_index"))
                assertFalse(action.has(key), key);
        }
    }

    @Test
    void redealtCheckpointRetainsDiscardBudgetAndSettledBloodSync() {
        var original = dealt(new JsonObject());
        seedDiscards(original, 69);
        original.suspendForSave();
        var saved = roundTrip(checkpoints.getLast());
        assertEquals(69, saved.washizuDiscards());
        var restored = LocalMatch.restore(loop, packets::add, saved, () -> loop.now, false);
        restored.checkpoints = checkpoints::add;
        restored.start();
        var east = restored.seats.getFirst();
        var info = restored.snapshot(east).getAsJsonObject("game_info");
        assertEquals(69, info.get("washizu_discards").getAsInt());
        assertEquals(1, info.get("washizu_discards_left").getAsInt());
        assertEquals(1, info.get("washizu_draws_left").getAsInt());

        restored.clearWindow();
        for (var player : restored.seats) player.hand.clear();
        east.hand.add(38);
        restored.adjust(new int[] {-25000, 25000, 0, 0});
        restored.discard(east, 0, 0, false);
        assertEquals(70, restored.washizuDiscards());
        assertEquals("ryuukyoku", restored.settlements.getLast().getAsJsonObject("show_result_info")
                .get("hu_class").getAsString());
        var settled = roundTrip(checkpoints.getLast());
        assertNotNull(settled.settlement());
        assertEquals(70, settled.washizuDiscards());
        int blood = TablePlayer.bloodLoss(restored.washizuStartingScore, settled.seats().getFirst().score());
        assertTrue(blood >= restored.washizuBloodLimit, () -> "settled blood: " + blood);
        packets.clear();
        var finalReady = LocalMatch.restore(loop, packets::add, settled, () -> loop.now, false);
        finalReady.start();
        var event = packets.stream().filter(e -> str(e, "event", "").equals("washizuBlood")).findFirst().orElseThrow();
        assertEquals(blood, event.getAsJsonArray("rows").get(0).getAsJsonObject().get("blood_cc").getAsInt());
        finalReady.connection(east.id, true);
        var synced = lastGameInfo(packets, east.id);
        assertTrue(synced.get("washizu_final_confirmation").getAsBoolean());
        assertEquals(70, synced.get("washizu_discards").getAsInt());
        assertEquals(blood, synced.getAsJsonArray("players_info").get(0).getAsJsonObject().get("blood_cc").getAsInt());
    }

    @Test
    void chiPonAndOpenKanKeepSurvivingCopiesInManualOrderAfterRedeal() {
        for (String call : List.of("chi_middle", "peng", "gang")) {
            var fixture = openingClaim(call);
            var game = fixture.game();
            var owner = fixture.owner();
            var dealt = List.copyOf(owner.hand);
            var openingIds = owner.hand.copyIds();
            var reversed = IntStream.range(0, dealt.size()).map(i -> dealt.size() - i - 1).boxed().toList();
            game.action(owner.id, obj("type", "gamestate/local_reorder_hand", "gamestate_id", game.id,
                    "revision", owner.hand.revision(), "slots", reversed));
            assertEquals(reversed, owner.hand.order());

            game.source = Math.floorMod(game.seats.indexOf(owner) - 1, game.playerCount);
            game.lastTile = fixture.face();
            var source = game.seats.get(game.source);
            source.river.add(game.lastTile);
            source.oldRiver.add(game.lastTile);
            source.sideways.add(false);
            game.claimedMeld(owner, obj("action", call, "pair", fixture.pair()));
            assertEquals(1, owner.melds.size(), call);
            assertEquals(call.equals("gang") ? 8 : 6, owner.melds.getFirst().size(), call);
            var surviving = owner.hand.order().stream()
                    .map(slot -> openingIds.indexOf(owner.hand.copyIds().get(slot))).filter(i -> i >= 0).toList();
            assertEquals(dealt.size() - (call.equals("gang") ? 3 : 2), surviving.size(), call);
            assertEquals(reversed.stream().filter(surviving::contains).toList(), surviving, call);
            var saved = roundTrip(checkpoints.getLast());
            assertEquals(1, saved.washizuDiscards(), call);
            var restored = LocalMatch.restore(loop, packets::add, saved, () -> loop.now, false);
            restored.start();
            var real = restored.identities.get(owner.id);
            assertEquals(dealt, real.hand, call);
            assertFalse(real.hand.isAutomatic(), call);
            assertEquals(dealt.size(), real.hand.order().size(), call);
            assertEquals(surviving, real.hand.order().stream().filter(surviving::contains).toList(), call);
        }
    }

    private record ClaimFixture(LocalMatch game, TablePlayer owner, int face, List<Integer> pair) {}

    private ClaimFixture openingClaim(String call) {
        for (int seed = 1; seed <= 64; seed++) {
            var game = dealt(obj("local_mode", "casual", "random_seed", Integer.toHexString(seed)));
            game.clearWindow();
            for (var player : game.seats.subList(1, game.playerCount)) {
                for (int face = 11; face <= 47; face++) {
                    if (call.equals("chi_middle")) {
                        if (face >= 40 || face % 10 < 2 || face % 10 > 8) continue;
                        int low = face - 1, high = face + 1;
                        var first = player.hand.stream().filter(tile -> normal(tile) == low).findFirst();
                        var second = player.hand.stream().filter(tile -> normal(tile) == high).findFirst();
                        if (first.isPresent() && second.isPresent())
                            return new ClaimFixture(game, player, face, List.of(first.get(), second.get()));
                    } else if (player.count(face) == (call.equals("gang") ? 3 : 2)) {
                        return new ClaimFixture(game, player, face, List.of());
                    }
                }
            }
        }
        throw new AssertionError("No reproducible opening claim: " + call);
    }

    private static RoundCheckpoint roundTrip(RoundCheckpoint checkpoint) {
        var gson = new Gson();
        return gson.fromJson(gson.toJson(checkpoint), RoundCheckpoint.class);
    }

    @Test
    void roomSwitchFlagsExposeDefaultsAndRoomSummaryRows() {
        var room = LobbyRules.tableConfig("riichi_washizu", new JsonObject());
        for (var key : List.of(LobbyRules.WASHIZU_DESK_PROJECTION, LobbyRules.WASHIZU_DISCARD_DRAW_70,
                LobbyRules.WASHIZU_MC_HEALTH_LINK, LobbyRules.WASHIZU_LETHAL_BLOOD)) {
            assertTrue(RoomRuleSummary.showsOption(room, key), key);
            assertTrue(RoomRuleSummary.showsEditorOption(room, key), key);
        }
        var rows = RoomRuleSummary.rows(room, "鹫巢麻将");
        assertTrue(rows.contains(new RoomRuleSummary.Row("桌面透明牌俯视映射", "开启")));
        assertTrue(rows.contains(new RoomRuleSummary.Row("70张舍牌流局", "开启")));
        assertTrue(rows.contains(new RoomRuleSummary.Row("MC真实血量联动", "开启")));
        assertTrue(rows.contains(new RoomRuleSummary.Row("达上限处决致死", "关闭")));
        var other = LobbyRules.tableConfig("majsoul", new JsonObject());
        for (var key : List.of(LobbyRules.WASHIZU_DESK_PROJECTION, LobbyRules.WASHIZU_DISCARD_DRAW_70,
                LobbyRules.WASHIZU_MC_HEALTH_LINK, LobbyRules.WASHIZU_LETHAL_BLOOD)) {
            assertFalse(RoomRuleSummary.showsOption(other, key), key);
            assertFalse(RoomRuleSummary.showsEditorOption(other, key), key);
        }
    }

    private static JsonObject lastGameInfo(List<JsonObject> packets, UUID recipient) {
        JsonObject found = null;
        for (var event : packets) {
            if (!event.has("packet") || !event.has("player")) continue;
            if (!recipient.toString().equals(event.get("player").getAsString())) continue;
            var packet = event.getAsJsonObject("packet");
            if (packet.has("game_info")) found = packet.getAsJsonObject("game_info");
        }
        assertNotNull(found, "missing game_info for " + recipient);
        return found;
    }
}
