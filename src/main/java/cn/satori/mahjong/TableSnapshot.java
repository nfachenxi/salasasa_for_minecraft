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
                     JsonObject options, Set<UUID> bloodExecutions) {
    private static final Gson GSON = new Gson();

    TableSnapshot(RoundCheckpoint round, UUID host, Map<UUID, Integer> matchSeats,
                  List<UUID> originalMatchSeats, Map<Integer, TableSession.Bot> bots,
                  List<Integer> physicalChairs, int sceneChairOffset, boolean lobbyCreated, JsonObject options) {
        this(round, host, matchSeats, originalMatchSeats, bots, physicalChairs, sceneChairOffset,
                lobbyCreated, options, Set.of());
    }

    TableSnapshot {
        // Old settled saves did not record whether the already-decided execution ran.
        if (bloodExecutions == null) {
            var handled = new HashSet<UUID>();
            if (round.settlement() != null && TableSession.lethalBloodEnabled(round.preset(), options)) {
                for (var seat : round.seats())
                    if (seat.bloodCc() != null && seat.bloodLimitCc() != null && seat.bloodLimitCc() > 0
                            && seat.bloodCc() >= seat.bloodLimitCc()) handled.add(seat.id());
            }
            bloodExecutions = handled;
        }
        bloodExecutions = Set.copyOf(bloodExecutions);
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

    enum Status {
        RESTORABLE(null),
        HIDDEN("salasasa.checkpoint.hidden"),
        CORRUPT("salasasa.checkpoint.corrupt");

        final String noticeKey;

        Status(String noticeKey) { this.noticeKey = noticeKey; }
    }

    record Inspection(Status status, TableSnapshot snapshot) {}

    static Inspection inspect(String encoded) {
        try {
            var snapshot = decode(encoded);
            var spec = RuleCatalog.byPreset(snapshot.round().preset());
            if (spec.isEmpty() || !spec.get().hasLocalEngine()) return new Inspection(Status.CORRUPT, null);
            return RuleCatalog.isVisiblePreset(snapshot.round().preset())
                    ? new Inspection(Status.RESTORABLE, snapshot) : new Inspection(Status.HIDDEN, null);
        } catch (RuntimeException invalid) {
            return new Inspection(Status.CORRUPT, null);
        }
    }

    void requireSeat(UUID player, int chair) {
        if (!owns(player, chair))
            throw new IllegalArgumentException(matchSeats.containsKey(player)
                    ? "请右键自己原来的座位" : "此桌有未完成的牌局，座位已为原玩家保留。");
    }

    boolean owns(UUID player, int chair) {
        return Objects.equals(matchSeats.get(player), chair) && !bots.containsKey(chair);
    }

    String encode() { return GSON.toJson(this); }

    static TableSnapshot decode(String encoded) {
        return Objects.requireNonNull(GSON.fromJson(encoded, TableSnapshot.class));
    }
}
