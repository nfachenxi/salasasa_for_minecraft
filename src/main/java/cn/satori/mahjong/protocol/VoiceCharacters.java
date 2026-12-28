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
        boolean doubleReach = original.getPath().equals("call.double_reach");
        var fallback = doubleReach
                ? ResourceLocation.fromNamespaceAndPath(original.getNamespace(), "call.reach") : original;
        if (!enabled || !CALLS.contains(fallback.getPath())) return fallback;
        var voice = characterEvent(id, original.getPath());
        if (voice != null && hasAudio.test(voice)) return voice;
        if (doubleReach) {
            voice = characterEvent(id, fallback.getPath());
            if (voice != null && hasAudio.test(voice)) return voice;
        }
        return fallback;
    }

    public static ResourceLocation characterEvent(String id, String event) {
        if (!validId(id) || NONE.equals(id)) return null;
        return ResourceLocation.tryBuild(NAMESPACE, id + "." + event);
    }

    public static String drawEvent(String reason, boolean tenpai) {
        return switch (reason) {
            case "ryuukyoku" -> tenpai ? "gameend.tingpai" : "gameend.noting";
            case "four_wind_abort" -> "gameend.sifenglianda";
            case "four_kan_abort" -> "gameend.sigangliuju";
            case "jiuzhongjiupai" -> "gameend.jiuzhongjiupai";
            case "four_riichi_abort" -> "gameend.sijializhi";
            case "three_ron_abort" -> "call.ryukyoku";
            default -> "";
        };
    }
}
