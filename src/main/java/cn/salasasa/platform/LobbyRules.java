package cn.salasasa.platform;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

/** Platform-standard four-seat room presets. No client-side scoring decisions. */
public final class LobbyRules {
    private static final Set<String> TIERS = Set.of("beginner", "intermediate", "advanced", "mcrpl");
    private static final Set<String> LENGTHS = Set.of("dongfeng", "banzhuang", "sanfeng", "quanzhuang");
    private static final JsonObject CATALOG = loadRiichiOptions();

    private LobbyRules() {}

    private static JsonObject loadRiichiOptions() {
        try (InputStream stream =
                LobbyRules.class.getResourceAsStream("/data/salasasa/platform/riichi.json")) {
            if (stream == null) throw new IllegalStateException("缺少立直规则目录");
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
                    .getAsJsonObject();
        } catch (IOException e) {
            throw new IllegalStateException("读取立直规则目录失败", e);
        }
    }

    public static JsonArray riichiOptions() {
        return CATALOG.getAsJsonArray("options").deepCopy();
    }

    public static boolean supported(JsonObject room) {
        return RuleCatalog.supportsOnlineRoom(room);
    }

    private static String string(JsonObject o, String key) {
        JsonElement element = o.get(key);
        return element == null || element.isJsonNull() ? "" : element.getAsString();
    }

    static void checkGuobiaoQueue(String tier, String length) {
        if (!TIERS.contains(tier) || !LENGTHS.contains(length))
            throw new IllegalArgumentException("未知国标场次");
    }

    private static JsonObject common(String type, String name) {
        JsonObject j = SalasasaProtocol.message(type);
        j.addProperty("roomname", name);
        j.addProperty("password", "");
        j.addProperty("random_seed", 0);
        j.addProperty("tourist_limit", false);
        j.addProperty("allow_spectator", true);
        j.addProperty("count_tips", false);
        j.addProperty("pointer_tips", true);
        j.addProperty("show_moqie_hint", false);
        return j;
    }

    public static JsonObject createGuobiao(String name, String tier, String length) {
        checkGuobiaoQueue(tier, length);
        JsonObject j = common("room/create_GB_room", name);
        j.addProperty("sub_rule", "guobiao/standard");
        j.addProperty(
                "gameround",
                length.equals("dongfeng")
                        ? 1
                        : length.equals("banzhuang") ? 2 : length.equals("sanfeng") ? 3 : 4);
        j.addProperty("roundTimerValue", 20);
        j.addProperty("stepTimerValue", tier.equals("intermediate") ? 8 : 5);
        j.addProperty("tips", tier.equals("beginner"));
        j.addProperty("count_tips", false);
        j.addProperty("pointer_tips", !tier.equals("mcrpl"));
        j.addProperty("open_cuohe", !tier.equals("beginner"));
        j.addProperty("cuohe_type", 0);
        j.addProperty("tactical_call", true);
        j.addProperty("claim_protection", true);
        j.addProperty("hepai_limit", 8);
        j.addProperty("use_flowers", true);
        j.addProperty("tian_di_ren_he", false);
        j.addProperty("jinluo_mode", false);
        j.addProperty("jinluo_weather", "dragon_pairs");
        return j;
    }

    public static boolean isSichuanPreset(String preset) {
        return RuleCatalog.byPreset(preset).map(spec -> spec.roomRule().equals("sichuan")).orElse(false);
    }

    public static boolean jinluoEnabled(JsonObject room) {
        String sub = string(room, "sub_rule");
        return ("guobiao/standard".equals(sub) || sub.isEmpty() && "guobiao".equals(string(room, "room_rule")))
                && room.has("jinluo_mode") && room.get("jinluo_mode").isJsonPrimitive()
                && room.get("jinluo_mode").getAsBoolean();
    }

    public static boolean jinluoLocks(JsonObject room, String key) {
        return jinluoEnabled(room) && switch (key) {
            case "hepai_limit", "open_cuohe", "tian_di_ren_he" -> true;
            default -> false;
        };
    }

    public static final String WASHIZU_BLOOD_RULES = "washizu_blood_rules";
    public static final String WASHIZU_BLOOD_LIMIT = "washizu_blood_limit_cc";
    public static final String WASHIZU_TRANSPARENCY_MODE = "washizu_transparency_mode";
    public static final String WASHIZU_TRANSPARENT_COUNT = "washizu_transparent_count";
    public static final String WASHIZU_DESK_PROJECTION = "washizu_desk_projection";
    public static final String WASHIZU_DISCARD_DRAW_70 = "washizu_discard_draw_70";
    public static final String WASHIZU_MC_HEALTH_LINK = "washizu_mc_health_link";
    public static final String WASHIZU_LETHAL_BLOOD = "washizu_lethal_blood";
    public static final int WASHIZU_DISCARD_LIMIT = 70;
    public static final List<Integer> WASHIZU_BLOOD_LIMITS = List.of(1500, 2000, 2500, 3000);
    public static final List<Integer> WASHIZU_TRANSPARENT_COUNTS = List.of(3, 2, 4);

    public static boolean washizuBloodRules(JsonObject room) {
        if (!RuleCatalog.WASHIZU.equals(string(room, "sub_rule"))) return false;
        var value = room.get(WASHIZU_BLOOD_RULES);
        return value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()
                || value.getAsBoolean();
    }

    private static boolean washizuFlag(JsonObject room, String key, boolean fallback) {
        if (!RuleCatalog.WASHIZU.equals(string(room, "sub_rule"))) return false;
        var value = room.get(key);
        if (value == null || value.isJsonNull()) return fallback;
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) return fallback;
        return value.getAsBoolean();
    }

    public static boolean washizuDeskProjection(JsonObject room) {
        return washizuFlag(room, WASHIZU_DESK_PROJECTION, true);
    }

    public static boolean washizuDiscardDraw70(JsonObject room) {
        return washizuFlag(room, WASHIZU_DISCARD_DRAW_70, true);
    }

    public static boolean washizuMcHealthLink(JsonObject room) {
        return washizuFlag(room, WASHIZU_MC_HEALTH_LINK, true);
    }

    public static boolean washizuLethalBlood(JsonObject room) {
        return washizuFlag(room, WASHIZU_LETHAL_BLOOD, false);
    }

    public static int washizuBloodLimit(JsonObject room) {
        return washizuChoice(room.get(WASHIZU_BLOOD_LIMIT), WASHIZU_BLOOD_LIMITS, 2000);
    }

    public static int washizuTransparentCount(JsonObject room) {
        var mode = room.get(WASHIZU_TRANSPARENCY_MODE);
        if (mode != null && mode.isJsonPrimitive()) {
            return switch (mode.getAsString()) {
                case "3", "three_transparent" -> 3;
                case "2", "two_transparent" -> 2;
                case "4", "all_transparent" -> 4;
                default -> washizuChoice(mode, WASHIZU_TRANSPARENT_COUNTS, 3);
            };
        }
        return washizuChoice(room.get(WASHIZU_TRANSPARENT_COUNT), WASHIZU_TRANSPARENT_COUNTS, 3);
    }

    private static int washizuChoice(JsonElement value, List<Integer> choices, int fallback) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) return fallback;
        try {
            int number = value.getAsBigDecimal().intValueExact();
            return choices.contains(number) ? number : fallback;
        } catch (ArithmeticException | NumberFormatException ignored) {
            return fallback;
        }
    }

    private static void applyWashizuOptions(JsonObject target, JsonObject source) {
        target.addProperty(WASHIZU_BLOOD_RULES, washizuBloodRules(source));
        target.addProperty(WASHIZU_BLOOD_LIMIT, washizuBloodLimit(source));
        target.addProperty(WASHIZU_TRANSPARENCY_MODE, washizuTransparentCount(source));
        target.remove(WASHIZU_TRANSPARENT_COUNT);
        ensureWashizuSwitch(target, WASHIZU_DESK_PROJECTION, true);
        ensureWashizuSwitch(target, WASHIZU_DISCARD_DRAW_70, true);
        ensureWashizuSwitch(target, WASHIZU_MC_HEALTH_LINK, true);
        ensureWashizuSwitch(target, WASHIZU_LETHAL_BLOOD, false);
        if (target.has("detailed_config") && target.get("detailed_config").isJsonObject()) {
            var detail = target.getAsJsonObject("detailed_config");
            if (!detail.has("rank_points")) detail.addProperty("rank_points", "none");
        }
    }

    /** Fill defaults for legacy saved rooms, but leave explicitly typed invalid switches for validation. */
    private static void ensureWashizuSwitch(JsonObject target, String key, boolean fallback) {
        var value = target.get(key);
        if (value == null || value.isJsonNull()) target.addProperty(key, fallback);
    }

    /** Resolve the same authoritative values as platform room creation without changing the editor's draft. */
    public static JsonObject effectiveRoom(JsonObject room) {
        if (RuleCatalog.WASHIZU.equals(string(room, "sub_rule"))) {
            var effective = room.deepCopy();
            applyWashizuOptions(effective, room);
            return effective;
        }
        if (string(room, "sub_rule").equals("shanxi/koudian")
                && string(room, "shanxi_winds").equals("false")
                && string(room, "shanxi_joker_mode").equals("wind_only")) {
            var effective = room.deepCopy();
            effective.addProperty("shanxi_joker_mode", "none");
            return effective;
        }
        if (RuleCatalog.NANCHANG_STANDARD.equals(string(room, "sub_rule"))) {
            var effective = room.deepCopy();
            effective.addProperty("gameround", 4);
            var detail = new JsonObject();
            detail.addProperty("rule_version", "nanchang-standard");
            effective.add("detailed_config", detail);
            return effective;
        }
        if (string(room, "sub_rule").equals("hongque/v1.6")) {
            var effective = room.deepCopy();
            effective.addProperty("hongque_colourless", true);
            effective.addProperty("hongque_min_fan", 0);
            effective.addProperty("hongque_min_points", 0);
            effective.addProperty("hepai_way", string(room, "hepai_way").equals("head_bump") ? "head_bump" : "multi_ron");
            return effective;
        }
        if (string(room, "sub_rule").startsWith("sichuan/")
                && !string(room, "sub_rule").equals("sichuan/xueliu_exchange")
                && !Boolean.parseBoolean(string(room, "blood_battle"))) {
            var effective = room.deepCopy();
            effective.addProperty("blood_battle", true);
            return effective;
        }
        if (!jinluoEnabled(room)) return room;
        var effective = room.deepCopy();
        effective.addProperty("hepai_limit", 8);
        effective.addProperty("open_cuohe", true);
        effective.addProperty("tian_di_ren_he", true);
        return effective;
    }

    /** Unity's standard Guobiao form keeps the normal fan-limit draft and the last weather selection. */
    public static void toggleRoomOption(JsonObject room, String key, boolean enabled) {
        if (jinluoLocks(room, key)) return;
        room.addProperty(key, enabled);
        if (!"guobiao/standard".equals(string(room, "sub_rule"))) return;
        if ("jinluo_mode".equals(key)) {
            if (enabled) {
                room.addProperty("open_cuohe", true);
                room.addProperty("tian_di_ren_he", true);
            } else if (room.get("open_cuohe").getAsBoolean()) {
                room.addProperty("tips", false);
            }
        } else if (enabled && !jinluoEnabled(room)) {
            if ("tips".equals(key)) room.addProperty("open_cuohe", false);
            if ("open_cuohe".equals(key)) room.addProperty("tips", false);
        }
    }

    public static JsonObject defaults(String preset, String length) {
        RuleCatalog.Spec spec = RuleCatalog.requirePreset(preset);
        return switch (spec.roomRule()) {
            case "guobiao" -> createGuobiao("Minecraft", preset, length);
            case "sichuan" -> createSichuan("Minecraft", preset);
            case "qingque" -> createQingque("Minecraft");
            case "hongque" -> createHongque("Minecraft");
            case "riichi" -> {
                if (preset.equals("riichi_washizu")) {
                    JsonObject room = createRiichi("Minecraft", "majsoul");
                    room.addProperty("sub_rule", RuleCatalog.WASHIZU);
                    room.addProperty("washizu_red_opaque", true);
                    room.getAsJsonObject("detailed_config").addProperty("rank_points", "none");
                    applyWashizuOptions(room, room);
                    yield room;
                }
                yield createRiichi("Minecraft", preset.equals("riichi_sanma") ? "sanma_majsoul" : preset);
            }
            default -> createRegional("Minecraft", spec);
        };
    }

    private static JsonObject createRegional(String name, RuleCatalog.Spec spec) {
        var room = common(spec.createType(), name);
        String rule = spec.roomRule();
        room.addProperty("rule", rule);
        room.addProperty("sub_rule", spec.subRule());
        room.addProperty("gameround", 4);
        room.addProperty("roundTimerValue", 20);
        room.addProperty("stepTimerValue", 5);
        room.addProperty("tips", true);
        switch (rule) {
            case "zhongyong" -> {
                room.addProperty("tactical_call", false);
                room.addProperty("claim_protection", true);
            }
            case "nanchang" -> {
                room.addProperty("tactical_call", true);
                var detail = new JsonObject();
                detail.addProperty("rule_version", RuleCatalog.NANCHANG_STANDARD.equals(spec.subRule())
                        ? "nanchang-standard" : "mil-nanchang-2026");
                room.add("detailed_config", detail);
            }
            case "shanxi" -> {
                room.addProperty("shanxi_winds", true);
                room.addProperty("shanxi_joker_mode", "random");
                room.addProperty("shanxi_threshold", "tier_3_6");
                room.addProperty("shanxi_pao_not_ready", true);
                room.addProperty("shanxi_dealer_bonus", "plus_5");
                room.addProperty("shanxi_big_hand_stack", false);
            }
            case "wuhan" -> {
                var detail = new JsonObject();
                detail.addProperty("rule_version", "mil2025");
                room.add("detailed_config", detail);
            }
            default -> { /* The corresponding server validators fill the fixed profile. */ }
        }
        return room;
    }

    /** Resolve the physical table's saved settings against the same presets used in the lobby. */
    public static JsonObject tableConfig(String preset, JsonObject options) {
        JsonObject room = defaults(preset, "dongfeng");
        room.addProperty("bot_speed", "medium");
        room.addProperty("local_mode", "competitive");
        for (var entry : options.entrySet()) {
            String key =
                    switch (entry.getKey()) {
                        case "game_round" -> "gameround";
                        case "step_timer" -> "stepTimerValue";
                        case "round_timer" -> "roundTimerValue";
                        default -> entry.getKey();
                    };
            if (key.equals("type") || key.equals("sub_rule") || !room.has(key)) continue;
            if (key.equals("detailed_config") && entry.getValue().isJsonObject()) {
                JsonObject detailed = room.getAsJsonObject(key);
                entry.getValue()
                        .getAsJsonObject()
                        .entrySet()
                        .forEach(
                                setting -> {
                                    if (detailed.has(setting.getKey()))
                                        detailed.add(
                                                setting.getKey(), setting.getValue().deepCopy());
                                });
            } else if (entry.getValue().isJsonPrimitive()) {
                room.add(key, entry.getValue().deepCopy());
            }
        }
        if (room.has(WASHIZU_TRANSPARENCY_MODE))
            room.addProperty(WASHIZU_TRANSPARENCY_MODE, washizuTransparentCount(options));
        return effectiveRoom(room);
    }

    public static JsonObject createSichuan(String name, String preset) {
        if (!isSichuanPreset(preset)) throw new IllegalArgumentException("未知川麻预设：" + preset);
        JsonObject room = common("room/create_Sichuan_room", name);
        room.addProperty(
                "sub_rule",
                RuleCatalog.requirePreset(preset).subRule());
        room.addProperty("gameround", 1);
        room.addProperty("roundTimerValue", 20);
        room.addProperty("stepTimerValue", 5);
        room.addProperty("tips", true);
        room.addProperty("hepai_limit", 0);
        room.addProperty("blood_battle", !preset.equals("sichuan_xueliu_exchange"));
        room.addProperty("tactical_call", true);
        room.addProperty("tactical_grace_seconds", 5);
        room.addProperty("real_time", false);
        room.addProperty("claim_protection", true);
        return room;
    }

    public static JsonObject createRiichi(String name, String presetId) {
        for (JsonElement element : CATALOG.getAsJsonArray("presets")) {
            JsonObject preset = element.getAsJsonObject();
            if (!preset.get("id").getAsString().equals(presetId)) continue;
            JsonObject j = common("room/create_Riichi_room", name);
            JsonObject room = preset.getAsJsonObject("room");
            room.entrySet().forEach(entry -> j.add(entry.getKey(), entry.getValue().deepCopy()));
            j.add("gameround", j.remove("game_round"));
            String subRule = preset.has("sub_rule") ? preset.get("sub_rule").getAsString() : "riichi/standard";
            j.addProperty("sub_rule", subRule);
            if (subRule.equals("riichi/sanma")) j.addProperty("max_player", 3);
            j.addProperty("roundTimerValue", 20);
            j.addProperty("stepTimerValue", 5);
            j.addProperty("tips", false);
            j.addProperty("count_tips", true);
            j.addProperty("dora_tips", true);
            j.addProperty("claim_protection", false);
            j.add("detailed_config", preset.getAsJsonObject("values").deepCopy());
            return j;
        }
        throw new IllegalArgumentException("未知立直预设：" + presetId);
    }

    public static JsonObject createRiichiSanma(String name) {
        return createRiichi(name, "sanma_majsoul");
    }

    public static JsonObject createQingque(String name) {
        JsonObject room = common("room/create_Qingque_room", name);
        room.addProperty("sub_rule", "qingque/standard");
        room.addProperty("gameround", 1);
        room.addProperty("roundTimerValue", 20);
        room.addProperty("stepTimerValue", 5);
        room.addProperty("tips", true);
        room.addProperty("tactical_call", true);
        room.addProperty("claim_protection", true);
        room.addProperty("unlimited_rounds", false);
        return room;
    }

    public static JsonObject createHongque(String name) {
        JsonObject room = common("room/create_Hongque_room", name);
        room.addProperty("sub_rule", "hongque/v1.6");
        room.addProperty("gameround", 1);
        room.addProperty("roundTimerValue", 20);
        room.addProperty("stepTimerValue", 5);
        room.addProperty("tips", true);
        room.addProperty("hepai_way", "multi_ron");
        room.addProperty("hongque_colourless", true);
        room.addProperty("hongque_min_fan", 0);
        room.addProperty("hongque_min_points", 0);
        return room;
    }
}
