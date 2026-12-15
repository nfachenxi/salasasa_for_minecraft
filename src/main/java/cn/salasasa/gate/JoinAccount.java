package cn.salasasa.gate;

import com.google.gson.JsonObject;
import java.util.Set;
import java.util.UUID;

/** Account state for the official server only. Never grants access on behalf of a server. */
public record JoinAccount(String qq, String permission, UUID linked, String name, int remaining, boolean allowed) {
    public enum Step { QQ, REGISTRATION, CONFIRM, CHANGE, LIMIT, RECHECK, BANNED, RESTRICTED }

    public static boolean official(String address) {
        return address != null && (address.equalsIgnoreCase("mc.salasasa.cn")
                || address.equalsIgnoreCase("mc.salasasa.cn:25565"));
    }

    public static boolean validPrompt(String state, String code) {
        return "BIND".equals(state) ? code.matches("[A-F0-9]{12}")
                : code.isEmpty() && Set.of("NOT_REGISTERED", "QQ_REQUIRED", "BANNED",
                        "PLATFORM_RESTRICTED", "REVOKED", "UNAVAILABLE").contains(state);
    }

    public static JoinAccount from(JsonObject data) {
        var linked = data.get("java_uuid");
        var id = linked.isJsonNull() ? null : UUID.fromString(linked.getAsString());
        var qq = data.get("qq").isJsonNull() ? "" : data.get("qq").getAsString();
        String name = id == null ? "" : data.get("game_name").getAsString();
        String permission = data.get("permission").getAsString();
        int left = data.get("changes_left").getAsInt();
        if (!Set.of("allowed", "missing", "banned").contains(permission) || left < 0 || left > 3
                || !data.getAsJsonPrimitive("can_join").isBoolean()) throw new IllegalArgumentException();
        return new JoinAccount(qq, permission, id, name, left, data.get("can_join").getAsBoolean());
    }

    public Step step(UUID current) {
        if (permission.equals("banned")) return Step.BANNED;
        if (qq.isEmpty()) return Step.QQ;
        if (!permission.equals("allowed")) return Step.REGISTRATION;
        if (current.equals(linked)) return allowed ? Step.RECHECK : Step.RESTRICTED;
        if (linked == null) return Step.CONFIRM;
        return remaining == 0 ? Step.LIMIT : Step.CHANGE;
    }
}
