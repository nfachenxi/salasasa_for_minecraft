package cn.satori.mahjong.client;

import static org.junit.jupiter.api.Assertions.*;

import cn.satori.mahjong.protocol.WashizuTiles;
import org.junit.jupiter.api.Test;

class WashizuClientTileTest {
    private static final int FLAG = WashizuTiles.TRANSPARENT_BIT;

    @Test
    void guiTileStripsTransparentBitBeforeTextureLookup() {
        assertEquals(5, GuiTile.normalizedFace(5 | FLAG));
        assertEquals(37, GuiTile.normalizedFace(37 | FLAG));
        assertEquals(5, GuiTile.normalizedFace(5));
        assertTrue(GuiTile.isTransparentTile(5 | FLAG));
        assertTrue(GuiTile.isTransparentTile(37 | FLAG));
        assertFalse(GuiTile.isTransparentTile(5));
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
