package cn.satori.mahjong.protocol;

import java.util.ArrayDeque;
import java.util.List;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;

/** Serial playback for the currently presented settlement. */
public final class VoiceQueue {
    private static final long GAP_NS = 80_000_000L;
    private static final double DEFAULT_SECONDS = .75;

    public interface Playback {
        double durationSeconds();
        boolean isPlaying();
        void stop();
    }

    private final ArrayDeque<ResourceLocation> pending = new ArrayDeque<>();
    private Playback current;
    private long nextAt;
    private boolean exactDuration;
    private boolean overrun;
    private boolean waiting;

    public void replace(List<ResourceLocation> clips) {
        clear();
        pending.addAll(clips);
    }

    public void clear() {
        if (current != null) current.stop();
        current = null;
        pending.clear();
        waiting = overrun = false;
    }

    public void tick(long now, Function<ResourceLocation, Playback> play) {
        if (waiting && now - nextAt < 0) return;
        if (current != null) {
            // Minecraft keeps short sounds registered for at least 20 ticks.
            if (!exactDuration && current.isPlaying()) {
                overrun = true;
                return;
            }
            if (exactDuration) current.stop();
            current = null;
            if (overrun) {
                overrun = false;
                nextAt = now + GAP_NS;
                return;
            }
        }
        waiting = false;
        while (!pending.isEmpty()) {
            current = play.apply(pending.removeFirst());
            if (current != null) {
                double duration = current.durationSeconds();
                exactDuration = duration > 0 && duration < Long.MAX_VALUE / 1_000_000_000.0 - 1;
                nextAt = now + Math.round((exactDuration ? duration : DEFAULT_SECONDS) * 1_000_000_000) + GAP_NS;
                waiting = true;
                return;
            }
        }
    }
}
