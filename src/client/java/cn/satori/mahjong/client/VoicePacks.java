package cn.satori.mahjong.client;

import cn.satori.mahjong.protocol.VoiceCharacters;
import cn.satori.mahjong.protocol.VoicePackManifest;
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
    private static final ResourceLocation DURATIONS =
            ResourceLocation.fromNamespaceAndPath(VoiceCharacters.NAMESPACE, "voice_durations.json");

    private VoicePacks() {}

    static Map<String, String> characters() {
        var characters = new LinkedHashMap<String, String>();
        characters.put(VoiceCharacters.DEFAULT, I18n.get("salasasa.voice.ichihime"));
        // The 1.21.1 resource stack is ordered from lowest to highest priority.
        for (var resource : Minecraft.getInstance().getResourceManager().getResourceStack(MANIFEST)) {
            try (var reader = resource.openAsReader()) {
                VoicePackManifest.readCharacters(JsonParser.parseReader(reader), characters, GuiCompat::hasTranslation, I18n::get);
            } catch (IOException | RuntimeException ignored) {
                // A malformed optional pack must not hide characters from the other packs.
            }
        }
        characters.put(VoiceCharacters.NONE, I18n.get("salasasa.voice.none"));
        return characters;
    }

    /** Higher-priority packs can supply durations for their own sound events in seconds. */
    static Map<String, Map<String, Double>> durations() {
        var durations = new LinkedHashMap<String, Map<String, Double>>();
        for (var resource : Minecraft.getInstance().getResourceManager().getResourceStack(DURATIONS)) {
            try (var reader = resource.openAsReader()) {
                var manifest = JsonParser.parseReader(reader);
                if (!manifest.isJsonObject()) continue;
                for (var entry : manifest.getAsJsonObject().entrySet()) {
                    var duration = entry.getValue();
                    if (!duration.isJsonPrimitive() || !duration.getAsJsonPrimitive().isNumber()) continue;
                    double seconds = duration.getAsDouble();
                    if (Double.isFinite(seconds) && seconds > 0)
                        durations.computeIfAbsent(resource.sourcePackId(), pack -> new LinkedHashMap<>())
                                .put(entry.getKey(), seconds);
                }
            } catch (IOException | RuntimeException ignored) {
                // Use the other packs' timings, or the player's fallback interval.
            }
        }
        return durations;
    }

    static double durationSeconds(Map<String, Map<String, Double>> durations, String eventPath) {
        double found = 0;
        if (durations == null || eventPath == null) return 0;
        for (var pack : durations.values()) {
            Double seconds = pack.get(eventPath);
            if (seconds != null && Double.isFinite(seconds) && seconds > 0) found = seconds;
        }
        return found;
    }

    static String label(String id, Map<String, String> characters) {
        return characters.getOrDefault(id, id);
    }
}
