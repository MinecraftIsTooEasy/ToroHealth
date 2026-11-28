package com.moddedmite.mitemod.toro_health.display;

import com.moddedmite.mitemod.toro_health.network.TargetStats;
import net.minecraft.EntityLivingBase;
import net.minecraft.Gui;
import net.minecraft.Minecraft;
import net.minecraft.Potion;
import net.minecraft.ResourceLocation;
import net.minecraft.StringUtils;
import org.lwjgl.opengl.GL11;

import java.util.List;

/**
 * 在 HUD 信息框中绘制目标生物的药水效果图标、持续时间和等级。
 */
public final class EffectDisplay {

    private static final ResourceLocation POTION_TEXTURE =
            new ResourceLocation("textures/gui/container/inventory.png");
    private static final float ICON_SCALE = 0.7777778F;
    private static final int ICON_DISPLAY_SIZE = 14;
    private static final int ICON_SPACING = 24;
    private static final int TEXT_COLOR = 0xFFFFFF;

    private EffectDisplay() {
    }

    public static void draw(Minecraft mc, Gui gui, EntityLivingBase entity, int x, int y) {
        List<TargetStats.Effect> effects = TargetStats.effectsFor(entity);
        if (effects.isEmpty()) return;

        int elapsed = TargetStats.usingReply(entity) ? TargetStats.elapsedTicks() : 0;
        int drawX = x;

        for (TargetStats.Effect effect : effects) {
            int id = effect.id();
            if (id < 0 || id >= Potion.potionTypes.length || Potion.potionTypes[id] == null) continue;

            Potion potion = Potion.potionTypes[id];
            int remaining = effect.duration() - elapsed;
            if (remaining <= 0 || !potion.hasStatusIcon()) continue;

            mc.getTextureManager().bindTexture(POTION_TEXTURE);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

            int icon = potion.getStatusIconIndex();
            GL11.glPushMatrix();
            try {
                GL11.glTranslatef(drawX, y, 0.0F);
                GL11.glScalef(ICON_SCALE, ICON_SCALE, 1.0F);
                gui.drawTexturedModalRect(0, 0, icon % 8 * 18, 198 + icon / 8 * 18, 18, 18);
            } finally {
                GL11.glPopMatrix();
            }

            mc.fontRenderer.drawStringWithShadow(StringUtils.ticksToElapsedTime(remaining),
                    drawX, y + ICON_DISPLAY_SIZE, TEXT_COLOR);

            mc.fontRenderer.drawStringWithShadow(levelText(effect.amplifier() + 1),
                    drawX, y, TEXT_COLOR);

            drawX += ICON_SPACING;
        }
    }

    /**
     * 药水等级不设上限，统一使用罗马数字表示。
     */
    private static String levelText(int level) {
        if (level <= 0) return "I";
        if (level > 3999) return String.valueOf(level);

        int[] values = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
        String[] symbols = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            while (level >= values[i]) {
                text.append(symbols[i]);
                level -= values[i];
            }
        }
        return text.toString();
    }
}
