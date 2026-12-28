package cn.satori.mahjong.client;

import static cn.salasasa.platform.PlatformText.tr;

import cn.salasasa.platform.*;
import cn.satori.mahjong.*;

import com.google.gson.*;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;

final class SalasasaClient {
    enum Page {
        SEAT,
        RULES,
        GAME
    }

    static final SalasasaClient INSTANCE = new SalasasaClient();
    final Minecraft mc = Minecraft.getInstance();
    BlockPos pos;
    JsonObject seat = new JsonObject(), settings = new JsonObject();
    String message = "", preset = "majsoul", length = "dongfeng";
    private String rejectedActionMessage = "";
    private int dismountedTicks;
    private boolean mounted;
    private ConfirmScreen tablePrompt;
    boolean choosingLocalMode;
    Page page = Page.SEAT;
    SeatLobbyLayout seatLayout = SeatLobbyLayout.UNDER;
    SeatLobbyStyle seatStyle = SeatLobbyStyle.CURRENT;
    final PlayBoard board = new PlayBoard(this);
    final TableTools tools = new TableTools(this);

    static String str(JsonObject o, String key, String fallback) {
        var value = o.get(key);
        return value == null || value.isJsonNull() ? fallback : value.getAsString();
    }

    static boolean flag(JsonObject o, String key) {
        return Boolean.parseBoolean(str(o, key, "false"));
    }

    void show(Page next) {
        page = next;
        RenderCompat.setScreen(mc, new SalasasaScreen(this));
    }

    void openLeaveConfirm() {
        page = Page.GAME;
        var screen = new SalasasaScreen(this);
        screen.openLeaveConfirm();
        RenderCompat.setScreen(mc, screen);
    }

    void update() {
        if (RenderCompat.getScreen(mc) instanceof SalasasaScreen screen) screen.refresh();
        else if (tools.visible()) tools.refresh();
    }

    void accept(HostedPackets.State packet, JsonObject j) {
        if (mc.level == null || !mc.level.dimension().equals(packet.dimension())) return;
        String type = j.get("salasasa").getAsString();
        if (type.equals("worldView")) {
            if (j.has("body") && j.get("body").isJsonObject()) {
                WorldLocalBoards.accept(packet.dimension(), packet.pos(), j.getAsJsonObject("body"));
            }
            return;
        }
        if (type.equals("worldViewClear")) {
            WorldLocalBoards.clear(packet.dimension(), packet.pos());
            return;
        }
        if (type.equals("worldHover")) {
            WorldLocalBoards.hover(packet.dimension(), packet.pos(), j.getAsJsonObject("body"));
            return;
        }
        if (type.equals("worldCall")) {
            WorldLocalBoards.announce(packet.dimension(), packet.pos(), j.getAsJsonObject("body"));
            return;
        }
        if (type.equals("handRevealPrompt")) {
            var body = j.getAsJsonObject("body");
            confirmHandReveal(accept -> {
                if (mc.level == null || !mc.level.dimension().equals(packet.dimension())) return;
                var answer = new JsonObject();
                answer.addProperty("kind", "handRevealResponse");
                answer.addProperty("request_id", str(body, "request_id", ""));
                answer.addProperty("accept", accept);
                SatoriClient.sendHosted(new HostedPackets.Request(
                        packet.dimension(), packet.pos(), answer.toString()));
            });
            return;
        }
        if (type.equals("outsideChairBotMenu")) {
            if (mc.player != null && !mc.player.isPassenger() && RenderCompat.getScreen(mc) == null) {
                RenderCompat.setScreen(mc, new OutsideChairBotScreen(packet.dimension(), packet.pos(), j.getAsJsonObject("body")));
            }
            return;
        }
        boolean changed = !packet.pos().equals(pos);
        if (changed && pos != null)
            detachTable();
        pos = packet.pos();
        var body = j.get("body");
        switch (type) {
            case "seat" -> {
                seat = body.getAsJsonObject();
                if (seat.has("players")) board.syncVoiceCharacters(seat.getAsJsonArray("players"));
                if (packet.open()) syncVoiceCharacter();
                // If sitting down at a freshly placed or non-playing local table (even at the same coordinates),
                // clear any stale board/game state left over from a destroyed table.
                if (packet.open() && !flag(seat, "playing") && board.active) {
                    board.clear();
                    tools.clearGame();
                }
                if ((packet.open() || changed) && board.active) show(Page.GAME);
                else if (packet.open() || changed) show(Page.SEAT);
                else if (page == Page.SEAT) update();
            }
            case "game" -> {
                onGame(body.getAsJsonObject());
            }
            case "localRoomConfigured" -> {
                if (page == Page.RULES) {
                    message = "";
                    show(Page.SEAT);
                }
            }
            case "error" -> message = PlatformText.notice(body.getAsString()).getString();
            case "notice" -> {
                var notice = body.getAsJsonObject();
                message =
                        str(
                                notice,
                                "reason",
                                str(notice, "error", str(notice, "message", tr("salasasa.ui.the_local_match_has_ended"))));
                message = PlatformText.notice(message).getString();
                if ("rejected".equals(str(notice, "event", ""))) rejectedActionMessage = message;
                if ("failed".equals(str(notice, "event", ""))) {
                    board.clear();
                    show(Page.SEAT);
                }
            }
        }
    }

    void local(String kind, JsonObject data) {
        if (mc.level == null || pos == null) return;
        var json = data.deepCopy();
        json.addProperty("kind", kind);
        SatoriClient.sendHosted(
                new HostedPackets.Request(mc.level.dimension(), pos, json.toString()));
    }

    void syncVoiceCharacter() {
        var preference = new JsonObject();
        preference.addProperty("voice_character", PlayPreferences.voiceCharacter());
        local("voiceCharacter", preference);
    }

    void command(String kind) {
        local(kind, new JsonObject());
    }

    private void confirmHandReveal(java.util.function.Consumer<Boolean> answer) {
        var parent = RenderCompat.getScreen(mc);
        if (parent instanceof ConfirmScreen) return;
        var prompt = new ConfirmScreen(
                accepted -> {
                    tablePrompt = null;
                    RenderCompat.setScreen(mc, parent);
                    answer.accept(accepted);
                },
                net.minecraft.network.chat.Component.translatable("salasasa.share.title"),
                net.minecraft.network.chat.Component.translatable("salasasa.share.body"));
        tablePrompt = isTableInterface(parent) ? prompt : null;
        RenderCompat.setScreen(mc, prompt);
    }

    boolean tableInterfaceOpen() {
        return isTableInterface(RenderCompat.getScreen(mc));
    }

    private boolean isTableInterface(Screen screen) {
        return page == Page.GAME && (screen instanceof SalasasaScreen || screen instanceof TableToolsScreen
                || screen instanceof MahjongHelpScreen || screen != null && screen == tablePrompt);
    }

    void onGame(JsonObject j) {
        j = cn.salasasa.platform.RegionalGamePackets.forPresentation(j);
        var hongque = HongqueWire.object(j, "hongque_state");
        boolean hongqueSnapshot = hongque != null && hongque.has("players");
        if (board.active && !j.has("game_info") && !hongqueSnapshot && j.has("gamestate_id")
                && !board.id.equals(str(j,"gamestate_id",""))) return;
        if (str(j, "type", "").equals("gamestate/broadcast_sticker")) {
            board.receiveSticker(j);
            return;
        }
        if (!rejectedActionMessage.isEmpty() && (j.has("game_info") || j.has("do_action_info")
                && TableTools.integer(j.getAsJsonObject("do_action_info"), "action_player", -1) == board.viewer
                && !flag(j.getAsJsonObject("do_action_info"), "is_claim"))) {
            if (message.equals(rejectedActionMessage)) message = "";
            rejectedActionMessage = "";
        }
        tools.game(j);
        board.accept(j);
        if (!board.active) return;
        if (page != Page.GAME) show(Page.GAME);
        else if (tools.visible()) {
            if (j.has("vote_info") || j.has("game_info") || j.has("hongque_state")
                    || j.has("show_result_info") || j.has("game_end_info")) tools.refresh();
        }
        else update();
    }

    void action(JsonObject packet) {
        var wrap = new JsonObject();
        wrap.add("packet", packet);
        local("action", wrap);
    }

    void tick() {
        if (pos == null) return;
        boolean present =
                mc.player != null
                        && mc.level != null
                        && mc.player.getVehicle() instanceof TableSeatEntity seat
                        && seat.center().equals(pos);
        if (present) {
            board.tickQuickActions();
            var screen = RenderCompat.getScreen(mc);
            if (board.active) {
                if (!isTableInterface(screen)) board.stopYakuAnnouncement();
                else if (!(screen instanceof SalasasaScreen)) board.tickTableAudio();
            }
            dismountedTicks = 0;
            mounted = true;
            // Closing Minecraft's pause menu returns to the seated table screen.
            if (screen == null
                    && (page == Page.SEAT || page == Page.GAME && board.active && !board.finished())) {
                RenderCompat.setScreen(mc, new SalasasaScreen(this));
            }
            return;
        }
        if (mounted || ++dismountedTicks > 10) {
            if (RenderCompat.getScreen(mc) instanceof SalasasaScreen || tools.visible()) RenderCompat.setScreen(mc, null);
            detachTable();
        }
    }

    void reset() {
        WorldLocalBoards.clearAll();
        detachTable();
    }

    void detachTable() {
        rejectedActionMessage = "";
        tools.clearGame();
        tablePrompt = null;
        seat = new JsonObject();
        mounted = false;
        pos = null;
        dismountedTicks = 0;
        choosingLocalMode = false;
        page = Page.SEAT;
        message = "";
        board.clear();
    }
}
