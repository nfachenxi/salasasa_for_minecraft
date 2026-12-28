package cn.satori.mahjong.protocol;

import com.google.gson.JsonElement;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/** Resolves pack labels against the current language, keeping literal names literal. */
public final class VoicePackManifest {
    private VoicePackManifest() {}

    public static void readCharacters(JsonElement manifest, Map<String, String> labels,
                                      Predicate<String> hasTranslation, Function<String, String> translate) {
        if (!manifest.isJsonObject()) return;
        var list = manifest.getAsJsonObject().get("characters");
        if (list == null || !list.isJsonArray()) return;
        for (var row : list.getAsJsonArray()) {
            if (!row.isJsonObject()) continue;
            var entry = row.getAsJsonObject();
            String id = string(entry.get("id"));
            if (!VoiceCharacters.validId(id) || VoiceCharacters.NONE.equals(id)) continue;
            String key = string(entry.get("name_key"));
            String name = string(entry.get("name"));
            if (!key.isBlank() && hasTranslation.test(key)) {
                String translated = translate.apply(key);
                if (translated != null && !translated.isBlank()) name = translated;
            }
            if (name.isBlank()) labels.putIfAbsent(id, id);
            else labels.put(id, name);
        }
    }

    private static String string(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString() : "";
    }
}
