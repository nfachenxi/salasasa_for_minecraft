package cn.satori.mahjong.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
//? if >=1.21.9 {
/*import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
*///?}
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
        //? if >=26.1 {
        /*extractDefaultSprite(g);
        extractDefaultLabel(g.textRendererForWidget(this, net.minecraft.client.gui.GuiGraphicsExtractor.HoveredTextEffects.NONE));
        *///?} else if >=1.21.11 {
        /*renderDefaultSprite(g);
        renderDefaultLabel(g.textRendererForWidget(this, net.minecraft.client.gui.GuiGraphics.HoveredTextEffects.NONE));
        *///?} else {
        super.renderWidget(g, mouseX, mouseY, partialTick);
        //?}
    }

    protected void drawButton(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        drawDefaultButton(g, mouseX, mouseY, partialTick);
    }

    //? if >=26.4 {
    /*@Override
    protected void extractContents(GuiGraphics g) {
        drawButton(g, g.mouseX(), g.mouseY(), 0f);
    }
    *///?} else if >=26.1 {
    /*@Override
    protected void extractContents(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        drawButton(g, mouseX, mouseY, partialTick);
    }
    *///?} else if >=1.21.11 {
    /*@Override
    protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        drawButton(g, mouseX, mouseY, partialTick);
    }
    *///?} else {
    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        drawButton(g, mouseX, mouseY, partialTick);
    }
    //?}

    //? if >=1.21.9 {
    /*@Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return mouseClicked(event.x(), event.y(), event.button());
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return super.mouseClicked(new MouseButtonEvent(mouseX, mouseY, new MouseButtonInfo(button, 0)), false);
    }
    *///?}
}
