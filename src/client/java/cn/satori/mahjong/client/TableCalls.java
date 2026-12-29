package cn.satori.mahjong.client;

import cn.satori.mahjong.SatoriMahjong;
import cn.satori.mahjong.protocol.SettlementVoicePlan;
import cn.satori.mahjong.protocol.TableScene;
import cn.satori.mahjong.protocol.VoiceCharacters;
import cn.satori.mahjong.protocol.VoiceQueue;
import cn.satori.mahjong.protocol.VoiceSlots;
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

    private record PendingSettlement(int actionTick, String character, List<String> yaku,
                                    List<String> fanEvents, String limit) {}

    private TableScene scene;
    private long last = Long.MIN_VALUE;
    private final VoiceQueue settlement = new VoiceQueue();
    private final VoiceSlots<SoundInstance> seatVoices = new VoiceSlots<>();
    private Map<String, Map<String, Double>> durations = Map.of();
    private PendingSettlement pendingSettlement;
    private List<Double> plannedDurations = List.of();
    private boolean settlementStarted;
    private int lastSettlement = -1;

    void tick(TableScene current, boolean characterVoices, IntFunction<String> voiceAtSeat,
              boolean settlementVisible) {
        if (scene != current) {
            scene = current;
            last = Long.MIN_VALUE;
            stopSeatVoices();
            resetSettlement();
        }
        long now = current.now();
        for (var sound : current.sounds(last, now)) {
            last = sound.id();
            String name = sound.name();
            if (name.startsWith("call.") || name.startsWith("gameend.") || name.equals("game.start")) {
                ResourceLocation chosen = resolveVoice(name, voiceAtSeat.apply(sound.actor()), characterVoices);
                if (chosen != null) {
                    var voice = GuiCompat.playUiSound(chosen, 1.0f, CALL_VOLUME);
                    var previous = seatVoices.put(sound.actor(), voice);
                    if (previous != null) stopSound(previous);
                }
            } else play(name, TILE_VOLUME);
        }
        if (!PlayPreferences.voiceYakuAnnouncer()) {
            resetSettlement();
            return;
        }
        boolean anyVoiceActive = seatVoices.anyActive(
                voice -> Minecraft.getInstance().getSoundManager().isActive(voice));
        if (!settlementVisible || current.animating(now)) return;
        if (pendingSettlement != null && !settlementStarted && !anyVoiceActive) enqueuePending();
        if (settlementStarted && !anyVoiceActive) {
            settlement.setGapMillis(PlayPreferences.voiceGapMs());
            settlement.tick(now, this::playSettlementClip);
        }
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

    void announceSettlement(int actionTick, String character, List<String> yaku, List<String> fanEvents, String limit,
                            boolean visible) {
        if (actionTick >= 0 && actionTick <= lastSettlement) return;
        lastSettlement = actionTick;
        clearSettlement();
        pendingSettlement = new PendingSettlement(actionTick,
                character == null ? VoiceCharacters.NONE : character,
                yaku == null ? List.of() : List.copyOf(yaku),
                fanEvents == null ? List.of() : List.copyOf(fanEvents),
                limit == null ? "" : limit);
        settlementStarted = false;
        plannedDurations = planDurations(pendingSettlement);
        if (visible && PlayPreferences.voiceYakuAnnouncer()) enqueuePending();
    }

    /** One entry per yaku event plus the limit event; 0 marks an event without an audio clip. */
    List<Double> settlementDurations() {
        return plannedDurations;
    }

    private List<Double> planDurations(PendingSettlement pending) {
        if (pending == null || VoiceCharacters.NONE.equals(pending.character())
                || !PlayPreferences.voiceYakuAnnouncer()) return List.of();
        durations = VoicePacks.durations();
        var result = new ArrayList<Double>();
        for (var event : SettlementVoicePlan.eventSlots(pending.fanEvents(), pending.yaku(), pending.limit())) {
            if (event == null || event.isEmpty()) {
                result.add(0.0);
                continue;
            }
            var id = VoiceCharacters.characterEvent(pending.character(), event);
            result.add(hasAudio(id) ? durationOrDefault(id) : 0.0);
        }
        return List.copyOf(result);
    }

    private double durationOrDefault(ResourceLocation event) {
        double seconds = VoicePacks.durationSeconds(durations, event.getPath());
        return seconds > 0 ? seconds : .75;
    }

    private void enqueuePending() {
        var pending = pendingSettlement;
        pendingSettlement = null;
        settlementStarted = true;
        if (pending == null || VoiceCharacters.NONE.equals(pending.character())
                || !PlayPreferences.voiceYakuAnnouncer()) return;
        var events = new ArrayList<>(pending.yaku());
        if (!pending.limit().isEmpty()) events.add("gameend." + pending.limit());
        if (events.isEmpty()) return;
        if (durations.isEmpty()) durations = VoicePacks.durations();
        var clips = new ArrayList<ResourceLocation>();
        for (var event : events) {
            var id = VoiceCharacters.characterEvent(pending.character(), event);
            if (hasAudio(id)) clips.add(id);
        }
        if (clips.isEmpty()) return;
        settlement.setGapMillis(PlayPreferences.voiceGapMs());
        settlement.replace(clips);
    }

    /** Stops active settlement playback; an unplayed pending announcement survives until the panel is visible. */
    void clearSettlement() {
        settlement.clear();
        durations = Map.of();
    }

    /** Full reset on panel close, round change or settlement step change. */
    void resetSettlement() {
        lastSettlement = -1;
        pendingSettlement = null;
        plannedDurations = List.of();
        settlementStarted = false;
        clearSettlement();
    }

    void leaveRound() {
        resetSettlement();
        stopSeatVoices();
    }

    private void stopSeatVoices() {
        for (var voice : seatVoices.all()) stopSound(voice);
        seatVoices.clear();
    }

    private static void stopSound(SoundInstance voice) {
        if (voice != null) Minecraft.getInstance().getSoundManager().stop(voice);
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
