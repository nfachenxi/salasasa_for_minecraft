package cn.salasasa.local;

import static cn.salasasa.local.Wire.*;

import cn.salasasa.local.shape.HandShape;
import com.google.gson.JsonObject;
import java.util.*;

/** Koudian uses the physical winning face for the gate, even when it is a wildcard. */
final class ShanxiScoring {
    private ShanxiScoring() {}

    static int points(int tile) {
        return tile >= 41 ? 10 : tile % 10;
    }

    static boolean permits(String threshold, int tile, boolean self) {
        return switch (threshold) {
            case "tier_3_6" -> points(tile) >= (self ? 3 : 6);
            case "min_6" -> points(tile) >= 6;
            case "unlimited" -> true;
            default -> false;
        };
    }

    private static boolean orphans(WildcardShapes.Count count) {
        int missing = 13;
        for (int i = 0; i < 34; i++) {
            if (count.tiles()[i] == 0) continue;
            if (i < 27 && i % 9 != 0 && i % 9 != 8) return false;
            missing--;
        }
        return missing <= count.wild();
    }

    private static boolean complete(WildcardShapes.Count count, int melds, boolean winds) {
        return WildcardShapes.groups(count, 4 - melds, true, false, false)
                || melds == 0 && (WildcardShapes.pairs(count, 7) || winds && orphans(count));
    }

    /** Check whole 123/456/789 groups, leaving only the pair and (possibly) one group. */
    private static boolean straight(WildcardShapes.Count count, int melds) {
        if (melds > 1) return false;
        for (int suit = 0; suit < 3; suit++) {
            int[] rest = count.tiles().clone();
            int wild = count.wild();
            for (int i = suit * 9; i < suit * 9 + 9; i++) {
                if (rest[i] > 0) rest[i]--;
                else wild--;
            }
            if (wild >= 0 && WildcardShapes.groups(new WildcardShapes.Count(rest, wild),
                    1 - melds, true, false, false)) return true;
        }
        return false;
    }

    private static boolean luxury(WildcardShapes.Count count) {
        int spare = count.wild();
        for (int n : count.tiles()) spare -= n % 2;
        for (int n : count.tiles()) if (n + n % 2 + spare >= 4) return true;
        return false;
    }

    static List<Integer> waits(List<Integer> hand, int melds, List<Integer> exposed,
                               int joker, int indicator, JsonObject config) {
        if (hand.size() + 3 * melds != 13) return List.of();
        boolean winds = flag(config, "shanxi_winds", true);
        String threshold = str(config, "shanxi_threshold", "tier_3_6");
        int[] owned = HandShape.counts(hand);
        for (int tile : exposed) owned[HandShape.index(tile)]++;
        if (indicator > 0) owned[HandShape.index(indicator)]++;
        var count = WildcardShapes.count(hand, Set.of(joker), -1);
        var result = new ArrayList<Integer>();
        for (int i = 0; i < (winds ? 34 : 27); i++) {
            int face = HandShape.tile(i);
            if (owned[i] >= 4 || !permits(threshold, face, true)) continue;
            if (face != joker) count.tiles()[i]++;
            var test = face == joker ? new WildcardShapes.Count(count.tiles(), count.wild() + 1) : count;
            if (complete(test, melds, winds)) result.add(face);
            if (face != joker) count.tiles()[i]--;
        }
        return result;
    }

    static JsonObject score(JsonObject context) {
        var config = context.has("config") ? context.getAsJsonObject("config") : new JsonObject();
        int tile = num(context, "winning", 0), joker = num(context, "joker", 0);
        boolean winds = flag(config, "shanxi_winds", true);
        var exposed = new ArrayList<Integer>();
        var melds = LocalScoring.scoringMelds(context.getAsJsonArray("melds"), exposed);
        var hand = ints(context.getAsJsonArray("hand"));
        hand.add(tile);
        var noWin = obj("win", false, "legal", false);
        if (melds == null || melds.stream().anyMatch(m -> m.kind() == ScoringMeld.Kind.SEQUENCE)
                || hand.size() + 3 * melds.size() != 14) return noWin;
        int[] owned = new int[34];
        var all = new ArrayList<>(hand);
        all.addAll(exposed);
        int indicator = num(context, "indicator", 0);
        if (indicator > 0 && HandShape.index(indicator) >= 0) owned[HandShape.index(indicator)]++;
        for (int t : all) {
            int index = HandShape.index(t);
            if (index < 0 || t > (winds ? 47 : 39) || ++owned[index] > 4) return noWin;
        }
        var count = WildcardShapes.count(hand, Set.of(joker), -1);
        if (!complete(count, melds.size(), winds)) return noWin;
        var patterns = new LinkedHashMap<String, Integer>();
        if (melds.isEmpty() && winds && orphans(count)) patterns.put("十三幺", 4);
        if (melds.isEmpty() && WildcardShapes.pairs(count, 7)) {
            if (luxury(count)) patterns.put("豪华七小对", 4);
            else patterns.put("七小对", 2);
        }
        if (straight(count, melds.size())) patterns.put("一条龙", 2);
        // An exposed pung/kong always has its printed suit.
        var suits = new HashSet<Integer>();
        for (int t : hand) if (t != joker) suits.add(t / 10);
        for (int t : exposed) suits.add(t / 10);
        if (suits.size() == 1 && !suits.contains(4)) patterns.put("清一色", 2);
        if (patterns.isEmpty()) patterns.put("平胡", 1);
        boolean stack = flag(config, "shanxi_big_hand_stack", false);
        int factor = 1;
        for (int value : patterns.values()) factor = stack ? Math.min(8, factor * value) : Math.max(factor, value);
        boolean legal = (flag(context, "riichi", false) || flag(context, "preview", false))
                && permits(str(config, "shanxi_threshold", "tier_3_6"), tile, flag(context, "self", false));
        return obj("win", true, "legal", legal, "fan", points(tile) * factor, "base", points(tile) * factor,
                "factor", factor, "names", patterns.keySet());
    }

    /** Charge each share before assigning liability, so the dealer premium is never tripled by accident. */
    static int[] payments(int winner, int base, int dealer, String bonus, int liable) {
        int[] changes = new int[4];
        for (int seat = 0; seat < 4; seat++) {
            if (seat == winner) continue;
            int amount = winner != dealer && seat != dealer ? base : switch (bonus) {
                case "plus_5" -> base + 5;
                case "plus_10" -> base + 10;
                case "double" -> base * 2;
                default -> base;
            };
            changes[liable < 0 ? seat : liable] -= amount;
            changes[winner] += amount;
        }
        return changes;
    }
}
