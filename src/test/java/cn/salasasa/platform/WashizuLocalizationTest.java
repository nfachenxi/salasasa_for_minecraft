package cn.salasasa.platform;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class WashizuLocalizationTest {
    private JsonObject locale(String language) throws Exception {
        String name = "/assets/satori_mahjong/lang/" + language + ".json";
        try (var in = getClass().getResourceAsStream(name)) {
            assertNotNull(in, name);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @Test
    void washizuKeysAlignInAllThreeLanguagesWithoutBom() throws Exception {
        var zh = locale("zh_cn");
        var en = locale("en_us");
        var ja = locale("ja_jp");
        assertEquals(zh.keySet(), en.keySet());
        assertEquals(zh.keySet(), ja.keySet());
        String valueKey = "salasasa.rule.washizu_red_opaque";
        assertEquals("赤五固定为实体牌", zh.get(valueKey).getAsString());
        assertEquals("Red fives are the opaque tile", en.get(valueKey).getAsString());
        assertEquals("赤五を実体牌に固定", ja.get(valueKey).getAsString());
        String nameKey = "salasasa.rule.riichi.washizu";
        assertEquals("鹫巢麻将", zh.get(nameKey).getAsString());
        assertEquals("Washizu Mahjong", en.get(nameKey).getAsString());
        assertEquals("鷲巣麻雀", ja.get(nameKey).getAsString());
        for (var table : java.util.List.of(zh, en, ja)) {
            for (String key : java.util.List.of(
                    nameKey,
                    valueKey,
                    "salasasa.rule.enabled",
                    "salasasa.rule.disabled",
                    "salasasa.ui.washizu_mahjong",
                    "salasasa.ui.washizu_doubles",
                    "salasasa.ui.washizu_live_hands",
                    "salasasa.rule.washizu_blood_rules",
                    "salasasa.rule.washizu_blood_limit_cc",
                    "salasasa.rule.washizu_transparency_mode",
                    "salasasa.rule.washizu_desk_projection",
                    "salasasa.rule.washizu_discard_draw_70",
                    "salasasa.rule.washizu_mc_health_link",
                    "salasasa.rule.washizu_lethal_blood",
                    "salasasa.washizu.transparency.3",
                    "salasasa.washizu.transparency.2",
                    "salasasa.washizu.transparency.4",
                    "salasasa.washizu.cc",
                    "salasasa.washizu.blood",
                    "salasasa.washizu.critical",
                    "salasasa.washizu.critical_hint",
                    "salasasa.washizu.blood_meter",
                    "salasasa.washizu.result_blood",
                    "salasasa.washizu.blood_limit_reached")) {
                assertTrue(table.has(key), key);
                assertFalse(table.get(key).getAsString().isBlank(), key);
            }
        }
        for (String file : new String[] {"zh_cn", "en_us", "ja_jp"}) {
            try (var in = getClass().getResourceAsStream("/assets/satori_mahjong/lang/" + file + ".json")) {
                byte[] bytes = in.readAllBytes();
                assertFalse(bytes.length >= 3 && (bytes[0] & 0xff) == 0xef
                        && (bytes[1] & 0xff) == 0xbb && (bytes[2] & 0xff) == 0xbf, file);
            }
        }
        assertTrue(PlatformText.label("赤五固定为实体牌").equals("赤五固定为实体牌"));
    }
}
