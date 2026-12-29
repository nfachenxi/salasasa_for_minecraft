package cn.salasasa.local;

import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;

/** Event queue that advances a {@link LocalHostClock} while the test waits for the next event. */
final class LocalHostInbox {
    private final ArrayDeque<JsonObject> items = new ArrayDeque<>();
    private final LocalHostClock clock;

    LocalHostInbox(LocalHostClock clock) {
        this.clock = clock;
    }

    void add(JsonObject event) {
        items.add(event);
    }

    JsonObject poll(long timeout, TimeUnit unit) throws Exception {
        long limit = clock.now + unit.toNanos(timeout);
        while (items.isEmpty()) {
            if (!clock.stepTo(limit)) return null;
        }
        return items.pollFirst();
    }
}
