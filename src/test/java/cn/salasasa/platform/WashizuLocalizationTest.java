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
        String key = "salasasa.rule.washizu_red_opaque";
        assertEquals("赤五固定为实体牌", zh.get(key).getAsString());
        assertEquals("Red fives are the opaque tile", en.get(key).getAsString());
        assertEquals("赤五を実体牌に固定", ja.get(key).getAsString());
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
