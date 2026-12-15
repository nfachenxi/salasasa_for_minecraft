package cn.satori.mahjong.client;

import cn.satori.mahjong.HostedPackets;
import cn.satori.mahjong.SatoriMahjong;
import cn.satori.mahjong.TablePackets;
import cn.satori.mahjong.TableSeatEntity;
import cn.satori.mahjong.client.platform.SatoriClientPlatform;
import cn.satori.mahjong.platform.SatoriPlatform;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

public final class SatoriClient {
    public static final ResourceLocation[] EXTRA_MODEL_IDS = {
            ResourceLocation.fromNamespaceAndPath("satori_mahjong", "gui/table"),
            ResourceLocation.fromNamespaceAndPath("satori_mahjong", "gui/satori_table")
    };

    public static final ClientTables TABLES =
            new ClientTables(
                    new cn.satori.mahjong.protocol.AccountConfig(
                            SatoriMahjong.configPath().resolve("satori-mahjong-account.json")));

    private SatoriClient() {}

    public static String release() {
        return SatoriPlatform.versionOrDefault();
    }

    public static String loader() {
        return SatoriPlatform.loaderOrDefault();
    }

    public static void sendPresence(TablePackets.Presence packet) {
        SatoriClientPlatform.get().sendToServer(packet);
    }

    public static void sendHosted(HostedPackets.Request packet) {
        SatoriClientPlatform.get().sendToServer(packet);
    }

    public static void sendLink(TablePackets.Link packet) {
        SatoriClientPlatform.get().sendToServer(packet);
    }

    public static void sendLeave() {
        SatoriClientPlatform.get().sendToServer(new TablePackets.Leave());
    }

    public static void leaveSeat() {
        if (SeatedCamera.leave()) sendLeave();
    }

    public static void handleHostedState(HostedPackets.State packet) {
        var json = JsonParser.parseString(packet.json()).getAsJsonObject();
        if (json.has("salasasa")) SalasasaClient.INSTANCE.accept(packet, json);
        else TABLES.hosted(packet);
    }

    public static void onStartClientTick(Minecraft client) {
        var session = SalasasaClient.INSTANCE;
        if (client.player != null
                && RenderCompat.getScreen(client) == null
                && client.player.getVehicle() instanceof TableSeatEntity seat
                && seat.center().equals(session.pos)
                && session.board.active
                && !session.spectator
                && client.options.keyShift.isDown()) {
            client.options.keyShift.setDown(false);
            session.openLeaveConfirm();
        }
    }

    public static void onEndClientTick(Minecraft client) {
        SalasasaClient.INSTANCE.tick();
        TABLES.tick();
        SeatedCamera.tick();
    }

    public static void onRenderHud(GuiGraphics graphics) {
        TableCallHud.renderNearby(graphics);
        OutsideChairBotScreen.renderHint(graphics);
    }

    public static void onDisconnect() {
        SalasasaClient.INSTANCE.reset();
        TABLES.disconnect();
    }

    public static void onClientStopping() {
        TABLES.disconnect();
    }

    public static int executeSalasasaCommand() {
        var session = SalasasaClient.INSTANCE;
        if (session.pos != null || session.handedOffRoom) session.show(session.page);
        return 1;
    }
}
