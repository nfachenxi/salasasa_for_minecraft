package cn.salasasa.platform;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class PlatformLocalizationTest {
    private JsonObject locale(String language) throws Exception {
        String name = "/assets/satori_mahjong/lang/" + language + ".json";
        try (var in = getClass().getResourceAsStream(name)) {
            assertNotNull(in, name);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @Test void bothLanguagesCoverAllRoomOptionsAndRegionalRules() throws Exception {
        var zh = locale("zh_cn");
        var en = locale("en_us");
        assertEquals(zh.keySet(), en.keySet());
        Set<String> labels = zh.entrySet().stream().filter(e -> e.getKey().startsWith("salasasa."))
                .map(e -> e.getValue().getAsString()).collect(Collectors.toSet());
        for (var raw : LobbyRules.riichiOptions()) {
            var option = raw.getAsJsonObject();
            assertTrue(labels.contains(option.get("label").getAsString()), option.toString());
            for (var choice : option.getAsJsonArray("choices")) {
                if (choice.getAsString().codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN))
                    assertTrue(labels.contains(choice.getAsString()), option.toString());
            }
        }
        for (var rule : Map.of("changsha", "Changsha Mahjong", "nanchang", "Nanchang Mahjong").entrySet())
            assertEquals(rule.getValue(), en.get("salasasa.rule." + rule.getKey()).getAsString());
    }

    @Test void sourceAndTargetMessagesHaveMatchingFormatArgs() throws Exception {
        var zh = locale("zh_cn");
        var en = locale("en_us");
        for (String key : zh.keySet()) {
            if (!key.startsWith("salasasa.")) continue;
            assertEquals(zh.get(key).getAsString().split("%s", -1).length,
                    en.get(key).getAsString().split("%s", -1).length, key);
        }
    }

    private JsonObject clientLocale(String language) throws Exception {
        String name = "/assets/salasasa_for_minecraft/lang/" + language + ".json";
        try (var in = getClass().getResourceAsStream(name)) {
            assertNotNull(in, name);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @Test void clientSettingsAlignAcrossThreeLanguages() throws Exception {
        var tables = List.of(clientLocale("zh_cn"), clientLocale("en_us"), clientLocale("ja_jp"));
        assertEquals(tables.get(0).keySet(), tables.get(1).keySet());
        assertEquals(tables.get(0).keySet(), tables.get(2).keySet());
        for (String key : List.of("salasasa.settings.animation_speed", "salasasa.settings.voice_gap_ms",
                "salasasa.settings.desk_projection")) {
            for (var table : tables) {
                assertTrue(table.has(key), key);
                assertFalse(table.get(key).getAsString().isBlank(), key);
                assertTrue(table.get(key).getAsString().contains("%s"), key);
            }
            assertEquals(1, tables.stream()
                    .map(table -> table.get(key).getAsString().split("%s", -1).length).distinct().count(), key);
            for (var table : tables)
                assertEquals(2, table.get(key).getAsString().split("%s", -1).length, key);
        }
        for (var table : tables) {
            for (var mode : List.of("on", "off"))
                assertFalse(table.get("salasasa.pref.desk_projection." + mode).getAsString().isBlank());
            assertTrue(table.keySet().stream().noneMatch(key -> key.contains("glass_display")));
        }
        for (String key : tables.get(0).keySet()) {
            if (!key.startsWith("salasasa.")) continue;
            long placeholders = tables.get(0).get(key).getAsString().split("%s", -1).length;
            for (var table : tables) assertEquals(placeholders, table.get(key).getAsString().split("%s", -1).length, key);
        }
    }
}
