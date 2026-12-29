package cn.satori.mahjong.client;

import cn.satori.mahjong.SatoriMahjong;

import net.minecraft.client.gui.GuiGraphics;

/** The same SVG-derived face as the 3D model, framed as an ivory Minecraft inventory tile. */
final class GuiTile {
    static int normalizedFace(int id) {
        return cn.satori.mahjong.protocol.TileGlass.guiFace(id);
    }

    static boolean isTransparentTile(int id) {
        return cn.satori.mahjong.protocol.TileGlass.isTransparentGui(id);
    }

    static void draw(GuiGraphics g, int id, int x, int y, int w, int h) {
        boolean transparent = isTransparentTile(id);
        id = normalizedFace(id);
        g.fill(x, y, x + w, y + h, id == 37 ? 0xFF52798C : 0xFF304E43);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, id == 37 ? 0xFF9FD5EA : 0xFFF4EEDB);
        if (id == 37) {
            g.fill(x + 2, y + 2, x + w - 2, y + 3, 0xFFD2EDF8);
            if (transparent) drawGlassBorder(g, x, y, w, h);
            return;
        }
        String hongque = cn.salasasa.platform.HongqueTiles.texture(id);
        var face = cn.satori.mahjong.protocol.TileFaceBounds.fit(w - 2, h - 2);
        int textureWidth = hongque == null ? 384 : 220;
        int textureHeight = hongque == null ? 528 : 366;
        GuiCompat.blit(
                g,
                SatoriMahjong.id(hongque == null ? "textures/tiles/" + id + ".png" : hongque),
                x + 1 + face.x(),
                y + 1 + face.y(),
                face.width(),
                face.height(),
                0f,
                0f,
                textureWidth,
                textureHeight,
                textureWidth,
                textureHeight);
        if (transparent) drawGlassBorder(g, x, y, w, h);
    }

    /** A thin ice-blue rim distinguishes Washizu transparent tiles without changing layout. */
    private static void drawGlassBorder(GuiGraphics g, int x, int y, int w, int h) {
        if (w < 5 || h < 5) return;
        int rim = 0xFF9FD5EA;
        g.fill(x + 1, y + 1, x + w - 1, y + 2, rim);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, rim);
        g.fill(x + 1, y + 2, x + 2, y + h - 2, rim);
        g.fill(x + w - 2, y + 2, x + w - 1, y + h - 2, rim);
    }
}
