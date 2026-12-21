package cn.satori.mahjong;

import cn.salasasa.local.RoundCheckpoint;
import cn.salasasa.platform.RuleCatalog;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.*;

/** Server-side chair bindings paired with the same generation of rule state. */
record TableSnapshot(RoundCheckpoint round, UUID host, Map<UUID, Integer> matchSeats,
                     List<UUID> originalMatchSeats, Map<Integer, TableSession.Bot> bots,
                     List<Integer> physicalChairs, int sceneChairOffset, boolean lobbyCreated,
                     JsonObject options) {
    private static final Gson GSON = new Gson();

    TableSnapshot {
        matchSeats = Map.copyOf(matchSeats);
        originalMatchSeats = List.copyOf(originalMatchSeats);
        bots = Map.copyOf(bots);
        physicalChairs = List.copyOf(physicalChairs);
        options = options.deepCopy();
        int size = RuleCatalog.seatCountForPreset(round.preset());
        if (round.seats().size() != size || matchSeats.size() != size || originalMatchSeats.size() != size
                || new HashSet<>(matchSeats.values()).size() != size || sceneChairOffset < 0 || sceneChairOffset > 3
                || bots.size() != round.seats().stream().filter(s -> s.bot() >= 0).count())
            throw new IllegalArgumentException("存档座位数量不匹配");
        for (var seat : round.seats()) {
            Integer chair = matchSeats.get(seat.id());
            if (chair == null || chair < 0 || chair > 3 || !originalMatchSeats.get(seat.original()).equals(seat.id())
                    || !Objects.equals(bots.get(chair),
                            seat.bot() < 0 ? null : new TableSession.Bot(seat.id(), seat.bot())))
                throw new IllegalArgumentException("存档座位映射不匹配");
        }
    }

    @Override public JsonObject options() { return options.deepCopy(); }

    /** Pure preflight, safe to repeat before a chair is created and again after mounting. */
    static TableSnapshot forSeat(String encoded, UUID player, int chair) {
        TableSnapshot snapshot;
        try {
            snapshot = decode(encoded);
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("残局存档无法读取，已保留原存档。", invalid);
        }
        if (!snapshot.owns(player, chair))
            throw new IllegalArgumentException(snapshot.matchSeats.containsKey(player)
                    ? "请右键自己原来的座位" : "此桌有未完成的牌局，座位已为原玩家保留。");
        return snapshot;
    }

    boolean owns(UUID player, int chair) {
        return Objects.equals(matchSeats.get(player), chair) && !bots.containsKey(chair);
    }

    String encode() { return GSON.toJson(this); }

    static TableSnapshot decode(String encoded) {
        return Objects.requireNonNull(GSON.fromJson(encoded, TableSnapshot.class));
    }
}
