package cn.satori.mahjong.client;

import cn.satori.mahjong.SatoriMahjong;
import cn.satori.mahjong.protocol.RoundedTileMesh;
import cn.satori.mahjong.protocol.TableCenter;
import cn.satori.mahjong.protocol.TableScene;
import cn.satori.mahjong.protocol.TileGeometry;
import cn.satori.mahjong.protocol.TileGlass;
import cn.satori.mahjong.protocol.TileLighting;
import cn.satori.mahjong.protocol.TileOcclusion;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

//? if <1.21.9 {
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL32;
import org.lwjgl.system.MemoryStack;
//?}
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.*;
import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Frame-local presentation only. Shader packs finish the room before these depth-tested tiles. */
public final class TableTilePass {
    private static final TableStickModel STICKS = new TableStickModel();
    private static final TableRackModel RACK = new TableRackModel();
    static final ResourceLocation WHITE_TEX = SatoriMahjong.id("textures/misc/white.png");
    private static final Comparator<GlassTile> FAR_TO_NEAR =
            Comparator.comparingDouble((GlassTile tile) -> tile.distanceSquared).reversed();

    private static final ResourceLocation[] SIDE_TEX = {
            SatoriMahjong.id("textures/block/furniture/web_tile_px.png"),
            SatoriMahjong.id("textures/block/furniture/web_tile_nx.png"),
            SatoriMahjong.id("textures/block/furniture/web_tile_py.png"),
            SatoriMahjong.id("textures/block/furniture/web_tile_ny.png"),
            SatoriMahjong.id("textures/block/furniture/web_tile_blank.png"),
            SatoriMahjong.id("textures/block/furniture/web_tile_back.png")
    };
    //? if >=1.21.9 {
    /*private static final ResourceLocation[] FACE_TEX = new ResourceLocation[46];
    private static final ResourceLocation[] VOID_FACE_TEX = new ResourceLocation[27];
    private static final ResourceLocation[] HONGQUE_TEX = new ResourceLocation[150];
    private static final Map<BlockPos, TileOcclusion> OCCLUSION = new WeakHashMap<>();

    static {
        for (int i = 0; i < FACE_TEX.length; i++) FACE_TEX[i] = SatoriMahjong.id("textures/tiles/" + i + ".png");
        for (int i = 0; i < VOID_FACE_TEX.length; i++) VOID_FACE_TEX[i] = SatoriMahjong.id("textures/tiles/void/" + i + ".png");
        for (int i = 0; i < HONGQUE_TEX.length; i++) {
            String tex = cn.salasasa.platform.HongqueTiles.texture(1000 + i);
            if (tex != null) HONGQUE_TEX[i] = SatoriMahjong.id(tex);
        }
    }

    public static void beginFrame() {}
    public static void render() {}
    public static void close() { clearWorld(); }
    static void clearWorld() { OCCLUSION.clear(); }

    static void submitTiles(
            BlockPos pos, List<TableScene.Tile> tiles, float rotation, TableCenter center, int rackViewer,
            PoseStack pose, SubmitBufferSource buffers, int packedLight) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || tiles.isEmpty()) {
            OCCLUSION.remove(pos);
            return;
        }

        for (var tile : tiles) TableTileShadows.render(tile, pose, buffers);

        var lamp = pose.last().pose().transformPosition(new Vector3f(0, 1.003f + TileLighting.height(), 0));
        var up = pose.last().pose().transformDirection(new Vector3f(0, 1, 0)).normalize();
        var mode = HandViewMode.current();
        var salasasa = SalasasaClient.INSTANCE;
        if (mode.hasRack && SeatedCamera.active() && rackViewer >= 0) {
            renderRack(rackViewer, mode, tiles, pose, buffers, lamp, up);
        }

        List<List<RoundedTileMesh.Vertex>> meshFaces = RoundedTileMesh.faces();
        int tileLight = RenderCompat.tableTileLight(packedLight);
        var visibility = tiles.stream().anyMatch(tile -> TileGlass.isGlass(tile) || TileGeometry.isDarkProjection(tile))
                ? updateOcclusion(pos, tiles) : null;
        if (visibility == null) OCCLUSION.remove(pos);
        List<GlassTile> glass = new ArrayList<>();
        var scratch = new GlassLightingScratch();
        for (var tile : tiles) {
            if (!TileGeometry.isTileBody(tile)) {
                STICKS.render(tile, pose, buffers, lamp, up);
                continue;
            }
            boolean voidTile =
                    center != null
                            && center.ruleMode().equals("sichuan")
                            && tile.key().startsWith("hand-")
                            && tile.face() >= 0
                            && tile.face() < 27
                            && center.seats().get(tile.seat()).voidSuit() == tile.face() / 9;
            int style = salasasa.board.active && pos.equals(salasasa.pos)
                    ? salasasa.board.presentation.style(tile)
                    : WorldLocalBoards.hint(mc.level.dimension(), pos, tile);
            if (TileGlass.isGlass(tile)) {
                Matrix4f matrix = new Matrix4f(pose.last().pose()).mul(TileGeometry.localTransform(tile));
                glass.add(new GlassTile(matrix, resolveFaceTex(tile, voidTile), tintForStyle(style), tileLight,
                        lamp, up, visibility.tileValues(tile.key()), TileGeometry.isProjection(tile)));
                continue;
            }
            if (TileGeometry.isDarkProjection(tile)) {
                Matrix4f matrix = new Matrix4f(pose.last().pose()).mul(TileGeometry.localTransform(tile));
                emitDarkProjection(buffers, matrix, lamp, visibility.tileValues(tile.key()), tileLight, scratch);
                continue;
            }
            ResourceLocation faceTex = resolveFaceTex(tile, voidTile);
            int tint = tintForStyle(style);

            pose.pushPose();
            pose.mulPose(TileGeometry.localTransform(tile));
            var mat = pose.last();
            for (int side = 0; side < 6; side++) {
                var vc = buffers.getBuffer(RenderCompat.entitySolid(side == 4 ? faceTex : SIDE_TEX[side]));
                for (var v : meshFaces.get(side)) {
                    vc.addVertex(mat, v.x(), v.y(), v.z())
                            .setColor(tint)
                            .setUv(v.u(), v.v())
                            .setOverlay(OverlayTexture.NO_OVERLAY)
                            .setLight(tileLight)
                            .setNormal(mat, v.nx(), v.ny(), v.nz());
                }
            }
            pose.popPose();
        }
        buffers.collectGlass(glass);
    }

    static void recordGlassTiles(RenderBuffers buffers, List<GlassTile> glass) {
        if (glass.isEmpty()) return;
        glass.sort(FAR_TO_NEAR);
        var prints = new LinkedHashMap<ResourceLocation, List<GlassTile>>();
        for (var item : glass) {
            prints.computeIfAbsent(item.faceTex, ignored -> new ArrayList<>()).add(item);
        }
        prints.forEach((texture, tiles) -> buffers.submitGlass(RenderCompat.tileGlassInner(texture), false, out -> {
            var scratch = new GlassLightingScratch();
            for (var item : tiles) submitGlassInner(out, item, scratch);
        }));
        buffers.submitGlass(RenderCompat.tileGlassShell(WHITE_TEX), true, out -> {
            var scratch = new GlassLightingScratch();
            for (var item : glass) submitGlassShell(out, item, scratch);
        });
    }

    private static ResourceLocation resolveFaceTex(TableScene.Tile tile, boolean voidTile) {
        int face = cn.satori.mahjong.protocol.WashizuTiles.baseFace(tile.face());
        int hongque = face - 1000;
        if (hongque >= 0 && hongque < HONGQUE_TEX.length && HONGQUE_TEX[hongque] != null) {
            return HONGQUE_TEX[hongque];
        }
        if (face >= 0 && face < FACE_TEX.length
                && !(face == 37 && tile.key().startsWith("meld-"))) {
            return voidTile && face < VOID_FACE_TEX.length ? VOID_FACE_TEX[face] : FACE_TEX[face];
        }
        return SIDE_TEX[4];
    }
    *///?} else {
    private record Table(
            BlockPos pos, List<TableScene.Tile> tiles, float rotation, TableCenter center, int rackViewer) {}

    private static final Map<BlockPos, Table> TABLES = new LinkedHashMap<>();
    private static final SequencedMap<RenderType, ByteBufferBuilder> BUFFERS = new LinkedHashMap<>();
    private static final ByteBufferBuilder SHARED = new ByteBufferBuilder(16384);
    private static final MultiBufferSource.BufferSource SOURCE =
            MultiBufferSource.immediateWithBuffers(BUFFERS, SHARED);
    private static TableTileInstances instances;
    private static TableGlassInstances glassInstances;
    private static final Map<BlockPos, TileOcclusion> OCCLUSION = new HashMap<>();
    private static final MultiBufferSource BATCHED =
            type -> {
                BUFFERS.computeIfAbsent(type, key -> new ByteBufferBuilder(16384));
                return SOURCE.getBuffer(type);
            };

    private record TextureState(int activeUnit, int cachedUnit, int[] bindings, int[] shaderSlots) {
        private static final int SHADER_SLOTS = 12;

        static TextureState capture() {
            int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            int cached = GlStateManager._getActiveTexture();
            int[] slots = new int[SHADER_SLOTS];
            int[] bindings = new int[SHADER_SLOTS + 1];
            bindings[SHADER_SLOTS] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            try {
                for (int i = 0; i < slots.length; i++) {
                    slots[i] = RenderSystem.getShaderTexture(i);
                    GL13.glActiveTexture(GL13.GL_TEXTURE0 + i);
                    bindings[i] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
                }
            } finally {
                GL13.glActiveTexture(active);
            }
            return new TextureState(active, cached, bindings, slots);
        }

        void restore() {
            try {
                for (int i = 0; i < shaderSlots.length; i++) {
                    RenderSystem.setShaderTexture(i, shaderSlots[i]);
                    restoreBinding(GL13.GL_TEXTURE0 + i, bindings[i]);
                }
            } finally {
                try {
                    restoreBinding(activeUnit, bindings[SHADER_SLOTS]);
                } finally {
                    restoreActiveTexture(activeUnit, cachedUnit);
                }
            }
        }
    }

    private static boolean cachedTextureUnit(int unit) {
        return unit >= GL13.GL_TEXTURE0 && unit < GL13.GL_TEXTURE0 + TextureState.SHADER_SLOTS;
    }

    static void restoreBinding(int unit, int texture) {
        restoreBinding(unit, texture, GlStateManager::_activeTexture, GlStateManager::_bindTexture,
                GL13::glActiveTexture, id -> GL11.glBindTexture(GL11.GL_TEXTURE_2D, id));
    }

    static void restoreBinding(int unit, int texture, java.util.function.IntConsumer activateCached,
            java.util.function.IntConsumer bindCached, java.util.function.IntConsumer activateRaw,
            java.util.function.IntConsumer bindRaw) {
        if (cachedTextureUnit(unit)) activateCached.accept(unit);
        activateRaw.accept(unit);
        if (cachedTextureUnit(unit)) bindCached.accept(texture);
        bindRaw.accept(texture);
    }

    static void restoreActiveTexture(int active, int cached) {
        restoreActiveTexture(active, cached, GlStateManager::_activeTexture, GL13::glActiveTexture);
    }

    static void restoreActiveTexture(int active, int cached, java.util.function.IntConsumer activateCached,
            java.util.function.IntConsumer activateRaw) {
        if (cachedTextureUnit(active)) activateCached.accept(active);
        // High units are selected directly. Keep Minecraft's tracked slot in its own range.
        else if (cachedTextureUnit(cached)) activateCached.accept(cached);
        activateRaw.accept(active);
    }

    static void restoreVertexArray(int vao) {
        restoreVertexArray(vao, BufferUploader::invalidate, GL30::glBindVertexArray);
    }

    static void restoreVertexArray(int vao, Runnable invalidateUploader, java.util.function.IntConsumer bind) {
        invalidateUploader.run();
        bind.accept(vao);
    }

    private record UniformBinding(int index, int buffer, long start, long size) {
        static UniformBinding capture(int index) {
            return new UniformBinding(index, GL30.glGetIntegeri(GL31.GL_UNIFORM_BUFFER_BINDING, index),
                    GL32.glGetInteger64i(GL31.GL_UNIFORM_BUFFER_START, index),
                    GL32.glGetInteger64i(GL31.GL_UNIFORM_BUFFER_SIZE, index));
        }

        void restore() {
            if (buffer == 0 || size == 0) GL30.glBindBufferBase(GL31.GL_UNIFORM_BUFFER, index, buffer);
            else GL30.glBindBufferRange(GL31.GL_UNIFORM_BUFFER, index, buffer, start, size);
        }
    }

    public static void beginFrame() {
        TABLES.clear();
        if (instances != null) instances.beginFrame();
    }

    static void clearWorld() {
        beginFrame();
        OCCLUSION.clear();
    }

    static void collect(
            BlockPos pos, List<TableScene.Tile> tiles, float rotation, TableCenter center, int rackViewer) {
        TABLES.put(pos.immutable(), new Table(pos.immutable(), tiles, rotation, center, rackViewer));
    }

    public static void render() {
        var mc = Minecraft.getInstance();
        HandTilePicker.setProjectionMatrix(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix());
        if (mc.level == null || TABLES.isEmpty()) {
            OCCLUSION.clear();
            return;
        }
        OCCLUSION.keySet().retainAll(TABLES.keySet());
        var camera = mc.gameRenderer.getMainCamera();
        var eye = camera.getPosition();
        var pose = new PoseStack();
        pose.mulPose(camera.rotation().conjugate(new Quaternionf()));
        var renderBuffers = RenderBuffers.of(BATCHED, mc.font);
        List<GlassTile> glass = new ArrayList<>();
        var scratch = new GlassLightingScratch();
        float[] savedColor = RenderSystem.getShaderColor().clone();
        var savedShader = RenderSystem.getShader();
        int savedProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int savedVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int savedArrayBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int savedUniformBuffer = GL11.glGetInteger(GL31.GL_UNIFORM_BUFFER_BINDING);
        var savedInstances = UniformBinding.capture(0);
        var savedVisibility = UniformBinding.capture(1);
        var savedSamplers = TableTileInstances.SamplerBindings.capture();
        var savedTextures = TextureState.capture();
        boolean savedDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean savedBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean savedCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean savedDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int savedColorMask = colorMask();
        int savedDepthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        int blendRgb = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
        int blendAlpha = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        try {
            restoreActiveTexture(GL13.GL_TEXTURE0, savedTextures.cachedUnit());
            for (var table : TABLES.values()) {
                pose.pushPose();
                pose.translate(
                        table.pos.getX() + .5 - eye.x,
                        table.pos.getY() - eye.y,
                        table.pos.getZ() + .5 - eye.z);
                pose.mulPose(Axis.YP.rotationDegrees(table.rotation));
                for (var tile : table.tiles) TableTileShadows.render(tile, pose, renderBuffers);
                pose.popPose();
            }
            SOURCE.endBatch();
            for (var table : TABLES.values()) {
                pose.pushPose();
                pose.translate(
                        table.pos.getX() + .5 - eye.x,
                        table.pos.getY() - eye.y,
                        table.pos.getZ() + .5 - eye.z);
                pose.mulPose(Axis.YP.rotationDegrees(table.rotation));
                var lamp =
                        pose.last()
                                .pose()
                                .transformPosition(
                                        new Vector3f(0, 1.003f + TileLighting.height(), 0));
                var up = pose.last().pose().transformDirection(new Vector3f(0, 1, 0)).normalize();
                var visibility = updateOcclusion(table.pos, table.tiles);
                int light = RenderCompat.tableTileLight(
                        net.minecraft.client.renderer.LevelRenderer.getLightColor(mc.level, table.pos.above()));
                var mode = HandViewMode.current();
                var salasasa = SalasasaClient.INSTANCE;
                if (mode.hasRack && SeatedCamera.active() && table.rackViewer >= 0) {
                    renderRack(table.rackViewer, mode, table.tiles, pose, renderBuffers, lamp, up);
                }
                for (var tile : table.tiles) {
                    if (!TileGeometry.isTileBody(tile)) {
                        STICKS.render(tile, pose, renderBuffers, lamp, up);
                        continue;
                    }
                    boolean voidTile =
                            table.center != null
                                    && table.center.ruleMode().equals("sichuan")
                                    && tile.key().startsWith("hand-")
                                    && tile.face() >= 0
                                    && tile.face() < 27
                                    && table.center.seats().get(tile.seat()).voidSuit()
                                            == tile.face() / 9;
                    int style = salasasa.board.active && table.pos.equals(salasasa.pos)
                            ? salasasa.board.presentation.style(tile)
                            : WorldLocalBoards.hint(mc.level.dimension(), table.pos, tile);
                    Matrix4f matrix = new Matrix4f(pose.last().pose()).mul(TileGeometry.localTransform(tile));
                    if (TileGlass.isGlass(tile)) {
                        glass.add(new GlassTile(matrix, TableTileInstances.faceTexture(tile, voidTile),
                                tintForStyle(style), light, lamp, up, visibility.tileValues(tile.key()),
                                TileGeometry.isProjection(tile)));
                    } else if (TileGeometry.isDarkProjection(tile)) {
                        emitDarkProjection(renderBuffers, matrix, lamp, visibility.tileValues(tile.key()), light, scratch);
                    } else {
                        if (instances == null) instances = new TableTileInstances();
                        instances.add(tile, matrix, lamp, up, voidTile, visibility, style);
                    }
                }
                pose.popPose();
            }
            SOURCE.endBatch();
            if (instances != null) instances.draw();
            renderGlass(renderBuffers, glass);
        } finally {
            TABLES.clear();
            try {
                restoreVertexArray(savedVao);
                RenderSystem.setShader(() -> savedShader);
                GL20.glUseProgram(savedProgram);
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, savedArrayBuffer);
                savedInstances.restore();
                savedVisibility.restore();
                GL15.glBindBuffer(GL31.GL_UNIFORM_BUFFER, savedUniformBuffer);
            } finally {
                try {
                    RenderSystem.setShaderColor(savedColor[0], savedColor[1], savedColor[2], savedColor[3]);
                    RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
                    GL20.glBlendEquationSeparate(blendRgb, blendAlpha);
                    RenderSystem.depthMask(savedDepthMask);
                    RenderSystem.colorMask((savedColorMask & 1) != 0, (savedColorMask & 2) != 0,
                            (savedColorMask & 4) != 0, (savedColorMask & 8) != 0);
                    RenderSystem.depthFunc(savedDepthFunc);
                    if (savedDepthTest) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
                    if (savedBlend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
                    if (savedCull) RenderSystem.enableCull(); else RenderSystem.disableCull();
                } finally {
                    try {
                        savedSamplers.restore();
                    } finally {
                        savedTextures.restore();
                    }
                }
            }
        }
    }

    private static int colorMask() {
        try (var stack = MemoryStack.stackPush()) {
            var mask = stack.malloc(4);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, mask);
            int result = 0;
            for (int i = 0; i < 4; i++) if (mask.get(i) != 0) result |= 1 << i;
            return result;
        }
    }

    /** Draw every depth-writing print before blending any of the shells. */
    private static void renderGlass(RenderBuffers buffers, List<GlassTile> glass) {
        if (glass.isEmpty()) return;
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        recordGlassTiles(buffers, glass, SOURCE::endBatch, sorted -> {
            if (glassInstances == null) glassInstances = TableGlassInstances.create();
            glassInstances.draw(sorted);
        });
    }

    static void recordGlassTiles(RenderBuffers buffers, List<GlassTile> glass,
            Runnable afterInners, java.util.function.Consumer<List<GlassTile>> shells) {
        if (glass.isEmpty()) return;
        glass.sort(FAR_TO_NEAR);
        var scratch = new GlassLightingScratch();
        for (var item : glass) {
            var out = buffers.getBuffer(RenderCompat.tileGlassInner(item.faceTex));
            submitGlassInner(out, item, scratch);
        }
        afterInners.run();
        shells.accept(glass);
    }

    public static void close() {
        clearWorld();
        BUFFERS.values().forEach(ByteBufferBuilder::close);
        BUFFERS.clear();
        SHARED.close();
        if (instances != null) {
            instances.close();
            instances = null;
        }
        if (glassInstances != null) {
            glassInstances.close();
            glassInstances = null;
        }
    }
    //?}

    private static TileOcclusion updateOcclusion(BlockPos pos, List<TableScene.Tile> tiles) {
        var visibility = OCCLUSION.computeIfAbsent(pos, key -> new TileOcclusion());
        visibility.updateTable(tiles);
        return visibility;
    }

    record ShellVertex(RoundedTileMesh.Vertex geometry, float roughness, float coating) {}

    /** Sample the linear surface-map channels once at the rounded mesh vertices. */
    static final class GlassSurfaces {
        static final List<List<ShellVertex>> FACES = load();

        private static List<List<ShellVertex>> load() {
            String[] sides = {"px", "nx", "py", "ny", "blank", "back"};
            var faces = new ArrayList<List<ShellVertex>>(sides.length);
            for (int side = 0; side < sides.length; side++) {
                String path = "/assets/satori_mahjong/textures/block/furniture/web_tile_" + sides[side] + "_surface.png";
                try (var input = TableTilePass.class.getResourceAsStream(path)) {
                    var image = ImageIO.read(Objects.requireNonNull(input, path));
                    var vertices = new ArrayList<ShellVertex>();
                    for (var vertex : RoundedTileMesh.faces().get(side)) {
                        int x = Math.round(Math.clamp(vertex.u(), 0f, 1f) * (image.getWidth() - 1));
                        int y = Math.round(Math.clamp(vertex.v(), 0f, 1f) * (image.getHeight() - 1));
                        int material = image.getRGB(x, y);
                        vertices.add(new ShellVertex(vertex, (material >> 16 & 255) / 255f, (material >> 8 & 255) / 255f));
                    }
                    faces.add(List.copyOf(vertices));
                } catch (IOException error) {
                    throw new UncheckedIOException(path, error);
                }
            }
            return List.copyOf(faces);
        }
    }

    static final class GlassTile {
        final Matrix4f matrix;
        final Matrix3f normalMatrix;
        final ResourceLocation faceTex;
        final int tint, light;
        final Vector3f lamp, up;
        final TileOcclusion.Visibility[] visibility;
        final float distanceSquared;
        final boolean viewedFromBack, projection;

        GlassTile(Matrix4f matrix, ResourceLocation faceTex, int tint, int light,
                  Vector3f lamp, Vector3f up, TileOcclusion.Visibility[] visibility, boolean projection) {
            this.matrix = matrix;
            this.faceTex = faceTex;
            this.tint = tint;
            this.light = light;
            this.lamp = lamp;
            this.up = up;
            this.visibility = visibility;
            this.projection = projection;
            float x = matrix.m30(), y = matrix.m31(), z = matrix.m32();
            distanceSquared = x * x + y * y + z * z;
            normalMatrix = new Matrix3f(matrix).invert();
            // The origin in tile space is the inverse linear transform of the negated translation.
            viewedFromBack = x * normalMatrix.m02() + y * normalMatrix.m12() + z * normalMatrix.m22() > 0;
            normalMatrix.transpose();
        }

        GlassTile(Matrix4f matrix, ResourceLocation faceTex, int tint) {
            this(matrix, faceTex, tint, RenderCompat.TILE_STUDIO_LIGHT,
                    new Vector3f(0, 3, 0), new Vector3f(0, 1, 0), null, false);
        }

        TileOcclusion.Visibility faceValues(int side) {
            return visibility == null ? null : visibility[side];
        }
    }

    static final class GlassLightingScratch {
        final Vector3f normal = new Vector3f();
        final Vector3f point = new Vector3f();
        final Vector3f view = new Vector3f();
        final Vector3f toLamp = new Vector3f();

        int tint(int color, float printed, Vector3f lamp, TileOcclusion.Visibility value, float u, float v) {
            float facing = normal.dot(lamp.sub(point, toLamp).normalize());
            return TileLighting.resinTint(color, printed, facing,
                    value == null ? 1 : value.ambient(u, v), value == null ? 1 : value.direct(u, v));
        }
    }

    private static int tintForStyle(int style) {
        if ((style & 32) != 0) return 0xFF767676;
        if ((style & 64) != 0) return 0xFF7AAEFF;
        if ((style & 1) != 0) return 0xFF8C8C8C;
        if ((style & 16) != 0) return 0xFFFF8C8C;
        if ((style & 4) != 0) return 0xFFA3E3FF;
        if ((style & 8) != 0) return 0xFFDDF4FF;
        if ((style & 2) != 0) return 0xFFFFE8B0;
        return 0xFFFFFFFF;
    }

    /** Both renderers use the same opaque, matte faces and the same per-vertex visibility. */
    static void emitDarkProjection(RenderBuffers buffers, Matrix4f matrix, Vector3f lamp,
                                   TileOcclusion.Visibility[] visibility, int light, GlassLightingScratch scratch) {
        var normalMatrix = new Matrix3f(matrix).invert().transpose();
        var faces = RoundedTileMesh.faces();
        for (int side = 0; side < faces.size(); side++) {
            boolean edge = side < 4;
            int tint = edge ? TileGlass.DARK_PROJECTION_SIDE_TINT : 0xFFFFFFFF;
            var out = buffers.getBuffer(RenderCompat.entitySolid(edge ? WHITE_TEX : SIDE_TEX[side]));
            for (var v : faces.get(side)) {
                var normal = normalMatrix.transform(scratch.normal.set(v.nx(), v.ny(), v.nz())).normalize();
                var point = matrix.transformPosition(scratch.point.set(v.x(), v.y(), v.z()));
                out.addVertex(point.x, point.y, point.z)
                        .setColor(scratch.tint(tint, 0, lamp, visibility[side], v.u(), v.v()))
                        .setUv(v.u(), v.v())
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(light)
                        .setNormal(normal.x, normal.y, normal.z);
            }
        }
    }

    /** Select the correctly oriented print for the camera-facing side. */
    private static void submitGlassInner(VertexConsumer vc, GlassTile glass, GlassLightingScratch scratch) {
        var values = glass.faceValues(TileGlass.shellSide(glass.viewedFromBack, true));
        var vertices = TileGlass.innerFaceQuads(glass.viewedFromBack);
        var normal = glass.normalMatrix.transform(scratch.normal.set(0, 0, glass.viewedFromBack ? -1 : 1)).normalize();
        for (int i = 0; i < vertices.size(); i++) {
            var v = vertices.get(i);
            var point = glass.matrix.transformPosition(scratch.point.set(v.x(), v.y(), v.z()));
            float facing = normal.dot(glass.lamp.sub(point, scratch.toLamp).normalize());
            int color = TileGlass.innerLitColor(glass.tint, glass.projection, facing,
                    values == null ? 1 : values.ambient(v.u(), v.v()),
                    values == null ? 1 : values.direct(v.u(), v.v()));
            vc.addVertex(point.x, point.y, point.z)
                    .setColor(color)
                    .setUv(v.u(), v.v())
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(glass.light)
                    .setNormal(normal.x, normal.y, normal.z);
        }
    }

    //? if >=1.21.9 {
    /*private static void submitGlassShell(VertexConsumer vc, GlassTile glass, GlassLightingScratch scratch) {
        var order = TileGlass.shellOrder();
        for (int slot = 0; slot < order.size(); slot++) {
            if (TileGlass.shellSlotVisible(slot, glass.viewedFromBack))
                submitGlassFace(vc, order.get(slot), glass, scratch);
        }
    }

    private static void submitGlassFace(VertexConsumer vc, int side, GlassTile glass, GlassLightingScratch scratch) {
        var normal = scratch.normal;
        var view = scratch.view;
        var point = scratch.point;
        var values = glass.faceValues(side);
        var vertices = GlassSurfaces.FACES.get(side);
        var up = glass.up;
        for (int i = 0; i < vertices.size(); i++) {
            var sample = vertices.get(i);
            var v = sample.geometry();
            glass.normalMatrix.transform(normal.set(v.nx(), v.ny(), v.nz())).normalize();
            glass.matrix.transformPosition(point.set(v.x(), v.y(), v.z())).negate(view);
            float nDotV = view.lengthSquared() > 1e-8f ? normal.dot(view.normalize()) : 1f;
            float reflectedUp = 2 * nDotV * normal.dot(up) - view.dot(up);
            float highlight = TileLighting.studioReflection(reflectedUp, sample.roughness());
            int tint = TileGlass.shellColor(side, nDotV, sample.roughness(), sample.coating(), highlight);
            int color = scratch.tint(tint, 0, glass.lamp, values, v.u(), v.v());
            // The shell pass is two-sided; fade the edge surfaces facing away from the eye.
            if (side < 4 && nDotV < 0f) color &= 0x00FFFFFF;
            vc.addVertex(point.x, point.y, point.z)
                    .setColor(color)
                    .setUv(.5f, .5f)
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(glass.light)
                    .setNormal(normal.x, normal.y, normal.z);
        }
    }
    *///?}

    private static void renderRack(
            int viewer, HandViewMode mode, List<TableScene.Tile> tiles,
            PoseStack pose, RenderBuffers buffers, Vector3f lamp, Vector3f up) {
        float angle = -viewer * (float) Math.PI / 2;
        float cos = (float) Math.cos(angle);
        float sin = (float) Math.sin(angle);
        float minAlong = Float.POSITIVE_INFINITY;
        float maxAlong = Float.NEGATIVE_INFINITY;
        float meldLeft = Float.POSITIVE_INFINITY;
        int handCount = 0;
        boolean hasDrawn = false;
        for (var t : tiles) {
            if (t.seat() != viewer) continue;
            float along = t.x() * cos + t.z() * sin;
            if (t.key().startsWith("hand-") && Math.abs(t.pitch() - mode.pitch) < 1f) {
                if (along < minAlong) minAlong = along;
                if (along > maxAlong) maxAlong = along;
                handCount++;
                if (t.key().endsWith("-drawn")) hasDrawn = true;
            } else if (t.key().startsWith("meld-")) {
                meldLeft = Math.min(meldLeft, along - TileGeometry.flatWidth(t.sideways()) * t.scale() / 2);
            }
        }
        if (handCount > 0 && minAlong <= maxAlong) {
            int standingCount = hasDrawn ? Math.max(1, handCount - 1) : handCount;
            float reservedSpan =
                    (standingCount - 1) * TileGeometry.HAND_PITCH
                            + TileGeometry.HAND_PITCH
                            + TileGeometry.WIDTH * 0.45f;
            float targetMax = Math.max(maxAlong, minAlong + reservedSpan);
            float leftPad = TileGeometry.WIDTH * 0.72f;
            float rightPad = TileGeometry.WIDTH * 0.78f;
            RACK.render(viewer, mode, minAlong - leftPad, targetMax + rightPad, meldLeft, pose, buffers, lamp, up);
        }
    }
}
