package cn.salasasa.local;

import static cn.salasasa.local.Wire.*;

import cn.satori.mahjong.protocol.WashizuTiles;
import com.google.gson.*;

import java.util.*;

final class TablePlayer {
    UUID id;
    final int uid;
    int bot;
    int hoveredIndex = -1;
    long lastDragUpdate = Long.MIN_VALUE;
    boolean dragging;
    int supplements;
    String name;
    int original, score, missing, baseScore, bank, consecutiveTimeouts;
    int bloodCc, bloodDeltaCc, bloodLimitCc;
    int bloodEventSeq, bloodEventDeltaCc;
    String bloodEventType = "none";
    boolean disconnected,
            hosted,
            drawn,
            won,
            riichi,
            ippatsu,
            temporaryFuriten,
            permanentFuriten,
            wrongWin,
            declareTenpai = true;
    final LocalHand hand = new LocalHand();
    final List<Integer> river = new ArrayList<>(),
            oldRiver = new ArrayList<>(),
            flowers = new ArrayList<>(),
            history = new ArrayList<>(),
            rounds = new ArrayList<>();
    final List<Boolean> sideways = new ArrayList<>();
    final List<List<Integer>> melds = new ArrayList<>();
    final Set<Integer> forbidden = new HashSet<>(), passedPungs = new HashSet<>();
    int passedRonFan = -1;

    TablePlayer(UUID id, String name, int uid, int bot, int score) {
        this.id = id;
        this.name = name;
        this.uid = uid;
        this.bot = bot;
        this.score = score;
    }

    void reset(int time) {
        hand.clear();
        river.clear();
        oldRiver.clear();
        flowers.clear();
        melds.clear();
        sideways.clear();
        forbidden.clear();
        passedPungs.clear();
        passedRonFan = -1;
        drawn = won = riichi = ippatsu = temporaryFuriten = permanentFuriten = wrongWin = false;
        missing = 0;
        supplements = 0;
        hoveredIndex = -1;
        dragging = false;
        lastDragUpdate = Long.MIN_VALUE;
        baseScore = score;
        bloodDeltaCc = 0;
        bank = time;
        declareTenpai = true;
    }

    static int bloodLoss(int startingScore, int currentScore) {
        return (int) Math.max(0L, ((long) startingScore - currentScore) / 10);
    }

    int roundBloodDelta(int startingScore, int settledScore) {
        return bloodLoss(startingScore, settledScore) - bloodLoss(startingScore, baseScore);
    }

    void settleBlood(int startingScore, int sequence, boolean finalAdjustment) {
        int previous = bloodCc;
        bloodCc = bloodLoss(startingScore, score);
        int delta = bloodCc - previous;
        bloodDeltaCc = finalAdjustment ? bloodDeltaCc + delta : roundBloodDelta(startingScore, score);
        if (delta == 0) return;
        bloodEventSeq = sequence;
        bloodEventDeltaCc = delta;
        if (delta < 0) bloodEventType = "recovery";
        else if (bloodLimitCc > 0 && previous < bloodLimitCc && bloodCc >= bloodLimitCc)
            bloodEventType = "limit";
        else if (bloodLimitCc > 0 && previous * 4L < bloodLimitCc * 3L && bloodCc * 4L >= bloodLimitCc * 3L)
            bloodEventType = "critical";
        else bloodEventType = delta >= 1000 ? "heavy" : delta >= 400 ? "medium" : "light";
    }

    void addBloodView(JsonObject row) {
        if (bloodLimitCc <= 0) return;
        row.addProperty("blood_rules", true);
        row.addProperty("blood_limit_cc", bloodLimitCc);
        row.addProperty("blood_cc", bloodCc);
        row.addProperty("blood_delta_cc", bloodDeltaCc);
        row.addProperty("blood_event_seq", bloodEventSeq);
        row.addProperty("blood_event_delta_cc", bloodEventDeltaCc);
        row.addProperty("blood_event_type", bloodEventType);
    }

    int count(int face) {
        return (int) hand.stream().filter(t -> normal(t) == face).count();
    }

    int take(int face) {
        for (int i = 0; i < hand.size(); i++)
            if (normal(hand.get(i)) == face) return hand.remove(i);
        throw new IllegalStateException("Missing meld tile " + face);
    }

    List<String> tagList() {
        List<String> tags = new ArrayList<>();
        if (riichi) tags.add("riichi");
        if (wrongWin) tags.add("peida");
        if (disconnected) tags.add("offline");
        return tags;
    }

    JsonObject view(int index, boolean own) {
        return view(index, own, false);
    }

    JsonObject view(int index, boolean own, boolean washizu) {
        var row =
                obj(
                        "user_id",
                        uid,
                        "local_bot_kind",
                        bot,
                        "username",
                        name,
                        "player_index",
                        index,
                        "original_player_index",
                        original,
                        "score",
                        score,
                        "remaining_time",
                        bank,
                        "hand_tiles_count",
                        hand.size(),
                        "discard_tiles",
                        river,
                        "discard_origin_tiles",
                        oldRiver,
                        "discard_riichi_flags",
                        sideways,
                        "combination_mask",
                        washizu && !own ? washizuMelds(melds) : melds,
                        "huapai_list",
                        flowers,
                        "has_draw_slot",
                        drawn,
                        "riichi_accepted",
                        riichi,
                        "dingque_suit",
                        missing,
                        "score_history",
                        history,
                        "round_number_history",
                        rounds,
                        "is_hu",
                        won,
                        "tag_list",
                        tagList());
        if (own) row.add("hand_tiles", obj("v", hand).get("v"));
        if (own) row.add("local_hand_layout", handLayout());
        if (!own && washizu) row.add("hand_tiles", obj("v", WashizuTiles.publicHand(hand, drawn)).get("v"));
        addBloodView(row);
        return row;
    }

    void addCasualWashizuHand(JsonObject row) {
        int standing = hand.size() - (drawn && !hand.isEmpty() ? 1 : 0);
        var publicHand = new ArrayList<>(hand.subList(0, standing).stream().sorted().toList());
        if (standing < hand.size()) publicHand.add(hand.getLast());
        row.add("hand_tiles", obj("v", publicHand).get("v"));
        row.remove("local_hand_layout");
    }

    /** A concealed kong masks every opaque copy, including the two middle slots. */
    static List<List<Integer>> washizuMelds(List<List<Integer>> melds) {
        var result = new ArrayList<List<Integer>>(melds.size());
        for (var mask : melds) result.add(washizuMask(mask));
        return result;
    }

    static List<Integer> washizuMask(List<Integer> mask) {
        if (mask.size() != 8 || mask.get(0) != 2 || mask.get(6) != 2) return mask;
        var result = new ArrayList<Integer>(mask.size());
        for (int i = 0; i < mask.size(); i += 2) {
            result.add(mask.get(i));
            result.add(WashizuTiles.publicTile(mask.get(i + 1)));
        }
        return result;
    }

    JsonObject handLayout() {
        var layout = obj("revision", hand.revision(), "order", hand.order());
        layout.addProperty("automatic", hand.isAutomatic());
        return layout;
    }
}
