package cn.satori.mahjong.protocol;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonPrimitive;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("loader")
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

    @Test void doubleRiichiFallsBackToCharacterThenGenericReach() {
        var request = ResourceLocation.fromNamespaceAndPath("satori_mahjong", "call.double_reach");
        var generic = ResourceLocation.fromNamespaceAndPath("satori_mahjong", "call.reach");
        var regular = VoiceCharacters.characterEvent("voice", "call.reach");
        var doubled = VoiceCharacters.characterEvent("voice", "call.double_reach");
        assertEquals(doubled, VoiceCharacters.resolveCall(request, "voice", true, id -> true));
        assertEquals(regular, VoiceCharacters.resolveCall(request, "voice", true, regular::equals));
        assertEquals(generic, VoiceCharacters.resolveCall(request, "voice", true, id -> false));
        assertEquals(generic, VoiceCharacters.resolveCall(request, "none", true, id -> true));
        assertEquals(generic, VoiceCharacters.resolveCall(request, "voice", false, id -> true));
        assertEquals(generic, VoiceCharacters.resolveCall(generic, "voice", true, doubled::equals));
    }

    @Test void drawReasonSelectsTheObserverVoice() {
        assertEquals("gameend.tingpai", VoiceCharacters.drawEvent("ryuukyoku", true));
        assertEquals("gameend.noting", VoiceCharacters.drawEvent("ryuukyoku", false));
        assertEquals("gameend.sifenglianda", VoiceCharacters.drawEvent("four_wind_abort", false));
        assertEquals("gameend.sigangliuju", VoiceCharacters.drawEvent("four_kan_abort", false));
        assertEquals("gameend.jiuzhongjiupai", VoiceCharacters.drawEvent("jiuzhongjiupai", false));
        assertEquals("gameend.sijializhi", VoiceCharacters.drawEvent("four_riichi_abort", false));
        assertEquals("call.ryukyoku", VoiceCharacters.drawEvent("three_ron_abort", false));
        assertEquals("", VoiceCharacters.drawEvent("hu_self", true));
    }
}
