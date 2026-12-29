package cn.satori.mahjong.client;

import static org.junit.jupiter.api.Assertions.*;

import cn.satori.mahjong.protocol.TableLayout;
import cn.satori.mahjong.protocol.TableScene;
import cn.satori.mahjong.protocol.WashizuTiles;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class WashizuClientTileTest {
    private static final int FLAG = WashizuTiles.TRANSPARENT_BIT;

    @Test
    void guiTileStripsTransparentBitBeforeTextureLookup() {
        assertEquals(5, GuiTile.normalizedFace(5 | FLAG));
        assertEquals(37, GuiTile.normalizedFace(37 | FLAG));
        assertEquals(5, GuiTile.normalizedFace(5));
        assertTrue(GuiTile.isTransparentTile(5 | FLAG));
        assertTrue(GuiTile.isTransparentTile(37 | FLAG));
        assertFalse(GuiTile.isTransparentTile(5));
    }

    private static JsonObject snapshot() {
        return JsonParser.parseString("""
                {"sub_rule":"riichi/washizu","washizu_blood_rules":true,"washizu_blood_limit_cc":2000,
                 "view_player_index":1,"action_tick":10,
                 "players_info":[{"player_index":1,"blood_rules":true,"blood_cc":1400}]}
                """).getAsJsonObject();
    }

    private static JsonObject settlement(int tick, int blood, int delta) {
        return JsonParser.parseString("""
                {"blood_rules":true,"action_tick":%s,
                 "blood_cc":{"1":%s,"2":125},"blood_delta_cc":{"1":%s,"2":-200}}
                """.formatted(tick, blood, delta)).getAsJsonObject();
    }

    @Test
    void bloodMeterAlertsOncePerSettlementAndResetsForReconnectAndSpectating() {
        var hud = new WashizuBloodHud();
        hud.snapshot(snapshot(), 1);
        assertTrue(hud.enabled());
        assertEquals(.7f, hud.fraction(), .001f);
        assertFalse(hud.critical());
        assertFalse(hud.takeAlert());

        var firstWarning = settlement(11, 1500, 100);
        hud.settle(firstWarning);
        assertTrue(hud.critical());
        assertTrue(hud.takeAlert());
        hud.settle(firstWarning);
        assertFalse(hud.takeAlert());
        hud.settle(settlement(12, 1510, 510));
        assertFalse(hud.takeAlert());
        hud.settle(settlement(13, 1910, 400));
        assertTrue(hud.takeAlert());
        hud.settle(settlement(14, 2000, 90));
        assertTrue(hud.takeAlert());
        hud.settle(settlement(15, 2150, 150));
        assertEquals(1f, hud.fraction());
        assertFalse(hud.takeAlert());

        hud.settle(settlement(16, 2700, 550));
        hud.clear();
        assertFalse(hud.enabled());
        assertFalse(hud.critical());
        assertFalse(hud.takeAlert());

        var reconnected = snapshot();
        reconnected.addProperty("action_tick", 20);
        hud.snapshot(reconnected, 1);
        hud.settle(firstWarning);
        assertFalse(hud.takeAlert());
        reconnected.remove("view_player_index");
        hud.snapshot(reconnected, 1);
        assertFalse(hud.enabled());
        hud.settle(settlement(21, 2000, 600));
        assertFalse(hud.takeAlert());
        reconnected.addProperty("view_player_index", 1);
        reconnected.addProperty("washizu_blood_rules", false);
        hud.snapshot(reconnected, 1);
        assertFalse(hud.enabled());
        reconnected.addProperty("washizu_blood_rules", true);
        reconnected.addProperty("sub_rule", "riichi/standard");
        hud.snapshot(reconnected, 1);
        assertFalse(hud.enabled());
    }

    @Test
    void resultBloodTextPreservesSignsAndExcludesOrdinarySettlements() {
        var result = settlement(11, 1700, 400);
        var losses = WashizuBloodHud.resultLosses(true, result);
        assertEquals(1700, losses.get(1).total());
        assertEquals("+400", losses.get(1).signedDelta());
        assertEquals("-200", losses.get(2).signedDelta());
        assertEquals("0", new WashizuBloodHud.Loss(0, 0).signedDelta());
        assertTrue(WashizuBloodHud.resultLosses(false, result).isEmpty());
        result.addProperty("blood_rules", false);
        assertTrue(WashizuBloodHud.resultLosses(true, result).isEmpty());
    }

    @Test
    void bloodAndRankResultKeepsConfirmationInside240PixelScreen() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var board = new PlayBoard(null);
        var gameInfo = snapshot();
        gameInfo.addProperty("gamestate_id", "washizu-layout");
        gameInfo.addProperty("room_rule", "riichi");
        var packet = new JsonObject();
        packet.addProperty("type", "gamestate/game_start");
        packet.addProperty("restore_hand", true);
        packet.add("game_info", gameInfo);
        board.accept(packet);
        assertTrue(board.showsWashizuBlood());

        var result = JsonParser.parseString("""
                {"hu_class":"hu_first","hepai_player_index":1,"hepai_tile":38,
                 "hepai_player_hand":[12,13,14,22,23,24,33,34,35,36,37,28,28,38],
                 "han":5,"fu":30,"limit":"manguan","hu_score":8000,
                 "hu_fan":["立直","平和","断幺","宝牌*2"],"dora_indicators":[37],
                 "blood_rules":true,"blood_cc":{"0":800,"1":0,"2":125,"3":0},
                 "blood_delta_cc":{"0":800,"1":0,"2":-200,"3":0}}
                """).getAsJsonObject();
        var panel = RoundResultPanel.fromPacket(board, result, false, null);
        var compact = panel.layout(420, 240);
        assertTrue(compact.scale() < 1f);
        assertTrue(compact.confirmY() >= compact.top());
        assertTrue(compact.confirmY() + RoundResultPanel.BUTTON_HEIGHT <= compact.bottom());
        assertTrue(compact.confirmY() + RoundResultPanel.BUTTON_HEIGHT <= 240);
        assertEquals(1f, panel.layout(420, 400).scale());
    }

    private static JsonObject layoutPacket(String id, int revision, boolean automatic, List<Integer> order) {
        var packet = new JsonObject();
        packet.addProperty("type", "gamestate/local_hand_layout");
        packet.addProperty("gamestate_id", id);
        packet.addProperty("player_index", 0);
        var layout = new JsonObject();
        layout.addProperty("revision", revision);
        layout.addProperty("automatic", automatic);
        var slots = new JsonArray();
        for (int index : order) slots.add(index);
        layout.add("order", slots);
        packet.add("local_hand_layout", layout);
        return packet;
    }

    private static PlayBoard washizuBoard() {
        return washizuBoard(List.of(), true);
    }

    private static PlayBoard washizuBoard(List<Integer> opponentHand, boolean deskProjection) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        int[] hand = {15 | FLAG, 12, 13 | FLAG, 14, 17 | FLAG, 18, 21 | FLAG, 23, 25 | FLAG, 31, 33 | FLAG, 35, 36 | FLAG};
        var gameInfo = new JsonObject();
        gameInfo.addProperty("gamestate_id", "washizu-board");
        gameInfo.addProperty("room_rule", "riichi");
        gameInfo.addProperty("sub_rule", "riichi/washizu");
        gameInfo.addProperty("current_round", 1);
        gameInfo.addProperty("hand_serial", 1);
        gameInfo.addProperty("dealer_index", 0);
        gameInfo.addProperty("view_player_index", 0);
        gameInfo.addProperty("action_tick", 1);
        gameInfo.addProperty("tile_count", 0);
        gameInfo.addProperty("washizu_layouts", true);
        gameInfo.addProperty("auto_sort_default", false);
        gameInfo.addProperty("washizu_desk_projection", deskProjection);
        var players = new JsonArray();
        for (int seat = 0; seat < 4; seat++) {
            var row = new JsonObject();
            row.addProperty("player_index", seat);
            row.addProperty("username", "p" + seat);
            row.addProperty("hand_tiles_count", hand.length);
            row.add("discard_tiles", new JsonArray());
            row.add("combination_mask", new JsonArray());
            row.add("huapai_list", new JsonArray());
            row.addProperty("has_draw_slot", false);
            row.addProperty("riichi_accepted", false);
            row.addProperty("dingque_suit", 0);
            if (seat == 0) {
                var tiles = new JsonArray();
                for (int code : hand) tiles.add(code);
                row.add("hand_tiles", tiles);
            } else {
                var tiles = new JsonArray();
                if (seat == 1) for (int code : opponentHand) tiles.add(code);
                row.add("hand_tiles", tiles);
            }
            players.add(row);
        }
        gameInfo.add("players_info", players);
        var packet = new JsonObject();
        packet.addProperty("type", "gamestate/game_start");
        if (!opponentHand.isEmpty()) packet.addProperty("restore_hand", true);
        packet.add("game_info", gameInfo);
        var board = new PlayBoard(null);
        board.accept(packet);
        return board;
    }

    @Test
    void hudAndDeskReadTheSamePublicCodesInCurrentHandOrder() {
        var raw = List.of(37 | FLAG, 0, 105 | FLAG, 15, 15 | FLAG, 0 | FLAG, 37);
        var board = washizuBoard(raw, true);
        assertEquals(List.of(24 | FLAG, 34 | FLAG, 4 | FLAG), board.publicGlassHudFaces(1));
        assertTrue(board.publicGlassHudFaces(0).isEmpty());
        assertTrue(board.publicGlassHudFaces(2).isEmpty());
        var projected = board.tiles().stream().filter(t -> t.key().startsWith("glassmap-")).toList();
        assertEquals(List.of(24, 34, 4), projected.stream().map(TableScene.Tile::face).toList());
        assertTrue(projected.stream().allMatch(t -> t.seat() == 1));
        var noDesk = washizuBoard(raw, false);
        assertEquals(board.publicGlassHudFaces(1), noDesk.publicGlassHudFaces(1));
        assertTrue(noDesk.tiles().stream().noneMatch(t -> t.key().startsWith("glassmap-")));
        board.clear();
        assertTrue(board.publicGlassHudFaces(1).isEmpty());
    }

    @Test
    void glassDisplayCyclesAllModesAndAllowsOnlyRoomApprovedDeskProjection() {
        var both = PlayPreferences.GlassDisplay.read(null);
        assertEquals(PlayPreferences.GlassDisplay.BOTH, both);
        assertEquals(both, PlayPreferences.GlassDisplay.read(JsonParser.parseString("false")));
        assertEquals(both, PlayPreferences.GlassDisplay.read(JsonParser.parseString("\"future\"")));
        var hud = both.next();
        var desk = hud.next();
        var off = desk.next();
        assertEquals(both, off.next());
        assertTrue(both.hud);
        assertTrue(hud.hud);
        assertFalse(desk.hud);
        assertFalse(off.hud);
        assertTrue(both.showsDesk(true));
        assertFalse(hud.showsDesk(true));
        assertTrue(desk.showsDesk(true));
        assertFalse(off.showsDesk(true));
        for (var mode : PlayPreferences.GlassDisplay.values()) {
            assertFalse(mode.showsDesk(false));
            assertEquals(mode, PlayPreferences.GlassDisplay.read(new com.google.gson.JsonPrimitive(mode.name())));
        }
    }

    @Test
    void fullTransparentHandsFitAroundBoardFurnitureAtNormalAndCompactGuiScales() {
        var board = washizuBoard(java.util.Collections.nCopies(14, 37 | FLAG), true);
        assertEquals(14, board.publicGlassHudFaces(1).size());
        for (int scale : List.of(1, 2)) {
            int w = 854 / scale, h = 480 / scale;
            var occupied = new ArrayList<WashizuBloodHud.Bounds>();
            occupied.add(new WashizuBloodHud.Bounds(6, 6, 207, 34)); // round caption and five dora
            occupied.add(new WashizuBloodHud.Bounds(w - 185, 6, 179, 20)); // top-right tools
            occupied.add(new WashizuBloodHud.Bounds(w - 134, 44, 128, 36)); // critical blood HUD
            occupied.add(new WashizuBloodHud.Bounds(4, board.toolsY(w, h), 15, 85));
            occupied.add(new WashizuBloodHud.Bounds(w - 90, h - 185, 84, 84)); // open sticker grid
            occupied.add(new WashizuBloodHud.Bounds(w - 21, h - 101, 16, 26));
            for (int seat = 0; seat < 4; seat++) {
                var slot = board.scoreSlot(seat, w, h);
                occupied.add(new WashizuBloodHud.Bounds(slot.x(), slot.y(), slot.width(), 23));
            }
            for (int relative : List.of(2, 3, 1)) {
                var slot = board.scoreSlot(relative, w, h);
                var strip = WashizuGlassHud.place(relative, 14, 74, 9, w, h, slot, occupied);
                assertNotNull(strip, "seat " + relative + ", GUI scale " + scale);
                var box = strip.bounds();
                var margin = new WashizuBloodHud.Bounds(box.x() - 8, box.y() - 8, box.width() + 16, box.height() + 16);
                assertTrue(occupied.stream().noneMatch(margin::intersects));
                assertTrue(box.x() >= 8 && box.right() <= w - 8 && box.y() >= 8 && box.bottom() <= h - 8);
                assertTrue(relative == 2 || (relative == 1 ? box.x() >= w / 2 : box.right() <= w / 2));
                assertTrue(strip.columns() * (strip.tileWidth() + 1) - 1 <= box.width() - 8);
                occupied.add(box);
            }
        }
        assertNull(WashizuGlassHud.place(1, 0, 60, 9, 427, 240, board.scoreSlot(1, 427, 240), List.of()));
    }

    @Test
    void glassmapTilesSkipOpaqueMasksAndAreNeverSelectable() {
        var mapped = TableLayout.glassMapTiles(3, 0, List.of(
                15 | FLAG, 0, 37, 37 | FLAG, 16 | FLAG, 0 | FLAG));
        assertEquals(3, mapped.size());
        assertEquals(List.of("glassmap-3-0", "glassmap-3-3", "glassmap-3-4"),
                mapped.stream().map(TableScene.Tile::key).toList());
        assertEquals(List.of(4, 24, 5), mapped.stream().map(TableScene.Tile::face).toList());
        assertTrue(mapped.stream().allMatch(TableScene.Tile::transparent));
        assertFalse(PlayBoard.selectableTile(mapped.getFirst()));
        var hand = TableLayout.handTile("hand-0-0", 0, 4, 0, 1, false, false);
        assertTrue(PlayBoard.selectableTile(hand));
        assertFalse(PlayBoard.selectableTile(null));
    }

    @Test
    void washizuDefaultsToManualOrderAndRespectsExplicitAutomaticFlag() {
        var board = washizuBoard();
        assertFalse(board.autoSortState(), "Washizu starts unsorted in physical draw order");
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12), board.handDisplayOrder());

        var delta = layoutPacket("washizu-board", 99, true, List.of());
        var info = new JsonObject();
        info.addProperty("action_player", 0);
        info.add("action_list", new JsonArray());
        info.add("local_hand_layout", delta.remove("local_hand_layout"));
        delta.addProperty("type", "gamestate/riichi/do_action");
        delta.add("do_action_info", info);
        board.accept(delta);
        assertFalse(board.autoSortState(), "the first hand delta cannot enable sorting");

        var reversed = new ArrayList<Integer>();
        for (int i = 12; i >= 0; i--) reversed.add(i);
        board.accept(layoutPacket("washizu-board", 100, false, reversed));
        assertFalse(board.autoSortState());
        assertEquals(reversed, board.handDisplayOrder());

        // An explicit automatic=false keeps manual state even with an empty order array.
        board.accept(layoutPacket("washizu-board", 101, false, List.of()));
        assertFalse(board.autoSortState());
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12), board.handDisplayOrder());

        // The sort button can explicitly return to automatic sorted presentation.
        board.accept(layoutPacket("washizu-board", 102, true, List.of()));
        assertTrue(board.autoSortState());
        assertFalse(board.handDisplayOrder().equals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12)));
    }

    @Test
    void playBoardFaceLookupNormalizesFlaggedWireCodesAndRedFives() {
        assertEquals(4, PlayBoard.face(15 | FLAG));
        assertEquals(4, PlayBoard.face(15));
        assertEquals(37, PlayBoard.face(0));
        assertEquals(24, PlayBoard.face(37 | FLAG));
        assertEquals(37, PlayBoard.face(9000 | FLAG));
        assertEquals(4 | FLAG, PlayBoard.guiFace(15 | FLAG));
        assertEquals(4, PlayBoard.guiFace(15));
        assertEquals(24 | FLAG, PlayBoard.guiFace(37 | FLAG));
        assertEquals(37, PlayBoard.guiFace(0));
        assertEquals(15, PlayBoard.normal(105 | FLAG));
        assertEquals(25, PlayBoard.normal(205 | FLAG));
        assertEquals(35, PlayBoard.normal(305 | FLAG));
        assertEquals(15, PlayBoard.normal(15 | FLAG));
    }
}
