package cn.satori.mahjong.protocol;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonPrimitive;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class VoiceCharactersTest {
    @Test void callsUseTheSelectedCharacterAndFallBackWhenUnavailable() {
        for (String action : List.of("chi", "pon", "kan", "reach", "ron", "tsumo", "ryukyoku", "nuki")) {
            var original = ResourceLocation.fromNamespaceAndPath("satori_mahjong", "call." + action);
            var alternate = ResourceLocation.fromNamespaceAndPath("mahjong_voices", "pack_voice.call." + action);
            assertEquals(alternate, VoiceCharacters.resolveCall(original, "pack_voice", true, alternate::equals));
            assertEquals(original, VoiceCharacters.resolveCall(original, "pack_voice", true, id -> false));
            assertEquals(original, VoiceCharacters.resolveCall(original, "pack_voice", false, id -> true));
            assertEquals(original, VoiceCharacters.resolveCall(original, VoiceCharacters.NONE, true, id -> true));
        }
        var discard = ResourceLocation.fromNamespaceAndPath("satori_mahjong", "tile.discard");
        assertEquals(discard, VoiceCharacters.resolveCall(discard, VoiceCharacters.DEFAULT, true, id -> true));
        assertEquals(VoiceCharacters.DEFAULT, VoiceCharacters.read(null));
        assertEquals(VoiceCharacters.DEFAULT, VoiceCharacters.read(new JsonPrimitive("invalid:voice")));
    }
}
