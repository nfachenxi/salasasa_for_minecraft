package cn.satori.mahjong.protocol;

import java.util.ArrayDeque;
import java.util.List;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;

/** Serial playback for the currently presented settlement. */
public final class VoiceQueue {
    private static final double DEFAULT_SECONDS = .75;

    public interface Playback {
        double durationSeconds();
        boolean isPlaying();
        void stop();
    }

    private final ArrayDeque<ResourceLocation> pending = new ArrayDeque<>();
    private final ArrayDeque<Playback> lingering = new ArrayDeque<>();
    private Playback current;
    private long nextAt;
    private long gapNs = PlayTiming.DEFAULT_VOICE_GAP_MS * 1_000_000L;
    private boolean exactDuration;
    private boolean overrun;
    private boolean waiting;

    public void setGapMillis(int gapMillis) {
        gapNs = PlayTiming.clampVoiceGapMs(gapMillis) * 1_000_000L;
    }

    public long gapNanos() {
        return gapNs;
    }

    public void replace(List<ResourceLocation> clips) {
        clear();
        pending.addAll(clips);
    }

    public void clear() {
        if (current != null) current.stop();
        current = null;
        while (!lingering.isEmpty()) lingering.removeFirst().stop();
        pending.clear();
        waiting = overrun = false;
    }

    public void tick(long now, Function<ResourceLocation, Playback> play) {
        lingering.removeIf(playback -> !playback.isPlaying());
        if (waiting && now - nextAt < 0) return;
        if (current != null) {
            // Unknown durations keep waiting while the sound manager still reports playback.
            if (!exactDuration && current.isPlaying()) {
                overrun = true;
                return;
            }
            // Known durations advance on their own schedule without cutting the clip. Keep the handle
            // while its audio tail is still alive so cleanup can stop it without truncating normal playback.
            if (current.isPlaying()) lingering.addLast(current);
            current = null;
            if (overrun) {
                overrun = false;
                nextAt = now + gapNs;
                return;
            }
        }
        waiting = false;
        while (!pending.isEmpty()) {
            current = play.apply(pending.removeFirst());
            if (current != null) {
                double duration = current.durationSeconds();
                exactDuration = Double.isFinite(duration) && duration > 0
                        && duration < Long.MAX_VALUE / 1_000_000_000.0 - 1;
                double seconds = exactDuration ? duration : DEFAULT_SECONDS;
                nextAt = now + Math.round(seconds * 1_000_000_000.0) + gapNs;
                waiting = true;
                return;
            }
        }
    }
}
