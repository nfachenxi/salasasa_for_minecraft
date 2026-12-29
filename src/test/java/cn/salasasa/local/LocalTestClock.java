package cn.salasasa.local;

import static java.util.concurrent.TimeUnit.*;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.PriorityQueue;
import java.util.concurrent.*;

class LocalTestClock extends ScheduledThreadPoolExecutor {
    long now = HOURS.toNanos(2);
    long serial;
    final PriorityQueue<Alarm> queued = new PriorityQueue<>();

    LocalTestClock() { super(1); }

    private final class Alarm extends FutureTask<Void> implements ScheduledFuture<Void> {
        final long at;
        final long sequence = serial++;

        Alarm(Runnable run, long at) { super(run, null); this.at = at; }
        public long getDelay(TimeUnit unit) { return unit.convert(at - now, NANOSECONDS); }
        public int compareTo(Delayed other) {
            var alarm = (Alarm) other;
            int order = Long.compare(at, alarm.at);
            return order == 0 ? Long.compare(sequence, alarm.sequence) : order;
        }
    }

    @Override public ScheduledFuture<?> schedule(Runnable run, long delay, TimeUnit unit) {
        var alarm = new Alarm(run, now + unit.toNanos(delay));
        queued.add(alarm);
        return alarm;
    }

    void advance(long target) throws Exception {
        assertTrue(target >= now);
        while (!queued.isEmpty() && queued.peek().at <= target) {
            var alarm = queued.remove();
            if (alarm.isCancelled()) continue;
            now = alarm.at;
            alarm.run();
            if (!alarm.isCancelled()) alarm.get();
        }
        now = target;
    }
    /** Run at most one queued alarm within the virtual limit, letting the caller observe its events. */
    boolean stepTo(long virtualLimit) throws Exception {
        while (!queued.isEmpty()) {
            Alarm alarm = queued.peek();
            if (alarm.at > virtualLimit) break;
            queued.poll();
            if (alarm.isCancelled()) continue;
            now = Math.max(now, alarm.at);
            alarm.run();
            if (!alarm.isCancelled()) alarm.get();
            return true;
        }
        now = virtualLimit;
        return false;
    }

    void until(java.util.function.BooleanSupplier predicate, long maximumDelay) throws Exception {
        long limit = now + maximumDelay;
        while (!predicate.getAsBoolean()) {
            if (queued.isEmpty() || queued.peek().at > limit)
                throw new AssertionError("Condition not observed within " + NANOSECONDS.toMillis(maximumDelay) + " virtual ms");
            advance(queued.peek().at);
        }
    }
}
