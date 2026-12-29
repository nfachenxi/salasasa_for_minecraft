package cn.salasasa.local;

import static cn.salasasa.local.Wire.obj;

import java.util.*;
import com.google.gson.JsonObject;
import cn.salasasa.local.shape.HandShape;
import cn.satori.mahjong.protocol.TableWall;
import cn.satori.mahjong.protocol.WashizuTiles;
import cn.salasasa.platform.ProjectedWall;
import cn.salasasa.platform.ProjectedWall.Replacement;

final class LocalWall {
    final List<Integer> tiles = new ArrayList<>();
    final List<Integer> dora = new ArrayList<>(), ura = new ArrayList<>();
    // The live prefix and the 14 reserved tiles have identical indices in tiles and slots.
    final List<Integer> slots = new ArrayList<>();
    final List<Integer> indicatorSlots = new ArrayList<>(), rinshanSlots = new ArrayList<>();
    final List<TableWall.Deal> deal = new ArrayList<>();
    final List<List<Integer>> openingDice;
    final int wallSize;
    private final Integer[] drawnSlots;
    int firstDraw;
    private final boolean riichi;
    private int reservedTiles;
    private final Replacement replacementRule;
    private int replacements;
    private int indicators = 1;

    LocalWall(String rule, boolean flowers, boolean red, TableRandom random) {
        this(rule, 4, flowers, red, random);
    }

    LocalWall(String rule, int players, boolean flowers, boolean red, TableRandom random) {
        this(rule, players, flowers, red, true, random);
    }

    LocalWall(String rule, int players, boolean flowers, boolean red, boolean winds, TableRandom random) {
        this(rule, players, flowers, red, winds, random,
                rule.equals("riichi") ? List.of(roll(random)) : List.of());
    }

    static List<Integer> roll(TableRandom random) {
        return List.of(1 + random.below(6), 1 + random.below(6));
    }

    static int side(List<Integer> dice, int players) {
        return (dice.getFirst() + dice.getLast() - 1) % players;
    }

    LocalWall(String rule, int players, boolean flowers, boolean red, boolean winds,
              TableRandom random, List<List<Integer>> openingDice) {
        this(rule, players, flowers, red, winds, random, openingDice, false, true);
    }

    LocalWall(String rule, int players, boolean flowers, boolean red, boolean winds,
              TableRandom random, List<List<Integer>> openingDice, boolean washizu, boolean redOpaque) {
        this(rule, players, flowers, red, winds, random, openingDice, washizu, redOpaque, 3);
    }

    LocalWall(String rule, int players, boolean flowers, boolean red, boolean winds,
              TableRandom random, List<List<Integer>> openingDice, boolean washizu, boolean redOpaque,
              int transparentCount) {
        this.openingDice = openingDice;
        drawnSlots = new Integer[players];
        riichi = rule.equals("riichi");
        boolean sichuan = rule.equals("sichuan");
        reservedTiles = ProjectedWall.reservedTiles(rule);
        replacementRule = Replacement.forRule(rule, players);
        if (rule.equals("hongque")) {
            for (int colour = 0; colour < 14; colour++)
                for (int rank = 1; rank <= 9; rank++) tiles.add(1000 + 10 * colour + rank);
            random.shuffle(tiles);
            Collections.reverse(tiles);
            wallSize = tiles.size();
            return;
        }
        for (int suit = 1; suit <= (sichuan || !winds && !riichi ? 3 : 4); suit++)
            for (int rank = 1; rank <= (suit == 4 ? 7 : 9); rank++)
                if ((!rule.equals("hongzhong") || suit <= 3 || rank == 5)
                        && (players != 3 || suit != 1 || rank == 1 || rank == 9))
                    tiles.addAll(Collections.nCopies(4, 10 * suit + rank));
        if (flowers && !riichi && !sichuan) for (int tile = 51; tile <= 58; tile++) tiles.add(tile);
        if (rule.equals("beijing") || rule.equals("nanchang") || rule.equals("hongzhong") || rule.equals("wuhan")
                || rule.equals("shanghai")) {
            var ordered = tiles.stream().filter(tile -> tile <= 47).distinct().toList();
            tiles.removeIf(tile -> tile <= 47);
            for (int i = 0; i < 4; i++) tiles.addAll(i * ordered.size(), ordered);
        }
        if (riichi && red)
            for (int i = players == 3 ? 2 : 1; i <= 3; i++) {
                tiles.remove(Integer.valueOf(i * 10 + 5));
                tiles.add(i * 100 + 5);
            }
        if (washizu && riichi) applyWashizuTransparency(transparentCount, redOpaque);
        random.shuffle(tiles);
        wallSize = tiles.size();
        if (riichi) open(players);
    }

    private void applyWashizuTransparency(int transparentCount, boolean redOpaque) {
        if (tiles.size() != 136 || transparentCount < 2 || transparentCount > 4)
            throw new IllegalArgumentException("Invalid Washizu wall");
        Map<Integer, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < tiles.size(); i++)
            groups.computeIfAbsent(HandShape.normal(tiles.get(i)), ignored -> new ArrayList<>()).add(i);
        if (groups.size() != 34 || groups.values().stream().anyMatch(group -> group.size() != 4))
            throw new IllegalStateException("Washizu requires four copies of each of the 34 faces");
        int opaqueCount = 4 - transparentCount;
        for (var group : groups.values()) {
            // Preserve the order of normal copies to keep phase-one seeded walls reproducible.
            group.sort(Comparator.comparing(index -> WashizuTiles.isRed(tiles.get(index)) != redOpaque));
            for (int i = opaqueCount; i < group.size(); i++) {
                int index = group.get(i);
                tiles.set(index, WashizuTiles.withTransparent(tiles.get(index), true));
            }
        }
    }

    private void open(int players) {
        var dice = openingDice.getLast();
        int sum = dice.getFirst() + dice.getLast();
        int side = side(dice, players);
        // Slots increase left to right, even on top. The break is just left of the counted stack.
        int right = players == 3 ? new int[]{28, 54, 82}[side] : (side + 1) * 34;
        int end = right - 2 * sum;
        for (int distance = 2; distance <= wallSize - reservedTiles; distance += 2) {
            int top = Math.floorMod(end - distance, wallSize);
            slots.add(top);
            slots.add(top + 1);
        }
        for (int i = reservedTiles - 1; i >= 0; i--) slots.add((end + i) % wallSize);
        // Sanma's fifth through eighth supplements come from the replenished reserve.
        for (int i = 0; i < (players == 3 ? 8 : 4); i++)
            rinshanSlots.add((end + (i < 4 ? i : i + 10)) % wallSize);
        for (int i = 0; i < 5; i++) {
            int top = (end + 4 + i * 2) % wallSize;
            indicatorSlots.add(top);
            dora.add(tiles.get(top));
            ura.add(tiles.get(top + 1));
        }
        var shuffled = List.copyOf(tiles);
        tiles.clear();
        for (int slot : slots) tiles.add(shuffled.get(slot));
        for (int packet = 0; packet < players * 4; packet++) {
            int start = packet / players * 4;
            for (int index = start; index < Math.min(start + 4, 13); index++)
                deal.add(new TableWall.Deal(packet % players, index, slots.get(deal.size()), packet));
        }
        firstDraw = slots.get(deal.size());
    }

    void addSnapshot(JsonObject info, boolean dealing) {
        addSnapshot(info, dealing, 0L);
    }

    void addSnapshot(JsonObject info, boolean dealing, long openingMillis) {
        if (!riichi) return;
        int live = remaining();
        var markers = new ArrayList<TableWall.Indicator>();
        for (int i = 0; i < indicators; i++) {
            int raw = dora.get(i);
            markers.add(new TableWall.Indicator(indicatorSlots.get(i),
                    WashizuTiles.withTransparent(TableWall.face(raw), WashizuTiles.isTransparent(raw))));
        }
        info.addProperty("wall_count", tiles.size());
        var wall =
                obj("wall_size", wallSize, "roller", 0, "dice", openingDice.getLast(),
                        "opening_dice", openingDice, "dealing", dealing, "deal", deal, "first_draw", firstDraw,
                        "drawn_slots", drawnSlots, "indicators", markers, "remaining", slots.subList(0, live),
                        "dead_wall", slots.subList(live, slots.size()).reversed());
        if (openingMillis > 0) wall.addProperty("opening_millis", openingMillis);
        info.add("wall", wall);
    }

    int remaining() {
        return tiles.size() - reservedTiles;
    }

    void reserve(int tiles) {
        reservedTiles = tiles;
    }

    int draw(boolean replacement) {
        return draw(replacement, -1);
    }

    int draw(boolean replacement, int seat) {
        if (remaining() <= 0) throw new IllegalStateException("Empty wall");
        if (riichi) {
            int index = 0;
            if (replacement) {
                if (replacements >= rinshanSlots.size()) throw new IllegalStateException("Empty rinshan");
                index = slots.indexOf(rinshanSlots.get(replacements));
                if (index < remaining()) throw new IllegalStateException("Missing reserved tile");
                replacements++;
            }
            int slot = slots.remove(index);
            if (seat >= 0) {
                Arrays.fill(drawnSlots, null);
                drawnSlots[seat] = slot;
            }
            return tiles.remove(index);
        }
        if (!replacement || replacementRule == Replacement.FRONT) return tiles.removeFirst();
        return tiles.remove(replacementRule.index(tiles.size(), replacements++));
    }

    int replacements() {
        return replacements;
    }

    void revealIndicator() {
        indicators = Math.min(indicators + 1, 5);
    }

    List<Integer> indicators(boolean hidden) {
        return riichi ? (hidden ? ura : dora).subList(0, indicators) : List.of();
    }
}
