package cn.satori.mahjong.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

abstract class SatoriSeatPage extends CompatScreen implements TablePage {
    SatoriSeatPage(Component title) {
        super(title);
    }

    private boolean seatShortcut() {
        return controller().seated() && !(getFocused() instanceof EditBox);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key != InputConstants.KEY_LSHIFT || !seatShortcut())
            return super.keyPressed(key, scan, modifiers);
        if (controller().view != null && controller().view.status().equals("playing")) {
            RenderCompat.setScreen(minecraft, new ConfirmScreen(yes -> {
                if (!controller().seated()) RenderCompat.setScreen(minecraft, null);
                else if (yes) SatoriClient.leaveSeat();
                else RenderCompat.setScreen(minecraft, this);
            }, Component.translatable("salasasa.leave.title"),
                    Component.translatable("salasasa.leave.online_warning")));
        } else SatoriClient.leaveSeat();
        return true;
    }

    @Override
    public void onClose() {
        if (controller().seated()) SeatedCamera.pause(this);
        else super.onClose();
    }

    @Override
    public void render(GuiGraphics g, int x, int y, float delta) {
        super.render(g, x, y, delta);
        if (seatShortcut()) {
            int hintY = this instanceof SeatedTableScreen ? height - 36 : height - 10;
            g.drawString(font, Component.translatable("salasasa.ui.leave_hint"), 6, hintY, 0xcce4ede9, true);
        }
    }
}
