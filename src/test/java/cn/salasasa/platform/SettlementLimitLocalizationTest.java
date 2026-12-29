package cn.salasasa.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import cn.satori.mahjong.protocol.SettlementLimit;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class SettlementLimitLocalizationTest {
    private static final List<String> LIMIT_KEYS = List.of(
            "salasasa.ui.mangan",
            "salasasa.ui.haneman",
            "salasasa.ui.baiman",
            "salasasa.ui.sanbaiman",
            "salasasa.ui.leijiyiman",
            "salasasa.ui.yakuman",
            "salasasa.ui.yakuman_double",
            "salasasa.ui.yakuman_multiple");

    @Test
    void everySettlementLimitLabelExistsInChineseEnglishAndJapanese() throws Exception {
        var locales = List.of("zh_cn", "en_us", "ja_jp");
        var tables = new java.util.ArrayList<JsonObject>();
        for (String language : locales) tables.add(locale(language));
        for (String key : LIMIT_KEYS) {
            for (var table : tables) {
                assertNotNull(table.get(key), key);
                assertFalse(table.get(key).getAsString().isBlank(), key);
            }
            var placeholders = tables.stream()
                    .map(table -> table.get(key).getAsString().split("%s", -1).length - 1)
                    .distinct()
                    .toList();
            assertEquals(1, placeholders.size(), key);
            assertEquals(key.equals("salasasa.ui.yakuman_multiple") ? 1 : 0, placeholders.getFirst(), key);
        }
        for (var rank : SettlementLimit.Rank.values()) {
            var sample = new SettlementLimit.Value(rank, rank == SettlementLimit.Rank.YAKUMAN ? 3 : 1);
            for (var table : tables)
                assertNotNull(table.get(sample.labelKey()), sample.labelKey());
        }
    }

    private static JsonObject locale(String language) throws Exception {
        String name = "/assets/satori_mahjong/lang/" + language + ".json";
        try (var in = SettlementLimitLocalizationTest.class.getResourceAsStream(name)) {
            assertNotNull(in, name);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
