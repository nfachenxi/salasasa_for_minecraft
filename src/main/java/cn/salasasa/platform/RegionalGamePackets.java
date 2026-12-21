package cn.salasasa.platform;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Comparator;
import java.util.List;

/** Translates feature-specific platform packets into the common presentation envelope. */
public final class RegionalGamePackets {
    private RegionalGamePackets() {}

    /** These protocols attach their post-action state to ordinary gameplay events. */
    public static boolean carriesLiveSnapshot(String rule) {
        return switch (rule) {
            case "beijing", "nanchang", "zhongyong", "shanxi" -> true;
            default -> false;
        };
    }

    public static boolean usesRegionalSettlement(String rule) {
        return switch (rule) {
            case "classical", "zhongyong", "hongzhong", "nanchang", "beijing", "shanghai", "shanxi", "wuhan" -> true;
            default -> false;
        };
    }

    /** A returning client can receive standings without having seen a deal or an action. */
    public static JsonObject coldStandings(JsonObject packet) {
        if (packet.has("game_info") || !packet.has("type")) return packet;
        String type = packet.get("type").getAsString();
        if (!type.endsWith("/game_end")) return packet;
        var end = HongqueWire.object(packet, "game_end_info");
        var data = end == null ? null : HongqueWire.object(end, "player_final_data");
        if (data == null || data.size() < 3 || data.size() > 4) return packet;
        var players = new JsonArray();
        for (int seat = 0; seat < data.size(); seat++) {
            var row = HongqueWire.object(data, Integer.toString(seat));
            if (row == null) return packet;
            var player = row.deepCopy();
            player.addProperty("player_index", seat);
            players.add(player);
        }
        var info = new JsonObject();
        info.addProperty("gamestate_id", packet.has("gamestate_id") && packet.get("gamestate_id").isJsonPrimitive()
                ? packet.get("gamestate_id").getAsString() : "");
        info.add("players_info", players);
        if (type.startsWith("gamestate/") && type.lastIndexOf('/') > "gamestate/".length())
            info.addProperty("room_rule", type.substring("gamestate/".length(), type.lastIndexOf('/')));
        if (data.size() == 3) info.addProperty("sub_rule", "riichi/sanma");
        var frame = packet.deepCopy();
        frame.add("game_info", info);
        return frame;
    }

    public static List<JsonObject> standings(JsonObject data) {
        return data.entrySet().stream().map(entry -> entry.getValue().getAsJsonObject())
                .sorted(Comparator.comparingInt(row -> row.has("rank") && row.get("rank").isJsonPrimitive()
                        ? row.get("rank").getAsInt() : 9)).toList();
    }

    public static JsonObject forPresentation(JsonObject packet) {
        var classical = HongqueWire.object(packet, "show_shuhewei_info");
        if (classical == null) return packet;
        var result = classical.deepCopy();
        var winner = classical.get("hepai_player_index");
        if (winner != null && winner.isJsonPrimitive() && winner.getAsInt() >= 0) {
            String key = winner.getAsString();
            var fans = HongqueWire.object(classical, "player_fan");
            if (fans != null && fans.has(key)) result.add("hu_fan", fans.get(key).deepCopy());
            var fu = HongqueWire.object(classical, "player_fu");
            if (fu != null && fu.has(key)) result.add("hu_score", fu.get(key).deepCopy());
        }
        copy(classical, "player_fu", result, "classical_fu");
        copy(classical, "player_fu_types", result, "classical_fu_types");
        copy(classical, "player_fan", result, "classical_fans");
        var normalized = packet.deepCopy();
        normalized.add("show_result_info", result);
        return normalized;
    }

    public static JsonObject info(JsonObject frame, String rule) {
        return switch (rule) {
            case "beijing", "nanchang", "hongzhong", "shanxi", "wuhan" -> HongqueWire.object(frame, rule + "_info");
            default -> null;
        };
    }

    public static int roundIdentity(JsonObject snapshot) {
        for (String rule : java.util.List.of("shanxi", "beijing", "nanchang")) {
            var info = info(snapshot, rule);
            if (info != null && info.has("hand_number") && info.get("hand_number").isJsonPrimitive())
                return info.get("hand_number").getAsInt();
        }
        return -1;
    }

    public static java.util.List<Integer> jokerFaces(String rule, JsonObject info) {
        if (rule.equals("hongzhong")) return java.util.List.of(45);
        if (info == null) return java.util.List.of();
        var faces = new java.util.ArrayList<Integer>();
        for (String key : switch (rule) {
            case "beijing" -> java.util.List.of("hun");
            case "nanchang" -> java.util.List.of("indicator", "secondary");
            case "shanxi", "wuhan" -> java.util.List.of("joker");
            default -> java.util.List.<String>of();
        }) {
            if (info.has(key) && info.get(key).isJsonPrimitive()) faces.add(info.get(key).getAsInt());
        }
        return java.util.List.copyOf(faces);
    }

    private static void copy(JsonObject source, String field, JsonObject target, String name) {
        if (source.has(field)) target.add(name, source.get(field).deepCopy());
    }
}
