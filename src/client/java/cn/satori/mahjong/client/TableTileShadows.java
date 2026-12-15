package cn.satori.mahjong.client;

import cn.satori.mahjong.SatoriMahjong;
import cn.satori.mahjong.protocol.TableScene;
import cn.satori.mahjong.protocol.TileContactShadow;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.texture.OverlayTexture;

/** Soft contact darkening on the real tabletop, respecting the world's depth buffer. */
final class TableTileShadows {
    static void render(TableScene.Tile tile, PoseStack pose, RenderBuffers buffers) {
        var shadow = TileContactShadow.footprint(tile);
        if (shadow.isEmpty()) return;
        var bounds = shadow.get();
        pose.pushPose();
        if (tile.viewTransform() != null) pose.mulPose(tile.viewTransform().matrix());
        var matrix = pose.last();
        var vertices = buffers.getBuffer(RenderCompat.entityTranslucent(
                SatoriMahjong.id("textures/block/furniture/ivory.png")));
        float[] xs = {bounds.minX(), bounds.minX(), bounds.maxX(), bounds.maxX()};
        float[] zs = {bounds.minZ(), bounds.maxZ(), bounds.maxZ(), bounds.minZ()};
        for (int i = 0; i < 4; i++) {
            vertices.addVertex(matrix, xs[i], TileContactShadow.SURFACE, zs[i])
                    .setColor(0, 0, 0, bounds.opacity() * 0.65f)
                    .setUv(.5f, .5f)
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(RenderCompat.FULL_BRIGHT)
                    .setNormal(matrix, 0, 1, 0);
        }
        pose.popPose();
    }
}
