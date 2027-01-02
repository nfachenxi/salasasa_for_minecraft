package cn.satori.mahjong.client;

import static cn.salasasa.platform.PlatformText.tr;

import cn.salasasa.platform.HongqueWire;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.Map;
import cn.satori.mahjong.SatoriMahjong;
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

    private static final net.minecraft.resources.ResourceLocation VIGNETTE =
            SatoriMahjong.id("textures/gui/washizu_vignette.png");

    private final WashizuBloodAnimation animation = new WashizuBloodAnimation();
    private int viewer = -1;
    private String game = "";
    private int hand = -1;
    private boolean finalConfirmation;
    private WashizuBloodAnimation.Impact impact = WashizuBloodAnimation.Impact.NONE;
    private int drawnCc;
    private String drawLabel = "";
    private int audioStage;
    private long hitAt, nextHeartbeat;

    boolean enabled() { return viewer >= 0 && animation.enabled(); }

    boolean finalConfirmation() { return finalConfirmation; }

    boolean critical() {
        return enabled() && animation.total(viewer) * 4L >= animation.limit() * CRITICAL_NUM;
    }

    float fraction() {
        return enabled() ? Math.min(1f, animation.total(viewer) / (float) animation.limit()) : 0f;
    }

    boolean criticalView(boolean active, boolean ended, boolean paused) {
        return active && !ended && !paused && !finalConfirmation && critical();
    }

    float desaturation(long now) {
        if (!enabled() || finalConfirmation) return 0f;
        float ratio = Math.clamp(animation.displayed(viewer, now / 1_000_000L) / animation.limit(), 0f, 1f);
        return Math.clamp((ratio - .5f) * 2f, 0f, 1f);
    }

    float shock(long now) {
        return switch (impact) {
            case HEAVY -> .7f * hitPulse(now);
            case MEDIUM -> .3f * hitPulse(now);
            default -> 0f;
        };
    }

    public static boolean appliesTo(Minecraft mc) {
        var client = SalasasaClient.INSTANCE;
        return mc.level != null && mc.player != null && !mc.player.isSpectator()
                && mc.player.getVehicle() instanceof TableSeatEntity seat && seat.center().equals(client.pos)
                && SeatedCamera.isLocalView(mc) && client.page == SalasasaClient.Page.GAME
                && client.board.bloodEffectsActive();
    }

    public static float worldDesaturation(long now) {
        return SalasasaClient.INSTANCE.board.bloodDesaturation(now);
    }

    public static float worldShock(long now) {
        return SalasasaClient.INSTANCE.board.bloodShock(now);
    }

    void snapshot(JsonObject info, int seat) {
        if (seat < 0 || seat >= WashizuBloodAnimation.SEATS
                || PlayBoard.number(info, "view_player_index", -1) != seat
                || WashizuBloodAnimation.snapshotLimit(info) <= 0) {
            clear();
            return;
        }
        boolean ownRow = false;
        for (var entry : HongqueWire.array(info, "players_info")) {
            if (entry.isJsonObject() && PlayBoard.number(entry.getAsJsonObject(), "player_index", -1) == seat
                    && PlayBoard.bool(entry.getAsJsonObject(), "blood_rules")) {
                ownRow = true;
                break;
            }
        }
        if (!ownRow) {
            clear();
            return;
        }
        String incomingGame = PlayBoard.text(info, "gamestate_id");
        int incomingHand = PlayBoard.number(info, "hand_serial", PlayBoard.number(info, "current_round", 0));
        if (viewer != seat || hand != incomingHand || !game.equals(incomingGame)) clear();
        game = incomingGame;
        hand = incomingHand;
        viewer = seat;
        finalConfirmation = PlayBoard.bool(info, "washizu_final_confirmation");
        animation.snapshot(info, false, System.nanoTime() / 1_000_000L, null);
        if (finalConfirmation) stopEffects();
    }

    static Map<Integer, Loss> resultLosses(boolean active, JsonObject info) {
        if (!active || !PlayBoard.bool(info, "blood_rules")) return Map.of();
        var totals = HongqueWire.object(info, "blood_cc");
        var deltas = HongqueWire.object(info, "blood_delta_cc");
        if (totals == null || deltas == null) return Map.of();
        int max = WashizuBloodAnimation.limit(info);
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

    void settle(JsonObject info, WashizuBloodAnimation.Draw worldDraw) {
        if (!enabled() || finalConfirmation) return;
        long now = System.nanoTime();
        animation.result(info, now / 1_000_000L, (seat, delta, severity) -> {
            if (worldDraw != null) worldDraw.accept(seat, delta, severity);
            if (seat != viewer) return;
            hitAt = now;
            impact = severity;
            drawnCc = delta;
            drawLabel = "+" + delta + " cc";
            audioStage = 0;
            nextHeartbeat = now + 620_000_000L;
        });
    }

    void sampleBags(WashizuBloodAnimation.Frame frame, int chairOffset, long now) {
        if (enabled()) animation.sample(frame, chairOffset, now / 1_000_000L);
    }

    float hitPulse(long now) {
        if (impact == WashizuBloodAnimation.Impact.NONE) return 0f;
        long elapsed = now - hitAt;
        if (elapsed < 0L || elapsed >= HIT_PULSE_NS) return 0f;
        float remaining = 1f - elapsed / (float) HIT_PULSE_NS;
        return remaining * remaining;
    }

    float shake(long now, double phase, float degrees) {
        if (impact != WashizuBloodAnimation.Impact.HEAVY) return 0f;
        return degrees * hitPulse(now) * (float) Math.sin((now - hitAt) / 34_000_000.0 + phase);
    }

    void tickAudio(PlayBoard board, long now) {
        float ratio = fraction();
        long elapsedMs = (now - hitAt) / 1_000_000L;
        if (impact != WashizuBloodAnimation.Impact.NONE && elapsedMs < 1100) {
            if (audioStage == 0) {
                board.playBloodSound(0, net.minecraft.sounds.SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT,
                        1.22f + .12f * ratio, impact == WashizuBloodAnimation.Impact.LIGHT ? .32f : .46f);
                audioStage++;
            }
            if (audioStage == 1 && elapsedMs >= 140) {
                board.playBloodSound(1, net.minecraft.sounds.SoundEvents.BREWING_STAND_BREW, 1.5f, .25f);
                audioStage++;
            }
            if (audioStage == 2 && impact != WashizuBloodAnimation.Impact.LIGHT && elapsedMs >= 310) {
                board.playBloodSound(2, net.minecraft.sounds.SoundEvents.WARDEN_HEARTBEAT, .82f + .55f * ratio, .43f);
                audioStage++;
            }
            if (audioStage == 3 && impact == WashizuBloodAnimation.Impact.HEAVY && elapsedMs >= 450) {
                board.playBloodSound(3, net.minecraft.sounds.SoundEvents.WARDEN_HURT, .62f + .18f * ratio, .42f);
                audioStage++;
            }
            if (audioStage == 4 && impact == WashizuBloodAnimation.Impact.HEAVY && elapsedMs >= 560) {
                board.playBloodSound(1, net.minecraft.sounds.SoundEvents.SLIME_SQUISH, .56f, .52f);
                audioStage++;
            }
        }
        if (!finalConfirmation && ratio > .5f && now >= nextHeartbeat) {
            board.playBloodSound(0, net.minecraft.sounds.SoundEvents.WARDEN_HEARTBEAT,
                    .78f + .57f * ratio, .18f + .27f * ratio);
            nextHeartbeat = now + (long) ((2200 - 1500 * ratio) * 1_000_000L);
        }
    }

    void stopEffects() {
        impact = WashizuBloodAnimation.Impact.NONE;
        drawnCc = audioStage = 0;
        drawLabel = "";
        hitAt = nextHeartbeat = 0L;
        animation.stopMotion();
    }

    void clear() {
        viewer = hand = -1;
        game = "";
        finalConfirmation = false;
        animation.clear();
        stopEffects();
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
        int width = boxWidth(right, Math.max(font.width(label()), Math.max(font.width(volume(animation.total(viewer))), font.width(hint()))));
        return width < 44 ? null : new Bounds(right - width, TOP, width, height(font, critical()));
    }

    private String label() {
        return tr(critical() ? "salasasa.washizu.critical" : "salasasa.washizu.blood");
    }

    private String volume(int total) {
        return tr("salasasa.washizu.blood_meter", total, animation.limit());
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
        float displayed = animation.displayed(viewer, System.nanoTime() / 1_000_000L);
        drawBagIcon(g, bottleX, top - 2, 11, bottom - (top - 2), displayed / animation.limit(), critical);
        g.drawString(font, font.plainSubstrByWidth(label(), boxWidth - 25), x + 21, y + 4, glass, false);
        g.drawString(font, font.plainSubstrByWidth(volume(Math.round(displayed)), boxWidth - 25), x + 21, y + 4 + font.lineHeight,
                0xfff3dde2, false);
        if (critical)
            g.drawString(font, font.plainSubstrByWidth(hint(), boxWidth - 25), x + 21,
                    y + 4 + 2 * font.lineHeight, 0xffffc2cb, false);
    }

    void renderPulse(GuiGraphics g, Font font, int width, int height, long now) {
        float hit = hitPulse(now);
        float warning = desaturation(now) * (.36f + .11f * (float) Math.sin(now / 445_000_000.0));
        float flash = switch (impact) {
            case LIGHT -> .28f;
            case MEDIUM -> .62f;
            case HEAVY -> .93f;
            default -> 0f;
        };
        float opacity = Math.min(1f, warning + flash * hit);
        if (opacity > 0f)
            GuiCompat.blitTinted(g, VIGNETTE, 0, 0, width, height,
                    0, 0, 256, 256, 256, 256, 1f, 1f - .35f * hit, 1f - .3f * hit, opacity);
        if (drawnCc <= 0) return;
        float elapsed = (now - hitAt) / 1_000_000_000f;
        float progress = Math.clamp(elapsed / 1.25f, 0f, 1f);
        if (progress < 1f) {
            int alpha = Math.max(4, Math.round(255 * (1f - progress * progress)));
            g.drawCenteredString(font, drawLabel, width / 2, (int) (height * .76f - 30f * progress),
                    (alpha << 24) | 0xff566e);
        }
        renderDrops(g, width, height, elapsed, impact == WashizuBloodAnimation.Impact.HEAVY ? 16
                : impact == WashizuBloodAnimation.Impact.MEDIUM ? 7 : 0);
    }

    private static void renderDrops(GuiGraphics g, int width, int height, float elapsed, int count) {
        for (int i = 0; i < count; i++) {
            float t = elapsed - (i * 37 % 221) / 1000f;
            if (t < 0f || t >= 1.12f) continue;
            int size = 1 + i % 3;
            int x = Math.floorMod(i * 97 + 31, Math.max(1, width - 4)) + (int) ((i % 9 - 4) * 7 * t);
            int y = (int) (height * ((i * 13 % 23) / 100f + (0.7f + (i % 5) * .13f) * t * t));
            int alpha = (int) (182 * (1f - t / 1.12f));
            if (alpha <= 6 || y > height) continue;
            int color = (alpha << 24) | 0xad2038;
            g.fill(x, y, x + size, y + size * 2, color);
            g.fill(x, y + size * 2, x + 1, y + size * 3, color);
        }
    }
}
