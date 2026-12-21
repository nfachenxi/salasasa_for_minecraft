package cn.satori.mahjong.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractScrollWidget;
import net.minecraft.network.chat.Component;

/**
 * Version-independent scroll container bridging 1.21.1 AbstractScrollWidget,
 * 1.21.11 AbstractTextAreaWidget, 26.1-26.3 extractContents(g, mx, my, delta),
 * and 26.4 extractContents(g).
 */
abstract class CompatScrollWidget extends AbstractScrollWidget {
    protected CompatScrollWidget(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    protected int maxScroll() {
        return getMaxScrollAmount();
    }

    protected void drawBackground(GuiGraphics g) {}

    protected abstract void drawContents(GuiGraphics g, int mouseX, int mouseY, float delta);

    @Override
    protected void renderBackground(GuiGraphics g) {
        drawBackground(g);
    }

    @Override
    protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        drawContents(g, mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        return onKeyPressed(key, scanCode, modifiers);
    }

    protected boolean onKeyPressed(int key, int scanCode, int modifiers) {
        return super.keyPressed(key, scanCode, modifiers);
    }
}
