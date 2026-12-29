package cn.satori.mahjong.protocol;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("loader")
class VoiceQueueTest {
    private static final long MS = 1_000_000L;
    private static final ResourceLocation YAKU = VoiceCharacters.characterEvent("ichihime", "fan_rich");
    private static final ResourceLocation LIMIT = VoiceCharacters.characterEvent("ichihime", "gameend_manguan");
    private static final ResourceLocation MISSING = VoiceCharacters.characterEvent("ichihime", "fan_missing");
    private static final ResourceLocation OTHER = VoiceCharacters.characterEvent("other", "fan_drich");

    private static final class Playback implements VoiceQueue.Playback {
        boolean active = true;
        boolean stopped;
        double duration;

        @Override public double durationSeconds() { return duration; }
        @Override public boolean isPlaying() { return active; }
        @Override public void stop() { stopped = true; active = false; }
    }

    @Test
    void audioOrderUsesDurationAndGapAndSkipsMissingEntries() {
        var queue = new VoiceQueue();
        var played = new ArrayList<ResourceLocation>();
        var first = new Playback();
        first.duration = .402;
        var last = new Playback();
        Function<ResourceLocation, VoiceQueue.Playback> play = event -> {
            if (event.equals(MISSING)) return null;
            played.add(event);
            return event.equals(YAKU) ? first : last;
        };
        queue.replace(List.of(MISSING, YAKU, LIMIT));
        queue.tick(0, play);
        queue.tick(481 * MS, play);
        assertEquals(List.of(YAKU), played);
        queue.tick(482 * MS, play);
        assertEquals(List.of(YAKU, LIMIT), played);
        assertTrue(first.stopped);
    }

    @Test
    void activeClipCanOverrunAndReplacementOrLeavingStopsItAndDropsPendingClips() {
        var queue = new VoiceQueue();
        var played = new ArrayList<ResourceLocation>();
        var playback = new ArrayList<Playback>();
        Function<ResourceLocation, VoiceQueue.Playback> play = event -> {
            played.add(event);
            var sound = new Playback();
            playback.add(sound);
            return sound;
        };
        queue.replace(List.of(YAKU, LIMIT));
        queue.tick(0, play);
        queue.tick(829 * MS, play);
        assertEquals(List.of(YAKU), played);
        queue.tick(830 * MS, play);
        playback.getFirst().active = false;
        queue.tick(901 * MS, play);
        queue.tick(980 * MS, play);
        assertEquals(List.of(YAKU), played);
        queue.tick(981 * MS, play);
        assertEquals(List.of(YAKU, LIMIT), played);

        queue.replace(List.of(OTHER, LIMIT));
        assertTrue(playback.getLast().stopped);
        queue.tick(982 * MS, play);
        assertEquals(List.of(YAKU, LIMIT, OTHER), played);
        queue.clear();
        assertTrue(playback.getLast().stopped);
        queue.tick(10_000 * MS, play);
        assertEquals(List.of(YAKU, LIMIT, OTHER), played);
    }
}
