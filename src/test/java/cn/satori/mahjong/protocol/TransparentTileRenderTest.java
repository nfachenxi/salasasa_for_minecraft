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
        buffers.getGlassShellBuffer(shell).addVertex(0, 0, 0);
        buffers.getBuffer(inner).addVertex(0, 0, 0);
        var collector = new SubmitNodeStorage();
        buffers.flush(collector);
        assertEquals(List.of(0, 1), List.copyOf(collector.getSubmitsPerOrder().keySet()));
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
        assertEquals(.07f, (front >>> 24) / 255f, .005f);
        assertEquals(.12f, (back >>> 24) / 255f, .005f);
        assertTrue((edge >>> 24) / 255f >= .40f && (edge >>> 24) / 255f <= .58f);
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
        assertEquals(0xD2E4FF, styled & 0xFFFFFF);
        assertTrue((TileGlass.innerColor(0xFF767676) & 0xFF) >= 200);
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
    void deskProjectionMapsOnlyPublicTransparentHandAndDrawTiles() {
        List<Integer> raw = List.of(
                15 | FLAG, 0, 37, 37 | FLAG, 0 | FLAG, 16 | FLAG, 105 | FLAG);
        var mapped = TableLayout.glassMapTiles(2, 0, raw);
        assertTrue(TableLayout.glassMapTiles(0, 0, raw).isEmpty());
        assertEquals(4, mapped.size());
        assertEquals(
                List.of("glassmap-2-0", "glassmap-2-3", "glassmap-2-5", "glassmap-2-6"),
                mapped.stream().map(Tile::key).toList());
        assertEquals(List.of(4, 24, 5, 34), mapped.stream().map(Tile::face).toList());
        for (var tile : mapped) {
            assertTrue(tile.transparent());
            assertTrue(TileGlass.isGlass(tile));
            assertEquals(-90f, tile.pitch());
            assertEquals(TileGeometry.GLASSMAP_SCALE, tile.scale(), .0001f);
        }
        assertFalse(TableLayout.publicGlassMapSource(0));
        assertFalse(TableLayout.publicGlassMapSource(37));
        assertFalse(TableLayout.publicGlassMapSource(0 | FLAG));
        assertTrue(TableLayout.publicGlassMapSource(37 | FLAG));
        assertFalse(TableLayout.publicGlassMapSource(15));
        assertTrue(TableLayout.publicGlassMapSource(15 | FLAG));
    }

    @Test
    void fourteenProjectedTilesClearTheRiversMeldLanesAndDoraForEveryViewer() {
        var hand = java.util.Collections.nCopies(14, 37 | FLAG);
        float riverEdge = TileGeometry.CENTER_HALF + .11f + 4 * .13f
                + TileGeometry.HEIGHT * TileGeometry.RIVER_SCALE / 2;
        for (int viewer = 0; viewer < 4; viewer++) {
            var toViewer = new org.joml.Matrix4f().rotateY((float) Math.toRadians(-viewer * 90f));
            for (int relative : List.of(1, 2, 3)) {
                var tiles = TableLayout.glassMapTiles((viewer + relative) % 4, viewer, hand);
                assertEquals(14, tiles.size());
                float previous = Float.NEGATIVE_INFINITY;
                for (var tile : tiles) {
                    var pos = toViewer.transformPosition(new Vector3f(tile.x(), tile.y(), tile.z()));
                    boolean side = relative != 2;
                    float lateral = side ? pos.z : pos.x;
                    float radius = side ? Math.abs(pos.x) : -pos.z;
                    float halfWidth = TileGeometry.WIDTH * tile.scale() / 2;
                    float halfHeight = TileGeometry.HEIGHT * tile.scale() / 2;
                    float depth = side ? halfWidth : halfHeight;
                    float span = side ? halfHeight : halfWidth;
                    assertTrue(radius - depth > riverEdge);
                    assertTrue(radius + depth < 1.19f);
                    assertTrue(lateral - span > previous);
                    assertTrue(Math.abs(lateral) + span < 1.19f);
                    assertEquals(viewer * 90f, tile.yaw());
                    assertEquals(24, tile.face());
                    previous = lateral + span;
                    // Dora stays in the home lane, and a side strip clears its width even there.
                    assertTrue(side ? Math.abs(pos.x) - halfWidth > .20f : pos.z + halfHeight < 0);
                }
            }
        }
        assertEquals(14, TableLayout.glassMapTiles(0, -1, hand).size(), "public observers include all seats");
        assertTrue(TableLayout.glassMapTiles(1, 0, List.of(0, 37)).isEmpty());
    }

    @Test
    void fourRealMeldsIncludingTwoOpenKansAndAnAddedKanClearAllProjectionLanes() {
        var firstOpenKan = List.of(1, 11, 0, 11, 0, 11, 0, 11);
        var secondOpenKan = List.of(0, 22, 1, 22, 0, 22, 0, 22);
        var addedKan = List.of(0, 33, 3, 33, 1, 33, 0, 33);
        var lastKan = List.of(2, 41, 2, 41, 2, 41, 2, 41);
        var combination = List.of(firstOpenKan, secondOpenKan, addedKan, lastKan);
        float smallestGap = Float.POSITIVE_INFINITY;
        for (int viewer = -1; viewer < 4; viewer++) {
            for (int mapSeat = 0; mapSeat < 4; mapSeat++) {
                if (mapSeat == viewer) continue;
                var mapped = TableLayout.glassMapTiles(mapSeat, viewer, java.util.Collections.nCopies(14, 37 | FLAG));
                assertEquals(14, mapped.size(), "viewer " + viewer + ", seat " + mapSeat);
                for (int meldSeat = 0; meldSeat < 4; meldSeat++) {
                    var melds = new ArrayList<Tile>();
                    SalasasaTableLayout.melds(melds, meldSeat, combination, TableWall::face);
                    assertEquals(16, melds.size());
                    assertTrue(melds.stream().anyMatch(tile -> tile.key().endsWith("-added")));
                    for (var map : mapped) {
                        var a = tileFootprint(map);
                        for (var tile : melds) {
                            var b = tileFootprint(tile);
                            float gap = Math.max(Math.max(a[0] - b[1], b[0] - a[1]),
                                    Math.max(a[2] - b[3], b[2] - a[3]));
                            assertTrue(gap > .001f, () -> map.key() + " and " + tile.key() + " clearance " + gap);
                            smallestGap = Math.min(smallestGap, gap);
                        }
                    }
                }
            }
        }
        assertTrue(smallestGap < .01f, "fixture must exercise the narrow added-kan clearance");

        // The public observer's home-lane strip splits around the five-slot dora rack.
        var homeLane = TableLayout.glassMapTiles(0, -1, java.util.Collections.nCopies(14, 37 | FLAG));
        var rack = new ArrayList<Tile>();
        for (int i = 0; i < 5; i++) rack.add(TableLayout.doraRackTile("rack-" + i, 34, true, i, 5, -1));
        for (var map : homeLane) {
            var a = tileFootprint(map);
            for (var tile : rack) {
                var b = tileFootprint(tile);
                float gap = Math.max(Math.max(a[0] - b[1], b[0] - a[1]),
                        Math.max(a[2] - b[3], b[2] - a[3]));
                assertTrue(gap > .001f, () -> map.key() + " and " + tile.key() + " clearance " + gap);
            }
        }
    }

    private static float[] tileFootprint(Tile tile) {
        var transform = TileGeometry.localTransform(tile);
        float[] bounds = {Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY,
                Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY};
        for (int x : new int[]{-1, 1})
            for (int y : new int[]{-1, 1})
                for (int z : new int[]{-1, 1}) {
                    var pos = transform.transformPosition(new Vector3f(x * TileGeometry.WIDTH / 2,
                            y * TileGeometry.HEIGHT / 2, z * TileGeometry.THICKNESS / 2));
                    bounds[0] = Math.min(bounds[0], pos.x);
                    bounds[1] = Math.max(bounds[1], pos.x);
                    bounds[2] = Math.min(bounds[2], pos.z);
                    bounds[3] = Math.max(bounds[3], pos.z);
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

    private record View(List<List<Integer>> hands, JsonObject publicData) implements TableLayout.View {
        @Override public UUID gameId() { return new UUID(1, 1); }
        @Override public long version() { return 1; }
        @Override public int viewerSeat() { return 0; }
        @Override public String ruleMode() { return "riichi"; }
        @Override public String status() { return "playing"; }
        @Override public JsonObject publicData() { return publicData; }
        @Override public List<Integer> hand(int seat) { return hands.get(seat); }
        @Override public OptionalInt winningTile(int seat) { return OptionalInt.empty(); }
        @Override public boolean tableObserver() { return false; }
        @Override public boolean revealed(int seat) { return false; }
        @Override public boolean hasDrawn(int seat) { return false; }
        @Override public int drawnFace(int seat) { return -1; }
        @Override public int voidSuit(int seat) { return -1; }
        @Override public int decisionSeat() { return 0; }
        @Override public String reactionDiscard() { return null; }
        @Override public TableWall wall() { return TableWall.counted(0); }
    }
}
