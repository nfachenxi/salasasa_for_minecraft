package cn.satori.mahjong.client;

import static cn.salasasa.platform.PlatformText.tr;

import static cn.satori.mahjong.client.SalasasaClient.*;

import cn.salasasa.platform.*;

import com.google.gson.*;

import net.minecraft.network.chat.Component;

final class TableTools {
    enum Tab {
        MENU,
        SCORES,
        VOTE
    }

    final SalasasaClient c;
    final MatchLedger ledger = new MatchLedger();
    JsonObject vote = new JsonObject();
    String gameId = "";
    long voteEnds;

    TableTools(SalasasaClient c) {
        this.c = c;
    }

    void open() {
        show(Tab.MENU);
    }

    void show(Tab tab) {
        RenderCompat.setScreen(c.mc, new TableToolsScreen(this, tab));
    }

    boolean mayVote() {
        return c.board.active && ledger.custom() && !c.board.finished();
    }

    boolean isVoteActive() {
        String phase = str(vote, "phase", "idle");
        return !phase.isEmpty() && !"idle".equals(phase);
    }

    int voteRemainingSeconds() {
        if (voteEnds <= 0) return 0;
        return (int) Math.max(0, (voteEnds - System.nanoTime() + 999_999_999L) / 1_000_000_000L);
    }

    void openGameTab(Tab tab) {
        if (!c.board.active || tab == Tab.VOTE && !mayVote()) return;
        var screen = new TableToolsScreen(this, tab);
        screen.returnToGame = true;
        RenderCompat.setScreen(c.mc, screen);
    }

    boolean visible() {
        return RenderCompat.getScreen(c.mc) instanceof TableToolsScreen;
    }

    void refresh() {
        if (RenderCompat.getScreen(c.mc) instanceof TableToolsScreen screen) screen.refresh();
    }

    void clearGame() {
        ledger.clear();
        gameId = "";
        vote = new JsonObject();
        voteEnds = 0;
    }

    String menuLabel() {
        String phase = str(vote, "phase", "");
        if (phase.equals("voting") || phase.equals("resume_voting")) return tr("salasasa.ui.vote");
        return tr("salasasa.ui.match_menu");
    }

    void notifyPlayer(String message) {
        if (c.mc.player != null)
            GuiCompat.clientMessage(c.mc, Component.literal(message));
    }

    void game(JsonObject packet) {
        var g = packet.getAsJsonObject("game_info");
        if (g != null && g.has("gamestate_id") && !gameId.equals(str(g, "gamestate_id", ""))) {
            clearGame();
            gameId = str(g, "gamestate_id", "");
        }
        ledger.accept(packet);
        if (packet.has("vote_info")) {
            String previous = str(vote, "phase", "");
            vote = packet.getAsJsonObject("vote_info");
            voteEnds = System.nanoTime() + (long) integer(vote, "countdown", 0) * 1_000_000_000L;
            String phase = str(vote, "phase", "");
            if (!phase.equals(previous)
                    && (phase.equals("voting") || phase.equals("resume_voting")))
                notifyPlayer(tr("salasasa.ui.a_table_vote_is_open_respond_in_the_match_menu"));
        }
    }

    static int integer(JsonObject j, String key, int fallback) {
        return j.has(key) && !j.get(key).isJsonNull() ? j.get(key).getAsInt() : fallback;
    }
}
