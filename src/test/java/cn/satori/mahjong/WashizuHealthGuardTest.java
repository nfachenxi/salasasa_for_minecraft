package cn.satori.mahjong;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WashizuHealthGuardTest {
    private static final UUID PLAYER = new UUID(0x57, 1);

    private static final class FakeAccess implements WashizuHealthGuard.Access {
        float max = 20f;
        float health = 20f;
        boolean eligible = true;
        boolean alive = true;
        int executions;
        final List<Float> writes = new ArrayList<>();

        @Override
        public float maxHealth() {
            return max;
        }

        @Override
        public float health() {
            return health;
        }

        @Override
        public void setHealth(float value) {
            health = value;
            writes.add(value);
        }

        @Override
        public boolean eligible() {
            return eligible;
        }

        @Override
        public boolean alive() {
            return alive;
        }

        @Override
        public void execute() {
            executions++;
            health = 0f;
            alive = false;
        }
    }

    @Test
    void targetMathCoversMinMaxLethalAndAbnormalInputs() {
        assertEquals(20f, WashizuHealthGuard.target(20f, 0, 2000, false), 0.0001f);
        assertEquals(10f, WashizuHealthGuard.target(20f, 1000, 2000, false), 0.0001f);
        assertEquals(1f, WashizuHealthGuard.target(20f, 2000, 2000, false), 0.0001f);
        assertEquals(0f, WashizuHealthGuard.target(20f, 2000, 2000, true), 0.0001f);
        assertEquals(1f, WashizuHealthGuard.target(20f, 5000, 2000, false), 0.0001f);
        // Negative blood and invalid limits never create extra damage.
        assertEquals(20f, WashizuHealthGuard.target(20f, -100, 2000, false), 0.0001f);
        assertEquals(20f, WashizuHealthGuard.target(20f, 1000, 0, false), 0.0001f);
        assertEquals(20f, WashizuHealthGuard.target(20f, 3000, -1, true), 0.0001f);
        // 0 / negative / NaN max health is rejected as a dead configuration.
        assertEquals(0f, WashizuHealthGuard.target(0f, 500, 2000, false), 0.0001f);
        assertEquals(0f, WashizuHealthGuard.target(-20f, 500, 2000, false), 0.0001f);
        assertEquals(0f, WashizuHealthGuard.target(Float.NaN, 500, 2000, false), 0.0001f);
    }

    @Test
    void linkSkipsSpectatorsCreativeBotsDeadAndInvalidHealth() {
        assertTrue(WashizuHealthGuard.eligible(true, false, false, true));
        assertFalse(WashizuHealthGuard.eligible(false, false, false, true), "bot");
        assertFalse(WashizuHealthGuard.eligible(true, true, false, true), "spectator");
        assertFalse(WashizuHealthGuard.eligible(true, false, true, true), "creative");
        assertFalse(WashizuHealthGuard.eligible(true, false, false, false), "dead");

        var guard = new WashizuHealthGuard();
        var fake = new FakeAccess();
        fake.eligible = false;
        assertFalse(guard.link(PLAYER, fake));
        fake.eligible = true;
        fake.alive = false;
        assertFalse(guard.link(PLAYER, fake));
        fake.alive = true;
        fake.max = 0f;
        assertFalse(guard.link(PLAYER, fake));
        fake.max = -4f;
        assertFalse(guard.link(PLAYER, fake));
        fake.max = 20f;
        assertFalse(guard.link(null, fake));
        assertTrue(guard.isEmpty());
        assertTrue(guard.link(PLAYER, fake));
        assertFalse(guard.link(PLAYER, fake), "duplicate links are ignored");
        assertEquals(1, guard.size());
    }

    @Test
    void restoredSessionAnchorsToCurrentHealthAndPreservesNewDamage() {
        var guard = new WashizuHealthGuard();
        var hurt = new FakeAccess();
        hurt.health = 4f;
        assertTrue(guard.link(PLAYER, hurt));
        assertEquals(4f, guard.state(PLAYER).originalHealth(), 0.0001f);
        guard.applyBlood(PLAYER, hurt, 1000, 2000, false);
        assertEquals(4f, hurt.health, 0.0001f);
        hurt.health = 2.5f;
        assertTrue(guard.restore(PLAYER, hurt));
        assertEquals(2.5f, hurt.health, 0.0001f);
    }

    @Test
    void bloodLossSyncsTargetAndRetainsExternalDamageWithoutHealing() {
        var guard = new WashizuHealthGuard();
        var fake = new FakeAccess();
        assertTrue(guard.link(PLAYER, fake));
        guard.applyBlood(PLAYER, fake, 1000, 2000, false);
        assertEquals(10f, fake.health, 0.0001f);
        assertEquals(10f, guard.state(PLAYER).target(), 0.0001f);

        // External real damage drops health below target; ticking records it without healing.
        fake.health = 6f;
        guard.tick(PLAYER, fake);
        assertEquals(6f, fake.health, 0.0001f);
        assertEquals(-4f, guard.state(PLAYER).externalDelta(), 0.0001f);
        guard.tick(PLAYER, fake);
        assertEquals(6f, fake.health, 0.0001f);
        assertEquals(-4f, guard.state(PLAYER).externalDelta(), 0.0001f, "damage must not double count");

        // Food / saturation / potion regeneration is clamped back to the current ceiling.
        fake.health = 8f;
        guard.tick(PLAYER, fake);
        assertEquals(6f, fake.health, 0.0001f);

        // Leaving restores original health plus the preserved external net damage.
        assertTrue(guard.restore(PLAYER, fake));
        assertEquals(16f, fake.health, 0.0001f);
        assertTrue(guard.isEmpty());
    }

    @Test
    void naturalRegenerationAboveTargetIsClampedEvenWithoutExternalDamage() {
        var guard = new WashizuHealthGuard();
        var fake = new FakeAccess();
        assertTrue(guard.link(PLAYER, fake));
        guard.applyBlood(PLAYER, fake, 1500, 2000, false);
        assertEquals(5f, fake.health, 0.0001f);
        fake.health = 9f;
        guard.tick(PLAYER, fake);
        assertEquals(5f, fake.health, 0.0001f);
        fake.health = 12f;
        guard.tick(PLAYER, fake);
        assertEquals(5f, fake.health, 0.0001f);
    }

    @Test
    void nonLethalFloorHoldsAtHalfHeartAndLethalSwitchExecutesOnce() {
        var guard = new WashizuHealthGuard();
        var safe = new FakeAccess();
        assertTrue(guard.link(PLAYER, safe));
        guard.applyBlood(PLAYER, safe, 2000, 2000, false);
        assertEquals(1f, safe.health, 0.0001f);
        assertEquals(0, safe.executions);
        assertTrue(guard.isActive(PLAYER));
        guard.applyBlood(PLAYER, safe, 2500, 2000, false);
        assertEquals(1f, safe.health, 0.0001f);
        assertTrue(guard.restore(PLAYER, safe));
        assertEquals(20f, safe.health, 0.0001f);

        var lethal = new FakeAccess();
        assertTrue(guard.link(PLAYER, lethal));
        guard.applyBlood(PLAYER, lethal, 1999, 2000, true);
        assertEquals(0, lethal.executions);
        assertTrue(lethal.alive);
        guard.applyBlood(PLAYER, lethal, 2000, 2000, true);
        assertTrue(guard.hasPendingExecution());
        assertEquals(1f, lethal.health);
        for (int tick = 0; tick < 29; tick++) assertFalse(guard.tick(PLAYER, lethal));
        assertEquals(0, lethal.executions);
        guard.applyBlood(PLAYER, lethal, 2150, 2000, true);
        assertTrue(guard.tick(PLAYER, lethal));
        assertEquals(1, lethal.executions);
        assertFalse(lethal.alive);
        assertFalse(guard.isActive(PLAYER));
        guard.applyBlood(PLAYER, lethal, 2000, 2000, true);
        guard.tick(PLAYER, lethal);
        assertEquals(1, lethal.executions, "execution happens exactly once");
        assertFalse(guard.restore(PLAYER, lethal), "executed players are not revived by cleanup");
        var respawned = new FakeAccess();
        assertFalse(guard.link(PLAYER, respawned), "reseating does not repeat execution");
        var restored = new WashizuHealthGuard();
        restored.resetExecutions(guard.executedIds());
        assertFalse(restored.link(PLAYER, respawned), "restoring the execution ledger prevents a second kill");
        assertEquals(0, respawned.executions);
    }

    @Test
    void stoppingOrReleasingTheSeatCancelsLethalExecutionAndSnapshotsDoNotArmIt() {
        var guard = new WashizuHealthGuard();
        var player = new FakeAccess();
        assertTrue(guard.link(PLAYER, player));
        guard.applyBlood(PLAYER, player, 2000, 0, true);
        assertFalse(guard.hasPendingExecution());
        guard.applyBlood(PLAYER, player, 2000, 2000, true);
        for (int tick = 0; tick < 15; tick++) assertFalse(guard.tick(PLAYER, player));
        guard.cancelExecutions();
        assertFalse(guard.hasPendingExecution());
        for (int tick = 0; tick < 30; tick++) assertFalse(guard.tick(PLAYER, player));
        guard.applyBlood(PLAYER, player, 2000, 2000, true);
        assertTrue(guard.restore(PLAYER, player));
        assertEquals(20f, player.health);
        assertTrue(guard.link(PLAYER, player));
        guard.applyBlood(PLAYER, player, 2000, 2000, false);
        assertEquals(1f, player.health);
        for (int tick = 0; tick < 30; tick++) assertFalse(guard.tick(PLAYER, player));
        assertFalse(guard.hasPendingExecution());
        assertEquals(0, player.executions);
    }

    @Test
    void restoreCapturesExternalDamageTakenSinceLastTick() {
        var guard = new WashizuHealthGuard();
        var fake = new FakeAccess();
        assertTrue(guard.link(PLAYER, fake));
        guard.applyBlood(PLAYER, fake, 1000, 2000, false);
        fake.health = 7f;
        assertTrue(guard.restore(PLAYER, fake));
        assertEquals(17f, fake.health, 0.0001f, "restore observes un-ticked external net damage");
        assertFalse(guard.isActive(PLAYER));
    }

    @Test
    void restoreClampsFloorAndSkipsDeadPlayers() {
        var guard = new WashizuHealthGuard();
        var fake = new FakeAccess();
        fake.max = 20f;
        fake.health = 2f;
        assertTrue(guard.link(PLAYER, fake));
        fake.health = 0.5f;
        guard.tick(PLAYER, fake);
        assertTrue(guard.restore(PLAYER, fake));
        assertEquals(0.5f, fake.health, 0.0001f);

        var other = new UUID(0x57, 2);
        var dead = new FakeAccess();
        assertTrue(guard.link(other, dead));
        dead.health = 6f;
        guard.applyBlood(other, dead, 1000, 2000, false);
        dead.alive = false;
        dead.health = 0f;
        guard.tick(other, dead);
        assertFalse(guard.isActive(other), "externally dead players are unlinked without resurrection");
    }

    @Test
    void spectatorOrCreativeSwitchRestoresAndUnlinksOnBloodOrTick() {
        var guard = new WashizuHealthGuard();
        var fake = new FakeAccess();
        assertTrue(guard.link(PLAYER, fake));
        guard.applyBlood(PLAYER, fake, 1000, 2000, false);
        fake.eligible = false; // switched to spectator or creative mid-match
        guard.tick(PLAYER, fake);
        assertFalse(guard.isActive(PLAYER));
        assertEquals(20f, fake.health, 0.0001f);
    }

    @Test
    void abnormalBloodInputsKeepPlayersSafeAndCancelStopsEveryPendingExecution() {
        var guard = new WashizuHealthGuard();
        var first = new FakeAccess();
        assertTrue(guard.link(PLAYER, first));
        guard.applyBlood(PLAYER, first, 0, 2000, true);
        assertEquals(20f, first.health, 0.0001f);
        assertFalse(guard.hasPendingExecution());
        guard.applyBlood(PLAYER, first, -50, 2000, true);
        assertEquals(20f, first.health, 0.0001f);
        guard.applyBlood(PLAYER, first, 5000, 0, true);
        assertEquals(20f, first.health, 0.0001f);
        assertFalse(guard.hasPendingExecution());
        guard.applyBlood(PLAYER, first, 5000, -100, true);
        assertEquals(20f, first.health, 0.0001f);
        assertFalse(guard.hasPendingExecution());

        // Re-applying the same full-bag event must not push the execution timer back.
        guard.applyBlood(PLAYER, first, 2000, 2000, true);
        for (int tick = 0; tick < 29; tick++) assertFalse(guard.tick(PLAYER, first));
        guard.applyBlood(PLAYER, first, 2000, 2000, true);
        assertTrue(guard.tick(PLAYER, first));
        assertEquals(1, first.executions);

        var second = new UUID(0x57, 3);
        var other = new FakeAccess();
        assertTrue(guard.link(second, other));
        guard.applyBlood(second, other, 2200, 2000, true);
        for (int tick = 0; tick < 10; tick++) assertFalse(guard.tick(second, other));
        guard.cancelExecutions();
        assertFalse(guard.hasPendingExecution());
        for (int tick = 0; tick < 30; tick++) assertFalse(guard.tick(second, other));
        assertEquals(0, other.executions);
        assertTrue(guard.restore(second, other));
        assertEquals(20f, other.health, 0.0001f);

        // clear() drops live links but preserves the execution ledger so cleanup never revives kills.
        guard.clear();
        assertTrue(guard.isEmpty());
        var respawned = new FakeAccess();
        assertFalse(guard.link(PLAYER, respawned), "clear must retain executed ids");
        assertEquals(0, respawned.executions);
    }

    @Test
    void tableSessionPolicyHonoursSwitchesAndNonWashizuPresets() {
        var defaults = new JsonObject();
        assertTrue(TableSession.healthLinkEnabled("riichi_washizu", defaults));
        assertFalse(TableSession.lethalBloodEnabled("riichi_washizu", defaults));

        var off = new JsonObject();
        off.addProperty("washizu_mc_health_link", false);
        assertFalse(TableSession.healthLinkEnabled("riichi_washizu", off));
        var bloodOff = new JsonObject();
        bloodOff.addProperty("washizu_blood_rules", false);
        bloodOff.addProperty("washizu_mc_health_link", true);
        assertFalse(TableSession.healthLinkEnabled("riichi_washizu", bloodOff));
        var lethal = new JsonObject();
        lethal.addProperty("washizu_lethal_blood", true);
        assertTrue(TableSession.lethalBloodEnabled("riichi_washizu", lethal));

        var malformed = new JsonObject();
        malformed.addProperty("washizu_mc_health_link", "yes");
        malformed.addProperty("washizu_lethal_blood", 1);
        assertTrue(TableSession.healthLinkEnabled("riichi_washizu", malformed));
        assertFalse(TableSession.lethalBloodEnabled("riichi_washizu", malformed));

        assertFalse(TableSession.healthLinkEnabled("majsoul", defaults));
        assertFalse(TableSession.lethalBloodEnabled("majsoul", lethal));
    }
}
