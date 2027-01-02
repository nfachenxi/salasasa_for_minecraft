package cn.salasasa.local;

import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;
import java.math.BigInteger;
import java.util.*;

/** Immutable rule-thread boundary. A null settlement means redeal this hand from its opening scores. */
public record RoundCheckpoint(
        String matchId, String preset, JsonObject options, BigInteger seed,
        int round, int serial, int dealer, int honba, int sticks, int tick,
        List<Seat> seats, List<Integer> teamRoundDifferences, int previousGold,
        int withdrawalRevision, Settlement settlement, List<List<Integer>> openingDice, int washizuDiscards) {
    public RoundCheckpoint(String matchId, String preset, JsonObject options, BigInteger seed,
                           int round, int serial, int dealer, int honba, int sticks, int tick,
                           List<Seat> seats, List<Integer> teamRoundDifferences, int previousGold,
                           int withdrawalRevision, Settlement settlement) {
        this(matchId, preset, options, seed, round, serial, dealer, honba, sticks, tick, seats,
                teamRoundDifferences, previousGold, withdrawalRevision, settlement, List.of(), 0);
    }

    public RoundCheckpoint(String matchId, String preset, JsonObject options, BigInteger seed,
                           int round, int serial, int dealer, int honba, int sticks, int tick,
                           List<Seat> seats, List<Integer> teamRoundDifferences, int previousGold,
                           int withdrawalRevision, Settlement settlement, List<List<Integer>> openingDice) {
        this(matchId, preset, options, seed, round, serial, dealer, honba, sticks, tick, seats,
                teamRoundDifferences, previousGold, withdrawalRevision, settlement, openingDice, 0);
    }

    public record Seat(UUID id, int uid, String name, int bot, int original, int score, int bank,
                       List<Integer> history, List<Integer> rounds, int penalty, boolean withdrawn,
                       @SerializedName("blood_cc") Integer bloodCc,
                       @SerializedName("blood_limit_cc") Integer bloodLimitCc,
                       @SerializedName("blood_delta_cc") int bloodDeltaCc,
                       @SerializedName("hand_order") List<Integer> handOrder,
                       @SerializedName("blood_event_seq") int bloodEventSeq,
                       @SerializedName("blood_event_delta_cc") int bloodEventDeltaCc,
                       @SerializedName("blood_event_type") String bloodEventType) {
        public Seat(UUID id, int uid, String name, int bot, int original, int score, int bank,
                    List<Integer> history, List<Integer> rounds, int penalty, boolean withdrawn) {
            this(id, uid, name, bot, original, score, bank, history, rounds, penalty, withdrawn, null, null, 0);
        }

        public Seat(UUID id, int uid, String name, int bot, int original, int score, int bank,
                    List<Integer> history, List<Integer> rounds, int penalty, boolean withdrawn,
                    Integer bloodCc, Integer bloodLimitCc, int bloodDeltaCc) {
            this(id, uid, name, bot, original, score, bank, history, rounds, penalty, withdrawn,
                    bloodCc, bloodLimitCc, bloodDeltaCc, null, 0, 0, null);
        }

        public Seat {
            history = List.copyOf(history);
            rounds = List.copyOf(rounds);
            handOrder = handOrder == null ? null : List.copyOf(handOrder);
        }

        Seat withOwner(TablePlayer p, boolean withdrawn) {
            return new Seat(p.id, p.uid, p.name, p.bot, original, score, bank, history, rounds, penalty,
                    withdrawn, bloodCc, bloodLimitCc, bloodDeltaCc, handOrder,
                    bloodEventSeq, bloodEventDeltaCc, bloodEventType);
        }

        Seat withHandOrder(List<Integer> order) {
            return new Seat(id, uid, name, bot, original, score, bank, history, rounds, penalty,
                    withdrawn, bloodCc, bloodLimitCc, bloodDeltaCc, order,
                    bloodEventSeq, bloodEventDeltaCc, bloodEventType);
        }
    }

    public record Settlement(String outcome, int firstNextDealer, int lastWinner,
                             List<Integer> winners, List<Integer> tenpai) {
        public Settlement {
            winners = List.copyOf(winners);
            tenpai = List.copyOf(tenpai);
        }
    }

    public RoundCheckpoint {
        washizuDiscards = Math.max(0, washizuDiscards);
        openingDice = openingDice == null ? List.of() : openingDice.stream().map(List::copyOf).toList();
        if (openingDice.size() > 2 || openingDice.stream().anyMatch(pair ->
                pair.size() != 2 || pair.stream().anyMatch(value -> value < 1 || value > 6)))
            throw new IllegalArgumentException("无效的开局骰子");
        options = options.deepCopy();
        seats = List.copyOf(seats);
        teamRoundDifferences = List.copyOf(teamRoundDifferences);
        int count = seats.size();
        if (seats.stream().map(Seat::id).distinct().count() != count
                || seats.stream().map(Seat::original).distinct().count() != seats.size()
                || seats.stream().anyMatch(s -> s.original < 0 || s.original >= count))
            throw new IllegalArgumentException("无效的存档座次");
    }

    @Override public JsonObject options() { return options.deepCopy(); }

    static List<Integer> handOrder(TablePlayer p, boolean settled) {
        if (settled || p == null || p.hand.isAutomatic()) return null;
        var order = p.hand.order();
        return order.isEmpty() ? null : List.copyOf(order);
    }

    static RoundCheckpoint capture(LocalMatch game, boolean settled) {
        var seats = game.seats.stream().map(p -> new Seat(p.id, p.uid, p.name, p.bot, p.original,
                p.score, p.bank, p.history, p.rounds, game.riichiFlow.resultPenalty(p),
                game.withdrawn.contains(p), game.washizuBloodRules ? p.bloodCc : null,
                game.washizuBloodRules ? p.bloodLimitCc : null, p.bloodDeltaCc,
                handOrder(p, settled), p.bloodEventSeq, p.bloodEventDeltaCc,
                game.washizuBloodRules ? p.bloodEventType : null)).toList();
        var result = settled ? new Settlement(game.outcome, game.firstNextDealer, game.lastWinner,
                game.roundWinners, game.tenpai) : null;
        return new RoundCheckpoint(game.id, game.preset, game.options, game.seed, game.round, game.serial,
                game.dealer, game.honba, game.sticks, game.tick, seats, game.teamRoundDifferences,
                game.wuhanFlow == null ? -1 : game.wuhanFlow.previousGold, game.withdrawalRevision, result, game.wall.openingDice,
                game.washizu ? game.washizuDiscards() : 0);
    }

    static RoundCheckpoint confirmed(LocalMatch game, List<Integer> winners, int[] unpaid,
                                     RiichiTableFlow.Chombo chombo) {
        var seats = new ArrayList<Seat>();
        for (int i = 0; i < game.playerCount; i++) {
            var p = game.seats.get(i);
            int score = p.score + unpaid[i];
            var history = new ArrayList<>(p.history);
            var rounds = new ArrayList<>(p.rounds);
            history.add(score - p.baseScore);
            rounds.add(game.round);
            Integer blood = game.washizuBloodRules ? TablePlayer.bloodLoss(game.washizuStartingScore, score) : null;
            int penalty = game.riichiFlow.resultPenalty(p);
            if (chombo != null && chombo.seat() == i) penalty += chombo.matchPenalty();
            seats.add(new Seat(p.id, p.uid, p.name, p.bot, p.original, score, p.bank, history, rounds,
                    penalty, game.withdrawn.contains(p), blood, blood == null ? null : p.bloodLimitCc,
                    blood == null ? 0 : p.roundBloodDelta(game.washizuStartingScore, score), null,
                    p.bloodEventSeq, p.bloodEventDeltaCc, blood == null ? null : p.bloodEventType));
        }
        int remainingSticks = game.sticks - (chombo == null ? 0 : chombo.refunded());
        var result = new Settlement(chombo == null ? "win" : "cuohe", game.firstNextDealer,
                winners.isEmpty() ? game.lastWinner : winners.getLast(), winners, game.tenpai);
        return new RoundCheckpoint(game.id, game.preset, game.options, game.seed, game.round, game.serial,
                game.dealer, game.honba, remainingSticks, game.tick, seats, game.teamRoundDifferences,
                -1, game.withdrawalRevision, result, game.wall.openingDice, game.washizu ? game.washizuDiscards() : 0);
    }

    // Changing a bot must never persist points, deposits or clocks from the middle of a hand.
    RoundCheckpoint withOwners(LocalMatch game) {
        var updated = new ArrayList<Seat>();
        for (int i = 0; i < seats.size(); i++) {
            var player = game.seats.get(i);
            updated.add(seats.get(i).withOwner(player, game.withdrawn.contains(player)));
        }
        return new RoundCheckpoint(matchId, preset, options, seed, round, serial, dealer, honba, sticks,
                tick, updated, teamRoundDifferences, previousGold, game.withdrawalRevision, settlement, openingDice, washizuDiscards);
    }

    RoundCheckpoint withHandLayouts(LocalMatch game) {
        var updated = new ArrayList<Seat>(seats.size());
        for (var seat : seats) {
            var player = game.identities.get(seat.id());
            var order = game.washizu && player != null && player.bot < 0
                    ? player.hand.openingOrder(seat.handOrder())
                    : handOrder(player, false);
            updated.add(seat.withHandOrder(order));
        }
        return new RoundCheckpoint(matchId, preset, options, seed, round, serial, dealer, honba, sticks,
                tick, updated, teamRoundDifferences, previousGold, withdrawalRevision, settlement, openingDice,
                game.washizu ? game.washizuDiscards() : 0);
    }

    Map<UUID, List<Integer>> handLayouts() {
        if (seats.isEmpty()) return Map.of();
        var result = new LinkedHashMap<UUID, List<Integer>>();
        for (var seat : seats)
            if (seat.handOrder() != null)
                result.put(seat.id(), seat.handOrder());
        return result;
    }

    void restoreInto(LocalMatch game) {
        game.round = round;
        game.serial = serial;
        game.dealer = dealer;
        game.honba = honba;
        game.sticks = sticks;
        game.tick = tick;
        if (game.washizu) game.washizuDiscardOffset = washizuDiscards;
        game.teamRoundDifferences.addAll(teamRoundDifferences);
        if (game.wuhanFlow != null) game.wuhanFlow.previousGold = previousGold;
        game.withdrawalRevision = withdrawalRevision;
        for (var seat : seats) {
            var p = new TablePlayer(seat.id, seat.name, seat.uid, seat.bot, seat.score);
            p.disconnected = p.bot < 0;
            p.original = seat.original;
            p.bank = seat.bank;
            if (game.washizuBloodRules) {
                p.bloodLimitCc = game.washizuBloodLimit;
                p.bloodCc = TablePlayer.bloodLoss(game.washizuStartingScore, seat.score);
                p.bloodDeltaCc = seat.bloodDeltaCc + (seat.bloodCc == null ? 0 : p.bloodCc - seat.bloodCc);
                p.bloodEventSeq = Math.clamp(seat.bloodEventSeq, 0, Math.max(0, tick));
                p.bloodEventDeltaCc = p.bloodEventSeq == 0 ? 0 : seat.bloodEventDeltaCc;
                if (p.bloodEventSeq > 0 && seat.bloodEventType != null) p.bloodEventType = seat.bloodEventType;
            }
            p.history.addAll(seat.history);
            p.rounds.addAll(seat.rounds);
            game.riichiFlow.restorePenalty(p, seat.penalty);
            if (seat.withdrawn) game.withdrawn.add(p);
            game.seats.add(p);
            game.identities.put(p.id, p);
        }
        if (settlement != null) {
            game.phase = LocalMatch.Phase.READY;
            game.outcome = settlement.outcome;
            game.firstNextDealer = settlement.firstNextDealer;
            game.lastWinner = settlement.lastWinner;
            game.roundWinners.addAll(settlement.winners);
            game.tenpai.addAll(settlement.tenpai);
        }
    }
}
