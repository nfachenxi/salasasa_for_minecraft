package cn.satori.mahjong;

import cn.salasasa.platform.LobbyRules;
import com.google.gson.JsonObject;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LocalRoomSettingsTest {
    @Test void preservesAllUnitySpeedChoicesAndTheLegacyFastAlias() {
        var form = new JsonObject();
        assertEquals("medium", LocalRoomSettings.read("beginner", form).get("bot_speed").getAsString());
        for (String speed : List.of("instant", "fast", "medium", "slow", "standard")) {
            form.addProperty("bot_speed", speed);
            assertEquals(speed.equals("standard") ? "fast" : speed,
                    LocalRoomSettings.read("beginner", form).get("bot_speed").getAsString());
        }
        assertThrows(IllegalArgumentException.class, () -> LocalRoomSettings.botSpeed("turbo"));
    }
    @Test void acceptsEveryUneditedCreationFormAndPreservesSettings() {
        for (String preset : List.of("beginner", "intermediate", "advanced", "majsoul", "tenhou", "sichuan",
                "sichuan_exchange", "classical", "zhongyong", "hongzhong", "nanchang", "beijing", "shanxi", "shanghai", "wuhan")) {
            var form = LobbyRules.tableConfig(preset, new JsonObject());
            form.addProperty("roomname","同桌练习");
            form.addProperty("stepTimerValue", 9);
            assertEquals(form, LocalRoomSettings.read(preset, form));
        }
    }

    @Test void koudianValidatesChoicesAndNormalizesMissingWinds() {
        for (String key : List.of("shanxi_joker_mode", "shanxi_threshold", "shanxi_dealer_bonus",
                "shanxi_winds", "shanxi_pao_not_ready", "shanxi_big_hand_stack")) {
            var bad = new JsonObject();
            bad.addProperty(key, "invalid");
            assertThrows(IllegalArgumentException.class, () -> LocalRoomSettings.read("shanxi", bad));
        }
        var draft = new JsonObject();
        draft.addProperty("shanxi_winds", false);
        draft.addProperty("shanxi_joker_mode", "wind_only");
        var room = LocalRoomSettings.read("shanxi", draft);
        assertEquals("none", room.get("shanxi_joker_mode").getAsString());
        assertEquals("wind_only", draft.get("shanxi_joker_mode").getAsString());
        var label = TableRoomLabel.describe("shanxi", room, false);
        assertTrue(label.contains("山西扣点"));
        assertTrue(label.contains("耗子模式 无耗子"));
    }

    @Test void washizuCreationFormRoundTripsTheRedOpaqueSwitch() {
        var form = LobbyRules.tableConfig("riichi_washizu", new JsonObject());
        form.addProperty("roomname", "鹫巢练习");
        assertTrue(LocalRoomSettings.read("riichi_washizu", form).get("washizu_red_opaque").getAsBoolean());
        form.addProperty("washizu_red_opaque", false);
        var edited = LocalRoomSettings.read("riichi_washizu", form);
        assertEquals("riichi/washizu", edited.get("sub_rule").getAsString());
        assertFalse(edited.get("washizu_red_opaque").getAsBoolean());
        for (String seed : List.of("random_seed", "wallSeed", "master_seed")) {
            form.addProperty(seed, "abcd");
            assertFalse(LocalRoomSettings.visibleOptions("riichi_washizu", form).has(seed));
            assertTrue(LocalRoomSettings.visibleOptions("majsoul", form).has(seed));
        }
        form.addProperty("local_mode", "casual");
        assertEquals("abcd", LocalRoomSettings.visibleOptions("riichi_washizu", form).get("random_seed").getAsString());
        for (var invalid : List.of(new com.google.gson.JsonPrimitive("yes"),
                new com.google.gson.JsonPrimitive(1), new com.google.gson.JsonPrimitive("true"))) {
            var bad = new JsonObject();
            bad.addProperty("roomname", "坏设置");
            bad.add("washizu_red_opaque", invalid);
            assertThrows(IllegalArgumentException.class, () -> LocalRoomSettings.read("riichi_washizu", bad), invalid.toString());
        }
    }

    @Test void washizuPhaseThreeSwitchesRoundTripAndRejectInvalidTypes() {
        var form = LobbyRules.tableConfig("riichi_washizu", new JsonObject());
        assertTrue(form.get("washizu_desk_projection").getAsBoolean());
        assertTrue(form.get("washizu_discard_draw_70").getAsBoolean());
        assertTrue(form.get("washizu_mc_health_link").getAsBoolean());
        assertFalse(form.get("washizu_lethal_blood").getAsBoolean());
        assertEquals("none", form.getAsJsonObject("detailed_config").get("rank_points").getAsString());

        form.addProperty("roomname", "鹫巢三期");
        form.addProperty("washizu_desk_projection", false);
        form.addProperty("washizu_discard_draw_70", false);
        form.addProperty("washizu_mc_health_link", false);
        form.addProperty("washizu_lethal_blood", true);
        form.getAsJsonObject("detailed_config").addProperty("rank_points", "5_15");
        var edited = LocalRoomSettings.read("riichi_washizu", form);
        assertFalse(edited.get("washizu_desk_projection").getAsBoolean());
        assertFalse(edited.get("washizu_discard_draw_70").getAsBoolean());
        assertFalse(edited.get("washizu_mc_health_link").getAsBoolean());
        assertTrue(edited.get("washizu_lethal_blood").getAsBoolean());
        assertEquals("5_15", edited.getAsJsonObject("detailed_config").get("rank_points").getAsString());
        var label = TableRoomLabel.describe("riichi_washizu", edited, false);
        assertTrue(label.contains("70张舍牌流局 关闭"));
        assertTrue(label.contains("达上限处决致死 开启"));
        assertTrue(label.contains("顺位分 15/5/-5/-15"));

        for (var key : List.of("washizu_desk_projection", "washizu_discard_draw_70",
                "washizu_mc_health_link", "washizu_lethal_blood")) {
            for (var invalid : List.of(new com.google.gson.JsonPrimitive("yes"),
                    new com.google.gson.JsonPrimitive(1), new com.google.gson.JsonPrimitive("true"))) {
                var bad = new JsonObject();
                bad.addProperty("roomname", "坏设置");
                bad.addProperty(key, invalid.getAsString());
                if (invalid.getAsJsonPrimitive().isNumber()) bad.addProperty(key, 1);
                assertThrows(IllegalArgumentException.class,
                        () -> LocalRoomSettings.read("riichi_washizu", bad), key + " " + invalid);
            }
        }
    }

    @Test void washizuCreationNormalizesBloodAndTransparencyOptions() {
        var form = new JsonObject();
        form.addProperty("washizu_blood_rules", false);
        form.addProperty("washizu_blood_limit_cc", 3000);
        form.addProperty("washizu_transparent_count", 2);
        var edited = LocalRoomSettings.read("riichi_washizu", form);
        assertFalse(edited.get("washizu_blood_rules").getAsBoolean());
        assertEquals(3000, edited.get("washizu_blood_limit_cc").getAsInt());
        assertEquals(2, edited.get("washizu_transparency_mode").getAsInt());
        assertTrue(TableRoomLabel.describe("riichi_washizu", edited, false).contains("2透2实"));
        assertFalse(TableRoomLabel.describe("riichi_washizu", edited, false).contains("抽血上限"));
        assertFalse(LocalRoomSettings.read("majsoul", form).has("washizu_blood_rules"));

        form.addProperty("washizu_blood_limit_cc", 1_000_000);
        form.addProperty("washizu_transparent_count", 2.5);
        var safe = LocalRoomSettings.read("riichi_washizu", form);
        assertEquals(2000, safe.get("washizu_blood_limit_cc").getAsInt());
        assertEquals(3, safe.get("washizu_transparency_mode").getAsInt());

        for (var mode : List.of("two_transparent", "all_transparent")) {
            form.addProperty("washizu_transparency_mode", mode);
            var editedMode = LocalRoomSettings.read("riichi_washizu", form);
            int expected = mode.equals("two_transparent") ? 2 : 4;
            assertEquals(expected, editedMode.get("washizu_transparency_mode").getAsInt());
            assertFalse(editedMode.has("washizu_transparent_count"));
            assertEquals(expected, LocalRoomSettings.visibleOptions("riichi_washizu", editedMode)
                    .get("washizu_transparency_mode").getAsInt());
            assertTrue(TableRoomLabel.describe("riichi_washizu", editedMode, false)
                    .contains(expected == 2 ? "2透2实" : "全透明"));
        }
    }

    @Test void invalidSettingsAreRejectedBeforeCreatingARoom() {
        var form = new JsonObject();
        form.addProperty("roundTimerValue", -1);
        assertThrows(IllegalArgumentException.class, () -> LocalRoomSettings.read("advanced", form));
        form.remove("roundTimerValue");
        form.addProperty("starting_score", 12345);
        assertThrows(IllegalArgumentException.class, () -> LocalRoomSettings.read("majsoul", form));
        form.remove("starting_score");
        form.addProperty("random_seed", "abcd");
        assertThrows(IllegalArgumentException.class, () -> LocalRoomSettings.read("sichuan", form));
    }

    @Test void rejectsInvalidEditsAndAcceptsBoundaryValuesForCustomRooms() {
        for (var bad : List.of(
                List.of("beginner", "{'roomname':'   '}"),
                List.of("beginner", "{'use_flowers':'true'}"),
                List.of("beginner", "{'hepai_limit':'8'}"),
                List.of("beginner", "{'stepTimerValue':100.5}"),
                List.of("advanced", "{'hepai_limit':65}"),
                List.of("advanced", "{'jinluo_weather':'unsupported'}"),
                List.of("majsoul", "{'hepai_way':'unknown'}"),
                List.of("tenhou", "{'detailed_config':{'extension_rounds':9999}}"),
                List.of("sichuan", "{'real_time':true}"),
                List.of("sichuan_exchange", "{'tactical_grace_seconds':2}"))) {
            var input = com.google.gson.JsonParser.parseString(bad.get(1).replace('\'','"')).getAsJsonObject();
            assertThrows(IllegalArgumentException.class, () -> LocalRoomSettings.read(bad.getFirst(), input), bad.toString());
        }
        var edited = new JsonObject();
        for (String seed : List.of("", "0", "A".repeat(64), "0x" + "f".repeat(64))) {
            edited.addProperty("random_seed", seed);
            edited.addProperty("hepai_limit", 64);
            edited.addProperty("stepTimerValue", 0);
            assertEquals(seed,LocalRoomSettings.read("advanced",edited).get("random_seed").getAsString());
        }
    }
}
