package cn.salasasa.platform;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.UUID;

/** Gameplay requests delivered to the local rules host. */
public final class SalasasaProtocol {
    private SalasasaProtocol() {}

    static JsonObject message(String type) {
        JsonObject json = new JsonObject();
        json.addProperty("type", type);
        return json;
    }

    public static JsonObject vote(String id, String command) {
        JsonObject j = switch (command) {
            case "agree", "refuse" -> message("gamestate/vote_response");
            case "pause", "end" -> message("gamestate/vote_start");
            case "resume" -> message("gamestate/vote_resume");
            default -> throw new IllegalArgumentException("未知投票");
        };
        j.addProperty("gamestate_id", id);
        if (command.equals("agree") || command.equals("refuse")) j.addProperty("vote", command);
        if (command.equals("pause") || command.equals("end")) j.addProperty("vote_type", command);
        return j;
    }

    public static JsonObject unlimitedEnd(String id, boolean withdrawn) {
        JsonObject request = message("gamestate/unlimited_end");
        request.addProperty("gamestate_id", id);
        request.addProperty("withdrawn", withdrawn);
        return request;
    }

    private static JsonObject game(String channel, String event, String id, Integer actionTick) {
        JsonObject j = message("gamestate/" + RuleCatalog.actionChannel(channel) + "/" + event);
        j.addProperty("gamestate_id", id);
        if (actionTick != null) j.addProperty("action_tick", actionTick);
        return j;
    }

    public static JsonObject cut(String channel, String id, int tile, int index, boolean fromDraw, Integer tick) {
        JsonObject j = game(channel, "cut_tile", id, tick);
        j.addProperty("TileId", tile);
        j.addProperty("cutIndex", index);
        j.addProperty("cutClass", fromDraw);
        return j;
    }

    public static JsonObject declareRiichi(String id, int tile, int index, boolean fromDraw, Integer tick) {
        JsonObject j = cut("riichi", id, tile, index, fromDraw, tick);
        j.addProperty("type", "gamestate/riichi/riichi_cut");
        return j;
    }

    public static JsonObject action(String channel, String id, String action, int targetTile,
                                    int combo, List<Integer> selectedTiles, String choiceId,
                                    Integer tick, String settlementId) {
        JsonObject j = game(channel, "send_action", id, tick);
        j.addProperty("action", action);
        j.addProperty("targetTile", targetTile);
        j.addProperty("chiComboIndex", combo);
        if (selectedTiles != null) {
            JsonArray tiles = new JsonArray();
            selectedTiles.forEach(tiles::add);
            j.add("selectedTiles", tiles);
        }
        if (choiceId != null) j.addProperty("choice_id", choiceId);
        if (settlementId != null) j.addProperty("settlement_id", settlementId);
        return j;
    }

    public static JsonObject revealTenpai(String id, boolean reveal) {
        JsonObject j = game("riichi", "set_ryuukyoku_tenpai", id, null);
        j.addProperty("tenpai", reveal);
        return j;
    }

    public static boolean isGameSnapshot(JsonObject packet) {
        if (!packet.has("type") || !packet.get("type").isJsonPrimitive()) return false;
        String type = packet.get("type").getAsString();
        if (!type.endsWith("/game_start") && !type.endsWith("/reconnect")) return false;
        var info = HongqueWire.object(packet, "game_info");
        var hongque = HongqueWire.object(packet, "hongque_state");
        return info != null || hongque != null && hongque.has("players")
                && hongque.has("sync_mode") && hongque.get("sync_mode").isJsonPrimitive()
                && "reconnect".equals(hongque.get("sync_mode").getAsString());
    }
}
