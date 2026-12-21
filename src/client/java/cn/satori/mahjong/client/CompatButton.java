package cn.satori.mahjong.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * Version-independent Button base class bridging 1.21.1 renderWidget, 1.21.11 renderContents,
 * 26.1-26.3 extractContents(g, mx, my, pt), and 26.4+ extractContents(g).
 */
abstract class CompatButton extends Button {
    protected CompatButton(int x, int y, int width, int height, Component message, OnPress onPress, CreateNarration createNarration) {
        super(x, y, width, height, message, onPress, createNarration);
    }

    protected CompatButton(int x, int y, int width, int height, Component message, OnPress onPress) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
    }

    protected void drawDefaultButton(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderWidget(g, mouseX, mouseY, partialTick);
    }

    protected void drawButton(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        drawDefaultButton(g, mouseX, mouseY, partialTick);
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        drawButton(g, mouseX, mouseY, partialTick);
    }

}
