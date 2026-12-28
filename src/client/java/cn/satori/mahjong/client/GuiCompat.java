package cn.satori.mahjong.client;

import cn.satori.mahjong.SatoriMahjong;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.function.BiFunction;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.Level;

public final class GuiCompat {
    private GuiCompat() {}

    static void pushPose(GuiGraphics g) {
        g.pose().pushPose();
    }

    static void popPose(GuiGraphics g) {
        g.pose().popPose();
    }

    static void translate(GuiGraphics g, float x, float y) {
        g.pose().translate(x, y, 0f);
    }

    static void translateZ(GuiGraphics g, float z) {
        g.pose().translate(0f, 0f, z);
    }

    static void scale(GuiGraphics g, float sx, float sy) {
        g.pose().scale(sx, sy, 1f);
    }

    static void rotateZ(GuiGraphics g, float radians) {
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotation(radians));
    }

    static void blit(GuiGraphics g, ResourceLocation texture, int x, int y,
                     float u, float v, int width, int height, int texWidth, int texHeight) {
        g.blit(texture, x, y, u, v, width, height, texWidth, texHeight);
    }

    static void blit(GuiGraphics g, ResourceLocation texture, int x, int y, int width, int height,
                     float u, float v, int uWidth, int vHeight, int texWidth, int texHeight) {
        g.blit(texture, x, y, width, height, u, v, uWidth, vHeight, texWidth, texHeight);
    }

    static void blitTinted(GuiGraphics g, ResourceLocation texture, int x, int y, int width, int height,
                           float u, float v, int uWidth, int vHeight, int texWidth, int texHeight,
                           float r, float gr, float b, float a) {
        RenderSystem.enableBlend();
        g.setColor(r, gr, b, a);
        try {
            g.blit(texture, x, y, width, height, u, v, uWidth, vHeight, texWidth, texHeight);
        } finally {
            g.setColor(1f, 1f, 1f, 1f);
        }
    }

    static void blitSprite(GuiGraphics g, ResourceLocation sprite, int x, int y, int width, int height) {
        g.blitSprite(sprite, x, y, width, height);
    }

    static void blitSpriteTinted(GuiGraphics g, ResourceLocation sprite, int x, int y, int width, int height,
                                 float r, float gr, float b, float a) {
        RenderSystem.enableBlend();
        g.setColor(r, gr, b, a);
        try {
            g.blitSprite(sprite, x, y, width, height);
        } finally {
            g.setColor(1f, 1f, 1f, 1f);
        }
    }

    private static int argb(float r, float g, float b, float a) {
        int ai = Math.clamp(Math.round(a * 255f), 0, 255);
        int ri = Math.clamp(Math.round(r * 255f), 0, 255);
        int gi = Math.clamp(Math.round(g * 255f), 0, 255);
        int bi = Math.clamp(Math.round(b * 255f), 0, 255);
        return (ai << 24) | (ri << 16) | (gi << 8) | bi;
    }

    static void renderWidget(AbstractWidget widget, GuiGraphics g, int mx, int my, float delta) {
        widget.render(g, mx, my, delta);
    }

    static boolean mouseClicked(AbstractWidget widget, double mx, double my, int button) {
        return widget.mouseClicked(mx, my, button);
    }

    static void pressButton(Button button) {
        button.onPress();
    }

    static void tooltip(GuiGraphics g, Font font, Component text, int mx, int my) {
        g.renderTooltip(font, text, mx, my);
    }

    static SimpleSoundInstance playUiSound(ResourceLocation id, float pitch, float volume) {
        var event = SoundEvent.createVariableRangeEvent(id);
        var sound = SimpleSoundInstance.forUI(event, pitch, volume);
        Minecraft.getInstance().getSoundManager().play(sound);
        return sound;
    }

    static void clientMessage(Minecraft mc, Component message) {
        if (mc.player == null) return;
        mc.player.displayClientMessage(message, false);
    }

    static void overlayMessage(Minecraft mc, Component message) {
        if (mc.player == null) return;
        mc.player.displayClientMessage(message, true);
    }

    static boolean hasTranslation(String key) {
        return Language.getInstance().has(key);
    }

    static String textString(FormattedText text) {
        return text.getString();
    }

    static Style styleWithFont(Style style, ResourceLocation fontId) {
        return style.withFont(fontId);
    }

    static void setEditBoxFormatter(EditBox box, BiFunction<String, Integer, FormattedCharSequence> fn) {
        box.setFormatter(fn);
    }

    static MultiLineEditBox multiLineEditBox(Font font, int x, int y, int w, int h,
                                             Component placeholder, Component message) {
        return new MultiLineEditBox(font, x, y, w, h, placeholder, message);
    }

    static double mouseX(Minecraft mc, int screenWidth) {
        return mc.mouseHandler.xpos() * screenWidth / mc.getWindow().getScreenWidth();
    }

    static double mouseY(Minecraft mc, int screenHeight) {
        return mc.mouseHandler.ypos() * screenHeight / mc.getWindow().getScreenHeight();
    }

    static boolean isCopy(int key, int modifiers) {
        return key == InputConstants.KEY_C && (modifiers & (InputConstants.MOD_CONTROL | 8)) != 0;
    }

    static boolean isCut(int key, int modifiers) {
        return key == InputConstants.KEY_X && (modifiers & (InputConstants.MOD_CONTROL | 8)) != 0;
    }

    static String dimensionId(Level level) {
        return level.dimension().location().toString();
    }

    static String gameVersionName() {
        return SharedConstants.getCurrentVersion().getName();
    }

    static void setVisible(AbstractWidget widget, boolean visible) {
        widget.visible = visible;
    }

    static boolean isVisible(AbstractWidget widget) {
        return widget.visible;
    }

    static void addChatMessage(Minecraft mc, Component message) {
        mc.gui.getChat().addMessage(message);
    }
}
