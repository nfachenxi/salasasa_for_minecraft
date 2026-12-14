package cn.satori.mahjong.client;

import static cn.salasasa.platform.PlatformText.tr;

import cn.satori.mahjong.*;
import cn.satori.mahjong.protocol.*;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.world.phys.Vec3;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;

/** MC 1.21.1 BlockEntityRenderer for the electric mahjong table, bots, center console, dice, and tiles. */
public final class TableRenderer implements BlockEntityRenderer<TableBlockEntity> {
    private static final class State {
        List<TableScene.Tile> tiles = List.of();
        List<TableDice.Die> dice = List.of();
        boolean complete, lit, satoriTable;
        float shutter, rotation, time, indicatorPulse;
        List<Integer> robots = List.of();
        int botSeats;
        int lightCoords;
        int rackViewer;
        String feltTexture = "felt";
        String leatherTexture = "leather";
        String walnutTexture = "walnut";
        String brassTexture = "brass";
        String networkLabel = "";
        boolean publicRoom;
        TableCenter center;
        TableScene.Tile selected;
        List<TileOutline.Edge> selectedEdges = List.of();
        TableScene.Tile reaction;
        List<TileOutline.Edge> reactionEdges = List.of();
    }

    private final TableCenterRenderer center;
    private final TableRobotModel robot = new TableRobotModel();
    private final TableVillagerModel villager = new TableVillagerModel();
    private final ElectricTableModel furniture = new ElectricTableModel();
    private final TableDiceModel diceModel = new TableDiceModel();
    private final State state = new State();

    public TableRenderer(BlockEntityRendererProvider.Context context) {
        center = new TableCenterRenderer();
    }

    private void extractState(TableBlockEntity table, Vec3 camera) {
        ClientController c = SatoriClient.TABLES.forTable(table);
        state.publicRoom = OnlineIndicator.publicRoom(table.roomLabel());
        state.networkLabel = table.roomLabel().isEmpty() ? "" : roomLabel(table);
        state.tiles = List.of();
        state.dice = List.of();
        state.robots = List.of();
        state.botSeats = table.botSeats();
        boolean isSatori = table.isSatoriTable();
        state.satoriTable = isSatori;
        String dye = table.feltColor();
        state.feltTexture = !dye.isEmpty() ? ("felt_" + dye) : (isSatori ? "felt_satori" : "felt");
        state.leatherTexture = isSatori ? "leather_satori" : "leather";
        state.walnutTexture = isSatori ? "rack_silver" : "walnut";
        state.brassTexture = isSatori ? "rack_sky" : "brass";
        state.time = (System.nanoTime() % 60_000_000_000L) / 1_000_000_000f;
        state.indicatorPulse = 0f;
        state.center = null;
        state.shutter = 0;
        state.rotation = 0;
        state.selected = null;
        state.selectedEdges = List.of();
        state.reaction = null;
        state.rackViewer = -1;
        state.reactionEdges = List.of();
        state.complete =
                table.getLevel() != null
                        && TableBlock.complete(table.getLevel(), table.getBlockPos());
        if (!state.complete) return;
        state.lightCoords =
                LevelRenderer.getLightColor(table.getLevel(), table.getBlockPos().above());
        state.lit = table.getBlockState().getValue(TableBlock.LIT);
        var observer = SatoriClient.TABLES.worldTables.forTable(table);
        boolean physicallySeated =
                Minecraft.getInstance().player != null
                        && Minecraft.getInstance().player.getVehicle() instanceof TableSeatEntity chair
                        && chair.center().equals(table.getBlockPos());
        if (observer != null && (!physicallySeated || !observer.view.tableObserver())) {
            long now = observer.scene.now();
            state.tiles = observer.scene.sample(now);
            state.dice = observer.scene.dice(now);
            state.center = observer.scene.center(now);
            state.indicatorPulse = observer.scene.indicatorPulse(now);
            state.shutter = observer.scene.shutter(now);
            state.robots = observer.view.aiSeats();
            reaction(table, state, observer.scene, now, camera);
        }
        var salasasa = SalasasaClient.INSTANCE;
        if (table.getBlockPos().equals(salasasa.pos) && Minecraft.getInstance().screen != null)
            state.networkLabel = "";
        if (salasasa.board.active && table.getBlockPos().equals(salasasa.pos) && (physicallySeated || salasasa.spectator)) {
            state.networkLabel = "";
            var scene = salasasa.board.scene();
            long now = scene.now();
            state.tiles =
                    salasasa.board.presentation.peek(
                            scene.sampleForRender(now),
                            salasasa.board.canPeekMeld(salasasa.board.viewer)
                                    ? salasasa.board.viewer
                                    : -1);
            state.tiles = state.tiles.stream().map(salasasa.board::liftDiscardSelection).toList();
            state.tiles = salasasa.board.renderHandDrags(state.tiles);
            var nearby = WorldLocalBoards.forTable(table);
            if (nearby != null && nearby.game().equals(salasasa.board.id) && !nearby.reveals().isEmpty())
                state.tiles = state.tiles.stream().map(tile -> nearby.lightRevealedHand(tile, salasasa.board.viewer)).toList();
            state.center = scene.center(now);
            state.shutter = scene.shutter(now);
            state.indicatorPulse = scene.indicatorPulse(now);
            state.dice = salasasa.board.dice(now);
            state.rotation =
                    TableOrientation.sceneDegrees(salasasa.board.viewer, SeatedCamera.direction());
            if (physicallySeated && !salasasa.spectator && salasasa.library.table == null)
                state.rackViewer = salasasa.board.viewer;
            String reactKey = salasasa.board.reactionDiscardKey();
            if (reactKey != null) {
                reactionKey(table, state, reactKey, camera);
            } else {
                reaction(table, state, scene, now, camera);
            }
            return;
        }
        var localWorld = WorldLocalBoards.forTable(table);
        if (localWorld != null) {
            state.tiles = localWorld.renderTiles();
            state.center = localWorld.center();
            state.indicatorPulse = 0.5f + 0.5f * (float) Math.cos(state.time * (2.0 * Math.PI / 1.4));
            state.rotation = localWorld.rotation();
            return;
        }
        if (c == null) return;
        if (c.hosted != null && c.hosted.table() != null) {
            var robots = new ArrayList<Integer>();
            for (var raw : c.hosted.table().getAsJsonArray("seats")) {
                var row = raw.getAsJsonObject();
                if (row.get("kind").getAsString().equals("ai"))
                    robots.add(row.get("seat").getAsInt());
            }
            state.robots = List.copyOf(robots);
        }
        if (c.view != null
                && c.view.gameId.toString().equals(table.gameId())
                && (c.hosted == null || c.seated())) {
            long now = c.scene.now();
            state.indicatorPulse = c.scene.indicatorPulse(now);
            state.tiles = TableViewTiles.sample(c, table.getBlockPos(), camera, now);
            state.dice = c.scene.dice(now);
            state.shutter = c.scene.shutter(now);
            state.rotation = TableOrientation.sceneDegrees(c.view.viewerSeat, c.seatDirection);
            if (c.hosted != null && c.seated()) state.rackViewer = c.view.viewerSeat;
            state.center = c.scene.center(now);
            state.robots = c.view.aiSeats();
            reaction(table, state, c.scene, now, camera);
            if (c.seated()
                    && table.getBlockPos().equals(SeatedCamera.center())
                    && Minecraft.getInstance().screen instanceof SeatedTableScreen screen
                    && screen.controller() == c) {
                String key = screen.selectedTile();
                for (var tile : state.tiles) {
                    if (!tile.key().equals(key)) continue;
                    var pos = table.getBlockPos();
                    var eye =
                            new Vector3f(
                                    (float) (camera.x - pos.getX()),
                                    (float) (camera.y - pos.getY()),
                                    (float) (camera.z - pos.getZ()));
                    TileGeometry.transform(tile, state.rotation).invert().transformPosition(eye);
                    state.selected = tile;
                    state.selectedEdges = TileOutline.visibleEdges(eye);
                    break;
                }
            }
        }
        if (Minecraft.getInstance().screen instanceof CreateScreen create
                && create.client == c
                && c.table != null
                && c.table.pos().equals(table.getBlockPos())) {
            state.robots = create.aiSeats();
            if (c.seated())
                state.rotation =
                        TableOrientation.sceneDegrees(
                                create.referenceSeat(), SeatedCamera.direction());
        }
    }

    private static void drawCaption(PoseStack pose, MultiBufferSource buffers, Quaternionf rotation, Font font,
            String text, boolean online, double x, double y, double z, float scale) {
        pose.pushPose();
        pose.translate(x, y, z);
        pose.mulPose(rotation);
        pose.scale(scale, -scale, scale);
        int row = 0;
        for (String line : text.split("\n")) {
            var label = OnlineIndicator.tableLine(line, row == 0 && online);
            float left = -font.width(label) / 2f;
            font.drawInBatch(label, left, row, 0xffa4f7ea, false, pose.last().pose(), buffers,
                    Font.DisplayMode.SEE_THROUGH, 0x990a1821, 15728880);
            font.drawInBatch(label, left, row, 0xffa4f7ea, false, pose.last().pose(), buffers,
                    Font.DisplayMode.NORMAL, 0, 15728880);
            row += 11;
        }
        pose.popPose();
    }

    private static String roomLabel(TableBlockEntity table) {
        String[] lines = table.roomLabel().split("\n");
        String heading = cn.salasasa.platform.PlatformText.tableLine(lines[0], 0);
        if (lines.length < 2) return heading;
        var mc = Minecraft.getInstance();
        boolean focused =
                mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                        && hit.getBlockPos().distSqr(table.getBlockPos()) <= 4;
        if (!focused || lines.length <= 2)
            return heading + "\n" + cn.salasasa.platform.PlatformText.tableLine(lines[1], 1);
        int offset = (int) ((table.getLevel().getGameTime() / 60) % (lines.length - 1));
        int row = 1 + offset, next = 1 + (offset + 1) % (lines.length - 1);
        return heading
                + "\n"
                + cn.salasasa.platform.PlatformText.tableLine(lines[row], row)
                + "\n"
                + cn.salasasa.platform.PlatformText.tableLine(lines[next], next);
    }

    private static void reaction(
            TableBlockEntity table, State state, TableScene scene, long now, Vec3 camera) {
        state.reaction = null;
        state.reactionEdges = List.of();
        if (!scene.reactionLit(now)) return;
        reactionKey(table, state, scene.reactionDiscard(now), camera);
    }

    private static void reactionKey(
            TableBlockEntity table, State state, String key, Vec3 camera) {
        state.reaction = null;
        state.reactionEdges = List.of();
        if (key == null || key.isEmpty()) return;
        for (var tile : state.tiles) {
            if (!tile.key().equals(key)) continue;
            var pos = table.getBlockPos();
            var eye =
                    new Vector3f(
                            (float) (camera.x - pos.getX()),
                            (float) (camera.y - pos.getY()),
                            (float) (camera.z - pos.getZ()));
            TileGeometry.transform(tile, state.rotation).invert().transformPosition(eye);
            state.reaction = tile;
            state.reactionEdges = TileOutline.visibleEdges(eye);
            return;
        }
    }

    @Override
    public boolean shouldRenderOffScreen(TableBlockEntity table) {
        return true;
    }

    @Override
    public boolean shouldRender(TableBlockEntity table, Vec3 camera) {
        return BlockEntityRenderer.super.shouldRender(table, camera)
                && TableVisibility.visible(table.getBlockPos());
    }

    @Override
    public int getViewDistance() {
        return 40;
    }

    @Override
    public void render(
            TableBlockEntity table,
            float delta,
            PoseStack pose,
            MultiBufferSource buffers,
            int packedLight,
            int packedOverlay) {
        var mc = Minecraft.getInstance();
        var mainCamera = mc.gameRenderer.getMainCamera();
        extractState(table, mainCamera.getPosition());
        if (!state.complete) return;
        Quaternionf camOrientation = mainCamera.rotation();
        pose.pushPose();
        pose.translate(.5, 0, .5);
        if (!state.networkLabel.isEmpty()) {
            // Keep the room caption above remote nameplates when looking down across a diagonal.
            double captionY = !WorldLocalBoards.ghosts(table).isEmpty() ? 3.34 : state.botSeats != 0 ? 2.97 : 2.38;
            drawCaption(pose, buffers, camOrientation, mc.font, state.networkLabel, state.publicRoom,
                    0, captionY, 0, .017f);
            for (int chair = 0; chair < 4; chair++) {
                var caption = table.seatLabel(chair);
                if (caption.isEmpty()) continue;
                var dir = TableSeating.outward(chair);
                String[] lines = caption.split("\n");
                for (int i = 0; i < lines.length; i++)
                    lines[i] = cn.salasasa.platform.PlatformText.tableLine(lines[i], i);
                drawCaption(pose, buffers, camOrientation, mc.font, String.join("\n", lines), true,
                        2 * dir.getStepX(), 2.80, 2 * dir.getStepZ(), .016f);
            }
        }
        furniture.submit(
                pose,
                buffers,
                state.lightCoords,
                state.shutter,
                state.lit,
                state.feltTexture,
                state.leatherTexture,
                state.walnutTexture,
                state.brassTexture);
        if (SatoriClient.TABLES.worldTables.highlighted(table)) {
            net.minecraft.client.renderer.LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()),
                    -1.52, -.02, -1.52, 1.52, 1.32, 1.52, 1f, .875f, 0f, 1f);
        }
        int destroyStage = destroyStageForTable(mc, table);
        if (destroyStage >= 0) {
            furniture.submitCracks(pose, buffers, destroyStage);
        }
        for (var ghost : WorldLocalBoards.ghosts(table)) {
            var dir = TableSeating.outward(ghost.chair());
            RemotePlayerModel.draw(ghost, pose, buffers, state.lightCoords);
            drawCaption(pose, buffers, camOrientation, mc.font, ghost.name(), true,
                    2 * dir.getStepX(), 2.12, 2 * dir.getStepZ(), .014f);
        }
        if (state.botSeats != 0) {
            for (int chair = 0; chair < 4; chair++) {
                int tier = (state.botSeats >>> (chair * 4)) & 0xF;
                if (tier > 0)
                    villager.submit(
                            chair, tier, state.time, pose, buffers, camOrientation, state.lightCoords);
            }
        }
        pose.mulPose(Axis.YP.rotationDegrees(state.rotation));
        TableTilePass.collect(table.getBlockPos(), state.tiles, state.rotation, state.center, state.rackViewer);
        for (var die : state.dice) diceModel.submit(die, pose, buffers, state.lightCoords);
        center.submit(state.center, pose, buffers, state.indicatorPulse, state.satoriTable);
        for (int seat : state.robots)
            robot.submit(seat, state.time, pose, buffers, state.lightCoords);
        if (state.selected != null)
            HandTileOutline.submit(state.selected, state.selectedEdges, pose, buffers);
        if (state.reaction != null) {
            ReactionTileAura.submit(state.reaction, state.time, pose, buffers);
        }
        // Render 3D world-space Chi / Pon / Kan / Riichi / Hu call badges so bystanders & live broadcast cameras see them!
        long callNow = System.nanoTime();
        var worldCalls = WorldLocalBoards.activeCallsForTable(table, callNow);
        if (!worldCalls.isEmpty()) {
            Font font = mc.font;
            for (var call : worldCalls) {
                var style = TableCallStyle.forAction(call.action());
                float alpha = call.opacity(callNow);
                if (style == null || alpha < 0.04f) continue;
                String label = tr(style.label());
                var anchor = TableOrientation.callAnchor(call.actor(), 0f);
                float lift = style.slides() ? 0.10f * call.slide(callNow) : 0f;
                pose.pushPose();
                pose.translate(anchor.x - 0.5f, 1.38f + lift, anchor.z - 0.5f);
                pose.mulPose(Axis.YP.rotationDegrees(-state.rotation));
                pose.mulPose(camOrientation);
                float s = 0.022f;
                pose.scale(s, -s, s);
                int a = Math.clamp((int) (alpha * 255f), 8, 255);
                int bg = (Math.clamp((int) (alpha * 185f), 4, 200) << 24) | 0x10141A;
                int rgb = style.slides() ? 0xFFE066 : 0xFF6B6B;
                int fg = (a << 24) | rgb;
                float halfW = -font.width(label) * 0.5f;
                font.drawInBatch(label, halfW, -4.5f, fg, true, pose.last().pose(), buffers,
                        Font.DisplayMode.NORMAL, bg, 15728880);
                pose.popPose();
            }
        }
        pose.popPose();
    }

    private static int destroyStageForTable(Minecraft mc, TableBlockEntity table) {
        if (mc.gameMode == null || !mc.gameMode.isDestroying() || mc.level == null) return -1;
        if (!(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit)) return -1;
        var hitPos = hit.getBlockPos();
        var hitState = mc.level.getBlockState(hitPos);
        if (!(hitState.getBlock() instanceof TableBlock)) return -1;
        if (!TableBlock.center(hitPos, hitState).equals(table.getBlockPos())) return -1;
        return Math.clamp(mc.gameMode.getDestroyStage(), 0, 9);
    }
}
