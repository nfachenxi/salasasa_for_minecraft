package cn.salasasa.local;

import static cn.salasasa.local.Wire.obj;
import static org.junit.jupiter.api.Assertions.*;

import cn.salasasa.local.bot.BotStrategy;
import cn.salasasa.local.riichi.Riichi;
import cn.salasasa.local.shape.HandShape;
import cn.satori.mahjong.protocol.TableWall;
import cn.satori.mahjong.protocol.WashizuTiles;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.math.BigInteger;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class WashizuLocalTest {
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

    private static int[] baseFaces(List<Integer> tiles) {
        return tiles.stream().mapToInt(WashizuTiles::baseFace).toArray();
    }

    private static LocalWall wall(boolean red, boolean redOpaque, boolean washizu) {
        return new LocalWall(
                "riichi",
                4,
                false,
                red,
                true,
                new TableRandom(BigInteger.valueOf(20261229L)),
                List.of(List.of(3, 4)),
                washizu,
                redOpaque);
    }

    private static Map<Integer, Integer> counts(LocalWall wall, boolean transparent) {
        Map<Integer, Integer> result = new TreeMap<>();
        for (int raw : wall.tiles)
            if (WashizuTiles.isTransparent(raw) == transparent)
                result.merge(HandShape.normal(raw), 1, Integer::sum);
        return result;
    }

    private static void assertThreeTransparentOneOpaque(LocalWall wall) {
        assertEquals(136, wall.tiles.size());
        var transparent = counts(wall, true);
        var opaque = counts(wall, false);
        assertEquals(102, transparent.values().stream().mapToInt(Integer::intValue).sum());
        assertEquals(34, opaque.values().stream().mapToInt(Integer::intValue).sum());
        for (int suit = 1; suit <= 3; suit++)
            for (int rank = 1; rank <= 9; rank++) assertFaceCounts(10 * suit + rank, transparent, opaque);
        for (int honor = 41; honor <= 47; honor++) assertFaceCounts(honor, transparent, opaque);
    }

    private static void assertFaceCounts(
            int face, Map<Integer, Integer> transparent, Map<Integer, Integer> opaque) {
        assertEquals(3, transparent.getOrDefault(face, 0), "transparent " + face);
        assertEquals(1, opaque.getOrDefault(face, 0), "opaque " + face);
    }

    @Test
    void washizuWallKeepsExactlyThreeTransparentCopiesPerFace() {
        assertThreeTransparentOneOpaque(wall(false, true, true));
        var redOpaque = wall(true, true, true);
        assertThreeTransparentOneOpaque(redOpaque);
        for (int red : List.of(105, 205, 305)) {
            assertEquals(1, redOpaque.tiles.stream().filter(t -> WashizuTiles.isRed(t)).filter(t -> WashizuTiles.baseFace(t) == red).count());
            assertTrue(redOpaque.tiles.stream().anyMatch(t -> WashizuTiles.baseFace(t) == red && !WashizuTiles.isTransparent(t)));
            assertTrue(redOpaque.tiles.stream().noneMatch(t -> WashizuTiles.baseFace(t) == red && WashizuTiles.isTransparent(t)));
        }
        for (int suit = 1; suit <= 3; suit++) {
            int five = 10 * suit + 5;
            assertEquals(3, redOpaque.tiles.stream()
                    .filter(t -> HandShape.normal(t) == five && !WashizuTiles.isRed(t) && WashizuTiles.isTransparent(t))
                    .count());
            assertEquals(0, redOpaque.tiles.stream()
                    .filter(t -> HandShape.normal(t) == five && !WashizuTiles.isRed(t) && !WashizuTiles.isTransparent(t))
                    .count());
        }
    }

    @Test
    void redOpaqueSwitchMovesTheOpaqueCopyBetweenRedAndPlainFive() {
        var redTransparent = wall(true, false, true);
        assertThreeTransparentOneOpaque(redTransparent);
        for (int suit = 1; suit <= 3; suit++) {
            int red = 100 * suit + 5;
            int five = 10 * suit + 5;
            assertTrue(redTransparent.tiles.stream()
                    .anyMatch(t -> WashizuTiles.baseFace(t) == red && WashizuTiles.isTransparent(t)));
            assertEquals(1, redTransparent.tiles.stream()
                    .filter(t -> HandShape.normal(t) == five && !WashizuTiles.isRed(t) && !WashizuTiles.isTransparent(t))
                    .count());
            assertEquals(2, redTransparent.tiles.stream()
                    .filter(t -> HandShape.normal(t) == five && !WashizuTiles.isRed(t) && WashizuTiles.isTransparent(t))
                    .count());
        }
        var noRed = wall(false, true, true);
        assertThreeTransparentOneOpaque(noRed);
        assertTrue(noRed.tiles.stream().noneMatch(WashizuTiles::isRed));
        assertEquals(3, noRed.tiles.stream()
                .filter(t -> HandShape.normal(t) == 15 && WashizuTiles.isTransparent(t)).count());
        assertEquals(1, noRed.tiles.stream()
                .filter(t -> HandShape.normal(t) == 15 && !WashizuTiles.isTransparent(t)).count());
    }

    @Test
    void nonWashizuWallsAndHexEncodingHaveZeroIntrusion() {
        var normal = wall(true, true, false);
        assertTrue(normal.tiles.stream().noneMatch(WashizuTiles::isTransparent));
        assertTrue(normal.tiles.stream().anyMatch(t -> t == 105));
        var flag = WashizuTiles.TRANSPARENT_BIT;
        assertEquals(105, WashizuTiles.baseFace(105 | flag));
        assertEquals(1000, WashizuTiles.baseFace(1000 | flag));
        assertEquals(0, WashizuTiles.baseFace(0));
        assertEquals(37, WashizuTiles.baseFace(37 | flag));
        assertTrue(WashizuTiles.isTransparent(105 | flag));
        assertFalse(WashizuTiles.isTransparent(105));
        assertEquals(105 | flag, WashizuTiles.withTransparent(105 | flag, true));
        assertEquals(105, WashizuTiles.withTransparent(105 | flag, false));
        assertTrue(WashizuTiles.isRed(105 | flag));
        assertTrue(WashizuTiles.isRed(305 | flag));
        assertFalse(WashizuTiles.isRed(15 | flag));
        assertEquals(0, TableWall.face(11 | flag));
        assertEquals(34, TableWall.face(105 | flag));
        assertEquals(34, TableWall.face(105));
        assertEquals(36, TableWall.face(305 | flag));
        assertEquals(37, TableWall.face(0));
        assertEquals(37, TableWall.face(999));
        assertEquals(37, TableWall.face(999 | flag));
        assertEquals(24, TableWall.face(37));
        assertEquals(24, TableWall.face(37 | flag));
        for (int face = 11; face <= 47; face++) {
            int visual = TableWall.face(face);
            assertTrue(visual >= 0 && visual <= 37, "face " + face);
            assertEquals(visual, TableWall.face(face | flag), "flagged face " + face);
        }
    }

    @Test
    void emptyWallAndNonWashizuRuleRejectTransparentLeakage() {
        var wall = wall(true, true, true);
        wall.reserve(wall.tiles.size());
        assertEquals(0, wall.remaining());
        assertThrows(IllegalStateException.class, () -> wall.draw(false));
        var g = table("majsoul", new JsonObject());
        p1(g).hand.add(tr(38));
        p2(g).hand.add(tr(38));
        var info = g.snapshot(g.seats.get(0)).getAsJsonObject("game_info");
        assertFalse(info.getAsJsonArray("players_info").get(1).getAsJsonObject().has("hand_tiles"));
        var pub = g.publicSnapshot();
        for (var row : pub.getAsJsonArray("players_info")) {
            var hand = row.getAsJsonObject().getAsJsonArray("hand_tiles");
            for (var tile : hand) assertEquals(0, tile.getAsInt());
        }
        assertTrue(g.wall.tiles.stream().noneMatch(WashizuTiles::isTransparent));
    }

    private static TablePlayer p1(LocalMatch g) {
        return g.seats.get(1);
    }

    private static TablePlayer p2(LocalMatch g) {
        return g.seats.get(2);
    }

    private LocalMatch table(String preset, JsonObject options) {
        var people = new LinkedHashMap<UUID, String>();
        for (int i = 0; i < 4; i++) people.put(new UUID(7, i), "player" + i);
        options.addProperty("random_seed", "5c".repeat(32));
        var g = new LocalMatch(loop, packets::add, preset, people, Map.of(), options, () -> loop.now);
        g.checkpoints = checkpoints::add;
        g.start();
        g.clearWindow();
        for (var p : g.seats) {
            p.hand.clear();
            p.drawn = false;
        }
        packets.clear();
        return g;
    }

    private LocalMatch dealt(String preset, JsonObject options) {
        var people = new LinkedHashMap<UUID, String>();
        for (int i = 0; i < 4; i++) people.put(new UUID(7, i), "player" + i);
        options.addProperty("random_seed", "5c".repeat(32));
        var g = new LocalMatch(loop, packets::add, preset, people, Map.of(), options, () -> loop.now);
        g.checkpoints = checkpoints::add;
        g.start();
        packets.clear();
        return g;
    }

    private static JsonObject scoreContext(List<Integer> hand, int winning, boolean self, List<Integer> dora) {
        return obj(
                "hand", hand,
                "winning", winning,
                "self", self,
                "seatWind", 1,
                "roundWind", 0,
                "config", new JsonObject(),
                "dora", dora);
    }

    @Test
    void riichiScoringAndFuritenAreEquivalentWithTransparentFlags() {
        List<Integer> hand = List.of(14, 15, 16, 21, 22, 23, 33, 34, 35, 36, 37, 28, 28);
        var plain = Riichi.score(scoreContext(hand, 38, true, List.of(37)));
        List<Integer> flagged = hand.stream().map(WashizuLocalTest::tr).toList();
        var flaggedScore = Riichi.score(scoreContext(flagged, tr(38), true, List.of(tr(37))));
        assertEquals(plain.get("legal"), flaggedScore.get("legal"));
        assertEquals(plain.get("fan"), flaggedScore.get("fan"));
        assertEquals(plain.get("fu"), flaggedScore.get("fu"));
        assertEquals(plain.get("score"), flaggedScore.get("score"));
        assertEquals(plain.get("names"), flaggedScore.get("names"));
        // Red five keeps its bonus when carrying the transparency flag.
        List<Integer> redPlain = List.of(14, 105, 16, 21, 22, 23, 33, 34, 35, 36, 37, 28, 28);
        List<Integer> redFlagged = List.of(14, tr(105), 16, 21, 22, 23, 33, 34, 35, 36, 37, 28, 28);
        var redA = Riichi.score(scoreContext(redPlain, 38, true, List.of(37)));
        var redB = Riichi.score(scoreContext(redFlagged, 38, true, List.of(37)));
        assertEquals(redA.get("fan"), redB.get("fan"));
        assertEquals(redA.get("score"), redB.get("score"));
        assertTrue(redA.getAsJsonArray("names").toString().contains("赤宝牌*1"));
        assertTrue(redB.getAsJsonArray("names").toString().contains("赤宝牌*1"));
        // Furiten and meld matching both normalize the flag away.
        assertTrue(Riichi.furiten(List.of(38), List.of(tr(38)), false, false));
        assertFalse(Riichi.furiten(List.of(38), List.of(tr(37)), false, false));
        var openPlain = scoreContext(List.of(22, 23, 24, 33, 34, 35, 36, 37, 28, 28), 38, false, List.of());
        var openFlagged = scoreContext(
                List.of(22, 23, 24, 33, 34, 35, 36, 37, 28, 28).stream().map(WashizuLocalTest::tr).toList(),
                tr(38), false, List.of());
        var plainMelds = new JsonArray();
        plainMelds.add(obj("v", List.of(1, 14, 0, 13, 0, 12)).get("v"));
        var flaggedMelds = new JsonArray();
        flaggedMelds.add(obj("v", List.of(1, tr(14), 0, tr(13), 0, tr(12))).get("v"));
        openPlain.add("melds", plainMelds);
        openFlagged.add("melds", flaggedMelds);
        assertEquals(Riichi.score(openPlain).get("fan"), Riichi.score(openFlagged).get("fan"));
        assertEquals(Riichi.score(openPlain).get("fu"), Riichi.score(openFlagged).get("fu"));
        // Waits and riichi discard candidates keep the same base faces.
        assertEquals(Riichi.waits(scoreContext(hand, 38, true, List.of())),
                Riichi.waits(scoreContext(flagged, tr(38), true, List.of())));
        List<Integer> fourteenPlain = new ArrayList<>(hand);
        fourteenPlain.add(38);
        List<Integer> fourteenFlagged = fourteenPlain.stream().map(WashizuLocalTest::tr).toList();
        var plainCandidates = Riichi.candidateWaits(scoreContext(fourteenPlain, 38, true, List.of()));
        var flagCandidates = Riichi.candidateWaits(scoreContext(fourteenFlagged, tr(38), true, List.of()));
        assertEquals(plainCandidates.keySet().stream().map(Integer::valueOf).toList(),
                flagCandidates.keySet().stream().map(k -> WashizuTiles.baseFace(Integer.parseInt(k))).toList());
        for (String key : flagCandidates.keySet())
            assertTrue(WashizuTiles.isTransparent(Integer.parseInt(key)));
    }

    @Test
    void discardRiverAndDoraIndicatorsRetainTransparentFlags() {
        var g = table("riichi_washizu", new JsonObject());
        var p = g.seats.get(0);
        p.hand.addAll(List.of(tr(11), tr(12), tr(13), tr(105)));
        p.drawn = false;
        g.wall.dora.set(0, tr(37));
        g.turn = 0;
        g.source = 0;
        g.discard(p, 3, 3, false);
        assertEquals(tr(105), p.river.getLast());
        assertEquals(tr(105), p.oldRiver.getLast());
        var info = g.snapshot(g.seats.get(1)).getAsJsonObject("game_info");
        assertEquals(tr(37), info.getAsJsonArray("dora_indicators").get(0).getAsInt());
        var ctx = g.context(g.seats.get(1), tr(38), false);
        assertEquals(tr(37), ctx.getAsJsonArray("dora").get(0).getAsInt());
    }

    private static void prepareClaim(LocalMatch g, int source, int lastTile) {
        g.turn = source;
        g.source = source;
        g.lastTile = lastTile;
        var from = g.seats.get(source);
        from.river.clear();
        from.sideways.clear();
        from.river.add(lastTile);
        from.sideways.add(false);
    }

    @Test
    void chiPonMingGangAnkanAndAddedKongKeepPerTileFlags() {
        // Chi
        var chi = table("riichi_washizu", new JsonObject());
        var chiTarget = chi.seats.get(1);
        chiTarget.hand.addAll(List.of(tr(21), tr(22), 32));
        prepareClaim(chi, 0, tr(23));
        chi.claimedMeld(chiTarget, obj("action", "chi_left", "pair", List.of(tr(21), tr(22))));
        var chiMask = chiTarget.melds.getLast();
        assertEquals(6, chiMask.size());
        var chiTiles = new ArrayList<Integer>();
        for (int i = 1; i < chiMask.size(); i += 2) chiTiles.add(chiMask.get(i));
        assertEquals(List.of(21, 22, 23), chiTiles.stream().map(WashizuTiles::baseFace).sorted().toList());
        assertTrue(chiTiles.stream().allMatch(WashizuTiles::isTransparent));
        assertEquals(List.of(32), List.copyOf(chiTarget.hand));

        // Pon keeps both transparent and opaque copies intact.
        var pon = table("riichi_washizu", new JsonObject());
        var ponTarget = pon.seats.get(1);
        ponTarget.hand.addAll(List.of(tr(38), 38, tr(11)));
        prepareClaim(pon, 0, tr(38));
        pon.claimedMeld(ponTarget, obj("action", "peng"));
        var ponMask = ponTarget.melds.getLast();
        var ponTiles = new ArrayList<Integer>();
        for (int i = 1; i < ponMask.size(); i += 2) ponTiles.add(ponMask.get(i));
        assertTrue(ponTiles.stream().allMatch(t -> WashizuTiles.baseFace(t) == 38));
        assertTrue(ponTiles.stream().anyMatch(WashizuTiles::isTransparent));
        assertTrue(ponTiles.stream().anyMatch(t -> !WashizuTiles.isTransparent(t)));
        assertEquals(List.of(tr(11)), List.copyOf(ponTarget.hand));

        // Ming gang consumes three hand copies and keeps the discard flag.
        var gang = table("riichi_washizu", new JsonObject());
        var gangTarget = gang.seats.get(1);
        gangTarget.hand.addAll(List.of(tr(38), tr(38), 38));
        prepareClaim(gang, 0, tr(38));
        gang.claimedMeld(gangTarget, obj("action", "gang"));
        var gangMask = gangTarget.melds.getLast();
        var gangTiles = new ArrayList<Integer>();
        for (int i = 1; i < gangMask.size(); i += 2) gangTiles.add(gangMask.get(i));
        assertEquals(4, gangTiles.size());
        assertTrue(gangTiles.stream().allMatch(t -> WashizuTiles.baseFace(t) == 38));
        assertEquals(3, gangTiles.stream().filter(WashizuTiles::isTransparent).count());
        assertEquals(1, gangTiles.stream().filter(t -> !WashizuTiles.isTransparent(t)).count());

        // Concealed kong
        var ankan = table("riichi_washizu", new JsonObject());
        var ankanTarget = ankan.seats.get(0);
        ankanTarget.drawn = true;
        ankanTarget.hand.addAll(List.of(tr(22), tr(22), tr(22), 22));
        ankan.source = 0;
        ankan.turn = 0;
        ankan.lastTile = tr(22);
        ankan.closedKong = true;
        ankan.ownKong();
        var ankanMask = ankanTarget.melds.getLast();
        var ankanTiles = new ArrayList<Integer>();
        for (int i = 1; i < ankanMask.size(); i += 2) ankanTiles.add(ankanMask.get(i));
        assertEquals(4, ankanTiles.size());
        assertTrue(ankanTiles.stream().allMatch(t -> WashizuTiles.baseFace(t) == 22));
        assertEquals(3, ankanTiles.stream().filter(WashizuTiles::isTransparent).count());
        assertEquals(1, ankanTiles.stream().filter(t -> !WashizuTiles.isTransparent(t)).count());

        // Added kong upgrades a pung mask without dropping flags.
        var kakan = table("riichi_washizu", new JsonObject());
        var kakanTarget = kakan.seats.get(0);
        kakanTarget.melds.add(new ArrayList<>(List.of(0, tr(31), 0, tr(31), 0, tr(31))));
        kakanTarget.hand.add(tr(31));
        kakanTarget.drawn = true;
        kakan.source = 0;
        kakan.turn = 0;
        kakan.lastTile = tr(31);
        kakan.closedKong = false;
        kakan.ownKong();
        var kakanMask = kakanTarget.melds.getLast();
        var kakanTiles = new ArrayList<Integer>();
        for (int i = 1; i < kakanMask.size(); i += 2) kakanTiles.add(kakanMask.get(i));
        assertEquals(4, kakanTiles.size());
        assertTrue(kakanTiles.stream().allMatch(t -> WashizuTiles.baseFace(t) == 31));
        assertTrue(kakanTiles.stream().allMatch(WashizuTiles::isTransparent));
        assertTrue(kakanMask.stream().anyMatch(flag -> flag == 3));

        // Claim detection sees flagged copies as ordinary matching tiles.
        var detect = table("riichi_washizu", new JsonObject());
        var detectTarget = detect.seats.get(1);
        detectTarget.hand.addAll(List.of(tr(21), tr(22), tr(38), tr(38), 38));
        prepareClaim(detect, 0, tr(38));
        detect.claimWindow(false);
        var ask = detect.asks.get(detectTarget);
        assertNotNull(ask);
        assertTrue(choices(ask).contains("peng"));
        assertTrue(choices(ask).contains("gang"));
    }

    private static List<String> choices(JsonObject ask) {
        return ask.getAsJsonArray("action_list").asList().stream().map(JsonElement::getAsString).toList();
    }

    @Test
    void botDecisionsUseBaseFacesAndReturnOriginalTransparentTiles() {
        List<Integer> baseHand =
                List.of(11, 12, 13, 21, 22, 23, 31, 32, 33, 41, 41, 42, 42, 25);
        List<Integer> flaggedHand = baseHand.stream().map(WashizuLocalTest::tr).toList();
        var plain = botView(baseHand, List.of());
        var flagged = botView(flaggedHand, List.of());
        for (int kind : List.of(2, 3)) {
            var a = BotStrategy.choose(kind, plain);
            var b = BotStrategy.choose(kind, flagged);
            assertEquals(a.get("action_type"), b.get("action_type"), "kind " + kind);
            int plainTile = a.get("TileId").getAsInt();
            int flaggedTile = b.get("TileId").getAsInt();
            assertTrue(flaggedHand.contains(flaggedTile), "kind " + kind + " returned " + flaggedTile);
            assertEquals(plainTile, WashizuTiles.baseFace(flaggedTile), "kind " + kind);
            assertTrue(WashizuTiles.isTransparent(flaggedTile), "kind " + kind);
        }
    }

    private static JsonObject botView(List<Integer> hand, List<Integer> visible) {
        var view = new JsonObject();
        view.addProperty("rule", "riichi");
        view.add("hand", obj("v", hand).get("v"));
        view.add("melds", new JsonArray());
        view.add("actions", obj("v", List.of("cut")).get("v"));
        view.add("legal_discards", obj("v", hand).get("v"));
        view.add("visible", obj("v", visible).get("v"));
        view.add("dora_indicators", obj("v", List.of(37)).get("v"));
        view.addProperty("seat", 0);
        view.addProperty("dealer_seat", 0);
        view.addProperty("round_wind", 0);
        view.addProperty("open_tanyao", true);
        view.addProperty("furiten", false);
        view.addProperty("wall_left", 60);
        view.addProperty("has_draw_slot", true);
        view.add("opponent_riichi", obj("v", List.of(false, false, false, false)).get("v"));
        view.add("opponent_discards", obj("v", List.of(List.of(), List.of(), List.of(), List.of())).get("v"));
        view.add("opponent_melds", obj("v", List.of(List.of(), List.of(), List.of(), List.of())).get("v"));
        return view;
    }

    private static LocalMatch ronGame(LocalTestClock clock, String preset, boolean flags) {
        var people = new LinkedHashMap<UUID, String>();
        for (int i = 0; i < 4; i++) people.put(new UUID(9, i), "player" + i);
        var options = new JsonObject();
        options.addProperty("random_seed", "5c".repeat(32));
        var g = new LocalMatch(clock, ignored -> {}, preset, people, Map.of(), options, () -> clock.now);
        g.start();
        g.clearWindow();
        for (var p : g.seats) {
            p.hand.clear();
            p.drawn = false;
        }
        var waiting = List.of(12, 13, 14, 22, 23, 24, 33, 34, 35, 36, 37, 28, 28);
        var target = g.seats.get(1);
        for (int tile : waiting) target.hand.add(flags ? tr(tile) : tile);
        g.wall.dora.set(0, flags ? tr(37) : 37);
        g.source = g.turn = 0;
        g.lastTile = flags ? tr(38) : 38;
        g.claimWindow(false);
        g.action(
                target.id,
                obj(
                        "type",
                        "gamestate/riichi/send_action",
                        "action",
                        "hu_first",
                        "action_tick",
                        g.tick,
                        "gamestate_id",
                        g.id));
        return g;
    }

    @Test
    void washizuRonSettlementMatchesStandardAndPreservesFlags() {
        var clockWashizu = new LocalTestClock();
        var clockPlain = new LocalTestClock();
        try {
            var washizu = ronGame(clockWashizu, "riichi_washizu", true);
            var plain = ronGame(clockPlain, "majsoul", false);
            assertEquals(LocalMatch.Phase.READY, washizu.phase);
            assertEquals(LocalMatch.Phase.READY, plain.phase);
            var a = washizu.settlements.getLast().getAsJsonObject("show_result_info");
            var b = plain.settlements.getLast().getAsJsonObject("show_result_info");
            assertEquals(b.get("hu_fan"), a.get("hu_fan"));
            assertEquals(b.get("hu_score"), a.get("hu_score"));
            // Each match may roll a different first dealer, so compare deltas by table position.
            for (int seat = 0; seat < 4; seat++) {
                assertEquals(b.getAsJsonObject("score_changes").get("" + plain.seats.get(seat).original),
                        a.getAsJsonObject("score_changes").get("" + washizu.seats.get(seat).original));
            }
            assertEquals(tr(38), a.get("hepai_tile").getAsInt());
            assertEquals(38, b.get("hepai_tile").getAsInt());
            var handA = a.getAsJsonArray("hepai_player_hand");
            var handB = b.getAsJsonArray("hepai_player_hand");
            assertEquals(handA.size(), handB.size());
            for (int i = 0; i < handA.size(); i++) {
                assertEquals(handB.get(i).getAsInt(), WashizuTiles.baseFace(handA.get(i).getAsInt()));
                if (i < 13) assertTrue(WashizuTiles.isTransparent(handA.get(i).getAsInt()));
            }
            assertEquals(tr(37), a.getAsJsonArray("dora_indicators").get(0).getAsInt());
            assertEquals(washizu.seats.get(1).score, plain.seats.get(1).score);
            assertEquals(washizu.seats.get(0).score, plain.seats.get(0).score);
        } finally {
            clockWashizu.shutdownNow();
            clockPlain.shutdownNow();
        }
    }

    private static void setMixedHand(TablePlayer p, List<Integer> baseTiles, boolean drawnTransparent, int salt) {
        p.hand.clear();
        p.drawn = false;
        for (int j = 0; j < baseTiles.size(); j++) {
            int tile = baseTiles.get(j);
            p.hand.add((j + salt) % 4 == 0 ? tile : tr(tile));
        }
        if (drawnTransparent) {
            p.hand.add(tr(25));
            p.drawn = true;
        }
    }

    @Test
    void snapshotsGroupOpaqueTilesAndKeepCompetitiveHandsMasked() {
        var g = dealt("riichi_washizu", new JsonObject());
        List<Integer> base = List.of(11, 12, 13, 14, 15, 16, 17, 18, 19, 21, 22, 23, 24);
        for (int i = 0; i < 4; i++) setMixedHand(g.seats.get(i), base, i == 0, i);
        g.seats.get(2).bot = 0;
        // Ensure every seat has both transparent and opaque tiles.
        for (var p : g.seats)
            assertTrue(p.hand.stream().anyMatch(WashizuTiles::isTransparent));
        // Every seat has at least one opaque tile because the mixed hand marks one in four opaque.
        for (var p : g.seats)
            assertTrue(p.hand.stream().anyMatch(t -> !WashizuTiles.isTransparent(t)));

        for (int viewer = 0; viewer < 4; viewer++) {
            var info = g.snapshot(g.seats.get(viewer)).getAsJsonObject("game_info");
            var rows = info.getAsJsonArray("players_info");
            for (int seat = 0; seat < 4; seat++) {
                var row = rows.get(seat).getAsJsonObject();
                var hand = g.seats.get(seat).hand;
                var tiles = row.getAsJsonArray("hand_tiles");
                assertNotNull(tiles, "viewer " + viewer + " seat " + seat);
                assertEquals(hand.size(), tiles.size());
                assertEquals(hand.size(), row.get("hand_tiles_count").getAsInt());
                assertEquals(seat == viewer ? hand : WashizuMatchIntegrationTest.expectedPublicHand(
                        hand, g.seats.get(seat).drawn), Wire.ints(tiles));
                if (seat == viewer) assertTrue(row.has("local_hand_layout"));
                else assertFalse(row.has("local_hand_layout"));
            }
        }

        var pub = g.publicSnapshot();
        for (int seat = 0; seat < 4; seat++) {
            var row = pub.getAsJsonArray("players_info").get(seat).getAsJsonObject();
            var hand = g.seats.get(seat).hand;
            var tiles = row.getAsJsonArray("hand_tiles");
            assertEquals(hand.size(), tiles.size());
            assertEquals(WashizuMatchIntegrationTest.expectedPublicHand(hand, g.seats.get(seat).drawn), Wire.ints(tiles));
            assertFalse(row.has("local_hand_layout"));
            assertFalse(row.has("hand_revealed"));
        }

        var owner = g.seats.get(1);
        g.revealHand(owner.id);
        var revealed = g.publicSnapshot().getAsJsonArray("players_info").get(1).getAsJsonObject();
        assertFalse(revealed.has("hand_revealed"));
        assertEquals(WashizuMatchIntegrationTest.expectedPublicHand(owner.hand, owner.drawn),
                Wire.ints(revealed.getAsJsonArray("hand_tiles")));
        // Settlement/restored boundary snapshots use the same grouped masking.
        g.wall = null;
        g.phase = LocalMatch.Phase.READY;
        var finalInfo = g.snapshot(g.seats.get(0)).getAsJsonObject("game_info");
        var finalRows = finalInfo.getAsJsonArray("players_info");
        for (int seat = 0; seat < 4; seat++) {
            var tiles = finalRows.get(seat).getAsJsonObject().getAsJsonArray("hand_tiles");
            var hand = g.seats.get(seat).hand;
            assertEquals(hand.size(), tiles.size());
            assertEquals(WashizuMatchIntegrationTest.expectedPublicHand(hand, g.seats.get(seat).drawn), Wire.ints(tiles));
            assertFalse(finalRows.get(seat).getAsJsonObject().has("local_hand_layout"));
        }
    }

    @Test
    void exhaustiveDrawKeepsOpaqueTenpaiTilesMasked() {
        var g = dealt("riichi_washizu", new JsonObject());
        for (var p : g.seats) {
            p.hand.clear();
            p.declareTenpai = false;
        }
        var delta = new int[4];
        var empty = g.riichiFlow.exhaust(delta);
        assertEquals("ryuukyoku", empty.get("hu_class").getAsString());
        assertEquals(0, empty.getAsJsonObject("tenpai_hands").size());
        assertTrue(Arrays.stream(delta).allMatch(v -> v == 0));
        var tenpai = g.seats.get(1);
        tenpai.declareTenpai = true;
        var waiting = List.of(12, 13, 14, 22, 23, 24, 33, 34, 35, 36, 37, 28, 28);
        for (int i = 0; i < waiting.size(); i++)
            tenpai.hand.add(i % 4 == 0 ? waiting.get(i) : tr(waiting.get(i)));
        var withTenpai = g.riichiFlow.exhaust(new int[4]);
        var hands = withTenpai.getAsJsonObject("tenpai_hands");
        assertTrue(hands.has("1"));
        var shown = hands.getAsJsonArray("1");
        assertEquals(13, shown.size());
        assertEquals(WashizuMatchIntegrationTest.expectedPublicHand(tenpai.hand, false), Wire.ints(shown));
        assertFalse(withTenpai.getAsJsonObject("tenpai_tiles").has("1"));
        // The public bystander packet still masks the opaque tiles of the revealed tenpai hand.
        var pubRow = g.publicSnapshot().getAsJsonArray("players_info").get(1).getAsJsonObject();
        var pubHand = pubRow.getAsJsonArray("hand_tiles");
        assertEquals(WashizuMatchIntegrationTest.expectedPublicHand(tenpai.hand, tenpai.drawn), Wire.ints(pubHand));
    }

    @Test
    void redOpaqueRoomOptionSurvivesCheckpointRoundTrip() {
        var people = new LinkedHashMap<UUID, String>();
        for (int i = 0; i < 4; i++) people.put(new UUID(11, i), "player" + i);
        var options = new JsonObject();
        options.addProperty("random_seed", "5c".repeat(32));
        options.addProperty("washizu_red_opaque", false);
        var original = new LocalMatch(loop, packets::add, "riichi_washizu", people, Map.of(), options, () -> loop.now);
        original.checkpoints = checkpoints::add;
        original.start();
        var saved = checkpoints.getLast();
        assertNotNull(saved);
        assertEquals(false, saved.options().get("washizu_red_opaque").getAsBoolean());
        var hands = original.seats.stream().map(p -> List.copyOf(p.hand)).toList();
        assertEquals(102, allTiles(original).stream().filter(WashizuTiles::isTransparent).count());
        assertEquals(34, allTiles(original).stream().filter(t -> !WashizuTiles.isTransparent(t)).count());
        assertEquals(3, allTiles(original).stream()
                .filter(t -> WashizuTiles.isRed(t) && WashizuTiles.isTransparent(t)).count());
        original.suspendForSave();

        var copy = new Gson().fromJson(new Gson().toJson(saved), RoundCheckpoint.class);
        assertEquals(saved, copy);
        var restored = LocalMatch.restore(loop, packets::add, copy, () -> loop.now, false);
        restored.checkpoints = checkpoints::add;
        restored.start();
        assertEquals(original.id, restored.id);
        assertFalse(restored.washizuRedOpaque);
        assertFalse(restored.config.get("washizu_red_opaque").getAsBoolean());
        assertEquals(hands, restored.seats.stream().map(p -> List.copyOf(p.hand)).toList());
        assertEquals(102, allTiles(restored).stream().filter(WashizuTiles::isTransparent).count());
        assertEquals(34, allTiles(restored).stream().filter(t -> !WashizuTiles.isTransparent(t)).count());
        assertEquals(3, allTiles(restored).stream()
                .filter(t -> WashizuTiles.isRed(t) && WashizuTiles.isTransparent(t)).count());
        var viewer = restored.seats.get(0);
        var restoredHands = restored.seats.stream().map(p -> List.copyOf(p.hand)).toList();
        var info = restored.snapshot(viewer).getAsJsonObject("game_info");
        for (int seat = 0; seat < 4; seat++) {
            var tiles = info.getAsJsonArray("players_info").get(seat).getAsJsonObject().getAsJsonArray("hand_tiles");
            var hand = restoredHands.get(seat);
            assertEquals(hand.size(), tiles.size());
            assertEquals(seat == 0 ? hand : WashizuMatchIntegrationTest.expectedPublicHand(
                    hand, restored.seats.get(seat).drawn), Wire.ints(tiles));
        }
        packets.clear();
        restored.connection(viewer.id, false);
        restored.connection(viewer.id, true);
        var reconnect = packets.stream()
                .filter(e -> e.has("packet") && e.getAsJsonObject("packet").has("game_info"))
                .map(e -> e.getAsJsonObject("packet").getAsJsonObject("game_info"))
                .reduce((first, second) -> second)
                .orElseThrow();
        for (int seat = 0; seat < 4; seat++) {
            var tiles = reconnect.getAsJsonArray("players_info").get(seat).getAsJsonObject().getAsJsonArray("hand_tiles");
            var hand = restoredHands.get(seat);
            assertEquals(seat == 0 ? hand : WashizuMatchIntegrationTest.expectedPublicHand(
                    hand, restored.seats.get(seat).drawn), Wire.ints(tiles));
        }
    }

    @Test
    void roomSelectionBuildsAllThreeWallRatiosWithAndWithoutRedFives() {
        for (int clear : List.of(3, 2, 4)) {
            for (boolean red : List.of(false, true)) {
                for (boolean redOpaque : List.of(false, true)) {
                    var game = dealt("riichi_washizu", obj("washizu_transparency_mode", clear,
                            "red_dora", red, "washizu_red_opaque", redOpaque));
                    var tiles = allTiles(game);
                    assertEquals(136, tiles.size());
                    assertEquals(34L * clear, tiles.stream().filter(WashizuTiles::isTransparent).count());
                    var faces = tiles.stream().collect(java.util.stream.Collectors.groupingBy(HandShape::normal));
                    assertEquals(34, faces.size());
                    for (var copies : faces.values()) {
                        assertEquals(4, copies.size());
                        assertEquals(clear, copies.stream().filter(WashizuTiles::isTransparent).count());
                    }
                    var reds = tiles.stream().filter(WashizuTiles::isRed).toList();
                    assertEquals(red ? 3 : 0, reds.size());
                    for (int five : reds)
                        assertEquals(clear == 4 || !redOpaque, WashizuTiles.isTransparent(five));
                    var owner = game.seats.getFirst();
                    var info = game.snapshot(owner).getAsJsonObject("game_info");
                    assertFalse(info.has("wallSeed"));
                    assertEquals(clear, info.get("washizu_transparency_mode").getAsInt());
                    var rival = game.seats.get(1);
                    var rivalView = info.getAsJsonArray("players_info").get(1).getAsJsonObject();
                    assertEquals(WashizuTiles.publicHand(rival.hand, rival.drawn),
                            Wire.ints(rivalView.getAsJsonArray("hand_tiles")));
                    game.suspendForSave();
                }
            }
        }
    }

    @Test
    void bloodLossUsesMatchOpeningPointsAcrossHandsAndStopsExactlyAtLimit() {
        var game = dealt("riichi_washizu", obj("starting_score", 19000, "washizu_transparent_count", 2));
        var payer = game.seats.get(0);
        game.adjust(new int[] {-19500, 19500, 0, 0});
        game.drawEnd("four_wind_abort");
        assertEquals(-500, payer.score);
        assertEquals(1950, payer.bloodCc);
        assertEquals(1950, payer.bloodDeltaCc);
        var first = game.settlements.getLast().getAsJsonObject("show_result_info");
        int firstSeq = first.get("blood_event_seq").getAsInt();
        assertEquals(1950, first.getAsJsonObject("blood_event_delta_cc").get("0").getAsInt());
        assertEquals("critical", first.getAsJsonObject("blood_event_type").get("0").getAsString());
        assertFalse(game.riichiFlow.bloodLimitReached());
        game.nextRound();
        assertNotEquals(LocalMatch.Phase.FINISHED, game.phase);
        assertEquals(1950, payer.bloodCc);

        game.adjust(new int[] {21000, -21000, 0, 0});
        game.drawEnd("four_wind_abort");
        assertEquals(0, payer.bloodCc);
        assertEquals(-1950, payer.bloodDeltaCc);
        var recovery = game.settlements.getLast().getAsJsonObject("show_result_info");
        assertTrue(recovery.get("blood_event_seq").getAsInt() > firstSeq);
        assertEquals("recovery", recovery.getAsJsonObject("blood_event_type").get("0").getAsString());
        game.nextRound();

        game.adjust(new int[] {-21500, 21500, 0, 0});
        game.drawEnd("four_wind_abort");
        assertEquals(-1000, payer.score);
        assertEquals(2000, payer.bloodCc);
        var result = game.settlements.getLast().getAsJsonObject("show_result_info");
        assertEquals(2000, result.getAsJsonObject("blood_delta_cc").get("0").getAsInt());
        assertEquals("limit", result.getAsJsonObject("blood_event_type").get("0").getAsString());
        int finalSeq = result.get("blood_event_seq").getAsInt();
        assertTrue(finalSeq > recovery.get("blood_event_seq").getAsInt());
        assertEquals("washizu_blood_limit", result.get("match_end_reason").getAsString());

        var saved = checkpoints.getLast();
        var gson = new Gson();
        var tree = gson.toJsonTree(saved).getAsJsonObject();
        assertEquals(2000, tree.getAsJsonArray("seats").get(0).getAsJsonObject().get("blood_limit_cc").getAsInt());
        var restored = LocalMatch.restore(loop, packets::add, gson.fromJson(tree, RoundCheckpoint.class),
                () -> loop.now, false);
        var restoredPayer = restored.seats.getFirst();
        assertEquals(2000, restoredPayer.bloodCc);
        assertEquals(2000, restoredPayer.bloodDeltaCc);
        var info = restored.snapshot(restoredPayer).getAsJsonObject("game_info");
        var restoredRow = info.getAsJsonArray("players_info").get(0).getAsJsonObject();
        assertEquals(2000, restoredRow.get("blood_cc").getAsInt());
        assertEquals(finalSeq, info.get("blood_event_seq").getAsInt());
        assertEquals(finalSeq, restoredRow.get("blood_event_seq").getAsInt());
        assertEquals(2, restored.options.get("washizu_transparency_mode").getAsInt());
        for (var key : List.of("washizu_blood_rules", "washizu_blood_limit_cc", "washizu_transparency_mode"))
            tree.getAsJsonObject("options").remove(key);
        for (var seat : tree.getAsJsonArray("seats")) {
            for (var key : List.of("blood_cc", "blood_limit_cc", "blood_delta_cc"))
                seat.getAsJsonObject().remove(key);
        }
        var legacy = LocalMatch.restore(loop, packets::add, gson.fromJson(tree, RoundCheckpoint.class),
                () -> loop.now, false);
        assertEquals(2000, legacy.seats.getFirst().bloodCc);
        assertEquals(3, legacy.options.get("washizu_transparency_mode").getAsInt());
        assertEquals(2000, legacy.washizuBloodLimit);

        game.nextRound();
        assertEquals(LocalMatch.Phase.FINISHED, game.phase);
        var finalInfo = packets.stream().filter(packet -> packet.has("packet"))
                .map(packet -> packet.getAsJsonObject("packet")).filter(packet -> packet.has("game_end_info"))
                .findFirst().orElseThrow().getAsJsonObject("game_end_info");
        assertEquals("washizu_blood_limit", finalInfo.get("match_end_reason").getAsString());
        assertEquals(4, finalInfo.getAsJsonObject("player_final_data").size());
        assertEquals(finalSeq, finalInfo.get("blood_event_seq").getAsInt());
        assertEquals(0, finalInfo.getAsJsonObject("blood_event_delta_cc").get("0").getAsInt());
        assertFalse(finalInfo.has("master_seed"));
    }

    @Test
    void washizuCancellationEventsFollowForcedVotesAndNaturalEnds() {
        var forced = dealt("riichi_washizu", new JsonObject());
        packets.clear();
        forced.end();
        var forcedEvents = packets.stream().filter(e -> e.has("event")).map(e -> e.get("event").getAsString()).toList();
        assertTrue(forcedEvents.contains("washizuBloodCancel"));
        assertEquals(1, forcedEvents.stream().filter("washizuBloodCancel"::equals).count());
        var forcedEnd = packets.stream()
                .filter(e -> e.has("packet") && e.getAsJsonObject("packet").has("game_end_info"))
                .map(e -> e.getAsJsonObject("packet").getAsJsonObject("game_end_info").get("natural_finish").getAsBoolean())
                .findFirst().orElseThrow();
        assertFalse(forcedEnd);
        var forcedEnded = packets.stream()
                .filter(e -> "ended".equals(e.has("event") ? e.get("event").getAsString() : ""))
                .findFirst().orElseThrow();
        assertFalse(forcedEnded.get("natural_finish").getAsBoolean());

        var vote = dealt("riichi_washizu", new JsonObject());
        packets.clear();
        vote.votePhase("end_countdown", 5, null);
        assertTrue(packets.stream().anyMatch(e -> e.has("event")
                && "washizuBloodCancel".equals(e.get("event").getAsString())));

        var natural = dealt("riichi_washizu", obj("starting_score", 10000, "washizu_blood_limit_cc", 1500));
        packets.clear();
        natural.adjust(new int[] {-18000, 18000, 0, 0});
        natural.drawEnd("four_wind_abort");
        natural.nextRound();
        assertEquals(LocalMatch.Phase.FINISHED, natural.phase);
        assertTrue(packets.stream().noneMatch(e -> e.has("event")
                && "washizuBloodCancel".equals(e.get("event").getAsString())));
        var naturalInfo = packets.stream()
                .filter(e -> e.has("packet") && e.getAsJsonObject("packet").has("game_end_info"))
                .map(e -> e.getAsJsonObject("packet").getAsJsonObject("game_end_info"))
                .findFirst().orElseThrow();
        assertTrue(naturalInfo.get("natural_finish").getAsBoolean());
        assertEquals("washizu_blood_limit", naturalInfo.get("match_end_reason").getAsString());
        var naturalEnded = packets.stream()
                .filter(e -> "ended".equals(e.has("event") ? e.get("event").getAsString() : ""))
                .findFirst().orElseThrow();
        assertTrue(naturalEnded.get("natural_finish").getAsBoolean());
    }

    @Test
    void overshootingBloodLimitPreservesNegativePointsAndTurningItOffRestoresTobi() {
        for (boolean blood : List.of(true, false)) {
            var game = dealt("riichi_washizu", obj("starting_score", 10000,
                    "washizu_blood_rules", blood, "washizu_blood_limit_cc", 1500, "open_tobi", true));
            game.adjust(new int[] {-18000, 18000, 0, 0});
            game.drawEnd("four_wind_abort");
            var payer = game.seats.getFirst();
            assertEquals(-8000, payer.score);
            assertEquals(blood ? 1800 : 0, payer.bloodCc);
            assertEquals(blood, game.settlements.getLast().getAsJsonObject("show_result_info").has("blood_cc"));
            assertEquals(blood, payer.view(0, false, true).has("blood_cc"));
            game.nextRound();
            assertEquals(LocalMatch.Phase.FINISHED, game.phase);
        }
    }

    private static List<Integer> allTiles(LocalMatch g) {
        var result = new ArrayList<Integer>(g.wall.tiles);
        for (var p : g.seats) result.addAll(p.hand);
        return result;
    }
}
