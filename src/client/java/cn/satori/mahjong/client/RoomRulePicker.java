package cn.satori.mahjong.client;

import static cn.salasasa.platform.PlatformText.tr;
import cn.salasasa.platform.RuleCatalog;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/** The rule family and variant identify the game. Presets configure that game. */
final class RoomRulePicker {
    private static final List<String> LENGTHS = List.of("dongfeng", "banzhuang", "sanfeng", "quanzhuang");
    private static final List<RuleCatalog.Spec> VISIBLE = RuleCatalog.all().stream()
            .filter(spec -> RuleCatalog.isVisiblePreset(spec.preset())).toList();
    private int x, subLabelX, top, contentX, contentWidth;
    private boolean sidebar;

    void populate(SalasasaScreen screen, Font font, int x, int y, int width) {
        this.x = x;
        top = y;
        var groups = VISIBLE.stream().collect(Collectors.groupingBy(
                RuleCatalog.Spec::roomRule, LinkedHashMap::new, Collectors.toList()));
        var spec = RuleCatalog.requirePreset(screen.c.preset);
        String roomRule = spec.roomRule();
        sidebar = roomRule.equals("riichi");
        boolean sanma = spec.seatCount() == 3;
        var familyIds = List.copyOf(groups.keySet());
        int familyIndex = familyIds.indexOf(roomRule);
        var families = familyIds.stream().map(rule -> new RoomChoiceMenu.Choice(
                tr("salasasa.rule." + rule), () -> {
                    if (!roomRule.equals(rule)) screen.applyRulePreset(groups.get(rule).getFirst().preset(), false);
                })).toList();

        // Single horizontal plane: 主规则 [dropdown]  子规则 [dropdown]  [我想添加自己的麻将规则]
        String famLabel = tr("salasasa.form.family");
        String subLabel = tr("salasasa.form.variant");
        String guide = tr("salasasa.form.contribute");
        int famLabelW = font.width(famLabel) + 4;
        int subLabelW = font.width(subLabel) + 4;
        int guideW = Math.min(Math.max(96, font.width(guide) + 12), width / 3);
        int gap = 5;
        int dropTotal = Math.max(80, width - famLabelW - subLabelW - guideW - gap * 3);
        int famDropW = dropTotal / 2;
        int subDropW = dropTotal - famDropW;

        int famDropX = x + famLabelW;
        screen.choices.button(screen, families.get(familyIndex).label(), tr("salasasa.form.short_" + roomRule),
                famDropX, y, famDropW, families, familyIndex);

        subLabelX = famDropX + famDropW + gap;
        int subDropX = subLabelX + subLabelW;
        if (roomRule.equals("riichi")) {
            var variants = List.of(new RoomChoiceMenu.Choice(tr("salasasa.form.sub_riichi"),
                    () -> { if (sanma) screen.applyRulePreset("majsoul", true); }),
                    new RoomChoiceMenu.Choice(tr("salasasa.ranked.sanma"),
                    () -> { if (!sanma) screen.applyRulePreset("riichi_sanma", true); }));
            int active = sanma ? 1 : 0;
            screen.choices.button(screen, variants.get(active).label(), subDropX, y, subDropW, variants, active);
        } else {
            String stdName = tr("salasasa.rule.shanxi.koudian");
            var single = List.of(new RoomChoiceMenu.Choice(stdName, () -> {}));
            screen.choices.button(screen, stdName, subDropX, y, subDropW, single, 0);
        }

        int guideX = subDropX + subDropW + gap;
        screen.button(guide, guideX, y, x + width - guideX, screen::openRuleGuide)
                .setTooltip(Tooltip.create(Component.literal(guide)));

        contentX = x;
        if (sidebar) {
            var presets = groups.get(roomRule).stream()
                    .filter(candidate -> candidate.seatCount() == spec.seatCount())
                    .map(RuleCatalog.Spec::preset).toList();
            int presetWidth = presets.stream().mapToInt(preset -> font.width(presetLabel(preset)) + 10)
                    .max().orElse(55);
            int sidebarWidth = Math.clamp(Math.max(width / 7, presetWidth), 55, 90);
            contentX += sidebarWidth + 7;
            for (int i = 0; i < presets.size(); i++) {
                String preset = presets.get(i);
                String name = presetLabel(preset);
                var b = screen.button(name, x, y + 36 + i * 21, sidebarWidth,
                        () -> screen.applyRulePreset(preset, true));
                if (preset.equals(screen.c.preset)) b.setMessage(Component.literal(name).withColor(0xffb65c));
            }
        }
        contentWidth = x + width - contentX;
        int lengthRowY = y + 24;
        int lengthX = contentX + font.width(tr("salasasa.form.length")) + 6;
        int available = x + width - lengthX;
        int currentRounds = screen.c.settings.get("gameround").getAsInt();
        int lengths = sanma ? 2 : LENGTHS.size();
        for (int i = 0; i < lengths; i++) {
            String length = LENGTHS.get(i);
            int rounds = i + 1;
            String name = tr("salasasa.form." + length);
            int left = lengthX + i * available / lengths;
            int btnW = lengthX + (i + 1) * available / lengths - left - 2;
            var b = screen.button(name, left, lengthRowY, btnW, () -> {
                screen.c.length = length;
                screen.c.settings.addProperty("gameround", rounds);
                screen.refresh();
            });
            if (rounds == currentRounds)
                b.setMessage(Component.literal(name).withColor(0xffb65c));
        }
    }

    private static String presetLabel(String preset) {
        return switch (preset) {
            case "mleague" -> "M.League";
            case "riichi_washizu" -> tr("salasasa.rule.riichi.washizu");
            case "riichi_sanma" -> tr("salasasa.form.majsoul");
            case "sanma_tenhou" -> tr("salasasa.form.tenhou");
            default -> tr("salasasa.form." + preset);
        };
    }

    int roomNameX() { return contentX; }
    int roomNameY() { return top + 46; }
    int roomNameWidth() { return contentWidth; }

    int optionsX() { return contentX; }
    int optionsWidth() { return contentWidth; }
    int optionsY() { return roomNameY() + 24; }

    void render(GuiGraphics g, Font font) {
        int ink = 0xffdce8e4;
        g.drawString(font, tr("salasasa.form.family"), x + 1, top + 5, ink, false);
        g.drawString(font, tr("salasasa.form.variant"), subLabelX + 1, top + 5, ink, false);
        if (sidebar) g.drawString(font, tr("salasasa.form.presets"), x + 1, top + 25, ink, false);
        g.drawString(font, tr("salasasa.form.length"), contentX, top + 29, ink, false);
        g.drawString(font, tr("salasasa.ui.room_name"), contentX, roomNameY() + 5, ink, false);
    }
}
