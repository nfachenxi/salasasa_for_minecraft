package cn.satori.mahjong;

import java.util.*;

/**
 * Server-thread state machine linking Washizu blood loss to a real player's health.
 * All Minecraft side effects go through {@link Access}; no server entity is touched here.
 */
final class WashizuHealthGuard {
    static final int EXECUTION_TICKS = 30;

    interface Access {
        float maxHealth();

        float health();

        void setHealth(float health);

        boolean eligible();

        boolean alive();

        /** Apply an actual lethal damage source. Called at most once per guarded player. */
        void execute();
    }

    record State(UUID id, float originalHealth, float maxHealth, float externalDelta,
                 float target, float expectedHealth) {}

    private static final class Entry {
        final float originalHealth;
        final float maxHealth;
        float externalDelta;
        float target;
        float expectedHealth;
        int executionTicks;

        Entry(float originalHealth, float maxHealth) {
            this.originalHealth = originalHealth;
            this.maxHealth = maxHealth;
            this.target = originalHealth;
            this.expectedHealth = originalHealth;
        }
    }

    private final Map<UUID, Entry> active = new LinkedHashMap<>();
    private final Set<UUID> executed = new HashSet<>();

    /** Only real survival/adventure players with positive health are linked. */
    static boolean eligible(boolean realPlayer, boolean spectator, boolean creative, boolean alive) {
        return realPlayer && !spectator && !creative && alive;
    }

    /**
     * Blood target in half-heart units. Non-lethal blood loss floors at 1.0f; lethal blood loss
     * returns 0.0f only at or above the limit. A non-positive limit disables scaling safely.
     */
    static float target(float maxHealth, int bloodCc, int bloodLimitCc, boolean lethal) {
        if (!Float.isFinite(maxHealth) || maxHealth <= 0f) return 0f;
        if (bloodLimitCc <= 0) return maxHealth;
        int cc = Math.max(0, bloodCc);
        if (lethal && cc >= bloodLimitCc) return 0f;
        float ratio = (float) cc / (float) bloodLimitCc;
        float value = Math.max(1f, maxHealth * (1f - ratio));
        return Math.min(maxHealth, value);
    }

    private static float effective(float rawTarget, Entry entry) {
        if (rawTarget <= 0f) return 0f;
        float base = Math.min(rawTarget, entry.originalHealth);
        float value = Math.max(Math.min(1f, entry.expectedHealth), base + entry.externalDelta);
        return Math.max(0f, Math.min(entry.maxHealth, value));
    }

    boolean link(UUID id, Access access) {
        if (id == null || access == null || active.containsKey(id) || executed.contains(id)) return false;
        if (!access.eligible() || !access.alive()) return false;
        float max = access.maxHealth();
        if (!Float.isFinite(max) || max <= 0f) return false;
        float current = access.health();
        if (!Float.isFinite(current) || current <= 0f) return false;
        // A loaded/reseated player's current health already includes real damage.
        active.put(id, new Entry(Math.min(current, max), max));
        return true;
    }

    void applyBlood(UUID id, Access access, int bloodCc, int bloodLimitCc, boolean lethal) {
        var entry = active.get(id);
        if (entry == null || access == null) return;
        if (!access.eligible()) {
            restore(id, access);
            return;
        }
        if (!access.alive()) {
            active.remove(id);
            return;
        }
        float health = access.health();
        if (!Float.isFinite(health) || health <= 0f) {
            active.remove(id);
            return;
        }
        if (health < entry.expectedHealth) {
            entry.externalDelta += health - entry.expectedHealth;
            entry.expectedHealth = health;
        }
        boolean atLimit = bloodLimitCc > 0 && bloodCc >= bloodLimitCc;
        if (!atLimit) entry.executionTicks = 0;
        else if (lethal && entry.executionTicks == 0) entry.executionTicks = EXECUTION_TICKS;
        float raw = target(entry.maxHealth, bloodCc, bloodLimitCc, false);
        entry.target = raw;
        float desired = effective(raw, entry);
        entry.expectedHealth = desired;
        access.setHealth(desired);
    }

    /** Suppress natural regeneration and record external damage without healing it back. */
    boolean tick(UUID id, Access access) {
        var entry = active.get(id);
        if (entry == null || access == null) return false;
        if (!access.eligible()) {
            restore(id, access);
            return false;
        }
        if (!access.alive()) {
            active.remove(id);
            return false;
        }
        float health = access.health();
        if (!Float.isFinite(health) || health <= 0f) {
            active.remove(id);
            return false;
        }
        if (entry.executionTicks > 0 && --entry.executionTicks == 0) {
            active.remove(id);
            if (!executed.add(id)) return false;
            access.execute();
            return true;
        }
        if (health < entry.expectedHealth) {
            entry.externalDelta += health - entry.expectedHealth;
            entry.expectedHealth = health;
            return false;
        }
        float desired = effective(entry.target, entry);
        float ceiling = Math.min(entry.expectedHealth, desired);
        if (health > ceiling) {
            access.setHealth(ceiling);
            entry.expectedHealth = ceiling;
        }
        return false;
    }

    boolean hasPendingExecution() {
        return active.values().stream().anyMatch(entry -> entry.executionTicks > 0);
    }

    void cancelExecutions() {
        for (var entry : active.values()) entry.executionTicks = 0;
    }

    boolean restore(UUID id, Access access) {
        var entry = active.remove(id);
        if (entry == null) return false;
        if (access == null || !access.alive()) return false;
        float current = access.health();
        if (Float.isFinite(current) && current < entry.expectedHealth) {
            entry.externalDelta += current - entry.expectedHealth;
            entry.expectedHealth = current;
        }
        access.setHealth(Math.clamp(entry.originalHealth + entry.externalDelta,
                Math.min(1f, entry.expectedHealth), entry.maxHealth));
        return true;
    }

    void forget(UUID id) {
        active.remove(id);
    }

    boolean isActive(UUID id) {
        return active.containsKey(id);
    }

    int size() {
        return active.size();
    }

    boolean isEmpty() {
        return active.isEmpty();
    }

    List<UUID> ids() {
        return List.copyOf(active.keySet());
    }

    State state(UUID id) {
        var entry = active.get(id);
        if (entry == null) return null;
        return new State(id, entry.originalHealth, entry.maxHealth, entry.externalDelta,
                entry.target, entry.expectedHealth);
    }

    Set<UUID> executedIds() {
        return Set.copyOf(executed);
    }

    void resetExecutions(Set<UUID> ids) {
        executed.clear();
        executed.addAll(ids);
    }

    void clear() {
        active.clear();
    }

}
