package cn.satori.mahjong.client;

import cn.satori.mahjong.SatoriMahjong;
import cn.satori.mahjong.protocol.TableScene;
import cn.satori.mahjong.protocol.VoiceCharacters;
import java.util.function.IntFunction;
import net.minecraft.client.Minecraft;

/** Dispatches table sounds once, including provisional calls that have a live announcement. */
final class TableCalls {
    private static final float CALL_VOLUME = 1.0f;
    private static final float TILE_VOLUME = 1.0f;
    private TableScene scene;
    private long last = Long.MIN_VALUE;

    void tick(TableScene current, boolean seated, boolean characterVoices, IntFunction<String> voiceAtSeat) {
        if (scene != current) {
            scene = current;
            last = Long.MIN_VALUE;
        }
        for (var sound : current.sounds(last, current.now())) {
            last = sound.id();
            if (!seated) continue;
            if (sound.name().startsWith("call.")) {
                var original = SatoriMahjong.id(sound.name());
                var chosen = VoiceCharacters.resolveCall(original, voiceAtSeat.apply(sound.actor()), characterVoices, id -> {
                    var event = Minecraft.getInstance().getSoundManager().getSoundEvent(id);
                    return event != null && event.getWeight() > 0;
                });
                GuiCompat.playUiSound(chosen, 1.0f, CALL_VOLUME);
            } else play(sound.name(), TILE_VOLUME);
        }
    }

    static void play(String name, float volume) {
        if (name.equals("tile.rinshan")) {
            name = "tile.discard";
            volume *= .38f;
        }
        GuiCompat.playUiSound(SatoriMahjong.id(name), 1.0f, volume);
    }
}
