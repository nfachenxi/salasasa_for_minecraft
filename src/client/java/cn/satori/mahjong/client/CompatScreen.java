package cn.satori.mahjong.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Version-independent Screen base class bridging 1.21.1, 1.21.11, 26.1-26.3, and 26.4+
 * render/background and keyboard/mouse input signatures.
 */
abstract class CompatScreen extends Screen {
    protected CompatScreen(Component title) {
        super(title);
    }

}
