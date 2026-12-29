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
        assertFalse(first.stopped, "Known durations advance naturally instead of cutting the clip");
    }

    @Test
    void configuredGapAndFallbackDurationSequenceWithoutStoppingKnownClips() {
        var queue = new VoiceQueue();
        queue.setGapMillis(200);
        assertEquals(200 * MS, queue.gapNanos());
        var played = new ArrayList<ResourceLocation>();
        var playback = new ArrayList<Playback>();
        Function<ResourceLocation, VoiceQueue.Playback> play = event -> {
            played.add(event);
            var sound = new Playback();
            sound.duration = played.size() == 1 ? .4 : played.size() == 2 ? Double.NaN : 0;
            playback.add(sound);
            return sound;
        };
        queue.replace(List.of(YAKU, LIMIT, OTHER));
        queue.tick(0, play);
        queue.tick(599 * MS, play);
        assertEquals(List.of(YAKU), played);
        queue.tick(600 * MS, play);
        assertEquals(List.of(YAKU, LIMIT), played);
        assertFalse(playback.getFirst().stopped);
        // Missing or invalid durations use the safe fallback (0.75s) plus the configured gap.
        queue.tick(1_549 * MS, play);
        assertEquals(List.of(YAKU, LIMIT), played);
        queue.tick(1_550 * MS, play); // Still reported active: overrun waits for the clip to end.
        assertEquals(List.of(YAKU, LIMIT), played);
        playback.get(1).active = false;
        queue.tick(1_551 * MS, play);
        queue.tick(1_750 * MS, play);
        assertEquals(List.of(YAKU, LIMIT), played);
        queue.tick(1_751 * MS, play);
        assertEquals(List.of(YAKU, LIMIT, OTHER), played);
        // Out-of-range configured gaps clamp to the documented bounds.
        queue.setGapMillis(-20);
        assertEquals(0, queue.gapNanos());
        queue.setGapMillis(9_999);
        assertEquals(500 * MS, queue.gapNanos());
    }

    @Test
    void cleanupStopsActiveTailAfterKnownDurationAdvances() {
        var queue = new VoiceQueue();
        var played = new ArrayList<ResourceLocation>();
        var playback = new ArrayList<Playback>();
        Function<ResourceLocation, VoiceQueue.Playback> play = event -> {
            played.add(event);
            var sound = new Playback();
            sound.duration = .4;
            playback.add(sound);
            return sound;
        };
        queue.replace(List.of(YAKU, LIMIT));
        queue.tick(0, play);
        queue.tick(480 * MS, play);
        assertEquals(List.of(YAKU, LIMIT), played);
        assertTrue(playback.getFirst().active, "A known-duration clip is not cut early");
        queue.clear();
        assertTrue(playback.getFirst().stopped, "The retired tail must still be stopped on cleanup");
        assertTrue(playback.getLast().stopped, "The current clip is stopped on cleanup");

        played.clear();
        playback.clear();
        queue.replace(List.of(YAKU, LIMIT));
        queue.tick(1_000 * MS, play);
        queue.tick(1_480 * MS, play);
        assertTrue(playback.getFirst().active);
        queue.replace(List.of(OTHER));
        assertTrue(playback.getFirst().stopped, "Replacement stops an active retired tail too");
        assertTrue(playback.getLast().stopped, "Replacement stops the current clip");
        queue.tick(2_000 * MS, play);
        assertEquals(List.of(YAKU, LIMIT, OTHER), played);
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
