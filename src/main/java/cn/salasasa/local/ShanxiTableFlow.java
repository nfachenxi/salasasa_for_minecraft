package cn.salasasa.local;

import static cn.salasasa.local.Wire.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.*;

/** State belongs to one deal. The checkpoint's seed and serial reproduce the same indicator. */
final class ShanxiTableFlow {
    private final LocalMatch table;
    private final Map<TablePlayer, List<Integer>> locked = new HashMap<>();
    private final JsonArray kongs = new JsonArray();
    private int indicator, joker;

    ShanxiTableFlow(LocalMatch table) {
        this.table = table;
    }

    void begin(TableRandom random) {
        locked.clear();
        kongs.asList().clear();
        indicator = 0;
        joker = switch (str(table.config, "shanxi_joker_mode", "random")) {
            case "random" -> {
                indicator = table.wall.draw(false);
                yield WildcardShapes.successor(indicator);
            }
            case "wind_only" -> 41 + random.below(4);
            default -> 0;
        };
    }

    JsonObject info() {
        var state = obj("hand_number", table.serial, "wall_size", flag(table.config, "shanxi_winds", true) ? 136 : 108);
        if (indicator != 0) state.addProperty("indicator", indicator);
        if (joker != 0) state.addProperty("joker", joker);
        return state;
    }

    void decorate(JsonObject context) {
        context.addProperty("indicator", indicator);
        context.addProperty("joker", joker);
    }

    private List<Integer> exposed(TablePlayer player) {
        var used = new ArrayList<Integer>();
        for (var mask : player.melds)
            for (int i = 1; i < mask.size(); i += 2) used.add(mask.get(i));
        return used;
    }

    JsonObject candidates(TablePlayer player) {
        var choices = new JsonObject();
        if (player.riichi || table.wall.remaining() == 0) return choices;
        var used = exposed(player);
        for (int tile : new TreeSet<>(player.hand)) {
            if (player.forbidden.contains(tile)) continue;
            var rest = new ArrayList<>(player.hand);
            rest.remove(Integer.valueOf(tile));
            var waits = ShanxiScoring.waits(rest, player.melds.size(), used, joker, indicator, table.config);
            if (!waits.isEmpty()) choices.add(Integer.toString(tile), obj("v", waits).get("v"));
        }
        return choices;
    }

    void declare(TablePlayer player) {
        var waits = ShanxiScoring.waits(player.hand, player.melds.size(), exposed(player), joker, indicator, table.config);
        if (waits.isEmpty()) throw new IllegalArgumentException("没有达到胡牌门槛的听张");
        locked.put(player, waits);
        player.riichi = true;
        var tags = new JsonObject();
        for (int i = 0; i < 4; i++) tags.add("" + i, obj("v", table.seats.get(i).tagList()).get("v"));
        table.broadcast(table.packet("refresh_player_tag_list", "refresh_player_tag_list_info",
                obj("player_to_tag_list", tags)));
    }

    boolean kongPreserves(TablePlayer player, String action, int tile) {
        if (!player.riichi) return true;
        if (!player.drawn || player.hand.getLast() != tile || action.equals("gang")) return false;
        boolean concealed = action.equals("angang");
        var rest = new ArrayList<>(player.hand);
        var used = exposed(player);
        for (int i = 0; i < (concealed ? 4 : 1); i++) {
            if (!rest.remove(Integer.valueOf(tile))) return false;
            used.add(tile);
        }
        // The gate depends only on the physical winning tile, so equality also preserves ron eligibility.
        return ShanxiScoring.waits(rest, player.melds.size() + (concealed ? 1 : 0), used, joker, indicator,
                table.config).equals(locked.get(player));
    }

    private int liable(int source) {
        return source >= 0 && flag(table.config, "shanxi_pao_not_ready", true)
                && !table.seats.get(source).riichi ? source : -1;
    }

    void kong(int seat, int tile, String action, int source, JsonObject event) {
        int payer = action.equals("gang") ? liable(source) : -1;
        int unit = ShanxiScoring.points(tile) * (action.equals("angang") ? 2 : 1);
        var changes = ShanxiScoring.payments(seat, unit, -1, "none", payer);
        // A completed kong is final even on a draw. A robbed promotion never reaches this method.
        table.adjust(changes);
        event.add("gang_score_changes", table.deltaMap(changes));
        event.addProperty("gang_score_type", action);
        kongs.add(obj("seat", seat, "tile", tile, "kind", action, "liable", payer,
                "changes", table.deltaMap(changes)));
    }

    int[] payments(int winner, int base, int source) {
        return ShanxiScoring.payments(winner, base, table.dealer,
                str(table.config, "shanxi_dealer_bonus", "plus_5"), liable(source));
    }

    void result(JsonObject data, int source, int tile, JsonObject score) {
        var state = info();
        state.add("kongs", kongs.deepCopy());
        state.add("round_score_changes", table.bySeat(p -> p.score - p.baseScore));
        data.add("shanxi_info", state);
        if (score == null) return;
        data.addProperty("shanxi_factor", num(score, "factor", 1));
        data.addProperty("shanxi_points", ShanxiScoring.points(tile));
        data.addProperty("recycle_discard", source >= 0 && !table.rob);
        if (liable(source) >= 0) data.getAsJsonArray("hu_fan").add("未报听包牌");
        if (table.rob) {
            var declarer = table.seats.get(source);
            declarer.take(tile);
            declarer.drawn = false;
            data.addProperty("local_robbed_hand_count", declarer.hand.size());
        }
    }
}
