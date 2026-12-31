package cn.satori.mahjong.client;

import cn.satori.mahjong.protocol.TableCenter;
import cn.satori.mahjong.protocol.TableLayout;
import static cn.salasasa.platform.PlatformText.tr;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** Native rendering of the same center square, score ring and wind badges as MahjongBoard3D. */
final class TableCenterRenderer {
    private static final float OUTER_BORDER_Y = TableCenter.SCORE_SURFACE_Y - TableCenter.PRINT_LAYER_STEP;
    private static final float MARKING_Y = TableCenter.SCORE_SURFACE_Y + TableCenter.PRINT_LAYER_STEP;
    private static final float INNER_SURFACE_Y = MARKING_Y + TableCenter.PRINT_LAYER_STEP;
    private static final ResourceLocation WHITE_TEX = cn.satori.mahjong.SatoriMahjong.id("textures/misc/white.png");

    void submit(TableCenter center, PoseStack pose, RenderBuffers buffers, float indicatorPulse) {
        submit(center, pose, buffers, indicatorPulse, false);
    }

    void submit(
            TableCenter center,
            PoseStack pose,
            RenderBuffers buffers,
            float indicatorPulse,
            boolean holeWall) {
        float u = TableCenter.UNIT;
        if (holeWall) {
            float cut = (TableLayout.HOLE_HALF + TableLayout.HOLE_RIM) / u;
            float edge = TableCenter.HOLE_PANEL_HALF / u;
            ring(edge, cut, OUTER_BORDER_Y, 0xFF4C5553, pose, buffers);
            ring(edge - 3, cut, TableCenter.SCORE_SURFACE_Y, 0xFF222C2C, pose, buffers);
        } else {
            rect(-218, -218, 218, 218, OUTER_BORDER_Y, 0xFF22375C, pose, buffers);
            rect(-211, -211, 211, 211, TableCenter.SCORE_SURFACE_Y, 0xFF14233D, pose, buffers);
            float inner = TableCenter.INNER_HALF / u;
            rect(-inner - 1, -inner - 1, inner + 1, inner + 1, MARKING_Y, 0xFF526D8B, pose, buffers);
            rect(-inner, -inner, inner, inner, INNER_SURFACE_Y, 0xFF0D1A30, pose, buffers);
        }
        if (center == null) {
            if (!holeWall) {
                text("SALASASA", 0, -24, 30, 0xFFF0D489, pose, buffers);
                text(tr("salasasa.center.left", 0), 0, 34, 34, 0xFFCFE0F2, pose, buffers);
            }
            return;
        }
        float clampedPulse = Math.clamp(indicatorPulse, 0f, 1f);
        int activeBarColor = lerpColor(0xFF6B5932, 0xFFFFD866, clampedPulse);
        int players = center.seats().size();
        for (int seat = 0; seat < players; seat++) {
            var info = center.seats().get(seat);
            pose.pushPose();
            int displayed = center.displaySeat(seat);
            pose.mulPose(Axis.YP.rotationDegrees(displayed * 90));
            if (holeWall) {
                rect(-153, 119, -117, 154, MARKING_Y,
                        info.dealer() ? 0xFFC8601E : 0xFF354747, pose, buffers);
                text(wind(info.wind()), -135, 137, 27, 0xFFF3EEE2, pose, buffers);
                rect(-47, 162, 47, 165, MARKING_Y,
                        info.active() ? activeBarColor : 0xFF43534F, pose, buffers);
                labels(holeScore(info.score()), 0xFFEEF2F7, pose, buffers);
                pose.popPose();
                continue;
            }
            rect(
                    -212,
                    146,
                    -146,
                    212,
                    MARKING_Y,
                    info.dealer() ? 0xFFC8601E : 0xFF1E304C,
                    pose,
                    buffers);
            text(wind(info.wind()), -179, 179, 46, 0xFFF3EEE2, pose, buffers);
            rect(
                    -100,
                    124,
                    100,
                    130,
                    MARKING_Y,
                    info.active() ? activeBarColor : 0xFF344357,
                    pose,
                    buffers);
            score(info.score(), TableCenter.SCORE_RADIUS / u, 46, 30, 0xFFEEF2F7, pose, buffers);
            if (center.ruleMode().equals("sichuan"))
                text(
                        info.won()
                                ? tr("salasasa.center.won")
                                : info.voidSuit() < 0
                                        ? center.openingPhase().equals("exchange_three")
                                                ? tr("salasasa.center.swap")
                                                : tr("salasasa.center.choose")
                                        : tr("salasasa.center.void." + info.voidSuit()),
                        0,
                        199,
                        23,
                        info.won() ? 0xFFF0D489 : 0xFF77E0C8,
                        pose,
                        buffers);
            pose.popPose();
        }
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(center.displaySeat(center.viewer()) * 90));
        boolean guobiao = center.ruleMode().equals("guobiao");
        String hand = switch (center.ruleMode()) {
            case "sichuan", "nanchang", "shanxi", "wuhan" -> tr("salasasa.center.hand", center.matchRound());
            case "hongzhong", "shanghai" -> tr("salasasa.center.numbered_round", center.matchRound());
            case "guobiao", "nanchang/standard" -> tr("salasasa.center.wind_hand", wind(center.roundWind()),
                    wind(Math.floorMod(center.round() - 1, 4)));
            default -> tr("salasasa.center.riichi_hand", wind(center.roundWind()), center.round());
        };
        if (holeWall) {
            label(holeCaption(hand, -1), 0xFFF0D489, pose, buffers);
            label(holeCaption(tr("salasasa.center.left", center.remaining()), 1), 0xFFCFE0F2, pose, buffers);
            if (center.ruleMode().equals("riichi"))
                label(holeCaption(tr("salasasa.center.counters", center.honba(), center.kyotaku()), 0),
                        0xFFDBE1DD, pose, buffers);
            pose.popPose();
            return;
        }
        text(
                hand,
                0,
                -40,
                guobiao ? 48 : 52,
                0xFFF0D489,
                pose,
                buffers);
        text(tr("salasasa.center.left", center.remaining()), 0, guobiao ? 40 : 44, 42, 0xFFCFE0F2, pose, buffers);
        if (center.ruleMode().equals("riichi")) text(
                tr("salasasa.center.counters", center.honba(), center.kyotaku()),
                0,
                95,
                28,
                0xFFACBFD4,
                pose,
                buffers);
        pose.popPose();
    }

    private static int lerpColor(int a, int b, float t) {
        int r = Math.round(((a >>> 16) & 0xFF) + (((b >>> 16) & 0xFF) - ((a >>> 16) & 0xFF)) * t);
        int g = Math.round(((a >>> 8) & 0xFF) + (((b >>> 8) & 0xFF) - ((a >>> 8) & 0xFF)) * t);
        int bl = Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    private static String wind(int value) {
        return tr("salasasa.center.wind." + value);
    }

    private void score(
            int value, float radius, float mainSize, float smallSize, int color, PoseStack pose, RenderBuffers buffers) {
        labels(scoreLabels(value, radius, mainSize, smallSize), color, pose, buffers);
    }

    static List<TableCenterGlyphs.Label> holeScore(int value) {
        return scoreLabels(value, 134, 20, 15);
    }

    private static List<TableCenterGlyphs.Label> scoreLabels(
            int value, float radius, float mainSize, float smallSize) {
        String all = Integer.toString(value);
        boolean split = Math.abs((long) value) >= 100;
        String high = split ? all.substring(0, all.length() - 2) : all;
        String low = split ? all.substring(all.length() - 2) : "";
        float large = TableCenterGlyphs.width(high, mainSize), small = TableCenterGlyphs.width(low, smallSize);
        float width = large + small;
        var leading = new TableCenterGlyphs.Label(high, -width / 2 + large / 2, radius, mainSize);
        if (!split) return List.of(leading);
        return List.of(leading, new TableCenterGlyphs.Label(low, width / 2 - small / 2,
                radius + (mainSize - smallSize) * .4375f, smallSize));
    }

    static TableCenterGlyphs.Label holeCaption(String value, int column) {
        // An inner caption lane and an outer score lane leave a third lane for the riichi stick.
        float width = column == 0 ? 180 : 90;
        float size = Math.min(14, width / TableCenterGlyphs.quadWidth(value, 1));
        return new TableCenterGlyphs.Label(value, column * 49, column == 0 ? 108 : -108, size);
    }

    private void labels(List<TableCenterGlyphs.Label> labels, int color, PoseStack pose, RenderBuffers buffers) {
        for (var label : labels) label(label, color, pose, buffers);
    }

    private void label(TableCenterGlyphs.Label label, int color, PoseStack pose, RenderBuffers buffers) {
        text(label.value(), label.x(), label.z(), label.size(), color, pose, buffers);
    }

    private void text(
            String value,
            float x,
            float z,
            float size,
            int color,
            PoseStack pose,
            RenderBuffers buffers) {
        TableCenterGlyphs.submit(value, x, z, size, color, pose, buffers);
    }

    private void ring(
            float outer, float cut, float y, int color, PoseStack pose, RenderBuffers buffers) {
        rect(-outer, -outer, outer, -cut, y, color, pose, buffers);
        rect(-outer, cut, outer, outer, y, color, pose, buffers);
        rect(-outer, -cut, -cut, cut, y, color, pose, buffers);
        rect(cut, -cut, outer, cut, y, color, pose, buffers);
    }

    private void rect(
            float left,
            float top,
            float right,
            float bottom,
            float y,
            int color,
            PoseStack pose,
            RenderBuffers buffers) {
        float u = TableCenter.UNIT;
        var matrix = pose.last();
        var vertices = buffers.getBuffer(RenderCompat.entitySolid(WHITE_TEX));
        vertices.addVertex(matrix, left * u, y, bottom * u).setColor(color).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(RenderCompat.FULL_BRIGHT).setNormal(matrix, 0, 1, 0);
        vertices.addVertex(matrix, right * u, y, bottom * u).setColor(color).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(RenderCompat.FULL_BRIGHT).setNormal(matrix, 0, 1, 0);
        vertices.addVertex(matrix, right * u, y, top * u).setColor(color).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(RenderCompat.FULL_BRIGHT).setNormal(matrix, 0, 1, 0);
        vertices.addVertex(matrix, left * u, y, top * u).setColor(color).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(RenderCompat.FULL_BRIGHT).setNormal(matrix, 0, 1, 0);
    }
}
