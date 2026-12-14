package cn.satori.mahjong;

import cn.salasasa.platform.RuleCatalog;
import com.google.gson.*;
import java.util.*;

/** Authoritative game indices and physical chairs are separate coordinate systems. */
final class PublicBoard {
    final String game;
    final JsonObject frame;
    final JsonObject roster = new JsonObject();
    final List<Integer> chairs;
    final int actions, bots;

    static List<Integer> layout(int size, Map<Integer,Integer> fixed) {
        if (size != 3 && size != 4) throw new IllegalArgumentException("seat count");
        int anchor = fixed.keySet().stream().min(Integer::compare).orElse(0);
        int base = fixed.getOrDefault(anchor, 0);
        var result = new ArrayList<>(Collections.nCopies(size, -1));
        fixed.forEach((i, chair) -> {
            if (chair < 0 || chair > 3 || result.contains(chair)) throw new IllegalArgumentException("seat collision");
            result.set(i, chair);
        });
        for (int i = 0; i < size; i++) {
            int index = (anchor + i) % size;
            if (result.get(index) >= 0) continue;
            int chair = Math.floorMod(base - (size == 3 && i == 2 ? 3 : i), 4);
            while (result.contains(chair)) chair = (chair + 3) % 4;
            result.set(index, chair);
        }
        return List.copyOf(result);
    }

    PublicBoard(JsonObject packet, Map<Integer,Integer> fixed, Set<Integer> occupied) {
        game = packet.get("gamestate_id").getAsString();
        String rule = packet.get("room_rule").getAsString();
        if (game.isBlank() || RuleCatalog.all().stream().noneMatch(s -> s.roomRule().equals(rule)))
            throw new IllegalArgumentException("game");
        frame = packet.deepCopy();
        var rows = frame.getAsJsonArray("players_info");
        chairs = layout(rows.size(), fixed);
        var mapping = new JsonArray();
        var ghosts = new JsonArray();
        roster.add("ghosts", ghosts);
        roster.addProperty("gamestate_id", game);
        roster.add("display_id", frame.remove("display_id"));
        var status = TableStatus.parse(withPhase(packet, rows.size()), true);
        int a = TableStatus.ALL_LOCKED, b = 0;
        for (int i = 0; i < rows.size(); i++) {
            int chair = chairs.get(i);
            mapping.add(chair);
            var row = rows.get(i).getAsJsonObject();
            if (row.get("player_index").getAsInt() != i) throw new IllegalArgumentException("player order");
            int action = TableStatus.get(status.hands(), i);
            int bot = TableStatus.get(status.bots(), i);
            boolean blocked = occupied.contains(chair) && !fixed.containsKey(i);
            if (!blocked && action > 0) a = TableStatus.put(a, chair, action);
            if (!occupied.contains(chair)) b = TableStatus.put(b, chair, bot);
            if (!occupied.contains(chair) && bot == 0) {
                var ghost = new JsonObject();
                ghost.addProperty("chair", chair);
                ghost.add("name", row.get("username"));
                ghost.addProperty("river", row.getAsJsonArray("discard_tiles").size());
                ghost.add("count", row.get("hand_count"));
                ghosts.add(ghost);
            }
            row.remove("slot");
            int count = row.get("hand_count").getAsInt();
            if (count < 0 || count > 32) throw new IllegalArgumentException("hand count");
            if (action != TableStatus.SHOWN || !row.has("hand_tiles") || row.getAsJsonArray("hand_tiles").size() != count) {
                var unknown = new JsonArray();
                for (int n = 0; n < count; n++) unknown.add(0);
                row.add("hand_tiles", unknown);
            }
        }
        actions = a;
        bots = b;
        frame.add("physical_chairs", mapping);
        frame.addProperty("public_board", true);
        frame.remove("owner_index");
        frame.remove("hands");
        frame.remove("bots");
    }

    private static JsonObject withPhase(JsonObject packet, int size) {
        var status = new JsonObject();
        status.addProperty("phase", "playing");
        status.addProperty("capacity", size);
        status.add("hands", packet.get("hands"));
        status.add("bots", packet.get("bots"));
        return status;
    }
}
