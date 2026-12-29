package cn.satori.mahjong.client;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Stage 3: 75% grayscale critical view, 3D blood bags, HUD clearance and settlement bag UI. */
class WashizuStage3Test {
    private static final int LIMIT = 2000;
    private static final int FLAG = cn.satori.mahjong.protocol.WashizuTiles.TRANSPARENT_BIT;

    private static JsonObject snapshot(int blood, String subRule, boolean rules, int viewer) {
        var info = new JsonObject();
        info.addProperty("sub_rule", subRule);
        info.addProperty("washizu_blood_rules", rules);
        info.addProperty("washizu_blood_limit_cc", LIMIT);
        info.addProperty("view_player_index", viewer);
        info.addProperty("action_tick", 10);
        var players = new JsonArray();
        for (int seat = 0; seat < 4; seat++) {
            var row = new JsonObject();
            row.addProperty("player_index", seat);
            row.addProperty("blood_rules", true);
            row.addProperty("blood_cc", seat == 1 ? blood : seat * 400);
            players.add(row);
        }
        info.add("players_info", players);
        return info;
    }

    @Test
    void worldPostChainWritesLuminanceToAllThreeChannels() throws Exception {
        //? if >=1.21.9 {
        /*String path = "post_effect/washizu_grayscale.json";
        *///?} else {
        String path = "shaders/post/washizu_grayscale.json";
        //?}
        var resource = getClass().getResourceAsStream("/assets/satori_mahjong/" + path);
        assertNotNull(resource);
        try (var reader = new InputStreamReader(resource, StandardCharsets.UTF_8)) {
            var passes = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("passes");
            var grayscale = passes.get(0).getAsJsonObject();
            var blit = passes.get(1).getAsJsonObject();
            //? if >=1.21.9 {
            /*assertEquals("minecraft:post/color_convolve", grayscale.get("fragment_shader").getAsString());
            var matrices = grayscale.getAsJsonObject("uniforms").getAsJsonArray("ColorConfig");
            assertEquals(3, matrices.size());
            var values = JsonParser.parseString("[0.3, 0.59, 0.11]");
            for (var matrix : matrices) assertEquals(values, matrix.getAsJsonObject().get("value"));
            assertEquals("minecraft:main", blit.get("output").getAsString());
            *///?} else {
            assertEquals("color_convolve", grayscale.get("name").getAsString());
            var uniform = grayscale.getAsJsonArray("uniforms").get(0).getAsJsonObject();
            assertEquals("Saturation", uniform.get("name").getAsString());
            assertEquals(0f, uniform.getAsJsonArray("values").get(0).getAsFloat());
            assertEquals("minecraft:main", blit.get("outtarget").getAsString());
            //?}
        }
    }

    private static JsonObject settlement(int tick, int blood, int delta) {
        return JsonParser.parseString("""
                {"blood_rules":true,"action_tick":%s,
                 "blood_cc":{"0":%s,"1":%s,"2":0,"3":0},
                 "blood_delta_cc":{"0":%s,"1":%s,"2":0,"3":0}}
                """.formatted(tick, blood, blood, delta, delta)).getAsJsonObject();
    }

    @Test
    void criticalFilterTriggersAtExact75PercentAndStopsImmediately() {
        var hud = new WashizuBloodHud();
        hud.snapshot(snapshot(1499, "riichi/washizu", true, 1), 1);
        assertTrue(hud.enabled());
        assertFalse(hud.critical());
        assertFalse(hud.criticalView(true, false, false));
        hud.snapshot(snapshot(1500, "riichi/washizu", true, 1), 1);
        assertTrue(hud.critical(), "1500/2000 is exactly 75%");
        assertTrue(hud.criticalView(true, false, false));
        assertFalse(hud.criticalView(false, false, false), "off table");
        assertFalse(hud.criticalView(true, true, false), "match ended");
        assertFalse(hud.criticalView(true, false, true), "paused or screen switched");

        var finalSnapshot = snapshot(1900, "riichi/washizu", true, 1);
        finalSnapshot.addProperty("washizu_final_confirmation", true);
        hud.snapshot(finalSnapshot, 1);
        assertTrue(hud.critical(), "the settled blood value is preserved");
        assertFalse(hud.criticalView(true, false, false), "restored final confirmation already ended play");

        // Spectator, non-Washizu and blood-rules-off never enable the filter.
        hud.snapshot(snapshot(1900, "riichi/washizu", true, -1), 1);
        assertFalse(hud.enabled());
        assertFalse(hud.critical());
        hud.snapshot(snapshot(1900, "riichi/washizu", true, 2), 1);
        assertFalse(hud.enabled(), "viewer only controls their own seat snapshot");
        hud.snapshot(snapshot(1900, "riichi/standard", true, 1), 1);
        assertFalse(hud.enabled());
        hud.snapshot(snapshot(1900, "riichi/washizu", false, 1), 1);
        assertFalse(hud.enabled());

        // Falling back below 75% clears the filter at once; leave/clear wipes everything.
        hud.snapshot(snapshot(1500, "riichi/washizu", true, 1), 1);
        assertTrue(hud.critical());
        hud.settle(settlement(11, 1400, -100));
        assertFalse(hud.critical());
        assertFalse(hud.criticalView(true, false, false));
        hud.clear();
        assertFalse(hud.enabled());
        assertFalse(hud.critical());
        assertNull(hud.bloodBags());
        assertEquals(0, hud.bloodLimit());
        assertEquals(0f, hud.hitPulse(System.nanoTime()));

        // Crossing 75% raises the one-shot cue, red hit pulse and alert once per settlement tick.
        hud.snapshot(snapshot(1400, "riichi/washizu", true, 1), 1);
        var crossing = settlement(12, 1500, 100);
        hud.settle(crossing);
        assertTrue(hud.critical());
        assertTrue(hud.takeCriticalCue());
        assertTrue(hud.takeAlert());
        assertTrue(hud.hitPulse(System.nanoTime()) > 0f);
        assertFalse(hud.takeCriticalCue());
        hud.settle(crossing);
        assertFalse(hud.takeAlert());
        assertFalse(hud.takeCriticalCue());
        assertTrue(hud.hitPulse(System.nanoTime() + WashizuBloodHud.HIT_PULSE_NS) == 0f);
    }

    @Test
    void threeDimensionalBloodBagLevelsAndHidesOutsideWashizu() {
        assertFalse(TableBloodBagModel.enabled(false, true));
        assertFalse(TableBloodBagModel.enabled(true, false));
        assertTrue(TableBloodBagModel.enabled(true, true));
        assertEquals(0f, TableBloodBagModel.level(0, LIMIT));
        assertEquals(0.5f, TableBloodBagModel.level(1000, LIMIT), 0.0001f);
        assertEquals(0.75f, TableBloodBagModel.level(1500, LIMIT), 0.0001f);
        assertEquals(1f, TableBloodBagModel.level(5000, LIMIT), 0.0001f);
        assertEquals(0f, TableBloodBagModel.level(-50, LIMIT));
        assertEquals(0f, TableBloodBagModel.level(500, 0));
        assertEquals(TableBloodBagModel.LIQUID_HEIGHT * 0.75f,
                TableBloodBagModel.liquidHeight(1500, LIMIT), 0.0001f);
        assertEquals(TableBloodBagModel.LIQUID_HEIGHT * 0.5f,
                TableBloodBagModel.liquidHeight(1000, LIMIT), 0.0001f);
        assertFalse(TableBloodBagModel.critical(1499, LIMIT));
        assertTrue(TableBloodBagModel.critical(1500, LIMIT));
        assertFalse(TableBloodBagModel.critical(0, 0));

        var washizu = washizuBoard(true, "riichi/washizu");
        var bags = washizu.washizuBloodBags();
        assertNotNull(bags);
        assertEquals(4, bags.length);
        assertArrayEquals(new int[] {0, 500, 1000, 1500}, bags);
        assertEquals(LIMIT, washizu.washizuBloodLimit());
        assertTrue(washizu.showsWashizuBlood());

        var standard = washizuBoard(true, "riichi/standard");
        assertNull(standard.washizuBloodBags(), "non-Washizu tables draw no blood bags");
        var noRules = washizuBoard(false, "riichi/washizu");
        assertNull(noRules.washizuBloodBags(), "blood rules off hides every bag");
    }

    @Test
    void rightTopBloodMeterClearsNameplateAndOverlayCardByEightPixels() {
        var board = washizuBoard(true, "riichi/washizu");
        int hudHeight = 3 * 9 + 8;
        int contentWidth = 120;
        for (int width : new int[] {400, 480, 800}) {
            for (int height : new int[] {180, 240, 360}) {
                var slot = board.scoreSlot(1, width, height);
                int edge = WashizuBloodHud.rightEdge(width, hudHeight, slot, 0);
                int boxW = WashizuBloodHud.boxWidth(edge, contentWidth);
                int boxLeft = edge - boxW;
                assertTrue(boxLeft >= 8, "meter stays on screen at " + width + "x" + height);
                boolean overlap = slot.y() < WashizuBloodHud.TOP + hudHeight && slot.y() + 24 > WashizuBloodHud.TOP;
                if (overlap) assertTrue(slot.x() - edge >= WashizuBloodHud.GAP,
                        "8px gap from right nameplate at " + width + "x" + height);
                if (overlap) assertFalse(boxLeft < slot.x() + slot.width() && edge > slot.x()
                        && WashizuBloodHud.TOP < slot.y() + 24 && WashizuBloodHud.TOP + hudHeight > slot.y());
            }
        }
        // Right-side settings / vote card (x = width - overlayWidth - 6).
        int width = 420;
        int overlay = 276;
        var slot = board.scoreSlot(1, width, 360);
        int edge = WashizuBloodHud.rightEdge(width, hudHeight, slot, overlay);
        assertTrue(edge <= width - 6 - overlay - WashizuBloodHud.GAP);
        assertTrue(edge >= 8 + 44, "meter still fits left of the card");
        assertEquals(width - WashizuBloodHud.GAP, WashizuBloodHud.rightEdge(width, hudHeight, null, 0));
        for (int shortWidth : new int[] {320, 400, 480}) {
            for (int shortHeight : new int[] {118, 136, 160, 180}) {
                var rightSlot = board.scoreSlot(1, shortWidth, shortHeight);
                int right = WashizuBloodHud.rightEdge(shortWidth, hudHeight, rightSlot, 0);
                int meterWidth = WashizuBloodHud.boxWidth(right, contentWidth);
                var meter = new WashizuBloodHud.Bounds(right - meterWidth, WashizuBloodHud.TOP, meterWidth, hudHeight);
                for (int seat = 0; seat < 4; seat++) for (int rows : new int[] {1, 2, 3}) {
                    var menu = SalasasaScreen.placeSeatMenu(board.scoreSlot(seat, shortWidth, shortHeight),
                            shortWidth, shortHeight, rows, meter);
                    var border = new WashizuBloodHud.Bounds(menu.x() - 1, menu.y() - 1, menu.width() + 2, menu.height() + 2);
                    assertFalse(border.intersects(meter), shortWidth + "x" + shortHeight + " seat=" + seat);
                    assertTrue(border.x() >= 0 && border.y() >= 0 && border.right() <= shortWidth
                            && border.bottom() <= shortHeight,
                            shortWidth + "x" + shortHeight + " seat=" + seat + " rows=" + rows + " menu=" + menu);
                    for (int row = 0; row < rows; row++) {
                        var button = new WashizuBloodHud.Bounds(menu.x() + 5, menu.y() + 16 + 21 * row,
                                menu.width() - 10, 20);
                        assertFalse(button.intersects(meter));
                        assertTrue(button.bottom() <= menu.bottom());
                    }
                }
            }
        }
    }

    @Test
    void settlementBloodLossesCarryCriticalFlagBagFractionAndIcons() {
        var result = JsonParser.parseString("""
                {"blood_rules":true,"washizu_blood_limit_cc":2000,
                 "blood_cc":{"0":1500,"1":1499,"2":0,"3":2000},
                 "blood_delta_cc":{"0":500,"1":-100,"2":0,"3":2000}}
                """).getAsJsonObject();
        var losses = WashizuBloodHud.resultLosses(true, result);
        assertTrue(losses.get(0).critical());
        assertFalse(losses.get(1).critical());
        assertTrue(losses.get(3).critical());
        assertEquals(0.75f, losses.get(0).fraction(), 0.0001f);
        assertEquals(0.5f, new WashizuBloodHud.Loss(1000, 0, false, 2000).fraction(), 0.0001f);
        assertFalse(new WashizuBloodHud.Loss(0, 0).critical());
        assertEquals(10, WashizuBloodHud.liquidTop(10, 50, 1f));
        assertEquals(30, WashizuBloodHud.liquidTop(10, 50, 0.5f));
        assertEquals(20, WashizuBloodHud.liquidTop(10, 50, 0.75f));
        assertEquals(50, WashizuBloodHud.liquidTop(10, 50, 0f));
    }

    private static PlayBoard washizuBoard(boolean bloodRules, String subRule) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        int[] hand = {15 | FLAG, 12, 13 | FLAG, 14, 17 | FLAG, 18, 21 | FLAG, 23, 25 | FLAG, 31, 33 | FLAG, 35, 36 | FLAG};
        var gameInfo = new JsonObject();
        gameInfo.addProperty("gamestate_id", "washizu-stage3");
        gameInfo.addProperty("room_rule", "riichi");
        gameInfo.addProperty("sub_rule", subRule);
        gameInfo.addProperty("washizu_blood_rules", bloodRules);
        gameInfo.addProperty("washizu_blood_limit_cc", LIMIT);
        gameInfo.addProperty("current_round", 1);
        gameInfo.addProperty("hand_serial", 1);
        gameInfo.addProperty("dealer_index", 0);
        gameInfo.addProperty("view_player_index", 0);
        gameInfo.addProperty("action_tick", 1);
        gameInfo.addProperty("tile_count", 0);
        gameInfo.addProperty("washizu_layouts", true);
        gameInfo.addProperty("auto_sort_default", false);
        gameInfo.addProperty("washizu_desk_projection", true);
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
            row.addProperty("blood_rules", true);
            row.addProperty("blood_cc", seat * 500);
            if (seat == 0) {
                var tiles = new JsonArray();
                for (int code : hand) tiles.add(code);
                row.add("hand_tiles", tiles);
            } else {
                row.add("hand_tiles", new JsonArray());
            }
            players.add(row);
        }
        gameInfo.add("players_info", players);
        var packet = new JsonObject();
        packet.addProperty("type", "gamestate/game_start");
        packet.add("game_info", gameInfo);
        var board = new PlayBoard(null);
        board.accept(packet);
        return board;
    }

    @Test
    void integratedWashizuFlowKeepsSlicesOneAndTwoAndCleansCriticalState() {
        var board = washizuBoard(true, "riichi/washizu");
        assertTrue(board.showsWashizuBlood());
        assertFalse(board.washizuCriticalView());
        assertTrue(board.holeWallMode(), "slice 2 hole wall preserved");
        assertFalse(board.autoSortState(), "slice 2 manual default preserved");
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12), board.handDisplayOrder());

        // First settlement pushes the local viewer (seat 0) to exactly 75%.
        board.accept(settlementPacket(11, 1500, 500));
        assertTrue(board.washizuCriticalView(), "critical filter turns on at 75%");
        assertTrue(board.washizuBloodBags()[0] == 1500);

        // Lower blood restores color immediately.
        board.accept(settlementPacket(12, 1000, -500));
        assertFalse(board.washizuCriticalView());

        // Crossing again then ending the match clears filter, pulse and bags.
        board.accept(settlementPacket(13, 1750, 750));
        assertTrue(board.washizuCriticalView());
        var end = new JsonObject();
        end.addProperty("type", "gamestate/game_end");
        end.addProperty("gamestate_id", "washizu-stage3");
        var endInfo = new JsonObject();
        endInfo.addProperty("match_end_reason", "washizu_blood_limit");
        end.add("game_end_info", endInfo);
        board.accept(end);
        assertFalse(board.washizuCriticalView());
        assertFalse(board.showsWashizuBlood());
        assertNull(board.washizuBloodBags());

        // Leaving the table also clears everything.
        var again = washizuBoard(true, "riichi/washizu");
        again.accept(settlementPacket(11, 1500, 500));
        assertTrue(again.washizuCriticalView());
        again.clear();
        assertFalse(again.showsWashizuBlood());
        assertFalse(again.washizuCriticalView());
        assertNull(again.washizuBloodBags());
    }

    private static JsonObject settlementPacket(int tick, int blood, int delta) {
        var result = JsonParser.parseString("""
                 {"hu_class":"hu_first","hepai_player_index":0,"voice_winner":-1,"hepai_tile":38,
                 "hepai_player_hand":[12,13,14,22,23,24,33,34,35,36,37,28,28,38],
                 "han":5,"fu":30,"limit":"manguan","hu_score":8000,
                 "hu_fan":["立直","平和","断幺","宝牌*2"],"dora_indicators":[37],
                 "action_tick":%s,"blood_rules":true,
                 "blood_cc":{"0":%s,"1":0,"2":0,"3":0},
                 "blood_delta_cc":{"0":%s,"1":0,"2":0,"3":0}}
                """.formatted(tick, blood, delta)).getAsJsonObject();
        var packet = new JsonObject();
        packet.addProperty("type", "gamestate/show_result");
        packet.addProperty("gamestate_id", "washizu-stage3");
        packet.add("show_result_info", result);
        return packet;
    }
}
