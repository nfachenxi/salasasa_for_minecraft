package cn.satori.mahjong.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Screen-space presentation of the public transparent tiles, in each hand's display order. */
final class WashizuGlassHud {
    private static final int GAP = 8;
    private static final int PADDING = 4;
    private static final int TILE_GAP = 1;

    record Strip(WashizuBloodHud.Bounds bounds, int tileWidth, int tileHeight, int columns) {}

    private WashizuGlassHud() {}

    static void draw(GuiGraphics g, Font font, Strip strip, String name, List<Integer> faces) {
        var box = strip.bounds();
        int x = box.x();
        int y = box.y();
        g.fill(x, y, box.right(), box.bottom(), 0xC5224559);
        g.fill(x, y, box.right(), y + 1, 0xC8CDEFFF);
        g.fill(x, box.bottom() - 1, box.right(), box.bottom(), 0xA074AFC9);
        g.drawString(font, font.plainSubstrByWidth(name, box.width() - 2 * PADDING),
                x + PADDING, y + PADDING, 0xFFE2F6FF, false);
        for (int i = 0; i < faces.size(); i++) {
            int tx = x + PADDING + (i % strip.columns()) * (strip.tileWidth() + TILE_GAP);
            int ty = y + PADDING + font.lineHeight + 2 + (i / strip.columns()) * (strip.tileHeight() + TILE_GAP);
            GuiTile.draw(g, faces.get(i), tx, ty, strip.tileWidth(), strip.tileHeight());
        }
    }

    /** Candidate edges come from the same rectangles used by the live controls and overlays. */
    static Strip place(int relative, int count, int labelWidth, int lineHeight,
                       int width, int height, SeatCompass.Slot seat, List<WashizuBloodHud.Bounds> obstacles) {
        if (count == 0 || relative < 1 || relative > 3) return null;
        boolean top = relative == 2;
        // In a short window a centered settings panel leaves two side lanes. The top strip
        // can move into either lane while retaining its top anchor and clearance.
        boolean centralTop = top && height >= 275;
        int left = relative == 1 ? width / 2 : centralTop ? width / 5 : GAP;
        int right = relative == 3 ? width / 2 : centralTop ? width - width / 5 : width - GAP;
        int ceiling = top ? seat.y() + 23 + GAP : 40;
        int floor = top ? Math.min(height - 60, ceiling + Math.max(66, height / 4)) : height - 44;
        for (int tileWidth = 14; tileWidth >= 7; tileWidth--) {
            int tileHeight = Math.round(1.36f * tileWidth);
            Strip best = null;
            int bestDistance = Integer.MAX_VALUE;
            for (int columns = count; columns >= Math.min(count, 3); columns--) {
                int rows = Math.ceilDiv(count, columns);
                int tileRowWidth = columns * (tileWidth + TILE_GAP) - TILE_GAP;
                int w = 2 * PADDING + Math.max(Math.min(labelWidth, Math.min(82, tileRowWidth + 8)), tileRowWidth);
                int h = 2 * PADDING + lineHeight + 2 + rows * (tileHeight + TILE_GAP) - TILE_GAP;
                if (w > right - left || h > floor - ceiling) continue;
                int targetX = top ? (width - w) / 2 : relative == 1 ? right - w : left;
                int targetY = top ? ceiling : Math.clamp(seat.y() + 23 + GAP, ceiling, floor - h);
                var xs = new ArrayList<>(List.of(targetX, left, right - w));
                var ys = new ArrayList<>(List.of(targetY, ceiling, floor - h));
                for (var obstacle : obstacles) {
                    xs.add(obstacle.x() - GAP - w);
                    xs.add(obstacle.right() + GAP);
                    ys.add(obstacle.y() - GAP - h);
                    ys.add(obstacle.bottom() + GAP);
                }
                for (int x : xs) {
                    if (x < left || x + w > right) continue;
                    for (int y : ys) {
                        if (y < ceiling || y + h > floor) continue;
                        int distance = Math.abs(x - targetX) + Math.abs(y - targetY) + 10 * (rows - 1);
                        if (distance >= bestDistance) continue;
                        var box = new WashizuBloodHud.Bounds(x, y, w, h);
                        if (!clears(box, obstacles)) continue;
                        best = new Strip(box, tileWidth, tileHeight, columns);
                        bestDistance = distance;
                    }
                }
            }
            if (best != null) return best;
        }
        return null;
    }

    private static boolean clears(WashizuBloodHud.Bounds box, List<WashizuBloodHud.Bounds> obstacles) {
        var clearance = new WashizuBloodHud.Bounds(box.x() - GAP, box.y() - GAP,
                box.width() + 2 * GAP, box.height() + 2 * GAP);
        for (var obstacle : obstacles) if (clearance.intersects(obstacle)) return false;
        return true;
    }
}
