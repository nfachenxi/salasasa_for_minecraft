package cn.satori.mahjong.protocol;

import com.google.gson.*;

import java.util.*;

/** Immutable physical wall projection. Only exposed indicators carry tile identities. */
public final class TableWall {
    public record Deal(int seat, int index, int slot, int packet) {}

    public record Indicator(int slot, int face) {}

    public final int wallSize;
    public final List<List<Integer>> openingDice;
    public final List<Integer> visibleSlots;
    private final List<Integer> physicalSlots;
    private final List<Integer> chairs;
    private final int rotation, slotOffset;
    final boolean counted;
    public final int roller;
    public final boolean dealing;
    public final List<Integer> dice, remaining, deadWall;
    public final List<Deal> deal;
    public final List<Indicator> indicators;
    public final int firstDraw;
    /** Remaining server opening hold carried by an opening snapshot, clamped to the full timeline. */
    public final long openingRemainingMillis;
    private final JsonArray drawn;
    private final boolean shortWall;

    public final int rinshanSlot;
    /** Washizu hole wall mode: no four-sided unflipped wall; draws and dora come from the center hole. */
    public final boolean hole;

    TableWall(JsonObject raw) {
        this(raw, false);
    }

    TableWall(JsonObject raw, boolean riichi) {
        this(raw, riichi, List.of(), 0);
    }

    public TableWall(JsonObject raw, boolean riichi, List<Integer> physicalChairs, int rotation) {
        this(raw, riichi, physicalChairs, rotation, false);
    }

    public TableWall(JsonObject raw, boolean riichi, List<Integer> physicalChairs, int rotation, boolean hole) {
        this.hole = hole;
        counted = false;
        int players = raw.getAsJsonArray("drawn_slots").size();
        wallSize = raw.has("wall_size") ? raw.get("wall_size").getAsInt() : players == 3 ? 108 : 136;
        shortWall = wallSize == 108;
        chairs = players == 3 && physicalChairs.size() == 3 ? List.copyOf(physicalChairs) : List.of();
        this.rotation = rotation;
        roller = raw.get("roller").getAsInt();
        dealing = raw.get("dealing").getAsBoolean();
        dice = ints(raw.getAsJsonArray("dice"));
        var rolls = new ArrayList<List<Integer>>();
        if (raw.has("opening_dice"))
            for (var pair : raw.getAsJsonArray("opening_dice")) rolls.add(ints(pair.getAsJsonArray()));
        else rolls.add(dice);
        openingDice = List.copyOf(rolls);
        openingRemainingMillis = openingRemaining(raw, openingDice);
        remaining = ints(raw.getAsJsonArray("remaining"));
        deadWall = ints(raw.getAsJsonArray("dead_wall"));
        var visible = new LinkedHashSet<>(remaining);
        visible.addAll(deadWall); // Legacy frames included the reserve in remaining.
        physicalSlots = List.copyOf(visible);
        visibleSlots = hole ? List.of() : physicalSlots;
        firstDraw = raw.get("first_draw").getAsInt();
        drawn = raw.getAsJsonArray("drawn_slots").deepCopy();
        var deals = new ArrayList<Deal>();
        for (var e : raw.getAsJsonArray("deal")) {
            var d = e.getAsJsonObject();
            deals.add(
                    new Deal(
                            d.get("seat").getAsInt(),
                            d.get("index").getAsInt(),
                            d.get("slot").getAsInt(),
                            d.get("packet").getAsInt()));
        }
        deal = List.copyOf(deals);
        var markers = new ArrayList<Indicator>();
        for (var e : raw.getAsJsonArray("indicators")) {
            var d = e.getAsJsonObject();
            markers.add(new Indicator(d.get("slot").getAsInt(), d.get("face").getAsInt()));
        }
        indicators = List.copyOf(markers);
        if (players != 3 && players != 4 || wallSize != (players == 3 ? 108 : 136)
                || roller < 0 || roller >= players
                || rolls.isEmpty() || rolls.size() > 2 || !rolls.getLast().equals(dice)
                || rolls.stream().anyMatch(pair -> pair.size() != 2 || pair.stream().anyMatch(v -> v < 1 || v > 6))
                || deal.size() != 13 * players || firstDraw < 0 || firstDraw >= wallSize
                || deal.stream().anyMatch(d -> d.seat < 0 || d.seat >= players || d.index < 0
                        || d.index >= 13 || d.slot < 0 || d.slot >= wallSize)
                || new HashSet<>(remaining).size() != remaining.size()
                || new HashSet<>(deadWall).size() != deadWall.size()
                || visible.stream().anyMatch(v -> v < 0 || v >= wallSize)
                || indicators.stream().anyMatch(i -> !visible.contains(i.slot))
                || drawn.asList().stream().anyMatch(v -> !v.isJsonNull()
                        && (v.getAsInt() < 0 || v.getAsInt() >= wallSize)))
            throw new IllegalArgumentException("invalid_wall_display");
        int end = riichi && !indicators.isEmpty() ? Math.floorMod(indicators.getFirst().slot - 4, wallSize) : -1;
        rinshanSlot = deadWall.contains(end) ? end : -1;
        // A vacant chair in sanma may precede the selected wall. Align its right end in world
        // coordinates before rotating the whole 14/13/14/13 layout into the viewer's frame.
        int side = (dice.getFirst() + dice.getLast() - 1) % players;
        int[] edges = {28, 54, 82, 108};
        slotOffset = chairs.isEmpty() ? 0 : edges[TableOrientation.cloudSeat(chairs.get(side))] - edges[side];
    }

    /** Cosmetic slot allocation for protocols that expose only a wall count. No tile identities are inferred. */
    public static TableWall counted(int count) {
        int size = Math.clamp(count, 0, 136);
        return new TableWall(java.util.stream.IntStream.range(0, size).boxed().toList(), Math.min(135, size), false, 4, 136, 13, false);
    }

    /** Return the same physical wall with the Washizu center-hole presentation flag applied. */
    public TableWall withHole(boolean value) {
        return hole == value ? this : new TableWall(this, value);
    }

    public static TableWall projected(List<Integer> slots, int drawnSlot) {
        return projected(slots, drawnSlot, 4);
    }

    public static TableWall projected(List<Integer> slots, int drawnSlot, int players) {
        return projected(slots, drawnSlot, players, false);
    }

    public static TableWall projected(List<Integer> slots, int drawnSlot, int players, boolean riichi) {
        return projected(slots, drawnSlot, players, riichi, players == 3 ? 108 : 136);
    }

    public static TableWall projected(List<Integer> slots, int drawnSlot, int players, boolean riichi, int wallSize) {
        return new TableWall(List.copyOf(slots), drawnSlot, true, players, wallSize, 13, riichi);
    }

    public static TableWall projectedHongque(List<Integer> slots, int drawnSlot) {
        return new TableWall(List.copyOf(slots), drawnSlot, true, 4, 126, 11, false);
    }

    private TableWall(List<Integer> slots, int drawnSlot, boolean upperFirst, int players, int initialCount, int handSize, boolean riichi) {
        hole = false;
        rinshanSlot = riichi && slots.contains(0) ? 0 : -1;
        counted=true;
        wallSize = initialCount;
        shortWall = initialCount == 108;
        physicalSlots = visibleSlots = slots;
        chairs = List.of();
        rotation = slotOffset = 0;
        openingDice = List.of();
        openingRemainingMillis = 0L;
        roller=0;
        dealing=false;
        dice=List.of(1,1);
        deadWall=List.of();
        indicators=List.of();
        remaining=slots;
        var opening=new ArrayList<Deal>();
        int slot = initialCount - 1;
        for (int packet=0;packet < players * ((handSize + 3) / 4);packet++) {
            int seat=packet % players;
            int start=packet / players * 4;
            for(int index=start;index<Math.min(handSize,start+4);index++) {
                opening.add(new Deal(seat, index, upperFirst ? slot ^ 1 : slot, packet));
                slot--;
            }
        }
        deal=List.copyOf(opening);
        firstDraw=upperFirst ? slot ^ 1 : slot;
        drawn=new JsonArray();
        for(int seat=0;seat < players; seat++) drawn.add(drawnSlot);
    }

    private TableWall(TableWall source, boolean hole) {
        this.hole = hole;
        wallSize = source.wallSize;
        openingDice = source.openingDice;
        physicalSlots = source.physicalSlots;
        visibleSlots = hole ? List.of() : physicalSlots;
        chairs = source.chairs;
        rotation = source.rotation;
        slotOffset = source.slotOffset;
        counted = source.counted;
        roller = source.roller;
        dealing = source.dealing;
        dice = source.dice;
        remaining = source.remaining;
        deadWall = source.deadWall;
        deal = source.deal;
        indicators = source.indicators;
        firstDraw = source.firstDraw;
        openingRemainingMillis = source.openingRemainingMillis;
        drawn = source.drawn;
        shortWall = source.shortWall;
        rinshanSlot = source.rinshanSlot;
    }

    private static List<Integer> ints(JsonArray values) {
        var result = new ArrayList<Integer>();
        values.forEach(v -> result.add(v.getAsInt()));
        return List.copyOf(result);
    }

    private static long openingRemaining(JsonObject raw, List<List<Integer>> rolls) {
        if (rolls.isEmpty() || rolls.size() > 2 || !raw.has("opening_millis")
                || !raw.get("opening_millis").isJsonPrimitive()) return 0L;
        long value;
        try {
            value = raw.get("opening_millis").getAsLong();
        } catch (RuntimeException invalid) {
            return 0L;
        }
        return Math.clamp(value, 0L, TableDice.openingMillis(rolls.size()));
    }

    int displaySeat(int seat) {
        return chairs.isEmpty() ? seat : Math.floorMod(rotation - chairs.get(seat), 4);
    }

    public long extraRollMillis() {
        return TableDice.openingMillis(openingDice.size()) - TableDice.openingMillis(1);
    }

    public static int face(int tile) {
        tile = WashizuTiles.baseFace(tile);
        if (tile >= 51 && tile <= 58) return tile - 13;
        if (tile >= 11 && tile <= 19) return tile - 11;
        if (tile >= 21 && tile <= 29) return tile - 12;
        if (tile >= 31 && tile <= 39) return tile - 13;
        return switch (tile) {
            case 41, 42, 43, 44 -> tile - 14;
            case 45 -> 33;
            case 46 -> 31;
            case 47 -> 32;
            case 105 -> 34;
            case 205 -> 35;
            case 305 -> 36;
            default -> 37;
        };
    }

    public TableScene.Tile tile(int slot) {
        var tile = openingTile(slot, 0);
        return slot == rinshanSlot && slot >= 0 ? Rinshan.tile(tile, 1f) : tile;
    }

    public TableScene.Tile displayTile(int slot, List<Integer> dora) {
        var tile = tile(slot);
        if (!counted) {
            for (var marker : indicators)
                if (marker.slot == slot)
                    return tile.pose(tile.x(), tile.y(), tile.z(), tile.yaw(), -90, marker.face)
                            .withTransparent(WashizuTiles.isTransparent(marker.face));
        } else if (slot >= 4 && slot % 2 == 0 && (slot - 4) / 2 < dora.size()) {
            return tile.pose(tile.x(), tile.y(), tile.z(), tile.yaw(), -90, face(dora.get((slot - 4) / 2)))
                    .withTransparent(WashizuTiles.isTransparent(dora.get((slot - 4) / 2)));
        }
        return tile;
    }

    TableScene.Tile openingTile(int slot, float lift) {
        var tile = TableLayout.wall(slot, Math.floorMod(slot + slotOffset, wallSize), lift, shortWall);
        return rotation == 0 ? tile : TableLayout.rotateSeat(tile, tile.seat() + rotation);
    }

    public int drawnSlot(int seat) {
        if (drawn.get(seat).isJsonNull()) throw new IllegalArgumentException("missing_draw_slot");
        return drawn.get(seat).getAsInt();
    }
}
