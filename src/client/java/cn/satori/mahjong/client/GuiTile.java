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
        transparent = transparent && id >= 0 && id <= cn.satori.mahjong.protocol.TileGlass.LAST_GLASS_FACE;
        g.fill(x, y, x + w, y + h, transparent ? 0xA76FB3D0 : id == 37 ? 0xFF52798C : 0xFF304E43);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1,
                transparent ? 0x585BB9E0 : id == 37 ? 0xFF9FD5EA : 0xFFF4EEDB);
        if (id == 37) {
            g.fill(x + 2, y + 2, x + w - 2, y + 3, 0xFFD2EDF8);
            return;
        }
        String hongque = cn.salasasa.platform.HongqueTiles.texture(id);
        int inset = transparent && w >= 11 && h >= 14 ? 2 : 1;
        var face = cn.satori.mahjong.protocol.TileFaceBounds.fit(w - 2 * inset, h - 2 * inset);
        int textureWidth = hongque == null ? 384 : 220;
        int textureHeight = hongque == null ? 528 : 366;
        GuiCompat.blit(
                g,
                SatoriMahjong.id(hongque == null ? "textures/tiles/" + id + ".png" : hongque),
                x + inset + face.x(),
                y + inset + face.y(),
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

    private static void drawGlassBorder(GuiGraphics g, int x, int y, int w, int h) {
        if (w < 5 || h < 5) return;
        g.fill(x + 1, y, x + w - 1, y + 1, 0xECE9FAFF);
        g.fill(x, y + 1, x + 1, y + h / 2, 0xB8D7F3FF);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, 0xB9509DBB);
        g.fill(x + w - 1, y + h / 2, x + w, y + h - 1, 0xA0A6E7FF);
    }
}
