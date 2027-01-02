package cn.satori.mahjong.protocol;

import cn.salasasa.platform.TableActionCatalog;
import cn.satori.mahjong.protocol.TableScene.Tile;

import com.google.gson.*;

import java.util.*;
import java.util.function.UnaryOperator;

/** Paths consume ordered, privacy-filtered cloud events. Final geometry is always the snapshot. */
final class TableTransition {
    private static final UnaryOperator<Tile> IDENTITY = UnaryOperator.identity();
    private record Cue(String type, int actor, int target, float start, float duration, boolean silent, String voice) {
        Cue(String type, int actor, int target, float start, float duration) {
            this(type, actor, target, start, duration, false, "");
        }
    }

    private record Path(
            Tile from,
            Tile to,
            float start,
            float duration,
            float arc,
            boolean overHand,
            boolean direct,
            boolean insertion) {}

    private record ProjectionRow(float switchAt, List<Tile> before) {}

    private static final float DORA_PULL_TIME = .4f;
    private static final float OPENING_DORA_START = TableDice.SINGLE_DEAL_START + 1.30f;

    private final List<Tile> target;
    private final Map<Integer, ProjectionRow> projectionRows = new HashMap<>();
    private final List<Path> paths = new ArrayList<>();
    private final List<Tile> removed = new ArrayList<>();
    private final List<Cue> cues = new ArrayList<>();
    private final List<TableAnnouncements.Call> announcements = new ArrayList<>();
    private final Set<String> changedTiles = new HashSet<>();
    private final long start;
    private final float duration;
    private final float speed;
    private final boolean opening;
    private final boolean jumpDeal;
    private final boolean openingHasTsumo;
    private final boolean openingHasDrawn;
    private final boolean openingHasExtraDeal;
    private final TableWall wall;
    private final ExchangeTileMotion exchange;
    private final List<Tile> staticFrame;

    TableTransition(
            List<Tile> before, List<Tile> after, JsonArray events, long start, TableWall wall) {
        this(before, after, events, start, wall, 1f);
    }

    TableTransition(
            List<Tile> before, List<Tile> after, JsonArray events, long start, TableWall wall, float animationSpeed) {
        float speed = PlayTiming.clampAnimationSpeed(animationSpeed);
        boolean hasStart = events.asList().stream()
                .map(JsonElement::getAsJsonObject)
                .anyMatch(e -> e.get("type").getAsString().equals("start_kyoku"));
        long fullOpeningNs = wall != null && !wall.counted && !wall.openingDice.isEmpty()
                ? TableDice.openingMillis(wall.openingDice.size()) * 1_000_000L : 0L;
        long remainingNs = wall == null ? 0L : Math.min(
                Math.max(wall.openingRemainingMillis, 0L), fullOpeningNs / 1_000_000L) * 1_000_000L;
        this.start = hasStart && remainingNs > 0 && fullOpeningNs > 0
                ? start - (fullOpeningNs - remainingNs) : start;
        this.wall = wall;
        this.speed = speed;
        target = List.copyOf(after);
        var exchangeEvent =
                events.asList().stream()
                        .map(JsonElement::getAsJsonObject)
                        .filter(e -> e.get("type").getAsString().equals("exchange_three_completed"))
                        .findFirst();
        exchange = exchangeEvent.map(e -> new ExchangeTileMotion(before, after, e)).orElse(null);
        float time = 0;
        // The opening deal stays on the server's opening_millis clock so dice, wall and HUD stay aligned.
        float cueSpeed = hasStart ? 1f : speed;
        for (JsonElement raw : events) {
            JsonObject event = raw.getAsJsonObject();
            String type = event.get("type").getAsString();
            float length =
                    switch (type) {
                        case "start_kyoku" -> TableDice.openingMillis(wall == null ? 0 : wall.openingDice.size()) / 1000f;
                        case "exchange_three_completed" -> ExchangeTileMotion.DURATION;
                        case "tsumo", "dahai" -> .144f;
                        case "chi", "pon", "daiminkan", "ankan", "kakan" -> .72f;
                        case "reach", "reach_accepted", "buhua" -> .42f;
                        case "bupai", "voice" -> .18f;
                        case "hora", "hu", "ryukyoku" -> .85f;
                        case "sichuan_hu", "sichuan_flow_hu" -> .36f;
                        case "settlement_reveal" -> .70f;
                        case "dora" -> DORA_PULL_TIME;
                        case "settle" -> .35f;
                        default -> 0;
                    };
            if (length == 0) continue;
            length = length / cueSpeed;
            if (event.has("announcement") && !(event.has("silent") && event.get("silent").getAsBoolean())) {
                var action = TableActionCatalog.resolve(event.get("announcement").getAsString());
                if (action != null && event.has("actor"))
                    announcements.add(new TableAnnouncements.Call(event.get("actor").getAsInt(), action,
                            start + Math.round(time * 1_000_000_000.0), cueSpeed));
            }
            cues.add(
                    new Cue(
                            type,
                            event.has("actor") ? event.get("actor").getAsInt() : -1,
                            event.has("target") ? event.get("target").getAsInt() : -1,
                            time,
                            length,
                            event.has("silent") && event.get("silent").getAsBoolean(),
                            event.has("voice") ? event.get("voice").getAsString() : ""));
            time += length;
        }
        opening = cues.stream().anyMatch(c -> c.type.equals("start_kyoku"));
        jumpDeal = events.asList().stream()
                .map(JsonElement::getAsJsonObject)
                .anyMatch(e -> "start_kyoku".equals(e.get("type").getAsString())
                        && e.has("jump_deal") && e.get("jump_deal").getAsBoolean());
        openingHasTsumo = opening && cues.stream().anyMatch(c -> c.type.equals("tsumo"));
        openingHasDrawn = opening && after.stream().anyMatch(t -> t.key().endsWith("-drawn"));
        int[] openingHandSizes = new int[4];
        if (opening) for (Tile tile : after) {
            if (openingHand(tile)) openingHandSizes[tile.seat()]++;
        }
        openingHasExtraDeal = openingHasDrawn || Arrays.stream(openingHandSizes).anyMatch(size -> size > 13);
        if (opening || exchange != null) {
            staticFrame = null;
            duration = Math.max(.15f, time);
            return;
        }
        Map<String, Tile> old = new LinkedHashMap<>();
        before.forEach(t -> old.put(t.key(), t));
        var oldRows = projectionRows(before);
        var newRows = projectionRows(after);
        for (int seat = 0; seat < 4; seat++) {
            List<Tile> oldRow = oldRows.get(seat), newRow = newRows.get(seat);
            if (oldRow.equals(newRow)) continue;
            int actor = seat;
            // Only the last relevant cue can commit this row's snapshot when events are batched.
            float switchAt = cues.stream().filter(c -> c.actor == actor && changesHand(c.type))
                    .map(Cue::start).reduce((first, last) -> last).orElse(0f);
            projectionRows.put(seat, new ProjectionRow(switchAt, oldRow));
        }
        TileOrigins allocation = new TileOrigins(before, after, events, wall);
        Set<String> used = allocation.used;
        float end = Math.max(.15f, time);
        for (Tile next : after) {
            if (TileGeometry.isProjection(next)) {
                paths.add(new Path(next, next, 0, end, 0, false, false, false));
                continue;
            }
            Tile origin = allocation.origins.getOrDefault(next.key(), old.get(next.key()));
            Cue cue =
                    forTile(
                            next,
                            next.key().startsWith("hand-")
                                    ? origin != null && origin.key().startsWith("hand-")
                                            ? origin
                                            : null
                                    : old.get(next.key()),
                            end);
            if (origin == null && next.key().startsWith("stick"))
                origin =
                        next.pose(
                                next.x() * 1.5f,
                                next.y() + .06f,
                                next.z() * 1.5f,
                                next.yaw(),
                                next.pitch(),
                                next.face());
            if (origin == null) origin = next;
            if (!origin.equals(next)) changedTiles.add(next.key());
            if ((cue.type.equals("hu") || cue.type.equals("hora")) && origin.key().startsWith("river-"))
                cue = new Cue(cue.type, cue.actor, cue.target, cue.start, .20f / speed);
            used.add(origin.key());
            float distance = Math.abs(origin.x() - next.x()) + Math.abs(origin.z() - next.z());
            boolean slidingRiver =
                    next.key().startsWith("river") && next.key().equals(origin.key());
            boolean handSurvivor =
                    next.key().startsWith("hand-") && origin.key().startsWith("hand-");
            boolean insertDrawn =
                    handSurvivor
                            && origin.key().endsWith("-drawn")
                            && !next.key().endsWith("-drawn")
                            && cue.type.equals("dahai");
            // Filling the last slot only closes the gap to the drawn tile.
            float rightmostGap = (TileGeometry.HAND_PITCH + TileGeometry.WIDTH * .5f) * next.scale();
            boolean liftInsert = insertDrawn && distance > rightmostGap
                    && origin.face() != 37 && next.face() != 37;
            if (handSurvivor && cue.type.equals("dahai"))
                cue = new Cue("tidy", next.seat(), -1, cue.start + cue.duration, .26f / speed);
            if (insertDrawn)
                cue =
                        new Cue(
                                liftInsert ? "insert" : "tidy",
                                next.seat(),
                                -1,
                                cue.start,
                                (liftInsert ? .48f : .24f) / speed);
            end = Math.max(end, cue.start + cue.duration);
            boolean direct = cue.type.equals("tsumo") || cue.type.equals("dahai");
            paths.add(
                    new Path(
                            origin,
                            next,
                            cue.start,
                            direct ? .120f / speed : cue.duration,
                            !direct
                                            && !handSurvivor
                                            && !slidingRiver
                                            && !next.key().equals(origin.key())
                                            && distance > .15f
                                    ? .18f
                                    : 0,
                            liftInsert
                                    || next.key().startsWith("meld")
                                            && !next.key().equals(origin.key()),
                            direct,
                            liftInsert));
        }
        for (Tile tile : before)
            if (!tile.key().startsWith("glassmap-") && !used.contains(tile.key()) && !oldKey(after, tile.key()))
                removed.add(tile);
        staticFrame = removed.isEmpty() && projectionRows.values().stream().noneMatch(row -> row.switchAt > 0)
                && paths.stream().allMatch(TableTransition::stablePath)
                ? target : null;
        duration = end;
    }

    private static List<List<Tile>> projectionRows(List<Tile> tiles) {
        List<List<Tile>> rows = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        for (Tile tile : tiles) if (TileGeometry.isProjection(tile)) rows.get(tile.seat()).add(tile);
        return rows;
    }

    private static boolean changesHand(String cue) {
        return switch (cue) {
            case "tsumo", "dahai", "chi", "pon", "daiminkan", "ankan", "kakan", "buhua", "bupai",
                    "hora", "hu", "sichuan_hu", "sichuan_flow_hu", "settlement_reveal" -> true;
            default -> false;
        };
    }

    boolean changesProjectionRow(int seat) {
        return projectionRows.containsKey(seat);
    }

    List<Tile> pendingProjectionRow(int seat, long now) {
        var row = projectionRows.get(seat);
        return row != null && elapsed(now) < row.switchAt ? row.before : null;
    }

    private static boolean oldKey(List<Tile> tiles, String key) {
        return tiles.stream().anyMatch(t -> t.key().equals(key));
    }

    private Cue forTile(Tile tile, Tile origin, float timeline) {
        for (Cue cue : cues) {
            if (tile.key().startsWith("river")
                    && origin != null
                    && cue.target == tile.seat()
                    && Set.of("chi", "pon", "daiminkan").contains(cue.type))
                return new Cue("compact_river", cue.target, -1, cue.start, .24f / speed);
            if (tile.key().startsWith("wall")
                    && tile.face() >= 0
                    && (origin == null || origin.face() != tile.face())
                    && cue.type.equals("dora")) return cue;
            if (cue.actor != tile.seat() && cue.actor != -1) continue;
            if (tile.key().startsWith("sichuan-win-") && cue.type.equals("sichuan_hu")
                    || tile.key().startsWith("flower-") && cue.type.equals("sichuan_flow_hu"))
                return new Cue(cue.type, cue.actor, cue.target, cue.start, .20f / speed);
            if (tile.key().startsWith("river") && origin == null && cue.type.equals("dahai"))
                return cue;
            if (tile.key().startsWith("flower") && origin == null && cue.type.equals("buhua"))
                return cue;
            if (tile.key().startsWith("meld")
                    && Set.of("chi", "pon", "daiminkan", "ankan", "kakan").contains(cue.type))
                return cue;
            if (tile.key().startsWith("stick") && cue.type.startsWith("reach")) return cue;
            if (tile.key().startsWith("hand")
                    && (cue.type.equals("hora") || cue.type.equals("hu")))
                return new Cue(cue.type, cue.actor, cue.target, cue.start, .55f / speed);
            if (tile.key().startsWith("hand")
                    && (origin == null ? cue.type.equals("tsumo") : !cue.type.startsWith("reach")))
                return cue;
        }
        return new Cue("settle", -1, -1, 0, timeline);
    }

    long endsAt() {
        if (opening) return start + Math.round(duration * 1000) * 1_000_000L;
        return start + (long) (duration * 1_000_000_000L);
    }

    List<Tile> target() {
        return target;
    }

    float elapsed(long now) {
        return Math.max(0, (now - start) / 1_000_000_000f);
    }

    static float ease(float t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static float insertionLift(float raw) {
        return ease(raw / .24f) * (1 - ease((raw - .72f) / .28f));
    }

    List<TableAnnouncements.Call> announcements() { return announcements; }

    /** Landing contact for draw/discard paths whose direct travel ends at 0.120s. */
    static final float TILE_CONTACT_DELAY = .120f;

    /** Voice delay matched to each action's reveal/cut beat, in unscaled seconds. */
    static float actionDelaySeconds(String type) {
        return switch (type) {
            case "chi", "pon", "daiminkan", "ankan", "kakan" -> .20f;
            case "reach", "reach_accepted" -> .14f;
            case "buhua", "bupai" -> .10f;
            case "hu", "hora" -> .20f;
            case "ryukyoku" -> .30f;
            case "sichuan_hu", "sichuan_flow_hu" -> .10f;
            default -> 0f;
        };
    }

    List<TableScene.Sound> sounds() {
        var sounds = new ArrayList<TableScene.Sound>();
        for (Cue cue : cues) {
            if (cue.silent) continue;
            if (cue.type.equals("start_kyoku")) {
                if (!cue.voice.isEmpty())
                    sounds.add(new TableScene.Sound(0, cue.voice, cue.actor,
                            start + Math.round(cue.start * 1_000_000_000.0)));
                long offset = wall == null ? 0 : wall.extraRollMillis() * 1_000_000L;
                int seats = wall != null && wall.deal.size() == 39 ? 3 : 4;
                for (int r = 0; r < 4; r++) {
                    float base = cue.start + TableDice.SINGLE_DEAL_START + r * seats * .075f;
                    sounds.add(new TableScene.Sound(0, "tile.draw", r % seats, start + offset + Math.round(base * 1_000_000_000.0)));
                    sounds.add(new TableScene.Sound(0, "tile.draw", (r + 1) % seats, start + offset + Math.round((base + .055f) * 1_000_000_000.0)));
                }
                if (!jumpDeal && !openingHasTsumo && openingHasDrawn) {
                    sounds.add(new TableScene.Sound(0, "tile.draw", 0,
                            start + offset + Math.round((cue.start + TableDice.SINGLE_DEAL_START + 1.52f) * 1_000_000_000.0)));
                }
                if (wall != null && wall.rinshanSlot >= 0)
                    sounds.add(new TableScene.Sound(0, "tile.rinshan", -1, start + offset + Rinshan.CONTACT_NS));
                continue;
            }
            String name =
                    !cue.voice.isEmpty() ? cue.voice : switch (cue.type) {
                        case "tsumo" -> "tile.draw";
                        case "dahai" -> "tile.discard";
                        case "chi", "pon", "reach", "ryukyoku", "buhua", "bupai", "hu" -> "call." + cue.type;
                        case "daiminkan", "ankan", "kakan" -> "call.kan";
                        case "hora", "sichuan_hu", "sichuan_flow_hu" ->
                                "call." + (cue.actor == cue.target ? "tsumo" : "ron");
                        default -> "";
                    };
            if (!name.isEmpty() && !name.equals("none")) {
                float soundScale = opening ? 1f : speed;
                float delay = name.startsWith("tile.")
                        ? TILE_CONTACT_DELAY / soundScale
                        : actionDelaySeconds(cue.type) / soundScale;
                sounds.add(
                        new TableScene.Sound(
                                0,
                                name,
                                cue.actor,
                                start + Math.round((cue.start + delay) * 1_000_000_000.0)));
            }
        }
        return List.copyOf(sounds);
    }

    float shutter(long now) {
        if (!opening) return 0;
        float t = elapsed(now);
        return ease(t / .55f) * (1 - ease((t - 1.45f) / .35f));
    }

    String cue(long now) {
        float time = elapsed(now);
        for (Cue cue : cues)
            if (time >= cue.start && time < cue.start + cue.duration) return cue.type;
        return "";
    }

    int decisionSeat(long now, int previous) {
        float time = elapsed(now);
        int seat = previous;
        for (Cue cue : cues) {
            if (time < cue.start) break;
            seat =
                    switch (cue.type) {
                        case "tsumo",
                                        "dahai",
                                        "chi",
                                        "pon",
                                        "daiminkan",
                                        "ankan",
                                        "kakan",
                                        "reach" ->
                                cue.actor;
                        case "start_kyoku", "hora", "ryukyoku" -> -1;
                        default -> seat;
                    };
        }
        return seat;
    }

    TableScene.Call call(long now) {
        float time = elapsed(now);
        for (int index = 0; index < cues.size(); index++) {
            Cue cue = cues.get(index);
            if (cue.silent) continue;
            if (time < cue.start || time >= cue.start + cue.duration) continue;
            String voice =
                    switch (cue.type) {
                        case "chi", "pon", "reach", "ryukyoku" -> cue.type;
                        case "daiminkan", "ankan", "kakan" -> "kan";
                        case "hora" -> cue.actor == cue.target ? "tsumo" : "ron";
                        default -> "";
                    };
            return voice.isEmpty() ? null : new TableScene.Call(start + index, voice, cue.actor);
        }
        return null;
    }

    List<Tile> sample(long now) {
        return sample(now, IDENTITY);
    }

    long startsAt() {
        return start;
    }

    boolean isOpening() {
        return opening;
    }

    List<List<Integer>> openingDice() {
        return wall == null ? List.of() : wall.openingDice;
    }

    boolean isNormalTurn() {
        if (opening || exchange != null || cues.isEmpty()) return false;
        for (Cue c : cues) {
            if (!c.type.equals("tsumo") && !c.type.equals("dahai")) return false;
        }
        return true;
    }

    boolean changesTile(String key) {
        return changedTiles.contains(key);
    }

    boolean hasProtectedPresentation() {
        return cues.stream().anyMatch(cue -> switch (cue.type) {
            case "buhua", "hu", "hora", "sichuan_hu", "sichuan_flow_hu", "dora", "settlement_reveal" -> true;
            default -> false;
        });
    }

    int primaryActor() {
        return cues.isEmpty() ? -1 : cues.getFirst().actor;
    }

    /** Returns only tiles actively in motion at {@code now}, for compositing concurrent multi-seat turns. */
    Map<String, Tile> activeMovingTiles(long now, UnaryOperator<Tile> viewTransform) {
        float time = elapsed(now);
        if (time <= 0 || time >= duration || opening || exchange != null) return Map.of();
        Map<String, Tile> moving = new LinkedHashMap<>();
        for (Path path : paths) {
            if (path.from.equals(path.to)) continue;
            if (time >= path.start + path.duration) continue;
            moving.put(path.to.key(), pose(path, time, viewTransform));
        }
        return moving;
    }

    List<Tile> sample(long now, UnaryOperator<Tile> viewTransform) {
        float time = elapsed(now);
        boolean identity = viewTransform == IDENTITY;
        if (time >= duration) return identity ? target : target.stream().map(viewTransform).toList();
        if (identity && staticFrame != null) return staticFrame;
        if (opening) return opening(time, viewTransform);
        if (exchange != null) return exchange.sample(time, viewTransform);
        List<Tile> frame = new ArrayList<>(paths.size() + removed.size());
        for (Path path : paths) {
            if (TileGeometry.isProjection(path.to) && pendingProjectionRow(path.to.seat(), now) != null) continue;
            frame.add(pose(path, time, viewTransform));
        }
        for (var row : projectionRows.values()) {
            if (time < row.switchAt)
                for (Tile tile : row.before) frame.add(viewTransform.apply(tile));
        }
        if (time < Math.min(.16f / speed, duration / 2))
            for (Tile tile : removed) frame.add(viewTransform.apply(tile));
        return List.copyOf(frame);
    }

    private static boolean stablePath(Path path) {
        return path.arc == 0 && !path.insertion && !path.overHand && path.from.equals(path.to)
                && (!path.to.faceDownMeld() || path.to.face() == 37);
    }

    private static Tile pose(Path path, float time, UnaryOperator<Tile> viewTransform) {
        if (viewTransform == IDENTITY && stablePath(path)) return path.to;
        float raw = Math.clamp((time - path.start) / path.duration, 0, 1);
        float progress = path.direct ? raw : ease(raw);
        Tile a = viewTransform.apply(path.from), b = viewTransform.apply(path.to);
        float travel = path.overHand ? ease((raw - .2f) / .6f) : progress;
        float y = a.y() + (b.y() - a.y()) * progress + (float) Math.sin(raw * Math.PI) * path.arc;
        if (path.insertion) {
            travel = ease((raw - .14f) / .64f);
            y += TileGeometry.HEIGHT * a.scale() * 1.05f * insertionLift(raw);
        } else if (path.overHand) {
            float clearance = Math.max(1.34f, Math.max(a.y(), b.y()) + .20f);
            y = raw < .2f ? a.y() + (clearance - a.y()) * ease(raw / .2f)
                    : raw <= .8f ? clearance : clearance + (b.y() - clearance) * ease((raw - .8f) / .2f);
        }
        float yaw = a.yaw() + shortest(b.yaw() - a.yaw()) * progress;
        int face = raw < .45f && a.face() != b.face() ? a.face() : b.face();
        if (b.faceDownMeld()) face = 37;
        else if (b.key().startsWith("meld-") && b.face() == 37 && a.face() < 37) face = a.face();
        return b.pose(a.x() + (b.x() - a.x()) * travel, y, a.z() + (b.z() - a.z()) * travel,
                        yaw, a.pitch() + shortest(b.pitch() - a.pitch()) * progress, face)
                .scaled(a.scale() + (b.scale() - a.scale()) * progress)
                .rolled(a.roll() + shortest(b.roll() - a.roll()) * progress)
                .projected(TileViewTransform.blend(a.viewTransform(), b.viewTransform(), progress));
    }

    private static boolean openingHand(Tile tile) {
        return tile.key().startsWith("hand-") || tile.key().startsWith("world-hand-");
    }

    private List<Tile> opening(float time, UnaryOperator<Tile> viewTransform) {
        if (wall != null && wall.hole) return openingHole(time, viewTransform);
        List<Tile> frame = new ArrayList<>();
        // Include the extra opening tile even when it joins the dealer's standing hand.
        Set<Integer> remaining = new HashSet<>(wall.visibleSlots);
        Set<Integer> initialWall = new HashSet<>(remaining);
        for (var d : wall.deal) initialWall.add(d.slot());
        if (openingHasExtraDeal && wall.firstDraw >= 0 && wall.firstDraw < wall.wallSize) initialWall.add(wall.firstDraw);
        float rise = ease((time - .45f) / .95f);
        time -= wall.extraRollMillis() / 1000f;
        if (time < TableDice.SINGLE_DEAL_START) {
            for (int i = 0; i < wall.wallSize; i++)
                if (initialWall.contains(i)) frame.add(wall.openingTile(i, -.37f * (1 - rise)));
            return List.copyOf(frame);
        }
        int[] handIndex = new int[4];
        Set<Integer> moving = new HashSet<>();
        for (Tile original : target) {
            Tile tile = viewTransform.apply(original);
            if (openingHand(tile)) {
                int index = handIndex[tile.seat()]++;
                boolean drawn = tile.key().endsWith("-drawn");
                var deal = wall.deal.stream()
                        .filter(d -> d.seat() == tile.seat() && d.index() == index)
                        .findFirst().orElse(null);
                boolean extra = drawn || deal == null && index == 13;
                if (!extra && deal == null) {
                    frame.add(tile);
                    continue;
                }
                int slot = extra ? wall.firstDraw : deal.slot();
                if (slot < 0 || slot >= wall.wallSize) {
                    frame.add(tile);
                    continue;
                }
                float raw;
                if (extra) {
                    if (drawn && openingHasTsumo) raw = (time - TableDice.SINGLE_DEAL_START - 1.75f) / .120f;
                    else if (jumpDeal) raw = (time - TableDice.SINGLE_DEAL_START - 12 * .075f) / .3f; // Guobiao 庄家跳墩一次摸14张
                    else raw = (time - TableDice.SINGLE_DEAL_START - 1.40f) / .24f; // Smooth final 14th tile draw inside the opening hold
                } else {
                    raw = (time - TableDice.SINGLE_DEAL_START - deal.packet() * .075f) / .3f;
                }
                if (raw <= 0) continue;
                moving.add(slot);
                float t = drawn && openingHasTsumo ? Math.clamp(raw, 0, 1) : ease(raw);
                Tile origin = wall.openingTile(slot, 0);
                frame.add(
                        tile.pose(
                                        origin.x() + (tile.x() - origin.x()) * t,
                                        origin.y()
                                                + (tile.y() - origin.y()) * t
                                                + (drawn && openingHasTsumo
                                                        ? 0
                                                        : (float) Math.sin(t * Math.PI) * .16f),
                                        origin.z() + (tile.z() - origin.z()) * t,
                                        tile.yaw(),
                                        90 + shortest(tile.pitch() - 90) * t,
                                        t < .5f ? -1 : tile.face())
                                .rolled(tile.roll() * t)
                                .projected(TileViewTransform.blend(null, tile.viewTransform(), t)));
            } else if (!tile.key().startsWith("wall-") && !tile.key().startsWith("glassmap-"))
                frame.add(tile);
        }
        for (int i = 0; i < wall.wallSize; i++) {
            if (!initialWall.contains(i) || moving.contains(i)) continue;
            if (remaining.contains(i)) {
                final int slot = i;
                Tile settled = target.stream().filter(t -> t.key().equals("wall-" + slot)).findFirst().orElseThrow();
                frame.add(wall.rinshanSlot >= 0
                        ? Rinshan.opening(settled, wall.rinshanSlot, (time - Rinshan.START) / Rinshan.DURATION, wall)
                        : settled);
            } else frame.add(wall.openingTile(i, 0));
        }
        return List.copyOf(frame);
    }

    /** Washizu hole wall mode: no pre-laid four-sided wall, every deal tile leaves the center hole. */
    private List<Tile> openingHole(float time, UnaryOperator<Tile> viewTransform) {
        List<Tile> frame = new ArrayList<>();
        time -= wall.extraRollMillis() / 1000f;
        if (time < TableDice.SINGLE_DEAL_START) return List.copyOf(frame);
        int[] handIndex = new int[4];
        for (Tile original : target) {
            Tile tile = viewTransform.apply(original);
            if (openingHand(tile)) {
                int index = handIndex[tile.seat()]++;
                boolean drawn = tile.key().endsWith("-drawn");
                var deal = wall.deal.stream()
                        .filter(d -> d.seat() == tile.seat() && d.index() == index)
                        .findFirst().orElse(null);
                boolean extra = drawn || deal == null && index == 13;
                if (!extra && deal == null) {
                    frame.add(tile);
                    continue;
                }
                float raw;
                if (extra) {
                    if (drawn && openingHasTsumo) raw = (time - TableDice.SINGLE_DEAL_START - 1.75f) / .120f;
                    else if (jumpDeal) raw = (time - TableDice.SINGLE_DEAL_START - 12 * .075f) / .3f;
                    else raw = (time - TableDice.SINGLE_DEAL_START - 1.40f) / .24f;
                } else {
                    raw = (time - TableDice.SINGLE_DEAL_START - deal.packet() * .075f) / .3f;
                }
                if (raw <= 0) continue;
                float t = drawn && openingHasTsumo ? Math.clamp(raw, 0, 1) : ease(raw);
                Tile origin =
                        TableLayout.holeTile(
                                "hole-deal-" + tile.seat() + "-" + index,
                                tile.seat(),
                                -1,
                                0f);
                frame.add(
                        tile.pose(
                                        origin.x() + (tile.x() - origin.x()) * t,
                                        origin.y()
                                                + (tile.y() - origin.y()) * t
                                                + (drawn && openingHasTsumo
                                                        ? 0
                                                        : (float) Math.sin(t * Math.PI) * .16f),
                                        origin.z() + (tile.z() - origin.z()) * t,
                                        tile.yaw(),
                                        90 + shortest(tile.pitch() - 90) * t,
                                        t < .5f ? -1 : tile.face())
                                .rolled(tile.roll() * t)
                                .projected(TileViewTransform.blend(null, tile.viewTransform(), t)));
            } else if (tile.key().startsWith("wall-") && tile.face() >= 0) {
                if (time >= OPENING_DORA_START) {
                    var origin = Rinshan.holeOrigin("hole-wall-" + original.key(), original.seat(), -1);
                    frame.add(pose(new Path(origin, original, OPENING_DORA_START, DORA_PULL_TIME,
                            .18f, false, false, false), time, viewTransform));
                }
            } else if (!tile.key().startsWith("glassmap-")) {
                frame.add(tile);
            }
        }
        return List.copyOf(frame);
    }

    List<TableDice.Die> dice(long now) {
        return opening ? TableDice.sample(wall, elapsed(now)) : List.of();
    }

    private static float shortest(float angle) {
        return (angle % 360 + 540) % 360 - 180;
    }
}
