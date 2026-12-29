package cn.satori.mahjong.client;

import static cn.salasasa.platform.PlatformText.tr;

import cn.salasasa.platform.HongqueWire;
import cn.salasasa.platform.LobbyRules;
import cn.salasasa.platform.RuleCatalog;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.Map;
import cn.satori.mahjong.TableSeatEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Washizu blood meter and screen-space feedback. */
public final class WashizuBloodHud {
    static final int TOP = 44;
    /** Minimum clearance between the meter and the right nameplate / right-side overlay card. */
    static final int GAP = 8;
    static final int CRITICAL_NUM = 3;
    static final int CRITICAL_DEN = 4;
    static final long HIT_PULSE_NS = 900_000_000L;
    static final int CRITICAL_EDGE_RGB = 0x9c1730;

    record Loss(int total, int delta, boolean critical, int limit) {
        Loss(int total, int delta) {
            this(total, delta, false, 0);
        }

        float fraction() {
            return limit > 0 ? Math.min(1f, total / (float) limit) : 0f;
        }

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
    private final int[] seatTotals = new int[4];
    private int lastResultTick = -1;
    private boolean finalConfirmation;
    private boolean pendingAlert;
    private boolean pendingCriticalCue;
    private long hitAt;

    boolean enabled() { return viewer >= 0; }
    boolean critical() { return enabled() && limit > 0 && total * 4L >= limit * CRITICAL_NUM; }
    float fraction() { return enabled() && limit > 0 ? Math.min(1f, total / (float) limit) : 0f; }

    int bloodLimit() { return limit; }

    /** All four seats' drawn volume while blood bags are active, otherwise null (hidden). */
    int[] bloodBags() { return enabled() ? seatTotals.clone() : null; }

    /** The grayscale critical filter only runs for an active, unfinished, unpaused seated board. */
    boolean criticalView(boolean active, boolean ended, boolean paused) {
        return active && !ended && !paused && !finalConfirmation && critical();
    }

    /** Evaluated on each world frame; the post chain is never installed as a persistent effect. */
    public static boolean appliesTo(Minecraft mc) {
        var client = SalasasaClient.INSTANCE;
        return mc.level != null && mc.player != null && !mc.player.isSpectator()
                && mc.player.getVehicle() instanceof TableSeatEntity seat && seat.center().equals(client.pos)
                && SeatedCamera.isLocalView(mc) && client.page == SalasasaClient.Page.GAME
                && client.board.washizuCriticalView();
    }

    void snapshot(JsonObject info, int seat) {
        clear();
        if (seat < 0 || seat >= 4 || !RuleCatalog.WASHIZU.equals(PlayBoard.text(info, "sub_rule"))
                || !PlayBoard.bool(info, LobbyRules.WASHIZU_BLOOD_RULES)
                || PlayBoard.number(info, "view_player_index", -1) != seat) return;
        finalConfirmation = PlayBoard.bool(info, "washizu_final_confirmation");
        for (var entry : HongqueWire.array(info, "players_info")) {
            if (!entry.isJsonObject()) continue;
            var row = entry.getAsJsonObject();
            int index = PlayBoard.number(row, "player_index", -1);
            if (index >= 0 && index < 4)
                seatTotals[index] = Math.max(0, PlayBoard.number(row, "blood_cc", 0));
        }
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
        int max = LobbyRules.washizuBloodLimit(info);
        var loss = new LinkedHashMap<Integer, Loss>();
        for (int i = 0; i < 4; i++) {
            String seat = Integer.toString(i);
            if (!totals.has(seat) || !deltas.has(seat)) continue;
            int value = Math.max(0, PlayBoard.number(totals, seat, 0));
            loss.put(i, new Loss(value, PlayBoard.number(deltas, seat, 0),
                    max > 0 && value * 4L >= max * CRITICAL_NUM, max));
        }
        return Map.copyOf(loss);
    }

    void settle(JsonObject info) {
        var all = resultLosses(enabled(), info);
        for (var entry : all.entrySet())
            if (entry.getKey() >= 0 && entry.getKey() < 4) seatTotals[entry.getKey()] = entry.getValue().total();
        var loss = all.get(viewer);
        int tick = PlayBoard.number(info, "action_tick", -1);
        if (loss == null || tick <= lastResultTick) return;
        lastResultTick = tick;
        boolean wasCritical = critical();
        int previous = total;
        total = loss.total();
        boolean crossedWarning = !wasCritical && critical();
        boolean crossedLimit = previous < limit && total >= limit;
        // Result panels show the whole hand delta, including any ron panels already presented.
        boolean heavyDraw = total - previous >= 400;
        if (crossedWarning || crossedLimit || heavyDraw) hitAt = System.nanoTime();
        if (crossedWarning) pendingCriticalCue = true;
        pendingAlert |= crossedWarning || crossedLimit || heavyDraw;
    }

    boolean takeAlert() {
        boolean pending = pendingAlert;
        pendingAlert = false;
        return pending;
    }

    /** One-shot cue when the viewer first crosses the 75% critical threshold. */
    boolean takeCriticalCue() {
        boolean pending = pendingCriticalCue;
        pendingCriticalCue = false;
        return pending;
    }

    float hitPulse(long now) {
        if (hitAt <= 0L) return 0f;
        long elapsed = now - hitAt;
        if (elapsed < 0L || elapsed >= HIT_PULSE_NS) return 0f;
        return 1f - elapsed / (float) HIT_PULSE_NS;
    }

    void clear() {
        viewer = lastResultTick = -1;
        limit = total = 0;
        java.util.Arrays.fill(seatTotals, 0);
        pendingAlert = false;
        pendingCriticalCue = false;
        finalConfirmation = false;
        hitAt = 0L;
    }

    /** Right edge for the meter box; leaves at least {@link #GAP} pixels to slotted cards. */
    static int boxWidth(int right, int contentWidth) {
        return Math.min(right - 8, contentWidth + 25);
    }

    static int rightEdge(int width, int hudHeight, SeatCompass.Slot rightSlot, int rightOverlayWidth) {
        int edge = width - GAP;
        int top = TOP, bottom = TOP + hudHeight;
        if (rightSlot != null && rightSlot.y() < bottom && rightSlot.y() + 24 > top)
            edge = Math.min(edge, rightSlot.x() - GAP);
        if (rightOverlayWidth > 0) {
            // The card's 1px outer border sits at overlayX - 1, so keep one extra pixel.
            int overlayX = Math.max(6, width - rightOverlayWidth - 6);
            edge = Math.min(edge, overlayX - GAP - 1);
        }
        return edge;
    }

    record Bounds(int x, int y, int width, int height) {
        int right() { return x + width; }
        int bottom() { return y + height; }

        boolean intersects(Bounds other) {
            return x < other.right() && right() > other.x && y < other.bottom() && bottom() > other.y;
        }
    }

    Bounds bounds(Font font, int right) {
        if (!enabled()) return null;
        int width = boxWidth(right, Math.max(font.width(label()), Math.max(font.width(volume()), font.width(hint()))));
        return width < 44 ? null : new Bounds(right - width, TOP, width, height(font, critical()));
    }

    private String label() {
        return tr(critical() ? "salasasa.washizu.critical" : "salasasa.washizu.blood");
    }

    private String volume() {
        return tr("salasasa.washizu.blood_meter", total, limit);
    }

    private String hint() {
        return critical() ? tr("salasasa.washizu.critical_hint") : "";
    }

    static int liquidTop(int top, int bottom, float fraction) {
        float clamped = Math.clamp(fraction, 0f, 1f);
        return bottom - Math.round((bottom - top) * clamped);
    }

    static void drawBagIcon(GuiGraphics g, int x, int y, int w, int h, float fraction, boolean critical) {
        int glass = critical ? 0xffe58694 : 0xffad7882;
        int neck = Math.max(1, w / 4);
        g.fill(x + neck, y, x + w - neck, y + 2, glass);
        g.fill(x, y + 2, x + w, y + h, glass);
        g.fill(x + 1, y + 3, x + w - 1, y + h - 1, 0xff331e2a);
        int top = y + 3, bottom = y + h - 1;
        int liquidTop = liquidTop(top, bottom, fraction);
        if (liquidTop < bottom) {
            g.fill(x + 1, liquidTop, x + w - 1, bottom, critical ? 0xffaa294c : 0xff762b46);
            g.fill(x + 1, liquidTop, x + w - 1, liquidTop + 1, glass);
        }
        for (int i = 1; i < 4; i++) {
            int mark = bottom - Math.round((bottom - top) * i / 4f);
            g.fill(x + w / 2, mark, x + w - 1, mark + 1, 0xaaa77584);
        }
    }

    static int height(Font font, boolean critical) {
        return (critical ? 3 : 2) * font.lineHeight + 8;
    }

    static int height(Font font) {
        return height(font, false);
    }

    void render(GuiGraphics g, Font font, int right) {
        var box = bounds(font, right);
        if (box == null) return;
        boolean critical = critical();
        int x = box.x(), y = box.y();
        int boxWidth = box.width(), height = box.height();
        int glass = critical ? 0xffe58694 : 0xffad7882;
        g.fill(x, y, right, y + height, 0xed201821);
        g.fill(x, y, x + 1, y + height, glass);
        int bottleX = x + 6, top = y + 5, bottom = y + height - 4;
        drawBagIcon(g, bottleX, top - 2, 11, bottom - (top - 2), fraction(), critical);
        g.drawString(font, font.plainSubstrByWidth(label(), boxWidth - 25), x + 21, y + 4, glass, false);
        g.drawString(font, font.plainSubstrByWidth(volume(), boxWidth - 25), x + 21, y + 4 + font.lineHeight,
                0xfff3dde2, false);
        if (critical)
            g.drawString(font, font.plainSubstrByWidth(hint(), boxWidth - 25), x + 21,
                    y + 4 + 2 * font.lineHeight, 0xffffc2cb, false);
    }

    void renderPulse(GuiGraphics g, int width, int height, long now) {
        boolean critical = criticalView(true, false, false);
        int pulseRgb = critical ? 0x494949 : CRITICAL_EDGE_RGB;
        float hit = hitPulse(now);
        if (!critical && hit <= 0f) return;
        // The warning pulse stays in the HUD.
        if (critical) {
            double phase = (now % 2_800_000_000L) / 2_800_000_000.0;
            int opacity = 16 + (int) (10 * (1 - Math.cos(phase * 2 * Math.PI)));
            for (int inset = 0; inset < 8; inset++) {
                int color = (opacity * (8 - inset) / 8 << 24) | pulseRgb;
                g.fill(inset, inset, width - inset, inset + 1, color);
                g.fill(inset, height - inset - 1, width - inset, height - inset, color);
                g.fill(inset, inset + 1, inset + 1, height - inset - 1, color);
                g.fill(width - inset - 1, inset + 1, width - inset, height - inset - 1, color);
            }
        }
        // Brief blood-loss flash uses the same palette as the world view.
        if (hit > 0f) {
            int flash = (int) (56 * hit);
            g.fill(0, 0, width, height, (Math.clamp(flash, 0, 255) << 24) | pulseRgb);
            int ring = Math.clamp((int) (200 * hit), 0, 255);
            for (int inset = 0; inset < 10; inset++) {
                int color = (ring * (10 - inset) / 10 << 24) | pulseRgb;
                g.fill(inset, inset, width - inset, inset + 1, color);
                g.fill(inset, height - inset - 1, width - inset, height - inset, color);
                g.fill(inset, inset + 1, inset + 1, height - inset - 1, color);
                g.fill(width - inset - 1, inset + 1, width - inset, height - inset - 1, color);
            }
        }
        renderDrops(g, width, height, now, critical ? 0x424242 : 0x8e1d2c);
    }

    /** Deterministic screen-space blood droplets; stateless so no cleanup can be missed. */
    private static void renderDrops(GuiGraphics g, int width, int height, long now, int rgb) {
        if (width <= 0 || height <= 0) return;
        long period = 2_600_000_000L;
        for (int i = 0; i < 10; i++) {
            long offset = (i * 7919L * 1_000_000L) % period;
            long t = (now + offset) % period;
            float progress = t / (float) period;
            int x = (int) ((i * 97L + 31) % Math.max(1, width - 4));
            int y = (int) (-14 + progress * (height + 28));
            int alpha = (int) (128 * (1f - progress));
            if (alpha <= 6) continue;
            int color = (alpha << 24) | rgb;
            g.fill(x, y, x + 2, y + 6, color);
            g.fill(x + 1, y + 5, x + 2, y + 8, color);
        }
    }
}
