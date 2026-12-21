package cn.satori.mahjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;

public interface RenderBuffers {
    VertexConsumer getBuffer(RenderType renderType);

    void drawText(PoseStack pose, Component text, float x, float y, int color, boolean dropShadow,
                  Font.DisplayMode mode, int bgColor, int light);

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
}
