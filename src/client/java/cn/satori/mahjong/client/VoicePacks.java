package cn.satori.mahjong.client;

import cn.satori.mahjong.protocol.VoiceCharacters;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.ResourceLocation;

/** Reads the active pack stack when opening or changing the voice preference. */
final class VoicePacks {
    private static final ResourceLocation MANIFEST =
            ResourceLocation.fromNamespaceAndPath(VoiceCharacters.NAMESPACE, "voices.json");

    private VoicePacks() {}

    static Map<String, String> characters() {
        var characters = new LinkedHashMap<String, String>();
        characters.put(VoiceCharacters.DEFAULT, "salasasa.voice.ichihime");
        for (var resource : Minecraft.getInstance().getResourceManager().getResourceStack(MANIFEST)) {
            try (var reader = resource.openAsReader()) {
                var manifest = JsonParser.parseReader(reader);
                if (!manifest.isJsonObject()) continue;
                var list = manifest.getAsJsonObject().get("characters");
                if (list == null || !list.isJsonArray()) continue;
                for (var row : list.getAsJsonArray()) {
                    if (!row.isJsonObject()) continue;
                    var entry = row.getAsJsonObject();
                    String id = string(entry.get("id"));
                    String key = string(entry.get("name_key"));
                    if (VoiceCharacters.validId(id) && !VoiceCharacters.NONE.equals(id) && !key.isBlank())
                        characters.put(id, key);
                }
            } catch (IOException | RuntimeException ignored) {
                // A malformed optional pack must not hide characters from the other packs.
            }
        }
        characters.put(VoiceCharacters.NONE, "salasasa.voice.none");
        return characters;
    }

    private static String string(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString() : "";
    }

    static String label(String id, Map<String, String> characters) {
        String key = characters.get(id);
        return key != null && I18n.exists(key) ? I18n.get(key) : id;
    }
}
