package cn.satori.mahjong.protocol;

import java.util.List;

/**
 * Fan reveal schedule for the result panel, aligned with each yaku voice clip and the configured gap.
 * Missing or invalid durations (or no voice track at all) fall back to the speed-scaled base step.
 */
public final class SettlementTimeline {
    public static final long BASE_FAN_STEP_NS = 500_000_000L;
    private static final double MAX_VOICE_SECONDS = 60.0;

    private final long baseStepNs;
    private final long[] fanRevealAtNs;
    private final long fanTotalNs;
    private final long extraStepNs;
    private final long summaryAtNs;
    private final long lastStepNs;

    public SettlementTimeline(int fanCount, List<Double> voiceDurationsSeconds,
                              int voiceGapMs, float animationSpeed) {
        float speed = PlayTiming.clampAnimationSpeed(animationSpeed);
        long gapNs = PlayTiming.clampVoiceGapMs(voiceGapMs) * 1_000_000L;
        baseStepNs = Math.max(1L, Math.round(BASE_FAN_STEP_NS / (double) speed));
        int count = Math.max(0, fanCount);
        fanRevealAtNs = new long[count];
        var durations = voiceDurationsSeconds == null ? List.<Double>of() : voiceDurationsSeconds;
        long cumulative = 0L;
        long last = baseStepNs;
        for (int i = 0; i < count; i++) {
            long step = stepFor(durations, i, gapNs);
            cumulative += step;
            fanRevealAtNs[i] = cumulative;
            last = step;
        }
        fanTotalNs = cumulative;
        extraStepNs = extraStepNs(durations, count, gapNs, last);
        summaryAtNs = fanTotalNs + extraStepNs;
        lastStepNs = extraStepNs;
    }

    private long extraStepNs(List<Double> durations, int count, long gapNs, long last) {
        if (durations.size() <= count) return count == 0 ? baseStepNs : last;
        long extra = 0L;
        for (int i = count; i < durations.size(); i++) extra += stepFor(durations, i, gapNs);
        return extra;
    }

    private long stepFor(List<Double> durations, int index, long gapNs) {
        if (index >= 0 && index < durations.size()) {
            Double seconds = durations.get(index);
            if (seconds != null && Double.isFinite(seconds) && seconds > 0 && seconds <= MAX_VOICE_SECONDS) {
                long voiceNs = Math.round(seconds * 1_000_000_000.0);
                return Math.max(baseStepNs, voiceNs + gapNs);
            }
        }
        return baseStepNs;
    }

    public int fanCount() {
        return fanRevealAtNs.length;
    }

    public long baseStepNs() {
        return baseStepNs;
    }

    public long lastStepNs() {
        return lastStepNs;
    }

    /** Time since popup when fan {@code index} starts fading in; index 0 is the first fan. */
    public long fanRevealAtNs(int index) {
        if (fanRevealAtNs.length == 0) return 0L;
        return fanRevealAtNs[Math.clamp(index, 0, fanRevealAtNs.length - 1)];
    }

    public int visibleFans(long sincePopupNs) {
        int shown = 0;
        for (long at : fanRevealAtNs) {
            if (sincePopupNs < at) break;
            shown++;
        }
        return shown;
    }

    public long fanTotalNs() {
        return fanTotalNs;
    }

    public long extraStepNs() {
        return extraStepNs;
    }

    /** Summary, rank badge and final confirmation appear after the last fan plus one voice beat. */
    public long summaryAtNs() {
        return summaryAtNs;
    }

    public long revealFinishedNs() {
        return summaryAtNs;
    }

    public long skipAnimationNs() {
        return summaryAtNs + baseStepNs;
    }

    /** Reveal time for auxiliary rows (e.g. classical fu totals) that share the fan cadence. */
    public long rowRevealAtNs(int index) {
        if (index < 0) return 0;
        if (index < fanRevealAtNs.length) return fanRevealAtNs[index];
        long steps = index - fanRevealAtNs.length + 1L;
        return fanTotalNs + steps * baseStepNs;
    }
}
