package cn.satori.mahjong.protocol;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/** Text guide to the local Shanxi Koudian rules. */
public final class ShanxiHelp {
    private ShanxiHelp() {}

    public static List<RiichiHelp.Entry> entries(RiichiHelp.Page page) {
        var entries = switch (page) {
            case BASICS -> List.of("tiles", "joker");
            case PLAY -> List.of("turn", "calls");
            case YAKU -> List.of("multipliers", "stack");
            case RIICHI -> List.of("declare", "threshold");
            case SCORING -> List.of("payments", "dealer", "kong");
        };
        return entries.stream().map(id -> new RiichiHelp.Entry("shanxi." + page.id + "." + id)).toList();
    }

    public static String titleKey(RiichiHelp.Page page) {
        return "satori.help.shanxi.tab." + page.id;
    }

    public static List<String> translationKeys() {
        return Arrays.stream(RiichiHelp.Page.values())
                .flatMap(page -> Stream.concat(Stream.of(titleKey(page)),
                        entries(page).stream().flatMap(entry -> Stream.of(entry.titleKey(), entry.bodyKey()))))
                .toList();
    }
}
