package cn.satori.mahjong.protocol;

import cn.salasasa.platform.TableActionCatalog;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Short overlays on the scene clock, independent of the duration of tile motion. */
public final class TableAnnouncements {
    public static final long DURATION = 1_350_000_000L;

    public record Call(int actor, TableActionCatalog action, long at, float speed) {
        public Call(int actor, TableActionCatalog action, long at) {
            this(actor, action, at, 1f);
        }

        public Call {
            speed = PlayTiming.clampAnimationSpeed(speed);
        }

        public long durationNanos() {
            return Math.round(DURATION / (double) speed);
        }

        public float opacity(long now) {
            float elapsed = (now - at) * speed;
            return smooth(elapsed / 120_000_000f) * (1 - leaving(elapsed));
        }

        public float slide(long now) {
            return 1 - smooth((now - at) * speed / 120_000_000f);
        }

        public float light(long now) {
            return 1 - .21f * leaving((now - at) * speed);
        }

        private float leaving(float elapsed) {
            return smooth((elapsed - 1_020_000_000f) / 330_000_000f);
        }

        private static float smooth(float progress) {
            float t = Math.clamp(progress, 0, 1);
            return t * t * (3 - 2 * t);
        }
    }

    private final ArrayDeque<Call> calls = new ArrayDeque<>();

    public void add(Call call) {
        if (call.actor() >= 0 && call.actor() < 4) calls.addLast(call);
    }

    public List<Call> visible(long now) {
        calls.removeIf(call -> now - call.at() >= call.durationNanos());
        var latest = new Call[4];
        for (var call : calls) {
            if (call.at() > now) continue;
            var earlier = latest[call.actor()];
            if (earlier == null || call.at() >= earlier.at()) latest[call.actor()] = call;
        }
        var visible = new ArrayList<Call>(4);
        for (var call : latest) if (call != null) visible.add(call);
        return visible;
    }

    public void clear() { calls.clear(); }

    /** Fast-forward queued overlays instead of dropping them when a stale backlog is compressed. */
    void foldFuture(long now) {
        if (calls.isEmpty()) return;
        var folded = new ArrayDeque<Call>(calls.size());
        for (var call : calls)
            folded.addLast(call.at() > now ? new Call(call.actor(), call.action(), now, call.speed()) : call);
        calls.clear();
        calls.addAll(folded);
    }
}
