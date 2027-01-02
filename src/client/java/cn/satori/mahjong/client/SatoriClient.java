package cn.satori.mahjong.client;

import cn.satori.mahjong.HostedPackets;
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
            ResourceLocation.fromNamespaceAndPath("satori_mahjong", "gui/table")
    };

    private SatoriClient() {}

    public static String release() {
        return SatoriPlatform.versionOrDefault();
    }

    public static String loader() {
        return SatoriPlatform.loaderOrDefault();
    }

    public static void sendHosted(HostedPackets.Request packet) {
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
    }

    public static void onStartClientTick(Minecraft client) {
        var session = SalasasaClient.INSTANCE;
        if (client.player != null
                && RenderCompat.getScreen(client) == null
                && client.player.getVehicle() instanceof TableSeatEntity seat
                && seat.center().equals(session.pos)
                && session.board.active
                && client.options.keyShift.isDown()) {
            client.options.keyShift.setDown(false);
            session.openLeaveConfirm();
        }
    }

    public static void onEndClientTick(Minecraft client) {
        SalasasaClient.INSTANCE.tick();
        SeatedCamera.tick();
    }

    public static void onRenderHud(GuiGraphics graphics) {
        TableCallHud.renderNearby(graphics);
        OutsideChairBotScreen.renderHint(graphics);
    }

    public static void onDisconnect() {
        SalasasaClient.INSTANCE.reset();
        TableTilePass.clearWorld();
    }

    public static void onClientStopping() {
        SalasasaClient.INSTANCE.reset();
    }

    public static int executeSalasasaCommand() {
        var session = SalasasaClient.INSTANCE;
        if (session.pos != null) session.show(session.page);
        return 1;
    }
}
