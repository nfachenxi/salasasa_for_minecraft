package cn.satori.mahjong.protocol;

import static org.junit.jupiter.api.Assertions.*;

import cn.satori.mahjong.protocol.TableScene.Tile;
import cn.satori.mahjong.client.RenderCompat;
import net.minecraft.SharedConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
//? if >=1.21.9 {
/*import cn.satori.mahjong.client.SubmitBufferSource;
import net.minecraft.client.renderer.SubmitNodeStorage;
*///?} else {
import net.minecraft.client.renderer.RenderType;
//?}
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class TransparentTileRenderTest {
    private static final int FLAG = WashizuTiles.TRANSPARENT_BIT;

    @Test
    void opaqueAndGlassTilesSplitIntoIndependentBatches() {
        List<Tile> mixed = List.of(
                new Tile("opaque", 1, 5, 0, 0, 0, 0, true, false),
                new Tile("glass", 1, 5, 0, 0, 0, 0, true, false).withTransparent(true),
                new Tile("masked", 1, 37, 0, 0, 0, 0, true, false),
                new Tile("red-glass", 1, 34, 0, 0, 0, 0, true, false).withTransparent(true),
                new Tile("rainbow", 1, 1005, 0, 0, 0, 0, true, false));
        var glass = mixed.stream().filter(TileGlass::isGlass).toList();
        var opaque = mixed.stream().filter(t -> !TileGlass.isGlass(t)).toList();
        assertEquals(List.of("glass", "red-glass"), glass.stream().map(Tile::key).toList());
        assertEquals(List.of("opaque", "masked", "rainbow"), opaque.stream().map(Tile::key).toList());
        assertTrue(glass.stream().allMatch(t -> t.face() >= 0 && t.face() <= 36));
        assertTrue(opaque.stream().allMatch(t -> t.face() == 37 || !t.transparent()));
    }

    @Test
    void glassShellUsesColorOnlyAndSubmitsAfterTheDepthWritingFace() {
        // Vanilla render type initialization touches built-in registries even without a renderer.
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var texture = ResourceLocation.parse("satori_mahjong:textures/block/furniture/web_tile_blank.png");
        var shell = RenderCompat.tileGlassShell(texture);
        var inner = RenderCompat.tileGlassInner(texture);
        assertNotSame(inner, shell);
        //? if >=26.3 {
        /*assertFalse(shell.pipeline().getDepthStencilState().writeDepth());
        assertTrue(inner.pipeline().getDepthStencilState().writeDepth());
        assertTrue(shell.hasBlending());
        *///?} else if >=1.21.9 {
        /*assertFalse(shell.pipeline().isWriteDepth());
        assertTrue(inner.pipeline().isWriteDepth());
        assertTrue(shell.pipeline().getBlendFunction().isPresent());
        *///?} else {
        assertSame(RenderType.entityTranslucentEmissive(texture, false), shell);
        //?}
        //? if >=1.21.9 {
        /*var buffers = new SubmitBufferSource();
        // A late buffer remains after the opaque phase even when visited first.
        buffers.submitGlass(shell, true, out -> out.addVertex(0, 0, 0));
        buffers.getBuffer(inner).addVertex(0, 0, 0);
        var collector = new SubmitNodeStorage();
        buffers.flush(collector);
        assertEquals(List.of(0, 2), List.copyOf(collector.getSubmitsPerOrder().keySet()));
        *///?}
    }

    @Test
    void tileNormalizationAndTransformsKeepGlassFlagWithoutLeakingIllegalFaces() {
        var flagged = new Tile("hand-0-0", 0, 5 | FLAG, 0, 0, 0, 0, true, false)
                .withTransparent(true);
        assertEquals(5, flagged.face());
        assertTrue(flagged.transparent());
        assertTrue(TileGlass.isGlass(flagged));
        assertTrue(flagged.rolled(3).transparent());
        assertTrue(flagged.scaled(.8f).transparent());
        assertTrue(flagged.projected(null).transparent());
        assertTrue(flagged.pose(1, 2, 3, 4, 5, 5).transparent());
        assertFalse(flagged.pose(1, 2, 3, 4, 5, 37).transparent(), "a face-down back must stay opaque");
        assertFalse(flagged.concealedMeld(5).transparent(), "a hidden meld tile must stay opaque");
        assertEquals(37, flagged.concealedMeld(5).face());

        var raw = new Tile("hand-1-0", 1, 7 | FLAG, 0, 0, 0, 0, true, false);
        assertEquals(7, raw.face());
        assertFalse(raw.transparent(), "only explicit transparent presentation copies enter the glass pass");
        assertFalse(new Tile("hand-2-0", 2, 37 | FLAG, 0, 0, 0, 0, true, false)
                .withTransparent(true)
                .transparent());
        assertFalse(TileGlass.isGlass(null));
        assertFalse(TileGlass.isGlass(new Tile("hand-3-0", 3, 5, 0, 0, 0, 0, true, false)));
    }

    @Test
    void innerFaceQuadsReadUprightFromTheBackAndFront() {
        var quads = TileGlass.innerFaceQuads();
        assertEquals(8, quads.size());
        float w = TileGlass.INNER_HALF_WIDTH;
        float h = TileGlass.INNER_HALF_HEIGHT;

        // Front quad (normal +Z): local -X is screen left, u grows to local +X.
        var frontTopLeft = find(quads, 0, 4, -w, h, 1f);
        var frontTopRight = find(quads, 0, 4, w, h, 1f);
        assertEquals(0f, frontTopLeft.u());
        assertEquals(0f, frontTopLeft.v());
        assertEquals(1f, frontTopRight.u());
        assertEquals(0f, frontTopRight.v());
        assertTrue(frontTopLeft.z() > 0f);
        assertEquals(1f, frontTopLeft.nz());

        // Back quad (normal -Z): viewed from behind, screen left is local +X, so it starts at u=0.
        var backTopLeft = find(quads, 4, 8, w, h, -1f);
        var backTopRight = find(quads, 4, 8, -w, h, -1f);
        assertEquals(0f, backTopLeft.u(), "from the back, local +X is on the reader's left and must map to u=0");
        assertEquals(0f, backTopLeft.v());
        assertEquals(1f, backTopRight.u());
        assertEquals(0f, backTopRight.v());
        assertTrue(backTopLeft.z() < 0f);
        assertEquals(-1f, backTopLeft.nz());

        // Every back u equals the horizontally flipped front u for the same screen position.
        assertEquals(0.8f, TileGlass.faceU(true, .2f), 1e-6f);
        assertEquals(.2f, TileGlass.faceU(false, .2f), 1e-6f);
    }

    @Test
    void viewedFromBackDetectsStandingOpponentTilesAndOwnHand() {
        Tile own = TableLayout.handTile("hand-0-0", 0, 5, 0, 1f, false, false).withTransparent(true);
        Tile across = TableLayout.handTile("hand-2-0", 2, 5, 0, 1f, false, false).withTransparent(true);
        Tile left = TableLayout.handTile("hand-1-0", 1, 5, 0, 1f, false, false).withTransparent(true);
        Tile right = TableLayout.handTile("hand-3-0", 3, 5, 0, 1f, false, false).withTransparent(true);
        Vector3f viewerEye = new Vector3f(0f, 2.4f, 4.2f);
        assertFalse(TileGlass.viewedFromBack(own, viewerEye));
        assertTrue(TileGlass.viewedFromBack(across, viewerEye));
        assertTrue(TileGlass.viewedFromBack(left, viewerEye));
        assertTrue(TileGlass.viewedFromBack(right, viewerEye));

        // A flat river tile face is up (+Y), so the camera above sees its front.
        Tile river = TableLayout.tile("river-0-0", 0, 5, 0, 1.1f, false, false).withTransparent(true);
        assertFalse(TileGlass.viewedFromBack(river, new Vector3f(0f, 3f, 0f)));
    }

    @Test
    void shellIsClearHeadOnAndRoughnessAndCoatingShapeTheFresnelRim() {
        int front = TileGlass.shellColor(4, 1, .18f, 1);
        int back = TileGlass.shellColor(5, -1, .18f, 1);
        int edge = TileGlass.shellColor(0, 0, .18f, 1);
        for (int color : List.of(front, back, edge)) {
            int alpha = color >>> 24;
            int red = (color >> 16) & 0xFF;
            int green = (color >> 8) & 0xFF;
            int blue = color & 0xFF;
            assertTrue(alpha > 0 && alpha < 0xFF, "translucent alpha " + alpha);
            assertTrue(blue > red && blue > green && green > red, "cool ice-blue hue");
        }
        assertEquals(.16f, (front >>> 24) / 255f, .005f);
        assertEquals(.16f, (back >>> 24) / 255f, .005f);
        assertTrue((edge >>> 24) / 255f >= .54f && (edge >>> 24) / 255f <= .58f);
        int grazing = TileGlass.shellColor(4, .1f, .18f, 1);
        assertTrue((grazing >>> 24) > (front >>> 24));
        assertTrue((edge >>> 24) > (TileGlass.shellColor(0, 0, .75f, 1) >>> 24));
        assertTrue((edge >>> 24) > (TileGlass.shellColor(0, 0, .18f, .2f) >>> 24));
        assertEquals(grazing, TileGlass.shellColor(4, -.1f, .18f, 1));
    }

    @Test
    void embeddedFaceIsOpaqueAndKeepsAReadableStyleCue() {
        assertEquals(1f, TileGlass.INNER_ALPHA);
        int inner = TileGlass.innerColor(0xFFFFFFFF);
        assertEquals(TileGlass.INNER_ALPHA_BYTE, inner >>> 24);
        assertEquals(0xFFFFFF, inner & 0xFFFFFF);
        int styled = TileGlass.innerColor(0xFF7AAEFF);
        assertEquals(TileGlass.INNER_ALPHA_BYTE, styled >>> 24);
        assertEquals(0xEAF2FF, styled & 0xFFFFFF);
        assertTrue((TileGlass.innerColor(0xFF000000) & 0xFF) >= 215);
        for (int tint : List.of(0xFFFFFFFF, 0xFF7AAEFF)) {
            int ordinary = TileGlass.innerLitColor(tint, false, .85f, .8f, .7f);
            int projected = TileGlass.innerLitColor(tint, true, .85f, .8f, .7f);
            assertEquals(TileLighting.resinTint(TileGlass.innerColor(tint), 1f, .85f, .8f, .7f), ordinary);
            assertEquals(255, projected >>> 24);
            for (int shift : List.of(0, 8, 16))
                assertTrue((projected >> shift & 255) > (ordinary >> shift & 255));
        }
    }

    @Test
    void printsAndShellsUseOpaqueAndBlendedPipelinesRespectively() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var texture = ResourceLocation.parse("satori_mahjong:textures/block/furniture/web_tile_blank.png");
        var inner = RenderCompat.tileGlassInner(texture);
        var shell = RenderCompat.tileGlassShell(texture);
        assertNotSame(inner, shell);
        //? if >=26.3 {
        /*assertFalse(inner.pipeline().getColorTargetStates().stream().anyMatch(s -> s.blendFunction().isPresent()));
        assertTrue(shell.pipeline().getColorTargetStates().stream().anyMatch(s -> s.blendFunction().isPresent()));
        *///?} else if >=1.21.9 {
        /*assertTrue(inner.pipeline().getBlendFunction().isEmpty());
        assertTrue(shell.pipeline().getBlendFunction().isPresent());
        *///?} else {
        assertSame(RenderType.entitySolid(texture), inner);
        assertSame(RenderType.entityTranslucentEmissive(texture, false), shell);
        //?}
    }

    @Test
    void rearViewCompositesFarFrontShellCardAndNearBackShell() {
        assertEquals(5, TileGlass.shellSide(false, false));
        assertEquals(4, TileGlass.shellSide(false, true));
        assertEquals(4, TileGlass.shellSide(true, false));
        assertEquals(5, TileGlass.shellSide(true, true));
        assertEquals(4, TileGlass.innerFaceQuads(true).size());
        assertTrue(TileGlass.innerFaceQuads(true).stream().allMatch(v -> v.nz() == -1f));
        assertTrue(TileGlass.innerFaceQuads(false).stream().allMatch(v -> v.nz() == 1f));
    }

    @Test
    void projectionKeepsEverySlotAndUsesTheActualTileBackForOpaqueCodes() {
        assertEquals(0f, TileGeometry.GLASSMAP_TILT, 0f);
        List<Integer> raw = List.of(15 | FLAG, 0, 37, 37 | FLAG, 0 | FLAG, 16 | FLAG, 105 | FLAG, 999 | FLAG);
        var mapped = java.util.stream.IntStream.range(0, raw.size())
                .mapToObj(i -> TableLayout.glassMapTile(2, 0, raw.get(i), i, raw.size(), false)).toList();
        assertEquals(List.of(4, -1, -1, 24, -1, 5, 34, -1), mapped.stream().map(Tile::face).toList());
        var mesh = RoundedTileMesh.faces();
        for (var tile : mapped) {
            boolean glass = tile.face() >= 0;
            assertEquals(glass, tile.transparent());
            assertEquals(glass, TileGlass.isGlass(tile));
            assertTrue(TileGeometry.isTileBody(tile));
            var transform = TileGeometry.localTransform(tile);
            var printed = mesh.get(4).stream().filter(v -> v.nz() > .9999f).findFirst().orElseThrow();
            var back = mesh.get(5).stream().filter(v -> v.nz() < -.9999f).findFirst().orElseThrow();
            var printNormal = transform.transformDirection(printed.nx(), printed.ny(), printed.nz(), new Vector3f());
            var backNormal = transform.transformDirection(back.nx(), back.ny(), back.nz(), new Vector3f());
            float thicknessScale = glass ? 1 : TileGeometry.DARK_PROJECTION_THICKNESS;
            assertEquals(thicknessScale, printNormal.length() / tile.scale(), .0001f);
            printNormal.normalize();
            backNormal.normalize();
            assertEquals(glass ? 1f : -1f, printNormal.y, .0001f);
            assertEquals(glass ? -1f : 1f, backNormal.y, .0001f);
            assertEquals(0f, printNormal.x, .0001f);
            assertEquals(0f, printNormal.z, .0001f);
            assertEquals(0f, backNormal.x, .0001f);
            assertEquals(0f, backNormal.z, .0001f);
            assertFlatProjection(tile);
            // Tilt metadata is inert for compatibility only; it must no longer lean a projection.
            var stale = tile.tiltedToward(3);
            assertEquals(3, stale.tiltTowardSeat());
            assertFlatProjection(stale, false);
        }
    }

    @Test
    void outOfRangeViewersStillReceiveFlatSpectatorProjections() {
        for (int seat = 0; seat < 4; seat++) {
            for (int viewer : new int[] {-1, 4, 99, Integer.MIN_VALUE}) {
                var projected = TableLayout.glassMapTile(seat, viewer, 15 | FLAG, 0, 1, false);
                assertFlatProjection(projected);
                assertEquals(seat * 90f, projected.yaw(), 0f);
            }
        }
    }

    @Test
    void projectionsUseCenteredSlotsAndReadingDirectionAcrossSeatsAndDraws() {
        for (int viewer = -1; viewer < 4; viewer++) {
            for (int seat = 0; seat < 4; seat++) {
                if (seat == viewer) continue;
                var toSeat = new org.joml.Matrix4f().rotateY((float) Math.toRadians(-seat * 90f));
                boolean opposite = viewer >= 0 && Math.floorMod(seat - viewer, 4) == 2;
                var reading = new org.joml.Matrix4f().rotateY((float) Math.toRadians(-(opposite ? viewer : seat) * 90f));
                int toward = viewer < 0 ? (seat + 2) % 4 : viewer;
                var eyeDirection = new Vector3f(0, 0, 1).rotateY((float) Math.toRadians(toward * 90));
                for (int count : List.of(13, 14)) {
                    Tile previous = null;
                    var row = TableLayout.seatRow(count, count == 14, List.of());
                    for (int slot = 0; slot < count; slot++) {
                        boolean drawn = slot == 13;
                        int raw = count == 14 ? 37 | FLAG : 0;
                        var hand = row.handTile("hand", seat, 37, slot, drawn, false);
                        var projected = TableLayout.glassMapTile(seat, viewer, raw, slot, count, count == 14);
                        assertFlatProjection(projected);
                        var p = toSeat.transformPosition(projected.x(), projected.y(), projected.z(), new Vector3f());
                        assertTrue(p.z - TileGeometry.HEIGHT * projected.scale() / 2 >= .97854f);
                        assertTrue(p.z + TileGeometry.HEIGHT * projected.scale() / 2 <= 1.16146f);
                        var b = tileBounds(projected);
                        assertEquals(1.003f, b[4], .0001f);
                        float top = 1.003f + TileGeometry.THICKNESS * projected.scale()
                                * (count == 14 ? 1 : TileGeometry.DARK_PROJECTION_THICKNESS);
                        assertEquals(top, b[5], .0001f);
                        assertTrue(b[5] < 1.155f);
                        assertFootprintsClear(List.of(projected), List.of(hand));
                        assertEquals((opposite ? viewer : seat) * 90f, projected.yaw());
                        assertEquals(count == 14 ? 24 : -1, projected.face());
                        assertEquals(count == 14 ? -90f : 90f, projected.pitch());
                        assertEquals(count == 14, projected.transparent());
                        var transform = TileGeometry.localTransform(projected);
                        var normal = transform.transformDirection(new Vector3f(0, 0, count == 14 ? 1 : -1)).normalize();
                        assertEquals(0f, normal.dot(eyeDirection), .0001f);
                        assertEquals(1f, normal.y, .0001f);
                        var across = transform.transformDirection(new Vector3f(1, 0, 0)).normalize();
                        assertEquals(0f, across.y, .0001f);
                        if (count == 14) {
                            var right = reading.transformDirection(new Vector3f(across));
                            var topNormal = reading.transformDirection(
                                    transform.transformDirection(new Vector3f(0, 1, 0)).normalize());
                            assertEquals(1f, right.x, .0001f, "printed face is not mirrored");
                            assertEquals(-1f, topNormal.z, .0001f, "printed face is upright");
                        }
                        if (previous != null) {
                            var delta = new Vector3f(projected.x() - previous.x(), 0, projected.z() - previous.z());
                            assertTrue(Math.abs(delta.dot(across)) > TileGeometry.WIDTH * projected.scale());
                            if (drawn) assertEquals(.15230f,
                                    delta.length(), .0001f);
                        }
                        previous = projected;
                    }
                }
            }
        }
    }

    @Test
    void handOnlyMotionDoesNotMoveASettledProjection() {
        var hand = TableLayout.handTile("hand-1-0", 1, 5, 0, 1, false, false);
        var projection = TableLayout.glassMapTile(1, 0, 0, 0, 1, false);
        var settled = List.of(hand, projection);
        var staticMotion = new TableTransition(settled, settled, new JsonArray(), 0, null);
        assertSame(settled, staticMotion.sample(0));
        assertSame(settled, staticMotion.sample(80_000_000L));
        assertSame(settled, staticMotion.sample(200_000_000L));

        var shifted = List.of(hand.pose(hand.x(), hand.y(), hand.z() + .05f,
                hand.yaw(), hand.pitch(), hand.face()), projection);
        var motion = new TableTransition(settled, shifted, new JsonArray(), 0, null);
        assertEquals(projection, motion.sample(60_000_000L).getLast());
    }

    @Test
    void projectionRowStaysWithinItsCorridorDuringDrawDiscardAndMeld() {
        for (int seat = 0; seat < 4; seat++) {
            int viewer = (seat + 1) % 4;
            var before = ProtocolTest.projection(viewer);
            before.getAsJsonObject("public").addProperty("washizu_layouts", true);
            before.getAsJsonObject("public").getAsJsonArray("hand_counts").set(seat, new com.google.gson.JsonPrimitive(13));
            var after = before.deepCopy();
            after.getAsJsonObject("public").getAsJsonArray("hand_counts").set(seat, new com.google.gson.JsonPrimitive(14));
            after.getAsJsonObject("display").getAsJsonArray("drawn_seats").set(seat, new com.google.gson.JsonPrimitive(true));
            var game = UUID.fromString(before.get("game_id").getAsString());
            int drawingSeat = seat;
            var previous = TableLayout.layout(new BoardFixture(before, game, viewer));
            var target = TableLayout.layout(new BoardFixture(after, game, viewer));
            var events = com.google.gson.JsonParser.parseString("[{\"type\":\"tsumo\",\"actor\":" + seat + "}]").getAsJsonArray();
            var motion = new TableTransition(previous, target, events, 0, TableWall.counted(1).withHole(true));
            assertProjectionMotion(motion, drawingSeat, 14);

            var discarded = before.deepCopy();
            var river = discarded.getAsJsonObject("public").getAsJsonArray("discards").get(seat).getAsJsonArray();
            var drop = new JsonObject();
            drop.addProperty("tile", 4);
            river.add(drop);
            var discard = com.google.gson.JsonParser.parseString(
                    "[{\"type\":\"dahai\",\"from_drawn\":true,\"actor\":" + seat + "}]").getAsJsonArray();
            assertProjectionMotion(new TableTransition(target,
                    TableLayout.layout(new BoardFixture(discarded, game, viewer)), discard, 0, TableWall.counted(1).withHole(true)),
                    drawingSeat, 13);

            var claimed = before.deepCopy();
            claimed.getAsJsonObject("public").getAsJsonArray("hand_counts").set(seat, new com.google.gson.JsonPrimitive(11));
            var openTriplet = new JsonObject();
            openTriplet.addProperty("type", "pon");
            openTriplet.addProperty("target", viewer);
            openTriplet.add("tiles", com.google.gson.JsonParser.parseString("[4,4,4]"));
            claimed.getAsJsonObject("public").getAsJsonArray("melds").get(seat).getAsJsonArray().add(openTriplet);
            before.getAsJsonObject("public").getAsJsonArray("discards").get(viewer).getAsJsonArray().add(drop);
            var meld = com.google.gson.JsonParser.parseString(
                    "[{\"type\":\"pon\",\"actor\":" + seat + ",\"target\":" + viewer + "}]").getAsJsonArray();
            assertProjectionMotion(new TableTransition(TableLayout.layout(new BoardFixture(before, game, viewer)),
                    TableLayout.layout(new BoardFixture(claimed, game, viewer)), meld, 0, TableWall.counted(1).withHole(true)),
                    drawingSeat, 11);
        }
    }

    @Test
    void everyAdjacentPairClearsBothCornerEdgesAtFullHandSize() {
        for (int seat = 0; seat < 4; seat++) {
            int adjacent = (seat + 1) % 4;
            for (int count : List.of(13, 14)) {
                for (int adjacentCount : List.of(13, 14)) {
                    var row = projectionRow(seat, count);
                    var next = projectionRow(adjacent, adjacentCount);
                    assertProjectionGaps(row);
                    assertProjectionGaps(next);
                    assertFootprintsClear(row, next);
                }
            }
        }
    }

    @Test
    void delayedDrawCommitsTheWholeMixedMaterialRowAtItsCue() {
        var before = projectionRow(0, 13);
        var after = projectionRow(0, 14);
        var changed = new ArrayList<>(after);
        changed.set(0, TableLayout.glassMapTile(0, -1, 15 | FLAG, 0, 14, true));
        var cues = com.google.gson.JsonParser.parseString(
                "[{\"type\":\"tsumo\",\"actor\":1},{\"type\":\"tsumo\",\"actor\":0}]").getAsJsonArray();
        var motion = new TableTransition(before, changed, cues, 0, null);
        for (int ms = 0; ms <= 300; ms++) {
            var frame = motion.sample(ms * 1_000_000L);
            assertEquals(ms < 144 ? before : changed, frame);
            assertProjectionGaps(frame);
            assertFootprintsClear(frame, projectionRow(1, 14));
            for (var tile : frame) assertFlatProjection(tile);
        }
    }

    @Test
    void overlappingTurnsKeepTheOlderRowsOwnCueBoundary() {
        var oldRow = projectionRow(0, 13);
        var drawn = projectionRow(0, 14);
        var separateDraw = projectionRow(2, 14);
        var next = new ArrayList<>(drawn);
        next.addAll(separateDraw);
        var scene = new TableScene();
        var game = UUID.randomUUID();
        scene.updateProjected(game, 1, oldRow, null, null, null, new JsonArray(), 0, true);
        var first = com.google.gson.JsonParser.parseString(
                "[{\"type\":\"tsumo\",\"actor\":1},{\"type\":\"tsumo\",\"actor\":0}]").getAsJsonArray();
        var second = com.google.gson.JsonParser.parseString("[{\"type\":\"tsumo\",\"actor\":2}]").getAsJsonArray();
        scene.updateProjected(game, 2, drawn, null, null, null, first, 1_000_000L, false);
        scene.updateProjected(game, 3, next, null, null, null, second, 50_000_000L, false);
        var early = scene.sample(100_000_000L);
        assertEquals(oldRow, early.stream().filter(tile -> tile.seat() == 0).toList());
        assertEquals(separateDraw, early.stream().filter(tile -> tile.seat() == 2).toList());
        assertEquals(next, scene.sample(160_000_000L));
    }

    private static List<Tile> projectionRow(int seat, int count) {
        return java.util.stream.IntStream.range(0, count).mapToObj(slot ->
                TableLayout.glassMapTile(seat, -1, slot % 2 == 0 ? 0 : 37 | FLAG, slot, count, count == 14)).toList();
    }

    private static void assertProjectionMotion(TableTransition motion, int seat, int count) {
        for (int ms = 0; ms <= 720; ms += 4) {
            var copies = motion.sample(ms * 1_000_000L).stream()
                    .filter(t -> TileGeometry.isProjection(t) && t.seat() == seat).toList();
            assertEquals(count, copies.size());
            assertProjectionGaps(copies);
            for (var copy : copies) {
                assertEquals(-1, copy.face());
                assertFlatProjection(copy);
            }
        }
    }

    private static void assertProjectionGaps(List<Tile> row) {
        float halfWidth = TileGeometry.WIDTH * TileGeometry.GLASSMAP_SCALE / 2;
        for (int i = 0; i < row.size(); i++) {
            float along = TableLayout.along(row.get(i));
            assertTrue(Math.abs(along) + halfWidth <= .976545f);
            if (i > 0) assertTrue(along - TableLayout.along(row.get(i - 1)) > 2 * halfWidth);
        }
    }

    @Test
    void flatLayoutKeepsSeatedAndSpectatorProjectionsLevelOnTheFelt() {
        int[] rawCodes = {15 | FLAG, 0, 37, 37 | FLAG, 0 | FLAG, 16 | FLAG, 105 | FLAG, 999 | FLAG,
                12, 34 | FLAG, 5, 21 | FLAG, 36 | FLAG, 4 | FLAG};
        for (int viewer : new int[] {0, 1, 2, 3, -1, 4}) {
            boolean seated = viewer >= 0 && viewer < 4;
            for (int count : new int[] {13, 14}) {
                var hands = new ArrayList<List<Integer>>();
                for (int seat = 0; seat < 4; seat++) {
                    var hand = new ArrayList<Integer>();
                    for (int slot = 0; slot < count; slot++)
                        hand.add(rawCodes[(seat * 3 + slot) % rawCodes.length]);
                    hands.add(List.copyOf(hand));
                }
                JsonObject publicData = new JsonObject();
                publicData.addProperty("washizu_layouts", true);
                JsonArray discards = new JsonArray();
                for (int seat = 0; seat < 4; seat++) discards.add(new JsonArray());
                publicData.add("discards", discards);
                JsonArray melds = new JsonArray();
                for (int seat = 0; seat < 4; seat++) melds.add(new JsonArray());
                publicData.add("melds", melds);
                var tiles = TableLayout.layout(new View(hands, publicData, viewer));
                var standing = tiles.stream()
                        .filter(t -> t.standing() && t.key().startsWith("hand-")).toList();
                var projected = tiles.stream().filter(TileGeometry::isProjection).toList();
                assertEquals((seated ? 3 : 4) * count, projected.size());
                assertEquals(4 * count, standing.size());
                for (int seat = 0; seat < 4; seat++) {
                    int currentSeat = seat;
                    var seatProjections = projected.stream().filter(t -> t.seat() == currentSeat).toList();
                    if (seated && seat == viewer) {
                        assertTrue(seatProjections.isEmpty(), "own hand is never projected");
                        continue;
                    }
                    assertEquals(count, seatProjections.size());
                    assertProjectionGaps(seatProjections);
                    assertEquals(-TableLayout.along(seatProjections.getFirst()),
                            TableLayout.along(seatProjections.getLast()), .0001f);
                    int relative = seated ? Math.floorMod(seat - viewer, 4) : 0;
                    float expectedYaw = (seated && relative == 2 ? viewer : seat) * 90f;
                    assertTrue(seatProjections.stream().allMatch(t -> Math.abs(t.yaw() - expectedYaw) < .0001f));
                    int transparent = (int) seatProjections.stream().filter(Tile::transparent).count();
                    int dark = (int) seatProjections.stream().filter(TileGeometry::isDarkProjection).count();
                    assertEquals(seatProjections.size(), transparent + dark);
                    assertTrue(transparent > 0, "transparent projections cover seat " + seat);
                    assertTrue(dark > 0, "dark projections cover seat " + seat);
                    for (var tile : seatProjections) {
                        assertFlatProjection(tile);
                        int slot = Integer.parseInt(tile.key().substring(tile.key().lastIndexOf('-') + 1));
                        int expectedFace = projectionFace(hands.get(seat).get(slot));
                        assertEquals(expectedFace, tile.face());
                        assertEquals(expectedFace >= 0, tile.transparent());
                        assertEquals(expectedFace >= 0 ? -90f : 90f, tile.pitch(), 0f);

                    }
                }
                assertFootprintsClear(projected, standing);
                for (var tile : projected) {
                    var bounds = tileBounds(tile);
                    assertTrue(bounds[4] >= 1.003f - .0001f, "projection bottom must stay on the table");
                    assertTrue(bounds[1] <= TableLayout.FELT_EDGE && bounds[0] >= -TableLayout.FELT_EDGE);
                    assertTrue(bounds[3] <= TableLayout.FELT_EDGE && bounds[2] >= -TableLayout.FELT_EDGE);
                }
            }
        }
    }

    @Test
    void allMeldCountsAndFiveRiverRowsClearPublicProjectionsAndTheDoraRack() {
        var openKan = List.of(1, 11, 0, 11, 0, 11, 0, 11);
        var secondOpenKan = List.of(0, 22, 1, 22, 0, 22, 0, 22);
        var addedKan = List.of(0, 33, 3, 33, 1, 33, 0, 33);
        var closedKan = List.of(2, 41, 2, 41, 2, 41, 2, 41);
        var combination = List.of(addedKan, openKan, secondOpenKan, closedKan);
        var rivers = new ArrayList<Tile>();
        for (int seat = 0; seat < 4; seat++) {
            for (int i = 0; i < 30; i++)
                rivers.add(TableLayout.tile("river-" + seat + "-" + i, seat, 4,
                        (i % 6 - 2.5f) * TileGeometry.PITCH * TileGeometry.RIVER_SCALE,
                        TileGeometry.CENTER_HALF + .11f + (i / 6) * .13f, false, i == 0));
        }
        for (int viewer = -1; viewer < 4; viewer++) {
            for (int groups = 0; groups <= 4; groups++) {
                var projected = new ArrayList<Tile>();
                var standing = new ArrayList<Tile>();
                var melds = new ArrayList<Tile>();
                for (int seat = 0; seat < 4; seat++) {
                    var packed = new ArrayList<Tile>();
                    int count = 14 - 3 * groups;
                    SalasasaTableLayout.melds(packed, seat, combination.subList(0, groups),
                            TableWall::face, false, false, true);
                    var row = TableLayout.seatRow(count, true, packed);
                    row.appendExposed(melds, packed);
                    for (int slot = 0; slot < count; slot++) {
                        var hand = row.handTile("hand-" + seat + "-" + slot, seat, 37, slot, slot == count - 1, false);
                        standing.add(hand);
                        if (seat == viewer) continue;
                        var copy = TableLayout.glassMapTile(seat, viewer, slot % 2 == 0 ? 37 | FLAG : 0, slot, count, true);
                        projected.add(copy);
                    }
                }
                for (int seat = 0; seat < 4; seat++) {
                    int currentSeat = seat;
                    var row = projected.stream().filter(t -> t.seat() == currentSeat).toList();
                    assertProjectionGaps(row);
                    if (!row.isEmpty()) assertEquals(-TableLayout.along(row.getFirst()),
                            TableLayout.along(row.getLast()), .0001f);
                }
                assertFootprintsClear(projected, standing);
                assertFootprintsClear(projected, melds);
                assertFootprintsClear(projected, rivers);
                assertEquals(4L * groups * 4, melds.size());
                for (var added : melds.stream().filter(t -> t.key().endsWith("-added")).toList()) {
                    var called = melds.stream().filter(t -> t.key().startsWith("meld-" + added.seat() + "-0-")
                            && t.sideways() && !t.key().endsWith("-added")).findFirst().orElseThrow();
                    var baseBounds = tileBounds(called);
                    var addedBounds = tileBounds(added);
                    assertArrayEquals(java.util.Arrays.copyOf(baseBounds, 4), java.util.Arrays.copyOf(addedBounds, 4), .0001f);
                    assertEquals(TileGeometry.GAP, addedBounds[4] - baseBounds[5], .0001f);
                }
                var rack = new ArrayList<Tile>();
                for (int i = 0; i < 5; i++) rack.add(TableLayout.doraRackTile("rack-" + i, 34, true, i, 5, -1));
                assertFootprintsClear(projected, rack);
                assertFootprintsClear(rack, rivers);
                assertFootprintsClear(rack, melds);
            }
        }
    }

    private static void assertFlatProjection(Tile tile) {
        assertFlatProjection(tile, true);
    }

    private static void assertFlatProjection(Tile tile, boolean expectNoTiltMetadata) {
        boolean glass = tile.face() >= 0;
        assertEquals(glass, tile.transparent());
        assertEquals(glass, TileGlass.isGlass(tile));
        assertEquals(TileGeometry.GLASSMAP_SCALE, tile.scale(), .00001f);
        assertEquals(0f, TileGeometry.GLASSMAP_TILT, 0f);
        if (expectNoTiltMetadata)
            assertEquals(-1, tile.tiltTowardSeat(), "flat projections carry no tilt metadata");
        float thicknessScale = glass ? 1f : TileGeometry.DARK_PROJECTION_THICKNESS;
        float expectedHeight = TileGeometry.THICKNESS * tile.scale() * thicknessScale;
        var transform = TileGeometry.localTransform(tile);
        var localX = transform.transformDirection(new Vector3f(1, 0, 0)).normalize();
        var localY = transform.transformDirection(new Vector3f(0, 1, 0)).normalize();
        assertEquals(0f, localX.y, .0001f, "no lateral roll across the projection width");
        assertEquals(0f, localY.y, .0001f, "no pitch tilt across the projection height");
        var localZ = transform.transformDirection(new Vector3f(0, 0, 1));
        assertEquals(thicknessScale, localZ.length() / tile.scale(), .0001f);
        var zNormal = new Vector3f(localZ).normalize();
        assertEquals(glass ? 1f : -1f, zNormal.y, .0001f);
        assertEquals(0f, zNormal.x, .0001f);
        assertEquals(0f, zNormal.z, .0001f);
        var topNormal = glass ? new Vector3f(zNormal) : new Vector3f(zNormal).negate();
        assertEquals(1f, topNormal.y, .0001f, "the visible top face must look straight up");
        assertEquals(0f, topNormal.x, .0001f);
        assertEquals(0f, topNormal.z, .0001f);

        float bottomY = glass ? facePlaneY(tile, -1f) : facePlaneY(tile, 1f);
        float topY = glass ? facePlaneY(tile, 1f) : facePlaneY(tile, -1f);
        assertEquals(1.003f, bottomY, .0001f, "projection bottom sits on the 1.003 table baseline");
        assertEquals(1.003f + expectedHeight, topY, .0001f, "projection top matches its scaled thickness");

        var bounds = tileBounds(tile);
        assertEquals(1.003f, bounds[4], .0001f);
        assertEquals(1.003f + expectedHeight, bounds[5], .0001f);
        int quarter = Math.round(tile.yaw() / 90f);
        boolean alongX = Math.floorMod(quarter, 2) == 0;
        float xExtent = (alongX ? TileGeometry.WIDTH : TileGeometry.HEIGHT) * tile.scale();
        float zExtent = (alongX ? TileGeometry.HEIGHT : TileGeometry.WIDTH) * tile.scale();
        assertEquals(xExtent, bounds[1] - bounds[0], .0001f, "flat footprint width");
        assertEquals(zExtent, bounds[3] - bounds[2], .0001f, "flat footprint depth");
        assertTrue(TileContactShadow.footprint(tile).isPresent(), "flat projection casts a contact shadow");
    }

    /** World height of the four corners on one local-Z face, verified to be coplanar and horizontal. */
    private static float facePlaneY(Tile tile, float localZSign) {
        var transform = TileGeometry.localTransform(tile);
        float y = Float.NaN;
        int count = 0;
        for (int corner = 0; corner < 8; corner++) {
            if (((corner & 1) == 0 ? -1f : 1f) != localZSign) continue;
            float cornerY = transform.transformPosition(TileOutline.corner(corner)).y;
            if (count++ == 0) y = cornerY;
            else assertEquals(y, cornerY, .0001f,
                    "four corners of a flat projection face must share one world height");
        }
        assertEquals(4, count);
        return y;
    }

    private static int projectionFace(int raw) {
        int face = WashizuTiles.isTransparent(raw) ? TableWall.face(raw) : -1;
        return face >= 0 && face <= TileGlass.LAST_GLASS_FACE ? face : -1;
    }

    private static void assertFootprintsClear(List<Tile> left, List<Tile> right) {
        for (var tile : left) {
            var a = tileBounds(tile);
            for (var other : right) {
                var b = tileBounds(other);
                float gap = Math.max(Math.max(a[0] - b[1], b[0] - a[1]),
                        Math.max(a[2] - b[3], b[2] - a[3]));
                assertTrue(gap > .001f, () -> tile.key() + " and " + other.key() + " clearance " + gap);
            }
        }
    }

    private static float[] tileBounds(Tile tile) {
        var transform = TileGeometry.localTransform(tile);
        float[] bounds = {Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY,
                Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY};
        for (int x : new int[]{-1, 1})
            for (int y : new int[]{-1, 1})
                for (int z : new int[]{-1, 1}) {
                    var pos = transform.transformPosition(new Vector3f(x * TileGeometry.WIDTH / 2,
                            y * TileGeometry.HEIGHT / 2, z * TileGeometry.THICKNESS / 2));
                    bounds[0] = Math.min(bounds[0], pos.x);
                    bounds[1] = Math.max(bounds[1], pos.x);
                    bounds[2] = Math.min(bounds[2], pos.z);
                    bounds[3] = Math.max(bounds[3], pos.z);
                    bounds[4] = Math.min(bounds[4], pos.y);
                    bounds[5] = Math.max(bounds[5], pos.y);
                }
        return bounds;
    }

    @Test
    void layoutCarriesTransparentFlagForHandsRiversMeldsAndKeepsMasksOpaque() {
        List<List<Integer>> hands = new ArrayList<>();
        hands.add(new ArrayList<>(List.of(5 | FLAG, 8, 37)));
        hands.add(new ArrayList<>(List.of(0, 6 | FLAG)));
        hands.add(List.of());
        hands.add(List.of());

        JsonObject publicData = new JsonObject();
        JsonArray discards = new JsonArray();
        for (int seat = 0; seat < 4; seat++) discards.add(new JsonArray());
        JsonObject river = new JsonObject();
        river.addProperty("tile", 9 | FLAG);
        discards.get(0).getAsJsonArray().add(river);
        publicData.add("discards", discards);

        JsonArray melds = new JsonArray();
        for (int seat = 0; seat < 4; seat++) melds.add(new JsonArray());
        JsonObject chi = new JsonObject();
        chi.addProperty("type", "chi");
        JsonArray chiTiles = new JsonArray();
        chiTiles.add(15 | FLAG);
        chiTiles.add(16 | FLAG);
        chiTiles.add(17 | FLAG);
        chi.add("tiles", chiTiles);
        melds.get(1).getAsJsonArray().add(chi);
        JsonObject concealed = new JsonObject();
        concealed.addProperty("type", "ankan");
        JsonArray concealedTiles = new JsonArray();
        for (int i = 0; i < 4; i++) concealedTiles.add(21 | FLAG);
        concealed.add("tiles", concealedTiles);
        melds.get(2).getAsJsonArray().add(concealed);
        publicData.add("melds", melds);

        var view = new View(hands, publicData);
        var tiles = TableLayout.layout(view);

        Tile handFlagged = single(tiles, t -> t.key().startsWith("hand-0-") && t.face() == 5);
        assertTrue(handFlagged.transparent());
        Tile handOpaque = single(tiles, t -> t.key().startsWith("hand-0-") && t.face() == 8);
        assertFalse(handOpaque.transparent());
        Tile handMask = single(tiles, t -> t.key().startsWith("hand-0-") && t.face() == 37);
        assertFalse(handMask.transparent());

        Tile riverTile = single(tiles, t -> t.key().startsWith("river-0-"));
        assertEquals(9, riverTile.face());
        assertTrue(riverTile.transparent());

        var placedChi = tiles.stream().filter(t -> t.key().startsWith("meld-1-0-")).toList();
        assertEquals(3, placedChi.size());
        assertTrue(placedChi.stream().allMatch(Tile::transparent));
        assertEquals(List.of(15, 16, 17), placedChi.stream().map(Tile::face).sorted().toList());

        var hiddenKong = tiles.stream().filter(t -> t.key().startsWith("meld-2-0-")).toList();
        assertEquals(4, hiddenKong.size());
        assertEquals(2, hiddenKong.stream().filter(t -> t.face() == 37 && !t.transparent()).count());
        assertEquals(2, hiddenKong.stream().filter(t -> t.face() == 21 && t.transparent()).count());

        var opaqueView = new View(List.of(List.of(5, 8), List.of(), List.of(), List.of()), new JsonObject());
        assertTrue(TableLayout.layout(opaqueView).stream().noneMatch(Tile::transparent));
    }

    @Test
    void meldLayoutKeepsAddedKongTransparencyAndGenericInvalidValuesStaySafe() {
        var output = new ArrayList<Tile>();
        List<List<Integer>> masks = List.of(List.of(3, 13 | FLAG, 0, 11 | FLAG, 1, 11 | FLAG));
        SalasasaTableLayout.melds(output, 0, masks, value -> value);
        Tile added = single(output, t -> t.key().endsWith("-added"));
        assertEquals(13, added.face());
        assertTrue(added.transparent());
        assertTrue(output.stream().filter(t -> !t.key().endsWith("-added"))
                .allMatch(t -> t.face() == 11 && t.transparent()));

        // Opaque non-Washizu melds never enter the glass pass.
        var plain = new ArrayList<Tile>();
        SalasasaTableLayout.melds(plain, 0, List.of(List.of(0, 11, 0, 12, 0, 13)), value -> value);
        assertTrue(plain.stream().noneMatch(Tile::transparent));
        assertTrue(plain.stream().allMatch(t -> t.face() >= 11 && t.face() <= 13));

        var ankan = new ArrayList<Tile>();
        SalasasaTableLayout.melds(ankan, 0,
                List.of(List.of(2, 13 | FLAG, 0, 0, 0, 13 | FLAG, 2, 13 | FLAG)), value -> value);
        assertEquals(List.of(true, true, false, true), ankan.stream().map(Tile::transparent).toList());
        assertEquals(List.of(13, 13, 37, 13), ankan.stream().map(Tile::face).toList());
        assertEquals(90f, ankan.getFirst().pitch());
        assertEquals(90f, ankan.getLast().pitch());
    }

    @Test
    void wallDisplayTilesKeepGlassOnlyForRealFlaggedFaces() {
        TableWall wall = TableWall.projected(List.of(4, 5, 6, 7), 0);
        Tile glass = wall.displayTile(4, List.of(15 | FLAG));
        assertEquals(4, glass.face());
        assertTrue(glass.transparent());
        Tile opaque = wall.displayTile(4, List.of(15));
        assertEquals(4, opaque.face());
        assertFalse(opaque.transparent());
        Tile masked = wall.displayTile(4, List.of(0));
        assertEquals(37, masked.face());
        assertFalse(masked.transparent());
        Tile invalid = wall.displayTile(4, List.of(Integer.MAX_VALUE | FLAG));
        assertEquals(37, invalid.face());
        assertFalse(invalid.transparent());
    }

    @Test
    void tableWallFaceAndGuiMappingStripTheTransparentBitSafely() {
        assertEquals(0, TableWall.face(11 | FLAG));
        assertEquals(4, TableWall.face(15 | FLAG));
        assertEquals(32, TableWall.face(47 | FLAG));
        assertEquals(34, TableWall.face(105 | FLAG));
        assertEquals(37, TableWall.face(0));
        assertEquals(24, TableWall.face(37 | FLAG));
        assertEquals(37, TableWall.face(Integer.MAX_VALUE | FLAG));
        assertEquals(37, TableWall.face(1000 | FLAG));
        for (int raw : new int[] {11, 15, 37, 47, 105, 205, 305, 0, 999, Integer.MIN_VALUE}) {
            int visual = TableWall.face(raw);
            assertTrue(visual >= 0 && visual <= 37, "safe face for " + raw);
            assertEquals(visual, TableWall.face(raw | FLAG));
        }

        assertEquals(5, TileGlass.guiFace(5 | FLAG));
        assertEquals(37, TileGlass.guiFace(37 | FLAG));
        assertTrue(TileGlass.isTransparentGui(5 | FLAG));
        assertFalse(TileGlass.isTransparentGui(5));
    }

    private static TileGlass.Vertex find(
            List<TileGlass.Vertex> vertices, int from, int to, float x, float y, float normalZ) {
        return vertices.subList(from, to).stream()
                .filter(v -> Math.abs(v.x() - x) < 1e-5f
                        && Math.abs(v.y() - y) < 1e-5f
                        && Math.abs(v.nz() - normalZ) < 1e-5f)
                .findFirst()
                .orElseThrow();
    }

    private static Tile single(List<Tile> tiles, java.util.function.Predicate<Tile> filter) {
        var matches = tiles.stream().filter(filter).toList();
        assertEquals(1, matches.size(), "expected one tile for " + filter);
        return matches.getFirst();
    }

    private record View(List<List<Integer>> hands, JsonObject publicData, int viewerSeat)
            implements TableLayout.View {
        View(List<List<Integer>> hands, JsonObject publicData) {
            this(hands, publicData, 0);
        }

        @Override public UUID gameId() { return new UUID(1, 1); }
        @Override public long version() { return 1; }
        @Override public String ruleMode() { return "riichi"; }
        @Override public String status() { return "playing"; }
        @Override public JsonObject publicData() { return publicData; }
        @Override public List<Integer> hand(int seat) { return hands.get(seat); }
        @Override public OptionalInt winningTile(int seat) { return OptionalInt.empty(); }
        @Override public boolean tableObserver() { return viewerSeat < 0 || viewerSeat >= 4; }
        @Override public boolean revealed(int seat) { return false; }
        @Override public boolean hasDrawn(int seat) { return false; }
        @Override public int drawnFace(int seat) { return -1; }
        @Override public int voidSuit(int seat) { return -1; }
        @Override public int decisionSeat() { return 0; }
        @Override public String reactionDiscard() { return null; }
        @Override public TableWall wall() { return TableWall.counted(0); }
    }
}
