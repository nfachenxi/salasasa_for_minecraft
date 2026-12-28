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
}
