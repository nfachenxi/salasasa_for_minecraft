package cn.satori.mahjong;

import cn.salasasa.local.LocalRulesHost;
import cn.salasasa.local.RoundCheckpoint;
import cn.salasasa.platform.LobbyRules;
import cn.salasasa.platform.RuleCatalog;
import cn.satori.mahjong.protocol.TableOrientation;
import cn.satori.mahjong.protocol.VoiceCharacters;

import com.google.gson.*;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.AABB;

import java.util.*;

/** Server-thread owner of the physical seats and local match. */
public final class TableSession implements AutoCloseable {
    private static final Set<TableSession> RUNNING = new HashSet<>();
    private static final Set<String> PRESETS = RuleCatalog.presetIds();
    private final TableBlockEntity table;
    private final Set<UUID> ready = new HashSet<>();
    private final Map<UUID, String> voiceCharacters = new HashMap<>();
    private final Set<UUID> vacant = new HashSet<>();
    private final Set<ServerPlayer> departing = new HashSet<>();
    private boolean stopping;
    private boolean restoring;
    private String inspectedCheckpoint;
    private TableSnapshot.Inspection checkpointInspection;
    record Bot(UUID id, int kind) {
        String name() {
            return switch (kind) {
                case 0 -> "摸切罗伯特";
                case 2 -> "牌效罗伯特";
                case 3 -> "高性能罗伯特";
                default -> throw new IllegalStateException("Unknown bot");
            };
        }
    }
    private static final List<Integer> BOT_KINDS = List.of(0, 2, 3);
    private final Map<Integer, Bot> bots = new HashMap<>();
    private final Map<UUID, Integer> matchSeats = new HashMap<>();
    private final List<UUID> originalMatchSeats = new ArrayList<>(4);
    private Map<Integer, UUID> last = Map.of();
    private long rosterRevision;
    private String preset = "majsoul";
    private JsonObject options = new JsonObject();
    private UUID host;
    private final LinkedHashSet<UUID> arrival = new LinkedHashSet<>();
    final TableLobbyState lobby = new TableLobbyState();
    private LocalRulesHost engine;
    private int generation;
    private boolean launching;
    private final Map<UUID, Long> nearbyViewVersions = new HashMap<>();
    private JsonObject lastWorldView;
    private long worldViewVersion;
    private int sceneChairOffset;
    private List<Integer> physicalChairs = List.of();
    private final Map<UUID, RevealRequest> revealRequests = new HashMap<>();
    private record RevealRequest(String nonce, int chair, long until, int serial) {}
    private record Removal(int chair, UUID bot, long until) {}
    private final Map<UUID, Removal> removals = new HashMap<>();
    private final WashizuHealthGuard healthGuard = new WashizuHealthGuard();
    private final ServerAccess healthAccess = new ServerAccess();
    private final Map<UUID, BloodState> lastBlood = new HashMap<>();
    private final Map<UUID, Integer> seenBloodSequence = new HashMap<>();
    private boolean healthLinkedMatch, healthLethalBlood;
    private RoundCheckpoint persistedRound;
    private MinecraftServer healthServer;

    private record BloodState(int cc, int limit) {}
    private final List<JsonObject> deferredBloodFinish = new ArrayList<>();
    private boolean bloodExecutionCanceled;

    private static final class ServerAccess implements WashizuHealthGuard.Access {
        ServerPlayer player;

        @Override
        public float maxHealth() {
            return player.getMaxHealth();
        }

        @Override
        public float health() {
            return player.getHealth();
        }

        @Override
        public void setHealth(float health) {
            player.setHealth(health);
        }

        @Override
        public boolean eligible() {
            return player != null && WashizuHealthGuard.eligible(
                    true, player.isSpectator(), player.isCreative(), player.isAlive());
        }

        @Override
        public boolean alive() {
            return player != null && player.isAlive();
        }

        @Override
        public void execute() {
            if (!(player.level() instanceof ServerLevel level)) return;
            //? if >=1.21.2 {
            /*player.hurtServer(level, player.damageSources().genericKill(), Float.MAX_VALUE);
            *///?} else {
            player.hurt(player.damageSources().genericKill(), Float.MAX_VALUE);
            //?}
        }
    }

    static boolean healthLinkEnabled(String preset, JsonObject options) {
        return RuleCatalog.byPreset(preset)
                        .map(spec -> RuleCatalog.WASHIZU.equals(spec.subRule()))
                        .orElse(false)
                && LobbyRules.washizuBloodRules(LobbyRules.tableConfig(preset, options))
                && LobbyRules.washizuMcHealthLink(LobbyRules.tableConfig(preset, options));
    }

    static boolean lethalBloodEnabled(String preset, JsonObject options) {
        return RuleCatalog.byPreset(preset)
                        .map(spec -> RuleCatalog.WASHIZU.equals(spec.subRule()))
                        .orElse(false)
                && LobbyRules.washizuLethalBlood(LobbyRules.tableConfig(preset, options));
    }

    private void refreshHealthPolicy() {
        healthLinkedMatch = healthLinkEnabled(preset, options);
        healthLethalBlood = healthLinkedMatch && lethalBloodEnabled(preset, options);
        if (!healthLethalBlood) healthGuard.cancelExecutions();
        if (!healthLinkedMatch) {
            healthGuard.cancelExecutions();
            restoreAllHealth();
        }
    }

    private boolean linkHealth(ServerPlayer player) {
        if (!healthLinkedMatch || player == null || !matchSeats.containsKey(player.getUUID())) return false;
        if (player.level() instanceof ServerLevel level && level.getServer() != null) healthServer = level.getServer();
        healthAccess.player = player;
        UUID id = player.getUUID();
        if (!healthGuard.link(id, healthAccess)) return false;
        var blood = lastBlood.get(id);
        if (blood != null) applyHealthBlood(id, blood);
        return healthGuard.isActive(id);
    }

    private void applyHealthBlood(UUID id, BloodState blood) {
        healthGuard.applyBlood(id, healthAccess, blood.cc, blood.limit, false);
    }

    private void linkSeatedHealth() {
        if (!healthLinkedMatch) return;
        for (var player : seated().values()) linkHealth(player);
    }

    private ServerPlayer resolveHealthPlayer(UUID id) {
        var server = healthServer;
        if (server == null && table.getLevel() instanceof ServerLevel level) server = level.getServer();
        return server == null ? null : server.getPlayerList().getPlayer(id);
    }

    private void releaseHealth(UUID id, ServerPlayer known) {
        if (!healthGuard.isActive(id)) return;
        ServerPlayer player = known != null ? known : resolveHealthPlayer(id);
        if (player != null) {
            healthAccess.player = player;
            if (!healthGuard.restore(id, healthAccess)) healthGuard.forget(id);
        } else healthGuard.forget(id);
    }

    private void restoreAllHealth() {
        for (var id : healthGuard.ids()) releaseHealth(id, null);
        healthGuard.clear();
    }

    private void syncHealthGuards() {
        if (healthGuard.isEmpty()) return;
        if (!healthLinkedMatch || engine == null && !launching) {
            restoreAllHealth();
            return;
        }
        var seatedIds = new HashSet<UUID>();
        for (var player : seated().values()) seatedIds.add(player.getUUID());
        for (var id : healthGuard.ids())
            if (!seatedIds.contains(id) || !matchSeats.containsKey(id)) releaseHealth(id, null);
    }

    private void applyWashizuBlood(MinecraftServer server, JsonObject event) {
        if (!healthLinkedMatch || engine == null || !event.has("rows")
                || !event.get("rows").isJsonArray()) return;
        healthServer = server;
        var live = seated();
        var liveIds = new HashSet<UUID>();
        for (var player : live.values()) liveIds.add(player.getUUID());
        for (var raw : event.getAsJsonArray("rows")) {
            if (!raw.isJsonObject()) continue;
            var row = raw.getAsJsonObject();
            UUID id;
            try {
                id = UUID.fromString(row.get("id").getAsString());
            } catch (RuntimeException ignored) {
                continue;
            }
            int cc = row.has("blood_cc") && row.get("blood_cc").isJsonPrimitive()
                    ? row.get("blood_cc").getAsInt() : 0;
            int limit = row.has("blood_limit_cc") && row.get("blood_limit_cc").isJsonPrimitive()
                    ? row.get("blood_limit_cc").getAsInt() : 0;
            var blood = new BloodState(cc, limit);
            lastBlood.put(id, blood);
            if (!matchSeats.containsKey(id) || !liveIds.contains(id)) continue;
            var player = server.getPlayerList().getPlayer(id);
            if (player == null || !live.containsValue(player)) continue;
            if (!WashizuHealthGuard.eligible(
                    true, player.isSpectator(), player.isCreative(), player.isAlive())) {
                releaseHealth(id, player);
                continue;
            }
            if (!healthGuard.isActive(id)) linkHealth(player);
            else {
                healthAccess.player = player;
                applyHealthBlood(id, blood);
            }
        }
    }

    private void armBloodExecution(ServerPlayer player, JsonObject event, JsonObject packet) {
        if (!healthLethalBlood || bloodExecutionCanceled) return;
        if (!event.has("blood_viewer") || !event.get("blood_viewer").isJsonPrimitive()) return;
        if (!packet.has("show_result_info") || !packet.get("show_result_info").isJsonObject()) return;
        var result = packet.getAsJsonObject("show_result_info");
        if (!result.has("blood_event_type") || !result.get("blood_event_type").isJsonObject()) return;
        if (!result.has("blood_event_seq") || !result.get("blood_event_seq").isJsonPrimitive()) return;
        if (!result.has("blood_limit_cc") || !result.get("blood_limit_cc").isJsonPrimitive()) return;
        if (!result.has("blood_cc") || !result.get("blood_cc").isJsonObject()) return;
        String seat = event.get("blood_viewer").getAsString();
        var types = result.getAsJsonObject("blood_event_type");
        var totals = result.getAsJsonObject("blood_cc");
        if (!types.has(seat) || !types.get(seat).isJsonPrimitive() || !totals.has(seat)
                || !totals.get(seat).isJsonPrimitive()) return;
        if (!"limit".equals(types.get(seat).getAsString())) return;
        int seq;
        int total;
        int limit;
        try {
            seq = result.get("blood_event_seq").getAsInt();
            total = totals.get(seat).getAsInt();
            limit = result.get("blood_limit_cc").getAsInt();
        } catch (RuntimeException malformed) {
            return;
        }
        var id = player.getUUID();
        if (seq <= seenBloodSequence.getOrDefault(id, 0)) return;
        seenBloodSequence.put(id, seq);
        if (!healthGuard.isActive(id) && !linkHealth(player)) return;
        healthAccess.player = player;
        healthGuard.applyBlood(id, healthAccess, total, limit, true);
    }

    /** Server main-thread tick: clamp natural regeneration and prune invalid links. */
    void serverTick() {
        if (healthGuard.isEmpty() && deferredBloodFinish.isEmpty()) return;
        if (stopping || !healthLinkedMatch || engine == null && !launching) {
            healthGuard.cancelExecutions();
            restoreAllHealth();
            // Never flush a buffered natural finish while saving/stopping or after links are gone.
            deferredBloodFinish.clear();
            return;
        }
        if (!healthLethalBlood) healthGuard.cancelExecutions();
        if (!healthGuard.isEmpty()) {
            var byId = new HashMap<UUID, ServerPlayer>();
            for (var player : seated().values()) byId.put(player.getUUID(), player);
            for (var id : healthGuard.ids()) {
                var player = byId.get(id);
                if (player == null || !matchSeats.containsKey(id)
                        || !WashizuHealthGuard.eligible(true, player.isSpectator(), player.isCreative(), player.isAlive())) {
                    releaseHealth(id, player);
                    continue;
                }
                healthAccess.player = player;
                if (healthGuard.tick(id, healthAccess) && persistedRound != null) persist(persistedRound);
            }
        }
        if (!deferredBloodFinish.isEmpty() && !healthGuard.hasPendingExecution() && healthServer != null) {
            var events = List.copyOf(deferredBloodFinish);
            deferredBloodFinish.clear();
            for (var event : events) event(healthServer, event);
        }
    }

    private long nextRevealRequest;

    TableSession(TableBlockEntity table) {
        this.table = table;
    }

    Map<Integer, ServerPlayer> seated() {
        var found = new TreeMap<Integer, ServerPlayer>();
        if (table.getLevel() instanceof ServerLevel level) {
            for (var seat :
                    level.getEntitiesOfClass(
                            TableSeatEntity.class, new AABB(table.getBlockPos()).inflate(3))) {
                if (seat.center().equals(table.getBlockPos())
                        && seat.getFirstPassenger() instanceof ServerPlayer p)
                    found.put(seat.direction(), p);
            }
        }
        found.values().removeAll(departing);
        return found;
    }

    public Integer matchSeatOf(UUID id) {
        return engine != null ? matchSeats.get(id) : null;
    }

    public boolean hasBotAtChair(int chair) {
        return bots.containsKey(chair);
    }

    public boolean isOpenMatchSeat(int chair) {
        return engine != null && vacant.stream().anyMatch(id -> Objects.equals(matchSeats.get(id), chair))
                && !bots.containsKey(chair) && !seated().containsKey(chair);
    }

    private boolean pending() {
        return engine == null && !table.pendingMatchSnapshot().isEmpty();
    }

    private TableSnapshot.Inspection inspectCheckpoint() {
        String encoded = table.pendingMatchSnapshot();
        if (!encoded.equals(inspectedCheckpoint)) {
            checkpointInspection = TableSnapshot.inspect(encoded);
            inspectedCheckpoint = encoded;
        }
        return checkpointInspection;
    }

    private boolean discardInvalidCheckpoint(ServerPlayer actor) {
        var status = inspectCheckpoint().status();
        if (status == TableSnapshot.Status.RESTORABLE) return false;
        discardUnplayableSnapshot(actor, status.noticeKey);
        return true;
    }

    private void discardUnplayableSnapshot(ServerPlayer actor, String noticeKey) {
        if (!pending() && !restoring) return;
        clearNearbyWorldView();
        unload();
        table.clearMatch();
        resetWaitingRules();
        refresh();
        var riders = seated();
        var notice = Component.translatable(noticeKey);
        for (var rider : riders.values()) {
            rider.sendSystemMessage(notice);
            send(rider, "seat", state(rider), true);
        }
        if (actor != null && !riders.containsValue(actor)) actor.sendSystemMessage(notice);
    }

    private void resetWaitingRules() {
        preset = "majsoul";
        options = new JsonObject();
    }

    private TableSnapshot pendingSeat(ServerPlayer player, int chair) {
        var snapshot = inspectCheckpoint().snapshot();
        try {
            snapshot.requireSeat(player.getUUID(), chair);
            return snapshot;
        } catch (IllegalArgumentException invalid) {
            error(player, invalid.getMessage());
            return null;
        }
    }

    private void restore(TableSnapshot snapshot) {
        matchSeats.putAll(snapshot.matchSeats());
        originalMatchSeats.addAll(snapshot.originalMatchSeats());
        bots.putAll(snapshot.bots());
        for (var s : snapshot.round().seats()) if (s.bot() < 0 && s.name().isEmpty()) vacant.add(s.id());
        host = snapshot.host();
        preset = snapshot.round().preset();
        options = snapshot.options();
        physicalChairs = snapshot.physicalChairs();
        sceneChairOffset = snapshot.sceneChairOffset();
        lobby.restore(snapshot.lobbyCreated());
        retainChunk();
        restoring = true;
        persistedRound = snapshot.round();
        healthGuard.resetExecutions(snapshot.bloodExecutions());
        seenBloodSequence.clear();
        deferredBloodFinish.clear();
        bloodExecutionCanceled = false;
        refreshHealthPolicy();
        engine = createHost(((ServerLevel) table.getLevel()).getServer(), ++generation);
        engine.restore(snapshot.round());
        linkSeatedHealth();
    }

    public boolean allowsSeat(ServerPlayer p, int seat) {
        if (stopping) return false;
        if (pending() && !discardInvalidCheckpoint(p)) return pendingSeat(p, seat) != null;
        if (launching && !Objects.equals(matchSeats.get(p.getUUID()), seat)) return false;
        var occupant = seated().get(seat);
        if (engine == null && lobby.created() && occupant == null && !bots.containsKey(seat)
                && seated().size() + bots.size() >= RuleCatalog.seatCountForPreset(preset)) {
            error(p, "当前规则的座位已满");
            return false;
        }
        if (engine != null && !Objects.equals(matchSeats.get(p.getUUID()), seat)) {
            if (matchSeats.containsKey(p.getUUID())) {
                error(p, "请右键自己原来的座位");
                return false;
            }
            if (isOpenMatchSeat(seat)) return true;
            error(p, "此座位已为原玩家保留。");
            return false;
        }
        if (bots.containsKey(seat)) {
            error(p, "这个座位已有机器人");
            return false;
        }
        return true;
    }

    public boolean open(ServerPlayer p) {
        if (stopping || !(p.getVehicle() instanceof TableSeatEntity mount)
                || mount.getFirstPassenger() != p || !mount.center().equals(table.getBlockPos())
                || p.level().getBlockEntity(mount.center()) != table) return false;
        int chair = mount.direction();
        boolean starting = pending();
        if (starting && discardInvalidCheckpoint(p)) return false;
        TableSnapshot saved = starting ? pendingSeat(p, chair) : null;
        if (starting && saved == null) return false;

        boolean opened = false;
        try {
            if (saved != null) {
                try {
                    restore(saved);
                } catch (RuntimeException invalid) {
                    discardUnplayableSnapshot(p, TableSnapshot.Status.CORRUPT.noticeKey);
                    opened = true;
                    return true;
                }
            }
            if (engine != null && !Objects.equals(matchSeats.get(p.getUUID()), chair)) {
                if (matchSeats.containsKey(p.getUUID())) return false;
                UUID old = vacant.stream().filter(id -> Objects.equals(matchSeats.get(id), chair))
                        .findFirst().orElse(null);
                if (old == null) return false;
                replaceMatchSeat(old, p.getUUID(), chair);
                engine.humanTakeOver(old, p.getUUID(), SatoriMahjong.profileName(p));
            }
            refresh();
            send(p, "seat", state(p), true);
            if (engine != null) {
                linkHealth(p);
                engine.resume(p.getUUID());
            }
            opened = true;
            return true;
        } finally {
            if (starting && !opened) unload();
        }
    }

    void send(ServerPlayer p, String type, JsonElement body, boolean open) {
        var j = new JsonObject();
        j.addProperty("salasasa", type);
        j.add("body", body);
        SatoriMahjong.hostedState(
                p,
                new HostedPackets.State(
                        p.level().dimension(), table.getBlockPos(), open, j.toString()));
    }

    private JsonObject state(ServerPlayer player) {
        var j = new JsonObject();
        var seats = new JsonArray();
        var live = seated();
        for (int i = 0; i < 4; i++) {
            var p = live.get(i);
            var s = new JsonObject();
            if (p != null) {
                s.addProperty("uuid", p.getUUID().toString());
                s.addProperty("isHost", p.getUUID().equals(host));
                s.addProperty("name", SatoriMahjong.profileName(p));
                s.addProperty("ready", ready.contains(p.getUUID()));
                s.addProperty("voice_character", voiceCharacter(p.getUUID()));
                if (p == player) j.addProperty("myChair", i);
            } else if (bots.containsKey(i)) {
                var bot = bots.get(i);
                s.addProperty("uuid", bot.id().toString());
                s.addProperty("name", bot.name());
                s.addProperty("ready", true);
                s.addProperty("isHost", false);
                s.addProperty("bot", true);
                s.addProperty("voice_character", VoiceCharacters.DEFAULT);
                s.addProperty("botKind", bot.kind());
            }
            seats.add(s);
        }
        j.add("seats", seats);
        var players = new JsonArray();
        if (engine != null) {
            for (int i = 0; i < matchSeats.size(); i++) {
                var matchPlayer = new JsonObject();
                matchPlayer.addProperty("player_index", i);
                matchPlayer.addProperty("voice_character", voiceAtMatchSeat(i, live));
                players.add(matchPlayer);
            }
        }
        j.add("players", players);
        j.addProperty("roster_revision", rosterRevision);
        j.addProperty("preset", preset);
        j.add("options", LocalRoomSettings.visibleOptions(preset, options));
        j.addProperty("host", player.getUUID().equals(host));
        j.addProperty("manageMatchBots", player.getUUID().equals(host) || SatoriMahjong.isOperator(player));
        j.addProperty("ready", ready.contains(player.getUUID()));
        j.addProperty("hasLocalEngine", RuleCatalog.supportsLocalEngine(preset));
        j.addProperty("seatCount", RuleCatalog.seatCountForPreset(preset));
        j.addProperty("canStart", player.getUUID().equals(host) && canStart(live));
        var kinds = new JsonArray();
        BOT_KINDS.forEach(kinds::add);
        j.add("botKinds", kinds);
        j.addProperty("playing", engine != null || launching);
        j.addProperty("created", lobby.created());
        return j;
    }

    private String voiceCharacter(UUID player) {
        return voiceCharacters.getOrDefault(player, VoiceCharacters.DEFAULT);
    }

    private String voiceAtMatchSeat(int seat, Map<Integer, ServerPlayer> live) {
        if (seat < 0 || seat >= matchSeats.size()) return VoiceCharacters.DEFAULT;
        int chair = seat < physicalChairs.size() ? physicalChairs.get(seat)
                : Math.floorMod(sceneChairOffset - seat, 4);
        var occupant = live.get(chair);
        return occupant == null || !Objects.equals(matchSeats.get(occupant.getUUID()), chair)
                ? VoiceCharacters.DEFAULT : voiceCharacter(occupant.getUUID());
    }

    boolean isCompetitiveLocal() {
        return !options.has("local_mode") || !"casual".equals(options.get("local_mode").getAsString());
    }

    private boolean canRequestHandReveal() {
        return engine != null && isCompetitiveLocal() && !"riichi_washizu".equals(preset);
    }

    void broadcast() {
        updateLabel();
        syncBots();
        for (var p : seated().values()) send(p, "seat", state(p), false);
    }

    private void syncBots() {
        int packed = 0;
        for (var entry : bots.entrySet()) {
            int chair = entry.getKey();
            if (chair < 0 || chair > 3) continue;
            int tier = switch (entry.getValue().kind()) {
                case 3 -> 3;
                case 2 -> 2;
                default -> 1;
            };
            packed |= (tier << (chair * 4));
        }
        table.setBotSeats(packed);
    }

    boolean localPlaying() {
        return engine != null || launching || pending();
    }

    boolean requestHandReveal(ServerPlayer requester, int chair) {
        if (!canRequestHandReveal()) return false;
        if (requester.distanceToSqr(SatoriMahjong.blockCenter(table.getBlockPos())) > 64
                || !requester.level().mayInteract(requester, table.getBlockPos())) return false;
        var target = seated().get(chair);
        if (target == null || target == requester || lastWorldView == null) return false;
        if (requester.isPassenger() || table.chairAction(chair) != TableStatus.ASK) return true;
        long now = System.nanoTime();
        if (now < nextRevealRequest || revealRequests.containsKey(target.getUUID())) return true;
        nextRevealRequest = now + 2_000_000_000L;
        String nonce = UUID.randomUUID().toString();
        revealRequests.put(target.getUUID(), new RevealRequest(nonce, chair, now + 12_000_000_000L,
                lastWorldView.get("hand_serial").getAsInt()));
        var request = new JsonObject();
        request.addProperty("request_id", nonce);
        updateLabel();
        send(target, "handRevealPrompt", request, false);
        return true;
    }

    private void respondHandReveal(ServerPlayer actor, JsonObject message) {
        var request = revealRequests.get(actor.getUUID());
        if (engine == null || request == null || request.until <= System.nanoTime()
                || !request.nonce.equals(message.get("request_id").getAsString())
                || seated().get(request.chair) != actor) return;
        revealRequests.remove(actor.getUUID());
        updateLabel();
        var accepted = message.get("accept");
        if (accepted != null && accepted.isJsonPrimitive() && accepted.getAsJsonPrimitive().isBoolean()
                && accepted.getAsBoolean()) engine.revealHand(actor.getUUID(), request.serial);
    }

    void transferLocal(ServerPlayer actor, JsonObject request) {
        refresh();
        if (localPlaying()) {
            error(actor, "当前牌桌不能转让本地房主");
            return;
        }
        if (!request.has("uuid") || !request.has("roster_revision")) {
            error(actor, "请从当前座位列表选择接任的真人玩家");
            return;
        }
        UUID target;
        long expected;
        try {
            target = UUID.fromString(request.get("uuid").getAsString());
            expected = request.get("roster_revision").getAsBigDecimal().longValueExact();
        } catch (IllegalArgumentException | ArithmeticException | UnsupportedOperationException invalid) {
            error(actor, "座位信息无效，请重新选择");
            return;
        }
        if (!lobby.canTransferHost(actor.getUUID(), host, target, last.values(), expected, rosterRevision)) {
            error(actor, "座位或房主已变化，请从同桌的其他真人玩家中重新选择");
            return;
        }
        host = target;
        rosterRevision++;
        ready.clear();
        broadcast();
    }

    private void moveWaiting(ServerPlayer actor, JsonObject request) {
        if (!lobby.created() || engine != null
                || launching) {
            error(actor, "当前牌桌已锁定座位");
            return;
        }
        refresh();
        if (!request.has("roster_revision")
                || request.get("roster_revision").getAsLong() != rosterRevision) {
            error(actor, "座位已变化，请重新选择");
            return;
        }
        int source = request.get("source").getAsInt(), target = request.get("target").getAsInt();
        var live = seated();
        var occupant = live.get(source);
        var other = live.get(target);
        var sourceBot = bots.get(source);
        var targetBot = bots.get(target);
        if (target < 0
                || target >= 4
                || source == target
                || occupant == null && sourceBot == null
                || !actor.getUUID().equals(host) && (occupant != actor || other != null || targetBot != null)) {
            error(actor, "只能移到空位，交换在座玩家需要房主操作");
            return;
        }
        bots.remove(source);
        bots.remove(target);
        if (sourceBot != null) bots.put(target, sourceBot);
        if (targetBot != null) bots.put(source, targetBot);
        if (occupant != null) move(occupant, target);
        if (other != null) move(other, source);
        if (occupant == null && other == null) {
            rosterRevision++;
            ready.clear();
            broadcast();
        } else refresh();
    }

    private boolean canStart(Map<Integer, ServerPlayer> live) {
        return lobby.created() && engine == null && !launching
                && RuleCatalog.supportsLocalEngine(preset)
                && host != null && live.size() + bots.size() == RuleCatalog.seatCountForPreset(preset)
                && live.values().stream().allMatch(p -> p.getUUID().equals(host) || ready.contains(p.getUUID()));
    }

    private boolean currentRoster(ServerPlayer actor, JsonObject request) {
        if (request.has("roster_revision") && request.get("roster_revision").getAsLong() == rosterRevision)
            return true;
        error(actor, "座位已变化，请重新选择");
        return false;
    }

    private void editBot(ServerPlayer actor, JsonObject request, boolean add) {
        if (!lobby.created() || !actor.getUUID().equals(host) || engine != null
                || !currentRoster(actor, request)) return;
        int chair = request.get("chair").getAsInt();
        if (chair < 0 || chair > 3 || seated().containsKey(chair) || bots.containsKey(chair) == add) return;
        if (add) {
            int maxSeats = RuleCatalog.seatCountForPreset(preset);
            if (seated().size() + bots.size() >= maxSeats) {
                error(actor, "当前规则最多支持 " + maxSeats + " 个座位");
                return;
            }
            int kind = request.get("botKind").getAsInt();
            if (!BOT_KINDS.contains(kind)) return;
            bots.put(chair, new Bot(UUID.randomUUID(), kind));
        } else bots.remove(chair);
        ready.clear();
        rosterRevision++;
    }

    void move(ServerPlayer p, int chair) {
        if (p.getVehicle() instanceof TableSeatEntity mount
                && mount.center().equals(table.getBlockPos())
                && mount.direction() != chair) {
            mount.configure(table.getBlockPos(), chair);
        }
    }

    void error(ServerPlayer player, String message) {
        send(player, "error", new JsonPrimitive(message), false);
        player.sendSystemMessage(cn.salasasa.platform.PlatformText.notice(message), true);
    }

    private boolean shown(int index) {
        if (lastWorldView == null) return false;
        for (var value : lastWorldView.getAsJsonArray("players_info")) {
            var row = value.getAsJsonObject();
            if (row.get("player_index").getAsInt() == index && (row.has("hand_revealed")
                    || lastWorldView.has("hand_only"))) return true;
        }
        return false;
    }

    private void updateLabel() {
        String[] labels = {"", "", "", ""};
        int actions = TableStatus.ALL_LOCKED;
        int total = last.size() + bots.size();
        boolean created = lobby.created();
        int capacity = created ? RuleCatalog.seatCountForPreset(preset) : 4;
        String title = created ? TableStatus.local(preset, !isCompetitiveLocal(), engine != null, total)
                : total > 0 ? "等待入座\n" + total + "/4" : "";
        for (int chair = 0; chair < 4; chair++) {
            var id = last.get(chair);
            int action = TableStatus.LOCKED;
            if (id != null && canRequestHandReveal() && lastWorldView != null) {
                int index = physicalChairs.isEmpty() ? Math.floorMod(sceneChairOffset - chair, 4)
                        : physicalChairs.indexOf(chair);
                action = shown(index) ? TableStatus.SHOWN : revealRequests.containsKey(id)
                        ? TableStatus.PENDING : TableStatus.ASK;
            } else if (id == null && !launching) {
                if (bots.containsKey(chair)) {
                    action = TableStatus.REMOVE;
                } else if (total < capacity && (engine == null || isOpenMatchSeat(chair))) {
                    action = TableStatus.EMPTY;
                }
            }
            actions = TableStatus.put(actions, chair, action);
        }
        table.label(title);
        table.updateChairs(actions, labels);
    }

    public void refresh() {
        if (stopping) return;
        if (pending()) {
            discardInvalidCheckpoint(null);
            return;
        }
        departing.removeIf(p -> !(p.getVehicle() instanceof TableSeatEntity seat)
                || !seat.center().equals(table.getBlockPos()));
        removals.entrySet().removeIf(e -> e.getValue().until <= System.nanoTime());
        if (revealRequests.entrySet().removeIf(e -> e.getValue().until <= System.nanoTime())) updateLabel();
        syncHealthGuards();
        syncNearbyWorldView();
        var live = seated();
        var ids = new TreeMap<Integer, UUID>();
        live.forEach((seat, p) -> ids.put(seat, p.getUUID()));
        voiceCharacters.keySet().retainAll(ids.values());
        if (engine != null) syncBots();
        if (last.equals(ids) && (engine != null || ids.isEmpty() || (host != null && ids.containsValue(host)))) {
            if (engine == null
                    && !launching
                    && !table.gameId().isEmpty()) marker("");
            return;
        }
        if (launching && !ids.values().containsAll(last.values())) close();
        if (engine != null)
            for (UUID id : last.values()) if (!ids.containsValue(id)) engine.disconnect(id);
        for (UUID old : last.values()) if (!ids.containsValue(old)) {
            revealRequests.remove(old);
        }
        arrival.retainAll(ids.values());
        arrival.addAll(ids.values());
        last = ids;
        rosterRevision++;
        ready.clear();
        if (engine == null && !ids.containsValue(host)) host = arrival.stream().findFirst().orElse(null);
        if (ids.isEmpty()
                && engine == null
                && !launching) {
            lobby.clear();
            bots.clear();
            resetWaitingRules();
        }
        broadcast();
    }

    private void marker(String text) {
        table.link(text);
    }

    public static void request(ServerPlayer p, HostedPackets.Request packet) {
        if (!p.level().dimension().equals(packet.dimension()) || !p.level().hasChunkAt(packet.pos())
                || p.distanceToSqr(SatoriMahjong.blockCenter(packet.pos())) > 64
                || !(p.level().getBlockEntity(packet.pos()) instanceof TableBlockEntity table))
            return;
        try {
            var request = JsonParser.parseString(packet.json()).getAsJsonObject();
            switch (request.get("kind").getAsString()) {
                case "handRevealResponse" -> table.session.respondHandReveal(p, request);
                case "outsideChairAddBot" -> table.session.addOutsideChairBot(p, request);
                default -> {
                    if (p.getVehicle() instanceof TableSeatEntity seat
                            && seat.center().equals(packet.pos())) table.session.handle(p, request);
                }
            }
        } catch (Exception e) {
            p.sendSystemMessage(
                    Component.literal("牌桌操作失败：" + e.getClass().getSimpleName()), true);
        }
    }

    static boolean canSelectPreset(String preset) {
        return PRESETS.contains(preset) && RuleCatalog.isVisiblePreset(preset);
    }

    private void handle(ServerPlayer p, JsonObject j) throws Exception {
        var id = p.getUUID();
        var live = seated();
        String requestKind = j.get("kind").getAsString();
        if ("voiceCharacter".equals(requestKind)) {
            if (!live.containsValue(p)) return;
            String selected = VoiceCharacters.read(j.get("voice_character"));
            if (!selected.equals(voiceCharacter(id))) {
                voiceCharacters.put(id, selected);
                broadcast();
            }
            return;
        }
        if (launching) return;
        switch (requestKind) {
            case "transferSeatHost" -> {
                transferLocal(p, j);
                return;
            }
            case "moveWaitingSeat" -> {
                moveWaiting(p, j);
                return;
            }
            case "createLocalRoom" -> {
                if (!id.equals(host)) {
                    error(p, "房主已变化，只有当前房主能创建房间");
                    return;
                }
                if (lobby.created() || engine != null) {
                    error(p, "该牌桌已有房间");
                    return;
                }
                if (!j.has("preset") || !j.has("options") || !j.get("options").isJsonObject()) {
                    error(p, "请先选择规则并确认房间设置");
                    return;
                }
                String selected = j.get("preset").getAsString();
                if (!canSelectPreset(selected)) {
                    error(p, "请选择支持的规则预设");
                    return;
                }
                JsonObject selectedOptions;
                try {
                    selectedOptions = LocalRoomSettings.read(selected, j.getAsJsonObject("options"));
                } catch (IllegalArgumentException invalid) {
                    error(p, invalid.getMessage());
                    return;
                }
                if (live.size() + bots.size() > RuleCatalog.seatCountForPreset(selected)) {
                    error(p, "当前桌上的人数超过所选规则的座位数");
                    return;
                }
                if (!lobby.createLocal(id, host)) return;
                preset = selected;
                options = selectedOptions;
                rosterRevision++;
                ready.clear();
                broadcast();
                send(p, "localRoomConfigured", JsonNull.INSTANCE, false);
                return;
            }
            case "addLocalBot" -> editBot(p, j, true);
            case "removeLocalBot" -> editBot(p, j, false);
            case "setLocalBotSpeed" -> {
                if (!lobby.created() || !id.equals(host) || localPlaying()) {
                    error(p, "只有本地候场房间的房主能调整机器人速度");
                    return;
                }
                if (!currentRoster(p, j)) return;
                if (!j.has("bot_speed") || !j.get("bot_speed").isJsonPrimitive()
                        || !j.getAsJsonPrimitive("bot_speed").isString()) {
                    error(p, "机器人速度无效");
                    return;
                }
                try {
                    options.addProperty("bot_speed", LocalRoomSettings.botSpeed(j.get("bot_speed").getAsString()));
                } catch (IllegalArgumentException invalid) {
                    error(p, invalid.getMessage());
                    return;
                }
                broadcast();
                return;
            }
            case "startLocalRoom" -> {
                if (id.equals(host) && currentRoster(p, j) && canStart(live)) start(live);
            }
            case "configure" -> {
                if (!id.equals(host)
                        || engine != null
                        || !lobby.created()) {
                    error(p, "只能由当前房主修改本地候场房间设置");
                    return;
                }
                String selected = j.get("preset").getAsString();
                if (!canSelectPreset(selected)) {
                    error(p, "请选择支持的规则预设");
                    return;
                }
                JsonObject selectedOptions;
                try {
                    selectedOptions = LocalRoomSettings.read(selected, j.has("options") ? j.getAsJsonObject("options") : new JsonObject());
                } catch (IllegalArgumentException invalid) {
                    error(p, invalid.getMessage());
                    return;
                }
                if (live.size() + bots.size() > RuleCatalog.seatCountForPreset(selected)) {
                    error(p, "当前桌上的人数超过所选规则的座位数");
                    return;
                }
                options = selectedOptions;
                preset = selected;
                rosterRevision++;
                ready.clear();
                broadcast();
                send(p, "localRoomConfigured", JsonNull.INSTANCE, false);
                return;
            }
            case "ready" -> {
                if (!lobby.created() || engine != null)
                    return;
                if (j.has("roster_revision")
                        && j.get("roster_revision").getAsLong() != rosterRevision) {
                    error(p, "座位已变化，请重新准备");
                    return;
                }
                if (id.equals(host)) {
                    // Older clients used the ready button to ask the host to start.
                    if (canStart(live)) start(live);
                } else if (!ready.add(id)) ready.remove(id);
            }
            case "action" -> {
                if (engine != null && matchSeats.containsKey(id))
                    engine.action(id, j.getAsJsonObject("packet"));
                return;
            }
            case "kickLocalBot" -> {
                Integer chair = requestedMatchChair(j);
                if (engine != null && chair != null && (id.equals(host) || SatoriMahjong.isOperator(p))) kickBotAtChair(p, chair);
                return;
            }
            case "addLocalMatchBot" -> {
                Integer chair = requestedMatchChair(j);
                int kind = j.has("botKind") ? j.get("botKind").getAsInt() : -1;
                if (engine != null && chair != null && BOT_KINDS.contains(kind)) addBotAtChair(chair, kind);
                return;
            }
            default -> {
                return;
            }
        }
        broadcast();
    }

    private LocalRulesHost createHost(MinecraftServer server, int epoch) {
        return new LocalRulesHost(e -> server.execute(() -> {
            if (generation == epoch && !stopping) event(server, e);
        }), round -> server.execute(() -> {
            if (generation == epoch && !stopping) persist(round);
        }));
    }

    private void persist(RoundCheckpoint round) {
        if (round == null) {
            persistedRound = null;
            table.clearMatch();
            return;
        }
        // An ownership change may be queued behind this boundary. The rules mailbox
        // republishes the boundary with the updated owners once it processes that change.
        for (var s : round.seats()) {
            Integer chair = matchSeats.get(s.id());
            if (chair == null || !Objects.equals(bots.get(chair), s.bot() < 0 ? null : new Bot(s.id(), s.bot())))
                return;
        }
        if (stopping) {
            // A final seating callback may still be queued on the server thread.
            var order = new JsonArray();
            round.seats().forEach(s -> order.add(s.id().toString()));
            alignPhysicalSeats(order);
        }
        table.checkpoint(new TableSnapshot(round, host, matchSeats, originalMatchSeats, bots,
                physicalChairs, sceneChairOffset, lobby.created(), options, healthGuard.executedIds()));
        persistedRound = round;
        restoring = false;
        inspectedCheckpoint = null;
        checkpointInspection = null;
    }

    private void start(Map<Integer, ServerPlayer> live) throws Exception {
        if (!canStart(live)) return;
        var names = new LinkedHashMap<UUID, String>();
        var botKinds = new HashMap<UUID, Integer>();
        for (int chair = 3; chair >= 0; chair--) {
            var p = live.get(chair);
            if (p != null) {
                names.put(p.getUUID(), SatoriMahjong.profileName(p));
                matchSeats.put(p.getUUID(), chair);
            } else {
                var bot = bots.get(chair);
                if (bot == null) continue;
                names.put(bot.id(), bot.name());
                matchSeats.put(bot.id(), chair);
                botKinds.put(bot.id(), bot.kind());
            }
        }
        var server = ((ServerLevel) table.getLevel()).getServer();
        var epoch = ++generation;
        launching = true;
        broadcast();
        retainChunk();
        String selected = preset;
        // Riichi assigns original indices before the provisional dealer rolls.
        if (RuleCatalog.requirePreset(selected).roomRule().equals("riichi"))
            originalMatchSeats.addAll(names.keySet());
        refreshHealthPolicy();
        restoreAllHealth();
        healthGuard.resetExecutions(Set.of());
        persistedRound = null;
        lastBlood.clear();
        seenBloodSequence.clear();
        deferredBloodFinish.clear();
        bloodExecutionCanceled = false;
        for (var player : live.values()) linkHealth(player);
        JsonObject config = LobbyRules.tableConfig(preset, options);
        config.add("game_round", config.remove("gameround"));
        config.remove("stepTimerValue");
        config.remove("roundTimerValue");
        config.addProperty("step_timer", 0);
        config.addProperty("round_timer", 0);
        Thread.ofVirtual()
                .name("Salasasa table startup")
                .start(
                        () -> {
                            LocalRulesHost prepared = null;
                            try {
                                prepared = createHost(server, epoch);
                                var worker = prepared;
                                if (!server.isRunning()) {
                                    worker.close();
                                    return;
                                }
                                server.execute(
                                        () -> {
                                            if (epoch != generation) {
                                                worker.close();
                                                return;
                                            }
                                            launching = false;
                                            engine = worker;
                                            try {
                                                worker.start(selected, names, botKinds, config);
                                            } catch (RuntimeException error) {
                                                startupFailed(error);
                                            }
                                        });
                            } catch (Exception e) {
                                if (prepared != null) prepared.close();
                                if (server.isRunning())
                                    server.execute(
                                            () -> {
                                                if (generation == epoch) startupFailed(e);
                                            });
                            }
                        });
    }

    private void startupFailed(Exception error) {
        var reason = new JsonObject();
        reason.addProperty("event", "failed");
        reason.addProperty("message", "本地规则服务启动失败：" + error.getMessage());
        for (var p : seated().values()) send(p, "notice", reason, false);
        close();
        refresh();
    }

    void retainChunk() {
        if (!(table.getLevel() instanceof ServerLevel level)) return;
        var p = table.getBlockPos();
        var chunk = new net.minecraft.world.level.ChunkPos(p.getX() >> 4, p.getZ() >> 4);
        boolean first = RUNNING.stream().noneMatch(other -> other.sameChunk(level, chunk));
        RUNNING.add(this);
        if (first) SatoriMahjong.keepChunkLoaded(level, p, true);
    }

    private boolean sameChunk(ServerLevel level, net.minecraft.world.level.ChunkPos chunk) {
        var p = table.getBlockPos();
        return table.getLevel() == level
                && chunk.equals(new net.minecraft.world.level.ChunkPos(p.getX() >> 4, p.getZ() >> 4));
    }

    void releaseChunk() {
        if (!RUNNING.remove(this) || !(table.getLevel() instanceof ServerLevel level)) return;
        var p = table.getBlockPos();
        var chunk = new net.minecraft.world.level.ChunkPos(p.getX() >> 4, p.getZ() >> 4);
        if (RUNNING.stream().noneMatch(other -> other.sameChunk(level, chunk)))
            SatoriMahjong.keepChunkLoaded(level, p, false);
    }

    /**
     * Keep MC chair + relative wind index constant for every view. Ordinary wind rotations need no
     * movement; on GB seat swaps, preserve as many of the occupied chairs as possible.
     */
    private void alignPhysicalSeats(JsonArray order) {
        if (order.size() != matchSeats.size()) return;
        var players = order.asList().stream().map(x -> UUID.fromString(x.getAsString())).toList();
        if (!new HashSet<>(players).equals(matchSeats.keySet())) return;
        if (originalMatchSeats.isEmpty()) originalMatchSeats.addAll(players);
        if (players.size() == 3) {
            physicalChairs = players.stream().map(matchSeats::get).toList();
            syncBots();
            return;
        }
        int[] votes = new int[4];
        for (int index = 0; index < 4; index++)
            votes[(matchSeats.get(players.get(index)) + index) % 4]++;
        int offset = 0;
        for (int i = 1; i < 4; i++) if (votes[i] > votes[offset]) offset = i;
        sceneChairOffset = offset;
        var live = seated();
        var nextBots = new HashMap<Integer, Bot>();
        for (int index = 0; index < 4; index++) {
            var id = players.get(index);
            int chair = Math.floorMod(offset - index, 4);
            int old = matchSeats.put(id, chair);
            if (bots.containsKey(old)) nextBots.put(chair, bots.get(old));
            if (old == chair) continue;
            var player = live.get(old);
            if (player != null
                    && player.getUUID().equals(id)
                    && player.getVehicle() instanceof TableSeatEntity mount) {
                mount.configure(table.getBlockPos(), chair);
            }
        }
        bots.clear();
        bots.putAll(nextBots);
        refresh();
        syncBots();
    }

    private void syncNearbyWorldView() {
        if (lastWorldView == null || engine == null
                || !(table.getLevel() instanceof ServerLevel level)) return;
        var seatedPlayers = new HashSet<>(seated().values());
        var center = SatoriMahjong.blockCenter(table.getBlockPos());
        boolean containsReveal = lastWorldView.getAsJsonArray("players_info").asList().stream()
                .anyMatch(row -> row.getAsJsonObject().has("hand_revealed"));
        for (ServerPlayer player : level.players()) {
            if (seatedPlayers.contains(player) && !containsReveal) {
                if (nearbyViewVersions.remove(player.getUUID()) != null)
                    send(player, "worldViewClear", JsonNull.INSTANCE, false);
                continue;
            }
            if (player.distanceToSqr(center) > 64.0 * 64.0) {
                if (nearbyViewVersions.remove(player.getUUID()) != null) {
                    send(player, "worldViewClear", JsonNull.INSTANCE, false);
                }
                continue;
            }
            Long seen = nearbyViewVersions.get(player.getUUID());
            if (seen == null || seen != worldViewVersion) {
                nearbyViewVersions.put(player.getUUID(), worldViewVersion);
                send(player, "worldView", lastWorldView, false);
            }
        }
    }

    private void clearNearbyWorldView() {
        lastWorldView = null;
        if (nearbyViewVersions.isEmpty() || !(table.getLevel() instanceof ServerLevel level)) {
            nearbyViewVersions.clear();
            return;
        }
        for (UUID id : List.copyOf(nearbyViewVersions.keySet())) {
            var player = level.getServer().getPlayerList().getPlayer(id);
            if (player != null) send(player, "worldViewClear", JsonNull.INSTANCE, false);
        }
        nearbyViewVersions.clear();
    }

    private void event(MinecraftServer server, JsonObject e) {
        switch (e.get("event").getAsString()) {
            case "seating" -> alignPhysicalSeats(e.getAsJsonArray("players"));
            case "started" -> {
                marker("salasasa:local");
                broadcast();
            }
            case "worldView" -> {
                lastWorldView = e.getAsJsonObject("packet");
                lastWorldView.addProperty("chair_offset", sceneChairOffset);
                addPhysicalChairs(lastWorldView);
                revealRequests.entrySet().removeIf(entry -> entry.getValue().serial != lastWorldView.get("hand_serial").getAsInt());
                updateLabel();
                worldViewVersion++;
                syncNearbyWorldView();
                // Only clients already nearby see the opening cue. Late joins get the settled wall.
                lastWorldView.remove("opening_deal");
            }
            case "worldHover" -> {
                var packet = e.getAsJsonObject("packet");
                var seatedPlayers = seated().values();
                for (UUID observer : nearbyViewVersions.keySet()) {
                    var player = server.getPlayerList().getPlayer(observer);
                    if (player != null && !seatedPlayers.contains(player)) send(player, "worldHover", packet, false);
                }
            }
            case "worldCall" -> {
                if (lastWorldView == null) break;
                var call = e.getAsJsonObject("packet");
                int actor = call.get("actor").getAsInt();
                if (!physicalChairs.isEmpty() && actor >= physicalChairs.size()) break;
                if (!physicalChairs.isEmpty()) call.addProperty("actor", TableOrientation.cloudSeat(physicalChairs.get(actor)));
                call.addProperty("chair_offset", sceneChairOffset);
                broadcastWorldCall(call);
            }
            case "packet" -> {
                UUID id = UUID.fromString(e.get("player").getAsString());
                var p = server.getPlayerList().getPlayer(id);
                var live = seated();
                if (p != null && live.containsValue(p)) {
                    var packet = e.getAsJsonObject("packet");
                    if (packet.has("game_info")) {
                        var snapshot = packet.getAsJsonObject("game_info");
                        addPhysicalChairs(snapshot);
                        if (snapshot.has("blood_event_seq"))
                            seenBloodSequence.merge(id, snapshot.get("blood_event_seq").getAsInt(), Math::max);
                        if (snapshot.has("players_info")) {
                            for (var entry : snapshot.getAsJsonArray("players_info")) {
                                var player = entry.getAsJsonObject();
                                int index = player.get("player_index").getAsInt();
                                player.addProperty("voice_character", voiceAtMatchSeat(index, live));
                            }
                        }
                    }
                    if (packet.has("game_end_info")) {
                        var end = packet.getAsJsonObject("game_end_info");
                        if (end.has("natural_finish") && end.get("natural_finish").getAsBoolean()
                                && healthGuard.hasPendingExecution()) {
                            deferredBloodFinish.add(e);
                            break;
                        }
                        healthLinkedMatch = false;
                        restoreAllHealth();
                    }
                    send(p, "game", packet, false);
                    armBloodExecution(p, e, packet);
                }
            }
            case "washizuBlood" -> applyWashizuBlood(server, e);
            case "washizuBloodCancel" -> {
                bloodExecutionCanceled = true;
                healthGuard.cancelExecutions();
                deferredBloodFinish.clear();
            }
            case "connection" -> {
                var message = Component.literal(e.get("message").getAsString());
                for (var p : seated().values()) p.sendSystemMessage(message);
            }
            case "ended", "failed" -> {
                if (e.has("natural_finish") && e.get("natural_finish").getAsBoolean()
                        && healthGuard.hasPendingExecution()) {
                    deferredBloodFinish.add(e);
                    break;
                }
                if (restoring && "failed".equals(e.get("event").getAsString())) {
                    discardUnplayableSnapshot(null, TableSnapshot.Status.CORRUPT.noticeKey);
                    return;
                }
                for (var p : seated().values()) send(p, "notice", e, false);
                close();
                refresh();
            }
            case "rejected" -> {
                if (e.has("player")) {
                    var p =
                            server.getPlayerList()
                                    .getPlayer(UUID.fromString(e.get("player").getAsString()));
                    if (p != null) send(p, "notice", e, false);
                }
            }
        }
    }

    private void addPhysicalChairs(JsonObject snapshot) {
        if (physicalChairs.isEmpty()) return;
        var chairs = new JsonArray();
        physicalChairs.forEach(chairs::add);
        snapshot.add("physical_chairs", chairs);
    }

    private void broadcastWorldCall(JsonObject call) {
        if (!(table.getLevel() instanceof ServerLevel level)) return;
        var seatedPlayers = new HashSet<>(seated().values());
        var center = SatoriMahjong.blockCenter(table.getBlockPos());
        for (ServerPlayer player : level.players())
            if (!seatedPlayers.contains(player) && player.distanceToSqr(center) <= 16.0 * 16.0)
                send(player, "worldCall", call, false);
    }

    /** Outside-table right-click on a bot chair only removes its occupant. */
    public static boolean tryToggleChairBot(TableBlockEntity table, ServerPlayer player, int chair) {
        if (table.session.canEditOutsideChair(player, chair) && table.session.bots.containsKey(chair)) {
            var session = table.session;
            if (session.engine != null) {
                UUID id = player.getUUID(), bot = session.bots.get(chair).id();
                var previous = session.removals.remove(id);
                long now = System.nanoTime();
                if (!player.isShiftKeyDown() || previous == null || previous.until <= now
                        || previous.chair != chair || !bot.equals(previous.bot)) {
                    session.removals.put(id, new Removal(chair, bot, now + 3_000_000_000L));
                    player.sendSystemMessage(Component.translatable("salasasa.chair.confirm_remove"), true);
                    return true;
                }
            }
            session.kickBotAtChair(null, chair);
            return true;
        }
        return false;
    }

    private boolean canEditOutsideChair(ServerPlayer p, int chair) {
        if (p == null || p.isPassenger() || p.level() != table.getLevel() || chair < 0 || chair >= 4
                || launching || pending() || stopping) return false;
        var center = table.getBlockPos();
        var chairPos = TableSeating.chair(center, chair);
        return p.distanceToSqr(SatoriMahjong.blockCenter(chairPos)) <= 36 && p.level().mayInteract(p, center)
                && p.level().mayInteract(p, chairPos) && TableBlock.complete(p.level(), center)
                && p.level().getBlockState(chairPos).getBlock() instanceof ChairBlock;
    }

    boolean openChairBotMenu(ServerPlayer p, int chair) {
        if (!canEditOutsideChair(p, chair) || bots.containsKey(chair) || seated().containsKey(chair)
                || engine != null && !isOpenMatchSeat(chair)) return false;
        var body = new JsonObject();
        body.addProperty("chair", chair);
        body.addProperty("revision", rosterRevision);
        send(p, "outsideChairBotMenu", body, true);
        return true;
    }

    private void addOutsideChairBot(ServerPlayer p, JsonObject request) {
        int chair = request.get("chair").getAsInt();
        int kind = request.get("botKind").getAsInt();
        if (!canEditOutsideChair(p, chair) || !BOT_KINDS.contains(kind) || !currentRoster(p, request)
                || seated().containsKey(chair) || bots.containsKey(chair)) return;
        if (engine != null) {
            addBotAtChair(chair, kind);
            return;
        }
        if (lobby.created() && seated().size() + bots.size() >= RuleCatalog.seatCountForPreset(preset)) return;
        bots.put(chair, new Bot(UUID.randomUUID(), kind));
        ready.clear();
        rosterRevision++;
        broadcast();
    }

    private void kickBotAtChair(ServerPlayer actor, int chair) {
        var removed = bots.remove(chair);
        if (removed == null) return;
        rosterRevision++;
        if (engine != null) {
            vacant.add(removed.id());
            engine.kickBot(removed.id());
        }
        syncBots();
        broadcast();
        if (actor != null) {
            actor.sendSystemMessage(
                    Component.literal("已移除机器人 " + removed.name() + "，右键空座即可落座接管"), true);
        }
    }

    private Integer requestedMatchChair(JsonObject request) {
        int index = request.has("seat_original_index") ? request.get("seat_original_index").getAsInt() : -1;
        return index >= 0 && index < originalMatchSeats.size() ? matchSeats.get(originalMatchSeats.get(index)) : null;
    }

    private void replaceMatchSeat(UUID oldId, UUID newId, int chair) {
        releaseHealth(oldId, null);
        var blood = lastBlood.remove(oldId);
        if (blood != null) lastBlood.put(newId, blood);
        var sequence = seenBloodSequence.remove(oldId);
        if (sequence != null) seenBloodSequence.put(newId, sequence);
        vacant.remove(oldId);
        matchSeats.remove(oldId);
        matchSeats.put(newId, chair);
        int index = originalMatchSeats.indexOf(oldId);
        if (index >= 0) originalMatchSeats.set(index, newId);
    }

    private void addBotAtChair(int chair, int kind) {
        if (!isOpenMatchSeat(chair)) return;
        UUID oldId = matchSeats.entrySet().stream().filter(e -> e.getValue() == chair)
                .map(Map.Entry::getKey).findFirst().orElse(null);
        if (oldId == null) return;
        var added = new Bot(UUID.randomUUID(), kind);
        replaceMatchSeat(oldId, added.id(), chair);
        bots.put(chair, added);
        rosterRevision++;
        engine.addBotAtSeat(oldId, added.id(), added.name(), added.kind());
        syncBots();
        broadcast();
    }

    public static void logout(ServerPlayer player) {
        // Both loaders can report logout before vanilla detaches the passenger.
        if (player.getVehicle() instanceof TableSeatEntity seat
                && player.level().getBlockEntity(seat.center()) instanceof TableBlockEntity table) {
            table.session.releaseHealth(player.getUUID(), player);
            table.session.departing.add(player);
            table.session.refresh();
        }
        for (var session : List.copyOf(RUNNING)) {
            if (session.table.getLevel() == player.level() && session.last.containsValue(player.getUUID())) {
                session.releaseHealth(player.getUUID(), player);
                session.departing.add(player);
                session.refresh();
            }
        }
    }

    public static void prepareForSave(MinecraftServer server) {
        // A stalled rules mailbox must not add two seconds for every table on the server.
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(2);
        for (var session : List.copyOf(RUNNING)) {
            if (!(session.table.getLevel() instanceof ServerLevel level) || level.getServer() != server) continue;
            session.stopping = true;
            session.generation++;
            if (session.engine != null) session.persist(session.engine.prepareForSave(deadline));
            session.restoreAllHealth();
        }
    }

    public static void stop(MinecraftServer server) {
        for (var session : List.copyOf(RUNNING)) {
            if (!(session.table.getLevel() instanceof ServerLevel level) || level.getServer() != server) continue;
            RUNNING.remove(session);
            session.unload();
        }
    }

    /** Chunk unload and server shutdown release runtime resources only. */
    void unload() {
        restoreAllHealth();
        generation++;
        launching = false;
        restoring = false;
        healthLinkedMatch = false;
        healthLethalBlood = false;
        persistedRound = null;
        healthGuard.resetExecutions(Set.of());
        healthServer = null;
        lastBlood.clear();
        seenBloodSequence.clear();
        healthGuard.clear();
        deferredBloodFinish.clear();
        bloodExecutionCanceled = false;
        healthAccess.player = null;
        inspectedCheckpoint = null;
        checkpointInspection = null;
        var old = engine;
        engine = null;
        if (old != null) old.close();
        releaseChunk();
        nearbyViewVersions.clear();
        lastWorldView = null;
        removals.clear();
        revealRequests.clear();
        nextRevealRequest = 0;
        lobby.clear();
        ready.clear();
        bots.clear();
        vacant.clear();
        departing.clear();
        matchSeats.clear();
        originalMatchSeats.clear();
        sceneChairOffset = 0;
        physicalChairs = List.of();
        last = Map.of();
        arrival.clear();
        host = null;
    }

    /** Explicit destruction or normal match completion invalidates the saved match too. */
    @Override
    public void close() {
        clearNearbyWorldView();
        unload();
        table.clearMatch();
    }
}
