package cn.satori.mahjong.client;

import cn.salasasa.platform.HongqueWire;
import cn.salasasa.platform.LobbyRules;
import cn.salasasa.platform.RuleCatalog;
import com.google.gson.JsonObject;
import java.util.Arrays;

/** The four liquid columns shared by the seated HUD and nearby table views. */
final class WashizuBloodAnimation {
    static final int SEATS = 4;

    enum Impact {
        NONE, LIGHT, MEDIUM, HEAVY;

        static Impact of(int delta, int previous, int total, int limit) {
            if (delta <= 0 || limit <= 0) return NONE;
            if (delta >= 1000 || total >= limit
                    || previous * 4L < limit * 3L && total * 4L >= limit * 3L) return HEAVY;
            return delta >= 400 ? MEDIUM : LIGHT;
        }
    }

    interface Draw {
        void accept(int seat, int delta, Impact impact);
    }

    static final class Frame {
        int limit;
        final float[] cc = new float[SEATS];
        final float[] freshCc = new float[SEATS];
        final float[] freshAlpha = new float[SEATS];
        final float[] pumpMs = new float[SEATS];
        final float[] slosh = new float[SEATS];
    }

    private final float[] fromCc = new float[SEATS], displayedCc = new float[SEATS];
    private final int[] targetCc = new int[SEATS], eventSeq = new int[SEATS];
    private final long[] animStartMs = new long[SEATS];
    private final int[] animDurationMs = new int[SEATS], freshDurationMs = new int[SEATS];
    private int limit;
    private int snapshotSeq = -1;
    private int resultSeq = -1;

    boolean enabled() { return limit > 0; }

    int limit() { return limit; }

    int total(int seat) { return targetCc[seat]; }

    static int snapshotLimit(JsonObject info) {
        if (!RuleCatalog.WASHIZU.equals(PlayBoard.text(info, "sub_rule"))
                || !PlayBoard.bool(info, LobbyRules.WASHIZU_BLOOD_RULES)) return 0;
        return limit(info);
    }

    static int limit(JsonObject info) {
        int configured = PlayBoard.number(info, LobbyRules.WASHIZU_BLOOD_LIMIT, LobbyRules.washizuBloodLimit(info));
        return Math.max(0, PlayBoard.number(info, "blood_limit_cc", configured));
    }

    void snapshot(JsonObject info, boolean liveWorld, long nowMs, Draw draw) {
        int nextLimit = snapshotLimit(info);
        if (nextLimit != limit || nextLimit <= 0) clear();
        if (nextLimit <= 0) return;
        boolean initialized = enabled();
        limit = nextLimit;
        int seq = PlayBoard.number(info, "blood_event_seq", PlayBoard.number(info, "action_tick", -1));
        if (initialized && seq >= 0 && seq < Math.max(snapshotSeq, resultSeq)) return;
        for (var element : HongqueWire.array(info, "players_info")) {
            if (!element.isJsonObject()) continue;
            var row = element.getAsJsonObject();
            int seat = PlayBoard.number(row, "player_index", -1);
            if (seat < 0 || seat >= SEATS) continue;
            int total = Math.max(0, PlayBoard.number(row, "blood_cc", 0));
            int rowSeq = PlayBoard.number(row, "blood_event_seq", -1);
            int delta = PlayBoard.number(row, "blood_event_delta_cc", 0);
            if (initialized && liveWorld && rowSeq > eventSeq[seat] && delta > 0 && total > targetCc[seat]) {
                change(seat, total, delta, nowMs, draw);
            } else if (!initialized || total != targetCc[seat]) {
                if (initialized && animDurationMs[seat] > 0 && elapsed(seat, nowMs) < animDurationMs[seat])
                    change(seat, total, 0, nowMs, null);
                else set(seat, total);
            }
            eventSeq[seat] = Math.max(eventSeq[seat], rowSeq);
        }
        snapshotSeq = Math.max(snapshotSeq, seq);
    }

    void result(JsonObject info, long nowMs, Draw draw) {
        if (!enabled() || !PlayBoard.bool(info, "blood_rules")) return;
        int seq = PlayBoard.number(info, "blood_event_seq", PlayBoard.number(info, "action_tick", -1));
        if (seq <= Math.max(snapshotSeq, resultSeq)) return;
        var totals = HongqueWire.object(info, "blood_cc");
        if (totals == null) return;
        resultSeq = seq;
        var deltas = HongqueWire.object(info, "blood_event_delta_cc");
        for (int seat = 0; seat < SEATS; seat++) {
            String key = Integer.toString(seat);
            if (!totals.has(key)) continue;
            int total = Math.max(0, PlayBoard.number(totals, key, 0));
            int delta = deltas == null ? total - targetCc[seat] : PlayBoard.number(deltas, key, 0);
            if (total != targetCc[seat]) change(seat, total, delta, nowMs, draw);
        }
    }

    private void set(int seat, int total) {
        targetCc[seat] = total;
        fromCc[seat] = displayedCc[seat] = total;
        animDurationMs[seat] = freshDurationMs[seat] = 0;
    }

    private void change(int seat, int total, int delta, long nowMs, Draw draw) {
        int previous = targetCc[seat];
        fromCc[seat] = displayed(seat, nowMs);
        targetCc[seat] = total;
        int magnitude = Math.min(1000, Math.abs(total - previous));
        animStartMs[seat] = nowMs;
        animDurationMs[seat] = 550 + magnitude * 800 / 1000;
        var impact = Impact.of(delta, previous, total, limit);
        freshDurationMs[seat] = impact == Impact.NONE ? 0 : 1000 + magnitude * 400 / 1000;
        if (draw != null && impact != Impact.NONE) draw.accept(seat, delta, impact);
    }

    private long elapsed(int seat, long nowMs) {
        return Math.max(0L, nowMs - animStartMs[seat]);
    }

    float displayed(int seat, long nowMs) {
        if (animDurationMs[seat] <= 0) return targetCc[seat];
        float left = 1f - Math.min(1f, elapsed(seat, nowMs) / (float) animDurationMs[seat]);
        displayedCc[seat] = targetCc[seat] + (fromCc[seat] - targetCc[seat]) * left * left * left;
        return displayedCc[seat];
    }

    void sample(Frame frame, int chairOffset, long nowMs) {
        frame.limit = limit;
        for (int seat = 0; seat < SEATS; seat++) {
            int chair = Math.floorMod(chairOffset - seat, SEATS);
            long elapsed = elapsed(seat, nowMs);
            float cc = displayed(seat, nowMs);
            frame.cc[chair] = cc;
            frame.freshCc[chair] = Math.max(0f, cc - fromCc[seat]);
            float left = freshDurationMs[seat] <= 0 ? 0f
                    : Math.max(0f, 1f - elapsed / (float) freshDurationMs[seat]);
            frame.freshAlpha[chair] = left * left;
            frame.pumpMs[chair] = left > 0f && elapsed < animDurationMs[seat] ? elapsed : -1f;
            frame.slosh[chair] = .027f * left * left * (float) Math.sin(elapsed * .023);
        }
    }

    void stopMotion() {
        for (int seat = 0; seat < SEATS; seat++) set(seat, targetCc[seat]);
    }

    void clear() {
        limit = 0;
        snapshotSeq = resultSeq = -1;
        Arrays.fill(eventSeq, -1);
        for (int seat = 0; seat < SEATS; seat++) set(seat, 0);
    }
}
