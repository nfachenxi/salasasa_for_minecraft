package cn.satori.mahjong.client;

import static org.junit.jupiter.api.Assertions.*;

import cn.satori.mahjong.protocol.WashizuTiles;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
