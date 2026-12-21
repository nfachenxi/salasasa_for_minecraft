package cn.satori.mahjong;

import java.util.*;

/** Waiting room and host permissions for one physical table. */
final class TableLobbyState {
    private boolean created;

    boolean created() { return created; }
    void restore(boolean saved) { created = saved; }
    boolean canTransferHost(UUID actor, UUID owner, UUID target, Collection<UUID> riders,
                            long expectedRevision, long currentRevision) {
        return expectedRevision == currentRevision && actor.equals(owner) && !actor.equals(target)
                && riders.contains(actor) && riders.contains(target);
    }
    boolean createLocal(UUID id, UUID host) {
        if (created || !id.equals(host)) return false;
        created = true;
        return true;
    }
    void clear() {
        created = false;
    }
}
