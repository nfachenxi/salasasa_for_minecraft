package cn.satori.mahjong.protocol;

import com.google.gson.JsonElement;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import net.minecraft.resources.ResourceLocation;

/** Shared character identifiers and call routing for optional voice packs. */
public final class VoiceCharacters {
    public static final String NAMESPACE = "mahjong_voices";
    public static final String DEFAULT = "ichihime";
    public static final String NONE = "none";
    private static final Pattern ID = Pattern.compile("[a-z0-9_-]{1,64}");
    private static final Set<String> CALLS = Set.of(
            "call.chi", "call.pon", "call.kan", "call.reach",
            "call.ron", "call.tsumo", "call.ryukyoku", "call.nuki");

    private VoiceCharacters() {}

    public static boolean validId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    public static String read(JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
            return DEFAULT;
        String id = value.getAsString();
        return validId(id) ? id : DEFAULT;
    }

    public static ResourceLocation resolveCall(ResourceLocation original, String id, boolean enabled,
                                               Predicate<ResourceLocation> hasAudio) {
        if (!enabled || !CALLS.contains(original.getPath()) || !validId(id) || NONE.equals(id)) return original;
        var voice = ResourceLocation.fromNamespaceAndPath(NAMESPACE, id + "." + original.getPath());
        return hasAudio.test(voice) ? voice : original;
    }
}
