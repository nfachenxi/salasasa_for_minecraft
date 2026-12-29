package cn.satori.mahjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
//? if >=1.21.11 {
/*import net.minecraft.client.renderer.rendertype.RenderType;
*///?} else {
import net.minecraft.client.renderer.RenderType;
//?}
//? if <1.21.9 {
import net.minecraft.client.renderer.MultiBufferSource;
//?}
import net.minecraft.network.chat.Component;

public interface RenderBuffers {
    VertexConsumer getBuffer(RenderType renderType);

    default VertexConsumer getGlassShellBuffer(RenderType renderType) {
        return getBuffer(renderType);
    }

    default void beginGlassTile() {}

    default VertexConsumer getGlassBackBuffer(RenderType renderType) {
        return getGlassShellBuffer(renderType);
    }

    default VertexConsumer getGlassInnerBuffer(RenderType renderType) {
        return getBuffer(renderType);
    }

    default VertexConsumer getGlassFrontBuffer(RenderType renderType) {
        return getGlassShellBuffer(renderType);
    }

    void drawText(PoseStack pose, Component text, float x, float y, int color, boolean dropShadow,
                  Font.DisplayMode mode, int bgColor, int light);

    //? if <1.21.9 {
    static RenderBuffers of(MultiBufferSource mbs, Font font) {
        return new RenderBuffers() {
            @Override
            public VertexConsumer getBuffer(RenderType renderType) {
                return mbs.getBuffer(renderType);
            }

            @Override
            public void drawText(PoseStack pose, Component text, float x, float y, int color, boolean dropShadow,
                                 Font.DisplayMode mode, int bgColor, int light) {
                font.drawInBatch(text, x, y, color, dropShadow, pose.last().pose(), mbs, mode, bgColor, light);
            }
        };
    }
    //?}
}
