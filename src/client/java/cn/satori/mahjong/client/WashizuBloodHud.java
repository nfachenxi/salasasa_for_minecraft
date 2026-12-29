package cn.satori.mahjong.client;

import static cn.salasasa.platform.PlatformText.tr;

import cn.salasasa.platform.HongqueWire;
import cn.salasasa.platform.LobbyRules;
import cn.salasasa.platform.RuleCatalog;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

final class WashizuBloodHud {
    static final int TOP = 44;

    record Loss(int total, int delta) {
        String text() {
            return tr("salasasa.washizu.result_blood", signedDelta(), total);
        }

        String signedDelta() {
            return delta > 0 ? "+" + delta : Integer.toString(delta);
        }
    }

    private int viewer = -1;
    private int limit;
    private int total;
    private int lastResultTick = -1;
    private boolean pendingAlert;

    boolean enabled() { return viewer >= 0; }
    boolean critical() { return enabled() && total * 4L >= limit * 3L; }
    float fraction() { return enabled() ? Math.min(1f, total / (float) limit) : 0f; }

    void snapshot(JsonObject info, int seat) {
        clear();
        if (seat < 0 || seat >= 4 || !RuleCatalog.WASHIZU.equals(PlayBoard.text(info, "sub_rule"))
                || !PlayBoard.bool(info, LobbyRules.WASHIZU_BLOOD_RULES)
                || PlayBoard.number(info, "view_player_index", -1) != seat) return;
        for (var entry : HongqueWire.array(info, "players_info")) {
            if (!entry.isJsonObject()) continue;
            var row = entry.getAsJsonObject();
            if (PlayBoard.number(row, "player_index", -1) != seat || !PlayBoard.bool(row, "blood_rules")) continue;
            limit = LobbyRules.washizuBloodLimit(info);
            viewer = seat;
            total = Math.max(0, PlayBoard.number(row, "blood_cc", 0));
            lastResultTick = PlayBoard.number(info, "action_tick", -1);
            return;
        }
    }

    static Map<Integer, Loss> resultLosses(boolean active, JsonObject info) {
        if (!active || !PlayBoard.bool(info, "blood_rules")) return Map.of();
        var totals = HongqueWire.object(info, "blood_cc");
        var deltas = HongqueWire.object(info, "blood_delta_cc");
        if (totals == null || deltas == null) return Map.of();
        var loss = new LinkedHashMap<Integer, Loss>();
        for (int i = 0; i < 4; i++) {
            String seat = Integer.toString(i);
            if (totals.has(seat) && deltas.has(seat))
                loss.put(i, new Loss(Math.max(0, PlayBoard.number(totals, seat, 0)),
                        PlayBoard.number(deltas, seat, 0)));
        }
        return Map.copyOf(loss);
    }

    void settle(JsonObject info) {
        var loss = resultLosses(enabled(), info).get(viewer);
        int tick = PlayBoard.number(info, "action_tick", -1);
        if (loss == null || tick <= lastResultTick) return;
        lastResultTick = tick;
        boolean wasCritical = critical();
        int previous = total;
        total = loss.total();
        boolean crossedWarning = !wasCritical && critical();
        boolean crossedLimit = previous < limit && total >= limit;
        // Result panels show the whole hand delta, including any ron panels already presented.
        pendingAlert |= crossedWarning || crossedLimit || total - previous >= 400;
    }

    boolean takeAlert() {
        boolean pending = pendingAlert;
        pendingAlert = false;
        return pending;
    }

    void clear() {
        viewer = lastResultTick = -1;
        limit = total = 0;
        pendingAlert = false;
    }

    void render(GuiGraphics g, Font font, int right) {
        if (!enabled()) return;
        boolean critical = critical();
        String label = tr(critical ? "salasasa.washizu.critical" : "salasasa.washizu.blood");
        String volume = tr("salasasa.washizu.blood_meter", total, limit);
        int boxWidth = Math.min(right - 8, Math.max(font.width(label), font.width(volume)) + 25);
        if (boxWidth < 44) return;
        int x = right - boxWidth, y = TOP;
        int height = height(font);
        int glass = critical ? 0xffe58694 : 0xffad7882;
        g.fill(x, y, right, y + height, 0xed201821);
        g.fill(x, y, x + 1, y + height, glass);
        int bottleX = x + 6, top = y + 5, bottom = y + height - 4;
        g.fill(bottleX + 2, top - 2, bottleX + 9, top, glass);
        g.fill(bottleX, top, bottleX + 11, bottom, glass);
        g.fill(bottleX + 1, top + 1, bottleX + 10, bottom - 1, 0xff331e2a);
        int liquidTop = bottom - 1 - Math.round((bottom - top - 2) * fraction());
        if (liquidTop < bottom - 1) {
            g.fill(bottleX + 1, liquidTop, bottleX + 10, bottom - 1, critical ? 0xffaa294c : 0xff762b46);
            g.fill(bottleX + 1, liquidTop, bottleX + 10, liquidTop + 1, glass);
        }
        for (int i = 1; i < 4; i++) {
            int mark = bottom - 1 - (bottom - top - 2) * i / 4;
            g.fill(bottleX + 6, mark, bottleX + 10, mark + 1, 0xaaa77584);
        }
        g.drawString(font, font.plainSubstrByWidth(label, boxWidth - 25), x + 21, y + 4, glass, false);
        g.drawString(font, font.plainSubstrByWidth(volume, boxWidth - 25), x + 21, y + 4 + font.lineHeight,
                0xfff3dde2, false);
    }

    static int height(Font font) {
        return 2 * font.lineHeight + 8;
    }

    void renderPulse(GuiGraphics g, int width, int height, long now) {
        if (!critical()) return;
        double phase = (now % 2_800_000_000L) / 2_800_000_000.0;
        int opacity = 16 + (int) (10 * (1 - Math.cos(phase * 2 * Math.PI)));
        for (int inset = 0; inset < 8; inset++) {
            int color = (opacity * (8 - inset) / 8 << 24) | 0x9c1730;
            g.fill(inset, inset, width - inset, inset + 1, color);
            g.fill(inset, height - inset - 1, width - inset, height - inset, color);
            g.fill(inset, inset + 1, inset + 1, height - inset - 1, color);
            g.fill(width - inset - 1, inset + 1, width - inset, height - inset - 1, color);
        }
    }
}
