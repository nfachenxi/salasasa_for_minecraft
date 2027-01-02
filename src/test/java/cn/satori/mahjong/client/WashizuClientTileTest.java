package cn.satori.mahjong.client;

import static org.junit.jupiter.api.Assertions.*;

import cn.satori.mahjong.protocol.TableLayout;
import cn.satori.mahjong.protocol.TableScene;
import cn.satori.mahjong.protocol.TileGeometry;
import cn.satori.mahjong.protocol.WashizuTiles;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
//? if <1.21.9 {
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import java.util.HashMap;
import java.util.Map;
//?}
import org.junit.jupiter.api.Test;

class WashizuClientTileTest {
    private static final int FLAG = WashizuTiles.TRANSPARENT_BIT;

    //? if >=1.21.11 {
    /*private record Geometry(int order, net.minecraft.client.renderer.rendertype.RenderType type,
                            com.mojang.blaze3d.vertex.PoseStack pose,
                            net.minecraft.client.renderer.SubmitNodeCollector.CustomGeometryRenderer render) {
        List<Float> depths(List<Integer> alpha) {
            return depths(alpha, new ArrayList<>());
        }

        List<Float> depths(List<Integer> alpha, List<Integer> red) {
            var positions = new ArrayList<Float>();
            var consumer = (com.mojang.blaze3d.vertex.VertexConsumer) java.lang.reflect.Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class<?>[]{com.mojang.blaze3d.vertex.VertexConsumer.class},
                    (self, method, args) -> {
                        if (method.getName().equals("addVertex")) positions.add((Float) args[2]);
                        if (method.getName().equals("setColor")) {
                            alpha.add(args.length == 1 ? (Integer) args[0] >>> 24 : (Integer) args[3]);
                            red.add(args.length == 1 ? (Integer) args[0] >> 16 & 255 : (Integer) args[0]);
                        }
                        return self;
                    });
            render.render(pose.last(), consumer);
            return positions;
        }
    }

    @Test
    void glassSubmitsCarryOpaquePrintsAndOneOrderedShellBatch() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var face = net.minecraft.resources.ResourceLocation.parse("satori_mahjong:textures/tiles/4.png");
        var nearTable = new SubmitBufferSource();
        var farTable = new SubmitBufferSource();
        nearTable.collectGlass(List.of(glassAt(face, 2), glassAt(face, 4)));
        farTable.collectGlass(List.of(glassAt(face, 3), projectionAt(face, 5)));
        var geometry = new ArrayList<Geometry>();
        var collector = (net.minecraft.client.renderer.SubmitNodeCollector) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{net.minecraft.client.renderer.SubmitNodeCollector.class},
                (self, method, args) -> {
                    assertEquals("order", method.getName());
                    int order = (Integer) args[0];
                    return java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                            new Class<?>[]{net.minecraft.client.renderer.OrderedSubmitNodeCollector.class},
                            (ordered, submit, data) -> {
                                assertEquals("submitCustomGeometry", submit.getName());
                                geometry.add(new Geometry(order,
                                        (net.minecraft.client.renderer.rendertype.RenderType) data[1],
                                        (com.mojang.blaze3d.vertex.PoseStack) data[0],
                                        (net.minecraft.client.renderer.SubmitNodeCollector.CustomGeometryRenderer) data[2]));
                                return null;
                            });
                });
        SubmitBufferSource.collectWorldGlass(collector, () -> {
            nearTable.flush(collector);
            farTable.flush(collector);
            assertTrue(geometry.isEmpty(), "Glass must wait until both tables have submitted");
        });
        assertEquals(2, geometry.size());
        var ink = new ArrayList<Integer>();
        var print = geometry.getFirst();
        assertSame(RenderCompat.tileGlassInner(face), print.type());
        var red = new ArrayList<Integer>();
        var printPositions = print.depths(ink, red);
        assertTrue(java.util.Collections.min(red.subList(0, 4)) > java.util.Collections.max(red.subList(4, 16)));
        assertEquals(16, printPositions.size());
        for (int i = 0; i < 4; i++) {
            int depth = 5 - i;
            assertTrue(printPositions.subList(i * 4, i * 4 + 4).stream()
                    .allMatch(z -> Math.abs(z - depth + cn.satori.mahjong.protocol.TileGlass.INNER_Z) < 1e-5f));
        }
        assertEquals(java.util.Collections.nCopies(16, 255), ink);
        var shell = geometry.getLast();
        assertTrue(shell.order() > print.order());
        assertSame(RenderCompat.tileGlassShell(TableTilePass.WHITE_TEX), shell.type());
        assertFalse(shell.type().sortOnUpload());
        var alpha = new ArrayList<Integer>();
        var positions = shell.depths(alpha);
        int faceSize = TableTilePass.GlassSurfaces.FACES.getFirst().size();
        assertEquals(24 * faceSize, positions.size());
        for (int tile = 0; tile < 4; tile++) {
            int depth = 5 - tile;
            int start = tile * 6 * faceSize;
            int nearStart = start + 5 * faceSize;
            assertTrue(positions.subList(start, start + faceSize).stream().allMatch(z -> z > depth));
            assertTrue(positions.subList(nearStart, nearStart + faceSize).stream().allMatch(z -> z < depth));
            assertTrue(alpha.subList(nearStart, nearStart + faceSize).stream().allMatch(a -> a >= 40 && a <= 46));
        }

        geometry.clear();
        assertThrows(IllegalStateException.class, () -> SubmitBufferSource.collectWorldGlass(collector, () -> {
            nearTable.flush(collector);
            throw new IllegalStateException("aborted world submission");
        }));
        assertTrue(geometry.isEmpty());
        farTable.flush(collector);
        assertEquals(2, geometry.size());
        assertEquals(12 * faceSize, geometry.getLast().depths(new ArrayList<>()).size());
    }

    private static TableTilePass.GlassTile glassAt(net.minecraft.resources.ResourceLocation face, float z) {
        return new TableTilePass.GlassTile(new org.joml.Matrix4f().translation(0, 0, z), face, -1);
    }
    *///?}

    //? if <1.21.9 {
    @Test
    void unmanagedTextureUnitsSkipVanillaBindingCache() {
        int first = org.lwjgl.opengl.GL13.GL_TEXTURE0;
        for (int index : List.of(0, 11, 12, 23)) {
            int unit = first + index;
            var calls = new ArrayList<String>();
            TableTilePass.restoreBinding(unit, 31, value -> calls.add("cached unit " + value),
                    value -> calls.add("cached binding " + value), value -> calls.add("raw unit " + value),
                    value -> calls.add("raw binding " + value));
            assertEquals(index < 12
                    ? List.of("cached unit " + unit, "raw unit " + unit, "cached binding 31", "raw binding 31")
                    : List.of("raw unit " + unit, "raw binding 31"), calls);
            calls.clear();
            TableTilePass.restoreActiveTexture(unit, first + 2,
                    value -> calls.add("cached unit " + value), value -> calls.add("raw unit " + value));
            assertEquals(List.of("cached unit " + (index < 12 ? unit : first + 2), "raw unit " + unit), calls);
        }
    }

    @Test
    void restoringTheVaoInvalidatesTheVanillaImmediateBufferFirst() {
        var operations = new ArrayList<String>();
        TableTilePass.restoreVertexArray(42, () -> operations.add("invalidate"), vao -> operations.add("bind " + vao));
        assertEquals(List.of("invalidate", "bind 42"), operations);
    }

    @Test
    void failedGlassInitializationReleasesEveryAcquiredResourceInReverseOrder() {
        var released = new ArrayList<String>();
        var failure = new IllegalStateException("allocation failed");
        var cleanup = new IllegalStateException("cleanup failed");
        var actual = assertThrows(IllegalStateException.class, () ->
                TableGlassInstances.Resources.initialize(resources -> {
                    resources.own("program", released::add);
                    resources.own("UBO", released::add);
                    resources.own("VAO", released::add);
                    resources.own("VBO", id -> {
                        released.add(id);
                        throw cleanup;
                    });
                    resources.own("native staging memory", released::add);
                    throw failure;
                }));
        assertSame(failure, actual);
        assertArrayEquals(new Throwable[]{cleanup}, actual.getSuppressed());
        assertEquals(List.of("native staging memory", "VBO", "VAO", "UBO", "program"), released);

        var resources = TableGlassInstances.Resources.initialize(scope -> {
            scope.own("successful program", released::add);
            return scope;
        });
        assertEquals(5, released.size());
        resources.close();
        resources.close();
        assertEquals(6, released.size());
        assertEquals("successful program", released.getLast());
    }

    @Test
    void coreGl32WithoutSamplerExtensionUsesTextureObjectSampling() {
        var legacy = TableTileInstances.SamplerBindings.capture(TableTileInstances.supportsSamplers(false, false),
                unit -> fail("OpenGL 3.2 without the extension must not query a sampler"));
        legacy.restore((unit, sampler) -> fail("OpenGL 3.2 without the extension must not bind a sampler"));
        for (boolean core : List.of(false, true)) {
            var queried = new ArrayList<Integer>();
            var rebound = new ArrayList<Integer>();
            var supported = TableTileInstances.SamplerBindings.capture(TableTileInstances.supportsSamplers(core, !core), unit -> {
                queried.add(unit);
                return 7 + unit;
            });
            supported.restore((unit, sampler) -> rebound.addAll(List.of(unit, sampler)));
            assertEquals(List.of(0, 1), queried);
            assertEquals(List.of(0, 7, 1, 8), rebound);
        }
    }

    private static final class LegacyVertex {
        final RenderType type;
        final float x, y, z;
        float alpha = -1f;
        int red;

        LegacyVertex(RenderType type, float x, float y, float z) {
            this.type = type;
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    private record LegacyFlush(String phase) {}

    private static final class LegacyRecorder implements RenderBuffers {
        final List<Object> events = new ArrayList<>();
        final Map<RenderType, LegacyConsumer> buffers = new HashMap<>();

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return buffers.computeIfAbsent(type, key -> new LegacyConsumer(key, this));
        }

        @Override
        public void drawText(PoseStack pose, Component text, float x, float y, int color, boolean dropShadow,
                             Font.DisplayMode mode, int bgColor, int light) {}
    }

    private static final class LegacyConsumer implements VertexConsumer {
        final RenderType type;
        final LegacyRecorder owner;
        LegacyVertex current;

        LegacyConsumer(RenderType type, LegacyRecorder owner) {
            this.type = type;
            this.owner = owner;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            current = new LegacyVertex(type, x, y, z);
            owner.events.add(current);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            if (current != null) {
                current.alpha = a / 255f;
                current.red = r;
            }
            return this;
        }

        @Override
        public VertexConsumer setColor(int argb) {
            return setColor((argb >> 16) & 255, (argb >> 8) & 255, argb & 255, (argb >>> 24) & 255);
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }

    @Test
    void legacyGlassPathFlushesPrintsOnceBeforeSortedInstances() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var face = net.minecraft.resources.ResourceLocation.parse("satori_mahjong:textures/tiles/4.png");
        var near = new TableTilePass.GlassTile(new Matrix4f().translation(0, 0, -2), face, -1);
        var far = projectionAt(face, 5);
        var recorder = new LegacyRecorder();
        TableTilePass.recordGlassTiles(recorder, new ArrayList<>(List.of(near, far)),
                () -> recorder.events.add(new LegacyFlush("inner")),
                sorted -> recorder.events.add(List.copyOf(sorted)));
        assertEquals(10, recorder.events.size());
        assertEquals(new LegacyFlush("inner"), recorder.events.get(8));
        assertEquals(List.of(far, near), recorder.events.get(9));
        assertTrue(far.viewedFromBack);
        assertFalse(near.viewedFromBack);

        var innerType = RenderCompat.tileGlassInner(face);
        float[] depths = {5f, -2f};
        for (int tile = 0; tile < depths.length; tile++) {
            for (int i = 0; i < 4; i++) {
                var vertex = (LegacyVertex) recorder.events.get(tile * 4 + i);
                assertSame(innerType, vertex.type);
                assertEquals(1f, vertex.alpha, 1e-6f);
                float inset = cn.satori.mahjong.protocol.TileGlass.INNER_Z;
                assertEquals(depths[tile] + (tile == 0 ? -inset : inset), vertex.z, 1e-5f);
            }
        }
        for (int i = 0; i < 4; i++) {
            assertTrue(((LegacyVertex) recorder.events.get(i)).red > ((LegacyVertex) recorder.events.get(4 + i)).red);
        }
        var empty = new LegacyRecorder();
        TableTilePass.recordGlassTiles(empty, List.of(), () -> fail("empty inner flush"), sorted -> fail("empty draw"));
        assertTrue(empty.events.isEmpty());
    }

    @Test
    void legacyStaticMeshKeepsBackAndSidesBeforeTheSelectedPrintFace() {
        for (boolean back : List.of(false, true)) {
            var sides = new ArrayList<Integer>();
            for (int slot = 0; slot < cn.satori.mahjong.protocol.TileGlass.shellOrder().size(); slot++) {
                int code = TableGlassInstances.faceCode(slot);
                int orientation = code % 3 - 1;
                if (orientation * (back ? 1 : -1) >= 0) sides.add(code / 3);
            }
            assertEquals(back ? List.of(4, 0, 1, 2, 3, 5) : List.of(0, 1, 2, 3, 4), sides);
        }
    }
    //?}

    private static TableTilePass.GlassTile projectionAt(net.minecraft.resources.ResourceLocation face, float z) {
        return new TableTilePass.GlassTile(new org.joml.Matrix4f().translation(0, 0, z), face, -1,
                RenderCompat.TILE_STUDIO_LIGHT, new org.joml.Vector3f(0, 3, 0), new org.joml.Vector3f(0, 1, 0),
                null, true);
    }

    @Test
    void holeCaptionsAndSixDigitScoresClearEachOtherInEveryLanguageAndSeat() throws Exception {
        for (String locale : List.of("zh_cn", "en_us", "ja_jp")) {
            var path = "/assets/satori_mahjong/lang/" + locale + ".json";
            try (var input = getClass().getResourceAsStream(path)) {
                assertNotNull(input, path);
                var lang = JsonParser.parseReader(new java.io.InputStreamReader(input,
                        java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                String wind = lang.get("salasasa.center.wind.0").getAsString();
                var captions = List.of(
                        TableCenterRenderer.holeCaption(lang.get("salasasa.center.riichi_hand").getAsString()
                                .formatted(wind, 4), -1),
                        TableCenterRenderer.holeCaption(lang.get("salasasa.center.left").getAsString().formatted(67), 1),
                        TableCenterRenderer.holeCaption(lang.get("salasasa.center.counters").getAsString().formatted(99, 99), 0));
                for (int viewer = 0; viewer < 4; viewer++) {
                    var placements = new ArrayList<org.joml.Vector4f>();
                    for (var caption : captions) placements.add(labelBounds(List.of(caption), viewer));
                    for (int seat = 0; seat < 4; seat++) {
                        var score = TableCenterRenderer.holeScore(seat % 2 == 0 ? 100000 : -999999);
                        placements.add(labelBounds(score, seat));
                    }
                    for (int i = 0; i < placements.size(); i++) {
                        var a = placements.get(i);
                        for (int j = i + 1; j < placements.size(); j++) {
                            var b = placements.get(j);
                            assertTrue(a.y < b.x || b.y < a.x || a.w < b.z || b.w < a.z,
                                    () -> locale + ": " + a + " overlaps " + b);
                        }
                    }
                }
            }
        }
    }

    private static org.joml.Vector4f labelBounds(List<TableCenterGlyphs.Label> labels, int seat) {
        var bounds = new org.joml.Vector4f(Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY,
                Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY);
        var turn = new org.joml.Matrix4f().rotateY((float) Math.toRadians(seat * 90));
        for (var label : labels) {
            float halfWidth = TableCenterGlyphs.quadWidth(label.value(), label.size()) / 2;
            float halfHeight = TableCenterGlyphs.quadHalfHeight(label.size());
            for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1}) {
                var point = turn.transformPosition(new org.joml.Vector3f(label.x() + x * halfWidth, 0,
                        label.z() + z * halfHeight));
                bounds.x = Math.min(bounds.x, point.x);
                bounds.y = Math.max(bounds.y, point.x);
                bounds.z = Math.min(bounds.z, point.z);
                bounds.w = Math.max(bounds.w, point.z);
            }
        }
        return bounds;
    }

    @Test
    void guiTileStripsTransparentBitBeforeTextureLookup() {
        assertEquals(5, GuiTile.normalizedFace(5 | FLAG));
        assertEquals(37, GuiTile.normalizedFace(37 | FLAG));
        assertEquals(5, GuiTile.normalizedFace(5));
        assertTrue(GuiTile.isTransparentTile(5 | FLAG));
        assertTrue(GuiTile.isTransparentTile(37 | FLAG));
        assertFalse(GuiTile.isTransparentTile(5));
    }

    private static JsonObject snapshot() {
        return JsonParser.parseString("""
                {"sub_rule":"riichi/washizu","washizu_blood_rules":true,"washizu_blood_limit_cc":2000,
                 "view_player_index":1,"action_tick":10,
                 "players_info":[{"player_index":1,"blood_rules":true,"blood_cc":1400}]}
                """).getAsJsonObject();
    }

    private static JsonObject settlement(int tick, int blood, int delta) {
        return JsonParser.parseString("""
                {"blood_rules":true,"action_tick":%s,
                 "blood_cc":{"1":%s,"2":125},"blood_delta_cc":{"1":%s,"2":-200}}
                """.formatted(tick, blood, delta)).getAsJsonObject();
    }

    @Test
    void bloodAnimationsDeduplicateEventsAndDoNotReplayReconnectSnapshots() {
        var animation = new WashizuBloodAnimation();
        var snapshot = snapshot();
        snapshot.addProperty("blood_event_seq", 40);
        animation.snapshot(snapshot, false, 0, null);
        var impacts = new java.util.ArrayList<WashizuBloodAnimation.Impact>();
        WashizuBloodAnimation.Draw draw = (seat, delta, impact) -> {
            if (seat == 1) impacts.add(impact);
        };

        var light = settlement(11, 1401, 501);
        light.addProperty("blood_event_seq", 41);
        light.add("blood_event_delta_cc", JsonParser.parseString("{\"1\":1}"));
        animation.result(light, 100, draw);
        assertEquals(1400f, animation.displayed(1, 100));
        assertTrue(animation.displayed(1, 300) > 1400f);
        snapshot.addProperty("blood_event_seq", 41);
        snapshot.getAsJsonArray("players_info").get(0).getAsJsonObject().addProperty("blood_cc", 1401);
        animation.snapshot(snapshot, false, 300, null);
        animation.result(light, 310, draw);
        assertTrue(animation.displayed(1, 310) < 1401f, "duplicate snapshot must preserve the ongoing interpolation");
        assertEquals(1401f, animation.displayed(1, 700));

        var warning = settlement(12, 1500, 99);
        warning.addProperty("blood_event_seq", 42);
        animation.result(warning, 710, draw);
        var medium = settlement(13, 1900, 400);
        medium.addProperty("blood_event_seq", 43);
        animation.result(medium, 1200, draw);
        assertEquals(java.util.List.of(WashizuBloodAnimation.Impact.LIGHT, WashizuBloodAnimation.Impact.HEAVY,
                WashizuBloodAnimation.Impact.MEDIUM), impacts);

        animation.clear();
        snapshot.addProperty("blood_event_seq", 43);
        snapshot.getAsJsonArray("players_info").get(0).getAsJsonObject().addProperty("blood_cc", 1900);
        animation.snapshot(snapshot, false, 1500, null);
        animation.result(warning, 1501, draw);
        animation.result(medium, 1502, draw);
        assertEquals(1900f, animation.displayed(1, 1502));
        assertEquals(3, impacts.size());
        snapshot.addProperty("blood_limit_cc", 0);
        animation.snapshot(snapshot, false, 1510, null);
        assertFalse(animation.enabled());
    }

    @Test
    void impactClassificationCoversLimitBoundariesAndFullBag() {
        assertEquals(WashizuBloodAnimation.Impact.NONE, WashizuBloodAnimation.Impact.of(0, 1000, 1000, 2000));
        assertEquals(WashizuBloodAnimation.Impact.NONE, WashizuBloodAnimation.Impact.of(-200, 1000, 800, 2000));
        assertEquals(WashizuBloodAnimation.Impact.NONE, WashizuBloodAnimation.Impact.of(300, 0, 300, 0));
        assertEquals(WashizuBloodAnimation.Impact.NONE, WashizuBloodAnimation.Impact.of(300, 0, 300, -50));
        assertEquals(WashizuBloodAnimation.Impact.LIGHT, WashizuBloodAnimation.Impact.of(1, 0, 1, 2000));
        assertEquals(WashizuBloodAnimation.Impact.MEDIUM, WashizuBloodAnimation.Impact.of(400, 0, 400, 2000));
        assertEquals(WashizuBloodAnimation.Impact.HEAVY, WashizuBloodAnimation.Impact.of(1000, 0, 1000, 2000));
        assertEquals(WashizuBloodAnimation.Impact.HEAVY, WashizuBloodAnimation.Impact.of(1, 1999, 2000, 2000));
        assertEquals(WashizuBloodAnimation.Impact.HEAVY, WashizuBloodAnimation.Impact.of(1, 2000, 2001, 2000));
        assertEquals(WashizuBloodAnimation.Impact.HEAVY, WashizuBloodAnimation.Impact.of(1, 2400, 2401, 2000));
        assertEquals(WashizuBloodAnimation.Impact.LIGHT, WashizuBloodAnimation.Impact.of(50, -100, 0, 2000));
    }

    @Test
    void bloodHudStopsEffectsAndClearsOnSnapshotChanges() {
        var info = JsonParser.parseString("""
                {"sub_rule":"riichi/washizu","washizu_blood_rules":true,"washizu_blood_limit_cc":2000,
                 "view_player_index":1,"action_tick":10,
                 "players_info":[{"player_index":1,"blood_rules":true,"blood_cc":100}]}
                """).getAsJsonObject();
        var result = JsonParser.parseString("""
                {"blood_rules":true,"action_tick":11,"blood_event_seq":11,
                 "blood_cc":{"1":1900},"blood_delta_cc":{"1":1800},"blood_event_delta_cc":{"1":1800}}
                """).getAsJsonObject();
        var hud = new WashizuBloodHud();
        hud.snapshot(info, 1);
        assertTrue(hud.enabled());
        hud.settle(result, null);
        long now = System.nanoTime();
        assertTrue(hud.hitPulse(now) > 0f);
        assertTrue(hud.shock(now) > 0f);
        assertTrue(hud.shake(now, 0.0, 1f) != 0f || hud.shake(now, 1.6, 1f) != 0f);
        hud.stopEffects();
        assertEquals(0f, hud.hitPulse(now));
        assertEquals(0f, hud.shock(now));
        assertEquals(0f, hud.shake(now, 0.0, 1f));
        hud.clear();
        assertFalse(hud.enabled());
        assertEquals(0f, hud.fraction());

        var finalInfo = info.deepCopy();
        finalInfo.addProperty("washizu_final_confirmation", true);
        var finalHud = new WashizuBloodHud();
        finalHud.snapshot(finalInfo, 1);
        finalHud.settle(result, null);
        long later = System.nanoTime();
        assertEquals(0f, finalHud.hitPulse(later));
        assertEquals(0f, finalHud.shock(later));

        var wrongViewer = info.deepCopy();
        wrongViewer.addProperty("view_player_index", 2);
        finalHud.snapshot(wrongViewer, 1);
        assertFalse(finalHud.enabled());
        finalHud.snapshot(info, -1);
        assertFalse(finalHud.enabled());
    }

    @Test
    void resultBloodTextPreservesSignsAndExcludesOrdinarySettlements() {
        var result = settlement(11, 1700, 400);
        var losses = WashizuBloodHud.resultLosses(true, result);
        assertEquals(1700, losses.get(1).total());
        assertEquals("+400", losses.get(1).signedDelta());
        assertEquals("-200", losses.get(2).signedDelta());
        assertEquals("0", new WashizuBloodHud.Loss(0, 0).signedDelta());
        assertTrue(WashizuBloodHud.resultLosses(false, result).isEmpty());
        result.addProperty("blood_rules", false);
        assertTrue(WashizuBloodHud.resultLosses(true, result).isEmpty());
    }

    @Test
    void bloodAndRankResultKeepsConfirmationInside240PixelScreen() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var board = new PlayBoard(null);
        var gameInfo = snapshot();
        gameInfo.addProperty("gamestate_id", "washizu-layout");
        gameInfo.addProperty("room_rule", "riichi");
        var packet = new JsonObject();
        packet.addProperty("type", "gamestate/game_start");
        packet.addProperty("restore_hand", true);
        packet.add("game_info", gameInfo);
        board.accept(packet);
        assertTrue(board.showsWashizuBlood());

        var result = JsonParser.parseString("""
                {"hu_class":"hu_first","hepai_player_index":1,"hepai_tile":38,
                 "hepai_player_hand":[12,13,14,22,23,24,33,34,35,36,37,28,28,38],
                 "han":5,"fu":30,"limit":"manguan","hu_score":8000,
                 "hu_fan":["立直","平和","断幺","宝牌*2"],"dora_indicators":[37],
                 "blood_rules":true,"blood_cc":{"0":800,"1":0,"2":125,"3":0},
                 "blood_delta_cc":{"0":800,"1":0,"2":-200,"3":0}}
                """).getAsJsonObject();
        var panel = RoundResultPanel.fromPacket(board, result, false, null);
        var compact = panel.layout(420, 240);
        assertTrue(compact.scale() < 1f);
        assertTrue(compact.confirmY() >= compact.top());
        assertTrue(compact.confirmY() + RoundResultPanel.BUTTON_HEIGHT <= compact.bottom());
        assertTrue(compact.confirmY() + RoundResultPanel.BUTTON_HEIGHT <= 240);
        assertEquals(1f, panel.layout(420, 400).scale());
    }

    private static JsonObject layoutPacket(String id, int revision, boolean automatic, List<Integer> order) {
        var packet = new JsonObject();
        packet.addProperty("type", "gamestate/local_hand_layout");
        packet.addProperty("gamestate_id", id);
        packet.addProperty("player_index", 0);
        var layout = new JsonObject();
        layout.addProperty("revision", revision);
        layout.addProperty("automatic", automatic);
        var slots = new JsonArray();
        for (int index : order) slots.add(index);
        layout.add("order", slots);
        packet.add("local_hand_layout", layout);
        return packet;
    }

    private static PlayBoard washizuBoard() {
        return washizuBoard(List.of(), true);
    }

    private static PlayBoard washizuBoard(List<Integer> opponentHand, boolean deskProjection) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var board = new PlayBoard(null);
        board.accept(washizuPacket(opponentHand, deskProjection));
        return board;
    }

    private static JsonObject washizuPacket(List<Integer> opponentHand, boolean deskProjection) {
        int[] hand = {15 | FLAG, 12, 13 | FLAG, 14, 17 | FLAG, 18, 21 | FLAG, 23, 25 | FLAG, 31, 33 | FLAG, 35, 36 | FLAG};
        var gameInfo = new JsonObject();
        gameInfo.addProperty("gamestate_id", "washizu-board");
        gameInfo.addProperty("room_rule", "riichi");
        gameInfo.addProperty("sub_rule", "riichi/washizu");
        gameInfo.addProperty("current_round", 1);
        gameInfo.addProperty("hand_serial", 1);
        gameInfo.addProperty("dealer_index", 0);
        gameInfo.addProperty("view_player_index", 0);
        gameInfo.addProperty("action_tick", 1);
        gameInfo.addProperty("tile_count", 0);
        gameInfo.addProperty("washizu_layouts", true);
        gameInfo.addProperty("auto_sort_default", false);
        gameInfo.addProperty("washizu_desk_projection", deskProjection);
        var players = new JsonArray();
        for (int seat = 0; seat < 4; seat++) {
            var row = new JsonObject();
            row.addProperty("player_index", seat);
            row.addProperty("username", "p" + seat);
            row.addProperty("hand_tiles_count", hand.length);
            row.add("discard_tiles", new JsonArray());
            row.add("combination_mask", new JsonArray());
            row.add("huapai_list", new JsonArray());
            row.addProperty("has_draw_slot", false);
            row.addProperty("riichi_accepted", false);
            row.addProperty("dingque_suit", 0);
            if (seat == 0) {
                var tiles = new JsonArray();
                for (int code : hand) tiles.add(code);
                row.add("hand_tiles", tiles);
            } else {
                var tiles = new JsonArray();
                if (seat == 1) for (int code : opponentHand) tiles.add(code);
                row.add("hand_tiles", tiles);
            }
            players.add(row);
        }
        gameInfo.add("players_info", players);
        var packet = new JsonObject();
        packet.addProperty("type", "gamestate/game_start");
        if (!opponentHand.isEmpty()) packet.addProperty("restore_hand", true);
        packet.add("game_info", gameInfo);
        return packet;
    }

    @Test
    void seatedBoardProjectsPublicSlotsAndClosesAfterPauseStopOrLeaving() {
        var raw = List.of(37 | FLAG, 0, 105 | FLAG, 15, 15 | FLAG, 0 | FLAG, 37);
        var board = washizuBoard(raw, true);
        var projected = board.tiles().stream().filter(t -> t.key().startsWith("glassmap-")).toList();
        assertEquals(List.of(24, -1, 34, -1, 4, -1, -1),
                projected.stream().filter(t -> t.seat() == 1).map(TableScene.Tile::face).toList());
        assertTrue(projected.stream().noneMatch(t -> t.seat() == 0));
        for (int seat : List.of(2, 3))
            assertEquals(java.util.Collections.nCopies(13, -1),
                    projected.stream().filter(t -> t.seat() == seat).map(TableScene.Tile::face).toList());
        assertTrue(projected.stream().anyMatch(TableScene.Tile::transparent));
        assertTrue(projected.stream().anyMatch(TileGeometry::isDarkProjection));
        for (var tile : projected) assertFlatProjection(tile);
        assertTrue(projected.stream().noneMatch(PlayBoard::selectableTile));
        assertTrue(board.showsGlassDesk());
        board.accept(JsonParser.parseString("""
                {"gamestate_id":"washizu-board","vote_info":{"phase":"paused"}}
                """).getAsJsonObject());
        assertFalse(board.showsGlassDesk());
        board.accept(JsonParser.parseString("""
                {"gamestate_id":"washizu-board","vote_info":{"phase":"idle"}}
                """).getAsJsonObject());
        assertTrue(board.showsGlassDesk());
        board.accept(JsonParser.parseString("""
                {"gamestate_id":"washizu-board","type":"gamestate/game_end"}
                """).getAsJsonObject());
        assertFalse(board.showsGlassDesk());
        board.clear();
        assertTrue(board.tiles().stream().noneMatch(t -> t.key().startsWith("glassmap-")));
        assertFalse(board.showsGlassDesk());
        var noDesk = washizuBoard(raw, false);
        assertFalse(noDesk.showsGlassDesk());
        assertTrue(noDesk.tiles().stream().noneMatch(t -> t.key().startsWith("glassmap-")));

        var standard = washizuPacket(raw, true);
        var info = standard.getAsJsonObject("game_info");
        info.addProperty("sub_rule", "riichi/standard");
        info.addProperty("washizu_layouts", false);
        board.accept(standard);
        assertFalse(board.showsGlassDesk());
        assertTrue(board.tiles().stream().noneMatch(t -> t.key().startsWith("glassmap-")));
    }

    @Test
    void seatedRenderDropsProjectionOnDisconnectAndClearsThePrivateFrameOnDismount() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var client = new SalasasaClient();
        client.pos = net.minecraft.core.BlockPos.ZERO;
        var board = client.board;
        var snapshot = washizuPacket(List.of(37 | FLAG, 0), true);
        var info = snapshot.getAsJsonObject("game_info");
        info.addProperty(TableLayout.GLASS_PROJECTION_STATE, "playing");
        board.accept(snapshot);
        var original = seatedProjection(board);
        assertFalse(original.isEmpty());
        assertTrue(original.stream().anyMatch(t -> t.face() == -1));
        for (var tile : original) assertFlatProjection(tile);

        var state = new JsonObject();
        state.addProperty("type", TableLayout.GLASS_PROJECTION_UPDATE);
        state.addProperty("gamestate_id", "washizu-board");
        state.addProperty(TableLayout.GLASS_PROJECTION_STATE, "frozen");
        board.accept(state);
        assertTrue(seatedProjection(board).isEmpty());
        assertTrue(TableRenderer.renderSeatedTiles(board, true, board.scene().now()).stream()
                .anyMatch(t -> t.key().startsWith("hand-")));
        assertEquals(original, board.tiles().stream().filter(t -> t.key().startsWith("glassmap-")).toList());

        // Reopening the interface with a frozen snapshot must still hide the projection.
        info.addProperty(TableLayout.GLASS_PROJECTION_STATE, "frozen");
        board.accept(snapshot);
        assertTrue(seatedProjection(board).isEmpty());
        state.addProperty(TableLayout.GLASS_PROJECTION_STATE, "playing");
        state.addProperty("gamestate_id", "different-match");
        board.accept(state);
        assertTrue(seatedProjection(board).isEmpty());
        state.addProperty("gamestate_id", "washizu-board");
        board.accept(state);
        assertEquals(original, seatedProjection(board));

        // The renderer observes the dismount before the client's next tick clears the board.
        assertTrue(TableRenderer.renderSeatedTiles(board, false, board.scene().now()).isEmpty());
        int viewer = board.viewer;
        board.viewer = 4;
        assertTrue(TableRenderer.renderSeatedTiles(board, true, board.scene().now()).isEmpty());
        board.viewer = viewer;
        client.detachTable();
        assertNull(client.pos);
        assertTrue(board.tiles().isEmpty());
        board.accept(state);
        assertTrue(TableRenderer.renderSeatedTiles(board, true, board.scene().now()).isEmpty());
    }

    private static List<TableScene.Tile> seatedProjection(PlayBoard board) {
        return TableRenderer.renderSeatedTiles(board, true, board.scene().now()).stream()
                .filter(t -> t.key().startsWith("glassmap-")).toList();
    }

    @Test
    void deskSwitchDefaultsOnAndMigratesTheOldTabletopSetting() {
        var on = PlayPreferences.DeskProjection.ON;
        var off = PlayPreferences.DeskProjection.OFF;
        assertEquals(on, PlayPreferences.DeskProjection.read(null));
        assertEquals(on, PlayPreferences.DeskProjection.read(JsonParser.parseString("false")));
        for (String value : List.of("BOTH", "DESK", "ON", "future"))
            assertEquals(on, PlayPreferences.DeskProjection.read(new com.google.gson.JsonPrimitive(value)));
        for (String value : List.of("HUD", "OFF"))
            assertEquals(off, PlayPreferences.DeskProjection.read(new com.google.gson.JsonPrimitive(value)));
        assertEquals(off, on.next());
        assertEquals(on, off.next());
        assertTrue(on.showsDesk(true));
        assertFalse(on.showsDesk(false));
        assertFalse(off.showsDesk(true));
        assertFalse(off.showsDesk(false));
    }

    @Test
    void spectatorFrameDropsOldMappingsWhileFrozenAndAfterTheMatchEnds() {
        var packet = washizuPacket(List.of(37 | FLAG, 0, 105 | FLAG, 37), true).getAsJsonObject("game_info");
        packet.remove("view_player_index");
        var self = packet.getAsJsonArray("players_info").get(0).getAsJsonObject();
        self.add("hand_tiles", JsonParser.parseString("[0,0,0]").getAsJsonArray());
        packet.addProperty(TableLayout.GLASS_PROJECTION_STATE, "playing");
        var running = WorldLocalBoards.build(packet, null, 1);
        assertEquals(List.of(-1, -1, -1, 24, -1, 34, -1), renderedGlass(running));
        var spectatorProjections = running.renderTiles().stream()
                .filter(t -> t.key().startsWith("glassmap-")).toList();
        assertTrue(spectatorProjections.stream().anyMatch(TableScene.Tile::transparent));
        assertTrue(spectatorProjections.stream().anyMatch(TileGeometry::isDarkProjection));
        for (var tile : spectatorProjections) assertFlatProjection(tile);
        packet.addProperty("view_player_index", 0);
        assertEquals(List.of(24, -1, 34, -1), renderedGlass(WorldLocalBoards.build(packet, null, 1)));
        packet.remove("view_player_index");
        packet.addProperty(TableLayout.GLASS_PROJECTION_STATE, "frozen");
        var frozen = WorldLocalBoards.build(packet, running, 1);
        assertTrue(renderedGlass(frozen).isEmpty());
        assertTrue(frozen.renderTiles().stream().anyMatch(t -> t.key().startsWith("world-hand-")));
        packet.addProperty(TableLayout.GLASS_PROJECTION_STATE, "playing");
        var continued = WorldLocalBoards.build(packet, frozen, 1);
        assertEquals(renderedGlass(running), renderedGlass(continued));
        packet.addProperty(TableLayout.GLASS_PROJECTION_STATE, "settling");
        assertTrue(renderedGlass(WorldLocalBoards.build(packet, continued, 1)).isEmpty());
        packet.addProperty(TableLayout.GLASS_PROJECTION_STATE, "finished");
        assertTrue(renderedGlass(WorldLocalBoards.build(packet, continued, 1)).isEmpty());
    }

    private static List<Integer> renderedGlass(WorldLocalBoards.Snapshot view) {
        return view.renderTiles().stream().filter(t -> t.key().startsWith("glassmap-"))
                .map(TableScene.Tile::face).toList();
    }

    @Test
    void liveAndWorldBoardsCenterExpandedRowsAndSeparateTheDrawnSlot() {
        for (int count : List.of(13, 14)) {
            var packet = washizuPacket(java.util.Collections.nCopies(count, count == 13 ? 0 : 37 | FLAG), true);
            var info = packet.getAsJsonObject("game_info");
            info.getAsJsonArray("players_info").get(1).getAsJsonObject().addProperty("has_draw_slot", count == 14);
            var board = new PlayBoard(null);
            board.accept(packet);
            var world = WorldLocalBoards.build(info, null, 1);
            for (var frame : List.of(board.tiles(), world.renderTiles())) {
                var standing = frame.stream().filter(t -> t.standing() && t.seat() == 1).toList();
                var projected = frame.stream().filter(t -> t.key().startsWith("glassmap-") && t.seat() == 1).toList();
                assertEquals(count, standing.size());
                assertEquals(count, projected.size());
                assertTrue(projected.stream().allMatch(t -> t.transparent() == (count == 14)));
                for (int slot = 0; slot < count; slot++) {
                    var tile = projected.get(slot);
                    assertTrue(Math.abs(tile.z()) + TileGeometry.WIDTH * tile.scale() / 2 <= TableLayout.FELT_EDGE);
                    if (slot > 0) assertTrue(Math.abs(tile.z() - projected.get(slot - 1).z()) > TileGeometry.WIDTH * tile.scale());
                    assertEquals(count == 13 ? -1 : 24, tile.face());
                    assertEquals(count == 13 ? 90f : -90f, tile.pitch());
                    assertEquals(-1, tile.tiltTowardSeat());
                    assertFlatProjection(tile);
                }
                assertEquals(-projected.getFirst().z(), projected.getLast().z(), .0001f);
                if (count == 14) assertEquals(.15230f,
                        Math.abs(projected.get(13).z() - projected.get(12).z()), .0001f);
            }
        }
    }

    @Test
    void viewerChangeReplacesQueuedSameHandSceneAndItsProjection() {
        var packet = washizuPacket(List.of(37 | FLAG, 0), true);
        var board = new PlayBoard(null);
        board.accept(packet);
        var oldScene = board.scene();
        var events = JsonParser.parseString("[{\"type\":\"voice\",\"actor\":1}]").getAsJsonArray();
        long now = oldScene.now();
        oldScene.updateProjected(java.util.UUID.nameUUIDFromBytes("washizu-board".getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                100, board.tiles(), oldScene.center(now), null, null, events, now, false);
        assertTrue(oldScene.animating(now));
        packet.getAsJsonObject("game_info").addProperty("view_player_index", 1);
        board.accept(packet);

        assertEquals(1, board.viewer);
        assertNotSame(oldScene, board.scene());
        assertFalse(board.scene().animating(board.scene().now()));
        var row = seatedProjection(board);
        assertTrue(row.stream().noneMatch(t -> t.seat() == 1));
        assertTrue(row.stream().anyMatch(t -> t.seat() == 0 && t.yaw() == 0));
        assertTrue(row.stream().anyMatch(t -> t.seat() == 3 && t.yaw() == 90));
    }

    @Test
    void darkProjectionUsesOpaqueMatteEdgesAndBlankBackMaterials() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var tile = TableLayout.glassMapTile(0, -1, 0, 0, 1, false);
        var visibility = new cn.satori.mahjong.protocol.TileOcclusion();
        visibility.updateTable(List.of(tile));
        var palette = new java.util.LinkedHashMap<Object, List<Integer>>();
        var buffers = (RenderBuffers) java.lang.reflect.Proxy.newProxyInstance(
                RenderBuffers.class.getClassLoader(), new Class<?>[]{RenderBuffers.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("getBuffer")) throw new AssertionError(method.getName());
                    var colors = palette.computeIfAbsent(args[0], key -> new ArrayList<>());
                    return java.lang.reflect.Proxy.newProxyInstance(
                            RenderBuffers.class.getClassLoader(), new Class<?>[]{com.mojang.blaze3d.vertex.VertexConsumer.class},
                            (vertex, call, values) -> {
                                if (call.getName().equals("setColor")) colors.add((Integer) values[0]);
                                return vertex;
                            });
                });
        TableTilePass.emitDarkProjection(buffers, TileGeometry.localTransform(tile),
                new org.joml.Vector3f(0, 3, 0), visibility.tileValues(tile.key()),
                RenderCompat.TILE_STUDIO_LIGHT, new TableTilePass.GlassLightingScratch());
        assertEquals(-1, tile.face());
        assertEquals(3, palette.size());
        assertTrue(palette.values().stream().flatMap(List::stream).allMatch(color -> color >>> 24 == 255));
        var edge = palette.remove(RenderCompat.entitySolid(TableTilePass.WHITE_TEX));
        assertNotNull(edge);
        assertFalse(edge.isEmpty());
        int brightestEdge = edge.stream().mapToInt(color -> color & 255).max().orElseThrow();
        for (var face : palette.values()) assertTrue(face.stream().allMatch(color -> (color & 255) > brightestEdge));
    }

    @Test
    void worldDragReordersOnlyTheProjectedMaterialsBeforeCommit() {
        var info = washizuPacket(List.of(37 | FLAG, 0, 15 | FLAG), true).getAsJsonObject("game_info");
        info.addProperty("casual", true);
        var player = info.getAsJsonArray("players_info").get(1).getAsJsonObject();
        player.add("local_hand_layout", JsonParser.parseString("{\"revision\":1,\"order\":[0,1,2]}"));
        var world = WorldLocalBoards.build(info, null, 1);
        assertEquals(List.of(24, -1, 4), renderedGlass(world));
        world.drags()[1].update(0, 2, 1, 2f, 0, true, System.nanoTime());
        assertEquals(List.of(-1, 4, 24), renderedGlass(world));
        var draggedRow = world.renderTiles().stream().filter(TileGeometry::isProjection).toList();
        draggedRow.forEach(WashizuClientTileTest::assertFlatProjection);
        player.add("local_hand_layout", JsonParser.parseString("{\"revision\":2,\"order\":[1,2,0]}"));
        var committed = WorldLocalBoards.build(info, world, 2);
        assertEquals(draggedRow, committed.renderTiles().stream().filter(TileGeometry::isProjection).toList());
    }

    @Test
    void threeSeatObserverShowsOnlyTheOccupiedRowsIncludingAnEmptyHand() {
        var info = washizuPacket(List.of(), true).getAsJsonObject("game_info");
        info.addProperty("sub_rule", "riichi/sanma");
        info.add("physical_chairs", JsonParser.parseString("[0,1,2]"));
        info.remove("view_player_index");
        var players = info.getAsJsonArray("players_info");
        players.remove(3);
        players.get(1).getAsJsonObject().addProperty("hand_tiles_count", 0);
        var frame = WorldLocalBoards.build(info, null, 1).renderTiles();
        var projections = frame.stream().filter(TileGeometry::isProjection).toList();
        assertFalse(projections.isEmpty());
        assertTrue(projections.stream().noneMatch(tile -> tile.seat() == 1 || tile.seat() == 3));
        projections.forEach(WashizuClientTileTest::assertFlatProjection);
        info.addProperty("view_player_index", 0);
        var seated = WorldLocalBoards.build(info, null, 1);
        int opposite = seated.center().displaySeat(2);
        assertEquals(2, Math.floorMod(opposite - seated.center().displaySeat(0), 4));
        // Populate the opposite chair to check the print's yaw against the physical viewer.
        players.get(2).getAsJsonObject().add("hand_tiles", JsonParser.parseString("[15]"));
        seated = WorldLocalBoards.build(info, null, 1);
        var physicalViewer = seated.center().displaySeat(0);
        var oppositeRow = seated.renderTiles().stream().filter(TileGeometry::isProjection).toList();
        assertEquals(1, oppositeRow.size());
        assertEquals(2, oppositeRow.getFirst().seat());
        assertEquals(physicalViewer * 90f, oppositeRow.getFirst().yaw());
    }

    @Test
    void tiltedRackHandsAndBaseStayInsideFeltAndClearProjectionAndFifthRiver() {
        for (int seat = 0; seat < 4; seat++) {
            var row = TableLayout.seatRow(14, true, List.of());
            var standing = row.handTile("hand-" + seat + "-drawn", seat, 5, 13, true, false);
            var fifthRiver = TableLayout.tile("river-" + seat + "-24", seat, 5, 0,
                    TileGeometry.CENTER_HALF + .11f + 4 * .13f, false, false);
            for (int viewer : List.of(-1, (seat + 1) % 4, (seat + 2) % 4, (seat + 3) % 4)) {
                for (int raw : List.of(15 | FLAG, 0)) {
                    var projection = TableLayout.glassMapTile(seat, viewer, raw, 13, 14, true);
                    assertFlatProjection(projection);
                    assertEquals(raw == 0, TileGeometry.isDarkProjection(projection));
                    float projectedFar = depthBounds(projection)[1];
                    assertTrue(depthBounds(projection)[0] > depthBounds(fifthRiver)[1]);
                    for (var mode : HandViewMode.values()) {
                        float[] hand = depthBounds(mode.apply(standing));
                        assertTrue(hand[1] <= TableLayout.FELT_EDGE, mode.name());
                        assertTrue(hand[0] > projectedFar, mode.name());
                    }
                    assertTrue(HandViewMode.RACK_AWAY + TableRackModel.BASE_HALF_DEPTH <= TableLayout.FELT_EDGE);
                    assertTrue(HandViewMode.RACK_AWAY - TableRackModel.BASE_HALF_DEPTH > projectedFar);
                }
            }
        }
    }

    private static float[] depthBounds(TableScene.Tile tile) {
        var model = new org.joml.Matrix4f().rotateY((float) Math.toRadians(-tile.seat() * 90))
                .mul(TileGeometry.localTransform(tile));
        float min = Float.POSITIVE_INFINITY;
        float max = Float.NEGATIVE_INFINITY;
        for (int corner = 0; corner < 8; corner++) {
            float away = model.transformPosition(cn.satori.mahjong.protocol.TileOutline.corner(corner)).z;
            min = Math.min(min, away);
            max = Math.max(max, away);
        }
        return new float[]{min, max};
    }

    private static void assertFlatProjection(TableScene.Tile tile) {
        boolean glass = tile.face() >= 0;
        assertEquals(glass, tile.transparent());
        assertEquals(glass, cn.satori.mahjong.protocol.TileGlass.isGlass(tile));
        assertEquals(TileGeometry.GLASSMAP_SCALE, tile.scale(), .0001f);
        assertEquals(-1, tile.tiltTowardSeat());
        float thicknessScale = glass ? 1f : TileGeometry.DARK_PROJECTION_THICKNESS;
        float height = TileGeometry.THICKNESS * tile.scale() * thicknessScale;
        float bottomY = glass ? flatFaceY(tile, -1) : flatFaceY(tile, 1);
        float topY = glass ? flatFaceY(tile, 1) : flatFaceY(tile, -1);
        assertEquals(1.003f, bottomY, .0001f);
        assertEquals(1.003f + height, topY, .0001f);
        var transform = TileGeometry.localTransform(tile);
        var localX = transform.transformDirection(new org.joml.Vector3f(1, 0, 0)).normalize();
        var localY = transform.transformDirection(new org.joml.Vector3f(0, 1, 0)).normalize();
        assertEquals(0f, localX.y, .0001f);
        assertEquals(0f, localY.y, .0001f);
        var topNormal = transform.transformDirection(new org.joml.Vector3f(0, 0, glass ? 1 : -1)).normalize();
        assertEquals(1f, topNormal.y, .0001f);
        assertEquals(0f, topNormal.x, .0001f);
        assertEquals(0f, topNormal.z, .0001f);
    }

    private static float flatFaceY(TableScene.Tile tile, int localZSign) {
        var transform = TileGeometry.localTransform(tile);
        float y = Float.NaN;
        int found = 0;
        for (int corner = 0; corner < 8; corner++) {
            if (((corner & 1) == 0 ? -1 : 1) != localZSign) continue;
            float cornerY = transform.transformPosition(
                    cn.satori.mahjong.protocol.TileOutline.corner(corner)).y;
            if (found++ == 0) y = cornerY;
            else assertEquals(y, cornerY, .0001f);
        }
        assertEquals(4, found);
        return y;
    }

    @Test
    void liveAndWorldGuobiaoRowsCenterHandsWithMeldsAndFlowers() {
        for (boolean hasMeld : List.of(false, true)) {
            int handCount = hasMeld ? 10 : 13;
            var packet = washizuPacket(java.util.Collections.nCopies(handCount, 0), false);
            var info = packet.getAsJsonObject("game_info");
            info.addProperty("room_rule", "guobiao");
            info.addProperty("sub_rule", "guobiao/standard");
            info.addProperty("washizu_layouts", false);
            var p = info.getAsJsonArray("players_info").get(1).getAsJsonObject();
            p.addProperty("hand_tiles_count", handCount);
            p.add("huapai_list", JsonParser.parseString("[51,52,53,54,55,56,57,58]"));
            if (hasMeld) p.add("combination_mask", JsonParser.parseString("[[1,11,0,11,0,11]]"));
            var board = new PlayBoard(null);
            board.accept(packet);
            for (var tiles : List.of(board.tiles(), WorldLocalBoards.build(info, null, 1).tiles())) {
                var hand = tiles.stream().filter(t -> t.standing() && t.seat() == 1).toList();
                var exposed = tiles.stream().filter(t -> t.seat() == 1 &&
                        (t.key().startsWith("flower-") || t.key().startsWith("meld-"))).toList();
                assertEquals(handCount, hand.size());
                assertEquals(hasMeld ? 11 : 8, exposed.size());
                float left = TableLayout.along(hand.getFirst()) - TileGeometry.WIDTH / 2;
                float handEnd = TableLayout.along(hand.getLast()) + TileGeometry.WIDTH / 2;
                float right = Float.NEGATIVE_INFINITY;
                for (var tile : exposed) {
                    float half = TileGeometry.flatWidth(tile.sideways()) * tile.scale() / 2;
                    assertTrue(TableLayout.along(tile) - half > handEnd + .025f);
                    right = Math.max(right, TableLayout.along(tile) + half);
                }
                assertEquals(-left, right, .00001f);
                assertTrue(right <= TableLayout.FELT_EDGE);
            }
        }
    }

    @Test
    void settingsPanelFitsBothGuiScales() {
        for (int scale : List.of(1, 2)) {
            int w = 854 / scale, h = 480 / scale;
            for (int tab : List.of(0, 1)) {
                var panel = SalasasaScreen.settingsPanel(w, h, tab);
                assertEquals(h < 275, panel.compact());
                assertTrue(panel.bounds().x() >= 6 && panel.bounds().right() <= w - 6);
                assertTrue(panel.outerBounds().bottom() <= h);
                assertTrue(panel.doneY() + panel.buttonHeight() <= panel.bounds().bottom());
            }
        }
    }

    @Test
    void washizuDefaultsToManualOrderAndRespectsExplicitAutomaticFlag() {
        var board = washizuBoard();
        assertFalse(board.autoSortState(), "Washizu starts unsorted in physical draw order");
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12), board.handDisplayOrder());

        var delta = layoutPacket("washizu-board", 99, true, List.of());
        var info = new JsonObject();
        info.addProperty("action_player", 0);
        info.add("action_list", new JsonArray());
        info.add("local_hand_layout", delta.remove("local_hand_layout"));
        delta.addProperty("type", "gamestate/riichi/do_action");
        delta.add("do_action_info", info);
        board.accept(delta);
        assertFalse(board.autoSortState(), "the first hand delta cannot enable sorting");

        var reversed = new ArrayList<Integer>();
        for (int i = 12; i >= 0; i--) reversed.add(i);
        board.accept(layoutPacket("washizu-board", 100, false, reversed));
        assertFalse(board.autoSortState());
        assertEquals(reversed, board.handDisplayOrder());

        // An explicit automatic=false keeps manual state even with an empty order array.
        board.accept(layoutPacket("washizu-board", 101, false, List.of()));
        assertFalse(board.autoSortState());
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12), board.handDisplayOrder());

        // The sort button can explicitly return to automatic sorted presentation.
        board.accept(layoutPacket("washizu-board", 102, true, List.of()));
        assertTrue(board.autoSortState());
        assertFalse(board.handDisplayOrder().equals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12)));
    }

    @Test
    void playBoardFaceLookupNormalizesFlaggedWireCodesAndRedFives() {
        assertEquals(4, PlayBoard.face(15 | FLAG));
        assertEquals(4, PlayBoard.face(15));
        assertEquals(37, PlayBoard.face(0));
        assertEquals(24, PlayBoard.face(37 | FLAG));
        assertEquals(37, PlayBoard.face(9000 | FLAG));
        assertEquals(4 | FLAG, PlayBoard.guiFace(15 | FLAG));
        assertEquals(4, PlayBoard.guiFace(15));
        assertEquals(24 | FLAG, PlayBoard.guiFace(37 | FLAG));
        assertEquals(37, PlayBoard.guiFace(0));
        assertEquals(15, PlayBoard.normal(105 | FLAG));
        assertEquals(25, PlayBoard.normal(205 | FLAG));
        assertEquals(35, PlayBoard.normal(305 | FLAG));
        assertEquals(15, PlayBoard.normal(15 | FLAG));
    }
}
