package cn.satori.mahjong.client;

import static cn.salasasa.platform.PlatformText.tr;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Leaves the side score cards, own hand and bottom actions clear during final settlement. */
record FinalStandingsHud(String title, List<String> lines, int left, int top, int width, int height) {
    static FinalStandingsHud layout(Font font, List<String> ranks, int screenWidth, int screenHeight) {
        return layout(font, ranks, screenWidth, screenHeight, "");
    }

    static FinalStandingsHud layout(Font font, List<String> ranks, int screenWidth, int screenHeight, String reason) {
        int sideInset = Math.min(102, Math.max(54, screenWidth / 6)) + 10;
        int available = Math.max(1, screenWidth - 2 * sideInset - 12);
        String heading = tr("salasasa.ui.final_standings").strip();
        var lines = new ArrayList<String>();
        String row = "";
        for (String rank : ranks) {
            String next = row.isEmpty() ? rank : row + " · " + rank;
            if (font.width(next) <= available) {
                row = next;
            } else {
                if (!row.isEmpty()) lines.add(row);
                var parts = wrap(font, rank, available);
                lines.addAll(parts.subList(0, parts.size() - 1));
                row = parts.getLast();
            }
        }
        if (!row.isEmpty()) lines.add(row);
        int lineStep = font.lineHeight + 2;
        int maxLines = Math.max(1, (screenHeight / 3 - 8) / lineStep - 1);
        var reasonLines = reason.isEmpty() ? List.<String>of() : wrap(font, reason, available);
        int reasonCount = Math.min(reasonLines.size(), Math.max(1, maxLines - 1));
        int rankingBudget = maxLines - reasonCount;
        if (lines.size() > rankingBudget) {
            lines.clear();
            var shortRanks = wrap(font, tr("salasasa.hud.open_final_scores"), available);
            lines.addAll(shortRanks.subList(0, Math.min(rankingBudget, shortRanks.size())));
        }
        lines.addAll(0, reasonLines.subList(0, reasonCount));
        int content = Math.max(font.width(heading), lines.stream().mapToInt(font::width).max().orElse(0));
        int width = content + 12, height = (lines.size() + 1) * lineStep + 8;
        return new FinalStandingsHud(heading, List.copyOf(lines), (screenWidth - width) / 2,
                Math.max(30, (int) (screenHeight * .46f) - height / 2), width, height);
    }

    static List<String> wrap(Font font, String text, int width) {
        var lines = new ArrayList<String>();
        while (font.width(text) > width) {
            String part = font.plainSubstrByWidth(text, width);
            if (part.isEmpty()) part = text.substring(0, text.offsetByCodePoints(0, 1));
            lines.add(part);
            text = text.substring(part.length());
        }
        if (!text.isEmpty() || lines.isEmpty()) lines.add(text);
        return lines;
    }

    void render(GuiGraphics g, Font font) {
        g.fill(left, top, left + width, top + height, 0xec17282b);
        int center = left + width / 2, y = top + 5;
        g.drawCenteredString(font, title, center, y, 0xffffdc95);
        for (String line : lines) {
            y += font.lineHeight + 2;
            g.drawCenteredString(font, line, center, y, 0xfff4f1df);
        }
    }
}
