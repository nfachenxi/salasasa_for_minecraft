package cn.salasasa.local;

import static cn.salasasa.local.Wire.obj;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** One serial mailbox per table. Rule evaluation never occupies a Minecraft tick thread. */
public final class LocalRulesHost implements AutoCloseable {
    private final ScheduledThreadPoolExecutor executor;
    private final Consumer<JsonObject> receiver;
    private final LongSupplier nanoTime;
    private final boolean realClock;
    private LocalMatch match;
    private volatile RoundCheckpoint latest;
    private final Consumer<RoundCheckpoint> checkpoints;

    private LocalRulesHost(Consumer<JsonObject> receiver) {
        this(receiver, ignored -> {});
    }

    public LocalRulesHost(Consumer<JsonObject> receiver, Consumer<RoundCheckpoint> checkpoints) {
        this(receiver, checkpoints, productionExecutor(), System::nanoTime, true);
    }

    /** Test seam: inject a deterministic scheduler and clock without changing production behavior. */
    LocalRulesHost(
            Consumer<JsonObject> receiver,
            ScheduledThreadPoolExecutor executor,
            LongSupplier nanoTime,
            boolean realClock) {
        this(receiver, ignored -> {}, executor, nanoTime, realClock);
    }

    private LocalRulesHost(
            Consumer<JsonObject> receiver,
            Consumer<RoundCheckpoint> checkpoints,
            ScheduledThreadPoolExecutor executor,
            LongSupplier nanoTime,
            boolean realClock) {
        this.receiver = Objects.requireNonNull(receiver);
        this.checkpoints = Objects.requireNonNull(checkpoints);
        this.executor = Objects.requireNonNull(executor);
        this.nanoTime = Objects.requireNonNull(nanoTime);
        this.realClock = realClock;
    }

    private static ScheduledThreadPoolExecutor productionExecutor() {
        var executor =
                new ScheduledThreadPoolExecutor(
                        1, Thread.ofPlatform().daemon().name("Salasasa local rules").factory());
        executor.setRemoveOnCancelPolicy(true);
        executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        return executor;
    }

    public static LocalRulesHost open(Consumer<JsonObject> events) throws IOException {
        return new LocalRulesHost(events);
    }

    public static LocalRulesHost openHints(Consumer<JsonObject> events) throws IOException {
        return new LocalRulesHost(events);
    }

    private void run(UUID user, Runnable task) {
        executor.execute(
                () -> {
                    try {
                        task.run();
                    } catch (IllegalArgumentException
                            | ClassCastException
                            | UnsupportedOperationException ex) {
                        receiver.accept(
                                user == null
                                        ? obj("event", "failed", "message", ex.getMessage())
                                        : obj(
                                                "event",
                                                "rejected",
                                                "player",
                                                user,
                                                "message",
                                                ex.getMessage()));
                    } catch (RuntimeException ex) {
                        receiver.accept(obj("event", "failed", "message", ex.toString()));
                    }
                });
    }

    public void start(
            String preset, Map<UUID, String> players, Map<UUID, Integer> bots, JsonObject options) {
        if (players.size() != cn.salasasa.platform.RuleCatalog.seatCountForPreset(preset))
            throw new IllegalArgumentException("玩家人数与规则不匹配");
        var seats = new LinkedHashMap<>(players);
        var kinds = Map.copyOf(bots);
        var config = options == null ? new JsonObject() : options.deepCopy();
        run(
                null,
                () -> {
                    if (match != null) throw new IllegalStateException("One match per host");
                    match = new LocalMatch(executor, receiver, preset, seats, kinds, config, nanoTime, realClock);
                    startMatch();
                });
    }

    private void startMatch() {
        match.checkpoints = checkpoint -> {
            latest = checkpoint;
            checkpoints.accept(checkpoint);
        };
        match.start();
    }

    public void restore(RoundCheckpoint checkpoint) {
        latest = checkpoint;
        run(null, () -> {
            if (match != null) throw new IllegalStateException("One match per host");
            match = LocalMatch.restore(executor, receiver, checkpoint, nanoTime, realClock);
            startMatch();
        });
    }

    /** Drain already submitted actions before world save, even if server callbacks are still queued. */
    public RoundCheckpoint prepareForSave() {
        return prepareForSave(nanoTime.getAsLong() + TimeUnit.SECONDS.toNanos(2));
    }

    public RoundCheckpoint prepareForSave(long deadline) {
        try {
            return executor.submit(() -> {
                if (match != null) match.suspendForSave();
                return latest;
            }).get(Math.max(0L, deadline - nanoTime.getAsLong()), TimeUnit.NANOSECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException | RejectedExecutionException ignored) {
            // A stalled mailbox must not prevent the world from saving the last complete boundary.
        }
        return latest;
    }

    public void hints(JsonObject request) {
        var copy = request.deepCopy();
        run(
                null,
                () -> {
                    JsonObject response = obj("event", "hints", "request", copy.get("request"));
                    try {
                        response.add("waits", LocalScoring.hints(copy));
                    } catch (RuntimeException ex) {
                        response.addProperty("error", ex.toString());
                    }
                    receiver.accept(response);
                });
    }

    public void action(UUID p, JsonObject packet) {
        var copy = packet.deepCopy();
        run(p, () -> match.action(p, copy));
    }

    public void revealHand(UUID owner, int serial) {
        run(owner, () -> {
            if (match != null && match.serial == serial) match.revealHand(owner);
        });
    }

    public void resume(UUID p) {
        run(p, () -> match.connection(p, true));
    }

    public void disconnect(UUID p) {
        run(p, () -> match.connection(p, false));
    }

    public void kickBot(UUID botId) {
        run(null, () -> { if (match != null) match.kickBot(botId); });
    }

    public void addBotAtSeat(UUID oldId, UUID botId, String botName, int botKind) {
        run(null, () -> { if (match != null) match.addBotAtSeat(oldId, botId, botName, botKind); });
    }

    public void vacateSeat(UUID humanId, UUID replacementId) {
        run(null, () -> { if (match != null) match.vacateSeat(humanId, replacementId); });
    }

    public void humanTakeOver(UUID oldId, UUID humanId, String humanName) {
        run(humanId, () -> { if (match != null) match.humanTakeOver(oldId, humanId, humanName); });
    }

    public void close() {
        executor.shutdownNow();
    }
}
