package cn.satori.mahjong.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonParser;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class VoicePackManifestTest {
    @Test
    void labelsPreferTranslatedKeyThenLiteralThenId() {
        var translations = Map.of("name.known", "已翻译", "Literal", "不应翻译");
        var labels = new LinkedHashMap<>(Map.of("ichihime", "旧名称"));
        var manifest = JsonParser.parseString("""
                {"characters":[
                  {"id":"ichihime","name":"一姬"},
                  {"id":"literal","name":"Literal"},
                  {"id":"both","name_key":"name.known","name":"备用"},
                  {"id":"key_only","name_key":"name.known"},
                  {"id":"missing_key","name_key":"name.unknown","name":"备用"},
                  {"id":"fallback","name_key":"name.unknown"},
                  {"id":"unnamed"},
                  {"id":"none","name":"忽略"},
                  {"id":"invalid:character","name":"忽略"}
                ]}
                """);
        VoicePackManifest.readCharacters(manifest, labels, translations::containsKey, translations::get);
        assertEquals(Map.of("ichihime", "一姬", "literal", "Literal", "both", "已翻译",
                "key_only", "已翻译", "missing_key", "备用", "fallback", "fallback", "unnamed", "unnamed"), labels);
    }

    @Test
    void higherPriorityNameWinsWhenTheResourceStackIsReadInOrder() {
        var labels = new LinkedHashMap<>(Map.of("ichihime", "预置一姬"));
        read(labels, """
                {"characters":[{"id":"ichihime","name":"内置一姬"}]}
                """);
        assertEquals("内置一姬", labels.get("ichihime"));
        read(labels, """
                {"characters":[{"id":"ichihime","name":"外置一姬"}]}
                """);
        read(labels, """
                {"characters":[{"id":"ichihime"}]}
                """);
        assertEquals("外置一姬", labels.get("ichihime"));
    }

    @Test
    void absentOrUnresolvedNamesKeepThePresetAndOnlyFillNewIds() {
        var labels = new LinkedHashMap<>(Map.of("ichihime", "预置一姬"));
        read(labels, """
                {"characters":[
                  {"id":"ichihime"},
                  {"id":"ichihime","name_key":"unknown","name":" "},
                  {"id":"other"},
                  {"id":"other","name":"外置角色"},
                  {"id":"other","name_key":"unknown"},
                  {"id":"unnamed"}
                ]}
                """);
        assertEquals(Map.of("ichihime", "预置一姬", "other", "外置角色", "unnamed", "unnamed"), labels);
    }

    private static void read(Map<String, String> labels, String manifest) {
        VoicePackManifest.readCharacters(JsonParser.parseString(manifest), labels, key -> false, key -> key);
    }
}
