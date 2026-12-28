package cn.satori.mahjong.client;

import cn.satori.mahjong.SatoriMahjong;
import cn.satori.mahjong.protocol.TableScene;
import cn.satori.mahjong.protocol.VoiceCharacters;
import cn.satori.mahjong.protocol.VoiceQueue;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;

/** Dispatches table sounds once, including provisional calls that have a live announcement. */
final class TableCalls {
    private static final float CALL_VOLUME = 1.0f;
    private static final float TILE_VOLUME = 1.0f;
    private TableScene scene;
    private long last = Long.MIN_VALUE;
    private final VoiceQueue settlement = new VoiceQueue();
    private Map<String, Map<String, Double>> durations = Map.of();
    private SoundInstance lastVoice;
    private int lastSettlement = -1;

    void tick(TableScene current, boolean characterVoices, IntFunction<String> voiceAtSeat,
              boolean settlementVisible) {
        if (scene != current) {
            scene = current;
            last = Long.MIN_VALUE;
        }
        long now = current.now();
        for (var sound : current.sounds(last, now)) {
            last = sound.id();
            String name = sound.name();
            if (name.startsWith("call.") || name.startsWith("gameend.") || name.equals("game.start")) {
                ResourceLocation chosen = resolveVoice(name, voiceAtSeat.apply(sound.actor()), characterVoices);
                if (chosen != null) lastVoice = GuiCompat.playUiSound(chosen, 1.0f, CALL_VOLUME);
            } else play(name, TILE_VOLUME);
        }
        if (!PlayPreferences.voiceYakuAnnouncer()) clearSettlement();
        else if (settlementVisible && !current.animating(now) && (lastVoice == null
                || !Minecraft.getInstance().getSoundManager().isActive(lastVoice)))
            settlement.tick(now, this::playSettlementClip);
    }

    private static ResourceLocation resolveVoice(String event, String character, boolean enabled) {
        if (event.startsWith("call.")) {
            if (event.equals("call.ryukyoku")) return SatoriMahjong.id(event);
            return VoiceCharacters.resolveCall(SatoriMahjong.id(event), character, enabled, TableCalls::hasAudio);
        }
        var chosen = enabled ? VoiceCharacters.characterEvent(character, event) : null;
        if (hasAudio(chosen)) return chosen;
        return event.startsWith("gameend.") ? SatoriMahjong.id("call.ryukyoku") : null;
    }

    private static boolean hasAudio(ResourceLocation id) {
        if (id == null) return false;
        var event = Minecraft.getInstance().getSoundManager().getSoundEvent(id);
        return event != null && event.getWeight() > 0;
    }

    void announceSettlement(int actionTick, String character, List<String> yaku, String limit, boolean visible) {
        if (actionTick >= 0 && actionTick <= lastSettlement) return;
        lastSettlement = actionTick;
        clearSettlement();
        if (!visible || !PlayPreferences.voiceYakuAnnouncer() || VoiceCharacters.NONE.equals(character)) return;
        var events = new ArrayList<>(yaku);
        if (!limit.isEmpty()) events.add("gameend." + limit);
        if (events.isEmpty()) return;
        var clips = new ArrayList<ResourceLocation>();
        for (var event : events) {
            var id = VoiceCharacters.characterEvent(character, event);
            if (hasAudio(id)) clips.add(id);
        }
        if (!clips.isEmpty()) durations = VoicePacks.durations();
        settlement.replace(clips);
    }

    void clearSettlement() {
        settlement.clear();
        durations = Map.of();
    }

    void leaveRound() {
        lastSettlement = -1;
        clearSettlement();
        if (lastVoice != null) {
            Minecraft.getInstance().getSoundManager().stop(lastVoice);
            lastVoice = null;
        }
    }

    private VoiceQueue.Playback playSettlementClip(ResourceLocation event) {
        if (!hasAudio(event)) return null;
        var minecraft = Minecraft.getInstance();
        var manager = minecraft.getSoundManager();
        var sound = GuiCompat.playUiSound(event, 1.0f, CALL_VOLUME);
        // A replacement audio file uses its own pack's timing or the fallback.
        double duration = sound.getSound() == null ? 0.0
                : minecraft.getResourceManager().getResource(sound.getSound().getPath())
                        .map(resource -> durations.getOrDefault(resource.sourcePackId(), Map.of())
                                .getOrDefault(event.getPath(), 0.0) / sound.getPitch())
                        .orElse(0.0);
        return new VoiceQueue.Playback() {
            @Override public double durationSeconds() { return duration; }
            @Override public boolean isPlaying() { return manager.isActive(sound); }
            @Override public void stop() { manager.stop(sound); }
        };
    }

    static void play(String name, float volume) {
        if (name.equals("tile.rinshan")) {
            name = "tile.discard";
            volume *= .38f;
        }
        GuiCompat.playUiSound(SatoriMahjong.id(name), 1.0f, volume);
    }
}
