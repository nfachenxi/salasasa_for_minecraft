package cn.satori.mahjong.client;

import net.minecraft.client.gui.GuiGraphics;
//? if >=26.1 {
/*import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.components.AbstractTextAreaWidget;
import net.minecraft.client.input.KeyEvent;
*///?} else if >=1.21.4 {
/*import net.minecraft.client.gui.components.AbstractTextAreaWidget;
import net.minecraft.client.input.KeyEvent;
*///?} else {
import net.minecraft.client.gui.components.AbstractScrollWidget;
//?}
import net.minecraft.network.chat.Component;

/**
 * Version-independent scroll container bridging 1.21.1 AbstractScrollWidget,
 * 1.21.11 AbstractTextAreaWidget, 26.1-26.3 extractContents(g, mx, my, delta),
 * and 26.4 extractContents(g).
 */
//? if >=1.21.4 {
/*abstract class CompatScrollWidget extends AbstractTextAreaWidget {
*///?} else {
abstract class CompatScrollWidget extends AbstractScrollWidget {
//?}
    protected CompatScrollWidget(int x, int y, int width, int height, Component message) {
        //? if >=26.1 {
        /*super(x, y, width, height, message, AbstractScrollArea.defaultSettings(9));
        *///?} else {
        super(x, y, width, height, message);
        //?}
    }

    protected int maxScroll() {
        //? if >=1.21.4 {
        /*return maxScrollAmount();
        *///?} else {
        return getMaxScrollAmount();
        //?}
    }

    protected void drawBackground(GuiGraphics g) {}

    protected abstract void drawContents(GuiGraphics g, int mouseX, int mouseY, float delta);

    //? if >=26.4 {
    /*@Override
    protected void extractBackground(GuiGraphics g) {
        drawBackground(g);
    }

    @Override
    protected void extractContents(GuiGraphics g) {
        drawContents(g, g.mouseX(), g.mouseY(), 0f);
    }
    *///?} else if >=26.1 {
    /*@Override
    protected void extractBackground(GuiGraphics g) {
        drawBackground(g);
    }

    @Override
    protected void extractContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        drawContents(g, mouseX, mouseY, delta);
    }
    *///?} else {
    @Override
    protected void renderBackground(GuiGraphics g) {
        drawBackground(g);
    }

    @Override
    protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        drawContents(g, mouseX, mouseY, delta);
    }
    //?}

    //? if >=26.4 {
    /*@Override
    public boolean keyPressed(KeyEvent event) {
        return onKeyPressed(event.key(), event.keycode(), event.modifiers());
    }

    protected boolean onKeyPressed(int key, int scanCode, int modifiers) {
        return super.keyPressed(new KeyEvent(key, scanCode, modifiers, false));
    }
    *///?} else if >=26.3 {
    /*@Override
    public boolean keyPressed(KeyEvent event) {
        return onKeyPressed(event.key(), event.keycode(), event.modifiers());
    }

    protected boolean onKeyPressed(int key, int scanCode, int modifiers) {
        return super.keyPressed(new KeyEvent(key, scanCode, modifiers));
    }
    *///?} else if >=1.21.4 {
    /*@Override
    public boolean keyPressed(KeyEvent event) {
        return onKeyPressed(event.key(), event.scancode(), event.modifiers());
    }

    protected boolean onKeyPressed(int key, int scanCode, int modifiers) {
        return super.keyPressed(new KeyEvent(key, scanCode, modifiers));
    }
    *///?} else {
    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        return onKeyPressed(key, scanCode, modifiers);
    }

    protected boolean onKeyPressed(int key, int scanCode, int modifiers) {
        return super.keyPressed(key, scanCode, modifiers);
    }
    //?}
}
