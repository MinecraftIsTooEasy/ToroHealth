package com.moddedmite.mitemod.toro_health.display;

import com.moddedmite.mitemod.toro_health.ToroHealth;
import com.moddedmite.mitemod.toro_health.ToroHealthConfigs;
import net.minecraft.Entity;
import net.minecraft.EntityLivingBase;
import net.minecraft.EntityPlayer;
import net.minecraft.Item;
import net.minecraft.ItemAxe;
import net.minecraft.ItemBow;
import net.minecraft.ItemPotion;
import net.minecraft.ItemSword;
import net.minecraft.Minecraft;
import net.minecraft.OpenGlHelper;
import net.minecraft.RenderManager;
import net.minecraft.ResourceLocation;
import net.minecraft.Tessellator;
import org.lwjgl.opengl.GL11;

import java.util.List;
import java.util.WeakHashMap;

/**
 * 在世界中渲染生物头顶的血条（移植自 ToroHealth 世界内血条功能）。
 * 使用 GUI 血条同款 bars.png 贴图，并在半透明方块（水）之后绘制。
 */
public final class InWorldHealthBarRenderer {

    private static final ResourceLocation BAR_TEXTURE =
            new ResourceLocation(ToroHealth.MOD_ID, "textures/gui/bars.png");
    private static final int TEXTURE_SIZE = 256;
    private static final int BAR_ART_WIDTH = 92;
    private static final int BAR_HEIGHT = 5;
    /** bars.png 中白色（灰度）行，作为可染色的蒙版。 */
    private static final int MASK_ROW_V = 60;
    private static final float BAR_SCALE = 0.015F;
    private static final float POSITION_OFFSET = 0.5F;
    private static final float MAX_LIGHT = 240.0F;

    private static final WeakHashMap<EntityLivingBase, Float> trailingHealth = new WeakHashMap<>();

    private InWorldHealthBarRenderer() {
    }

    /**
     * 在世界渲染的半透明阶段之后调用，保证血条不会被水面覆盖。
     */
    public static void renderAll(float partialTicks) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.theWorld == null || mc.thePlayer == null) return;
        if (ToroHealthConfigs.inWorldBarVisibility() == ToroHealthConfigs.InWorldBarVisibility.NONE) return;

        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        try {
            applyGlobalRenderState();
            mc.getTextureManager().bindTexture(BAR_TEXTURE);
            List entities = mc.theWorld.loadedEntityList;
            for (int i = 0; i < entities.size(); ++i) {
                Object entity = entities.get(i);
                if (entity instanceof EntityLivingBase) {
                    renderBar((EntityLivingBase) entity, partialTicks);
                }
            }
        } finally {
            GL11.glPopAttrib();
        }
    }

    private static void renderBar(EntityLivingBase living, float partialTicks) {
        if (!shouldRender(living)) return;

        float maxHealth = living.getMaxHealth();
        if (!(maxHealth > 0.0F) || Float.isNaN(maxHealth)) return;

        float health = Math.max(0.0F, Math.min(living.getHealth(), maxHealth));
        if (!Float.isFinite(health)) return;

        float trailing = updateTrailingHealth(living, health);

        boolean foe = AbstractHealthDisplay.determineRelation(living) == AbstractHealthDisplay.Relation.FOE;
        int primaryColor = foe ? ToroHealthConfigs.inWorldFoeColor() : ToroHealthConfigs.inWorldFriendColor();
        int secondaryColor = foe ? ToroHealthConfigs.inWorldFoeColorSecondary() : ToroHealthConfigs.inWorldFriendColorSecondary();

        int primaryWidth = Math.round(health / maxHealth * BAR_ART_WIDTH);
        int secondaryWidth = Math.round(trailing / maxHealth * BAR_ART_WIDTH);

        RenderManager renderManager = RenderManager.instance;
        double x = living.lastTickPosX + (living.posX - living.lastTickPosX) * partialTicks - RenderManager.renderPosX;
        double y = living.lastTickPosY + (living.posY - living.lastTickPosY) * partialTicks - RenderManager.renderPosY
                + living.height + POSITION_OFFSET;
        double z = living.lastTickPosZ + (living.posZ - living.lastTickPosZ) * partialTicks - RenderManager.renderPosZ;

        GL11.glPushMatrix();
        try {
            GL11.glTranslatef((float) x, (float) y, (float) z);
            GL11.glNormal3f(0.0F, 1.0F, 0.0F);
            GL11.glRotatef(-renderManager.playerViewY, 0.0F, 1.0F, 0.0F);
            GL11.glRotatef(renderManager.playerViewX, 1.0F, 0.0F, 0.0F);
            GL11.glScalef(-BAR_SCALE, -BAR_SCALE, BAR_SCALE);

            setLightmap(living, partialTicks);

            Tessellator tessellator = Tessellator.instance;
            tessellator.startDrawingQuads();
            drawBar(tessellator, -BAR_ART_WIDTH / 2.0F, BAR_ART_WIDTH, MASK_ROW_V, primaryColor);
            if (secondaryWidth > primaryWidth) {
                drawBar(tessellator, -BAR_ART_WIDTH / 2.0F, secondaryWidth, MASK_ROW_V + BAR_HEIGHT, secondaryColor);
            }
            if (primaryWidth > 0) {
                drawBar(tessellator, -BAR_ART_WIDTH / 2.0F, primaryWidth, MASK_ROW_V + BAR_HEIGHT, primaryColor);
            }
            tessellator.draw();
        } finally {
            GL11.glPopMatrix();
        }
    }

    private static void applyGlobalRenderState() {
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        GL11.glDepthMask(false);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);

        OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private static void setLightmap(EntityLivingBase living, float partialTicks) {
        float lightU = MAX_LIGHT;
        float lightV = MAX_LIGHT;
        if (ToroHealthConfigs.inWorldBarLight() == ToroHealthConfigs.InWorldBarLight.ENTITY_LIGHT) {
            int packedLight = living.getBrightnessForRender(partialTicks);
            lightU = packedLight % 65536;
            lightV = packedLight / 65536;
        }
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, lightU, lightV);
    }

    private static void drawBar(Tessellator tessellator, float x, int width, int textureV, int color) {
        if (width <= 0) return;

        float red = (color >> 16 & 0xFF) / 255.0F;
        float green = (color >> 8 & 0xFF) / 255.0F;
        float blue = (color & 0xFF) / 255.0F;
        tessellator.setColorRGBA_F(red, green, blue, 1.0F);

        float u0 = 0.0F;
        float u1 = (float) width / TEXTURE_SIZE;
        float v0 = (float) textureV / TEXTURE_SIZE;
        float v1 = (float) (textureV + BAR_HEIGHT) / TEXTURE_SIZE;
        float x1 = x + width;
        float y1 = BAR_HEIGHT;

        tessellator.addVertexWithUV(x, y1, 0.0D, u0, v1);
        tessellator.addVertexWithUV(x1, y1, 0.0D, u1, v1);
        tessellator.addVertexWithUV(x1, 0.0D, 0.0D, u1, v0);
        tessellator.addVertexWithUV(x, 0.0D, 0.0D, u0, v0);
    }

    private static float updateTrailingHealth(EntityLivingBase living, float health) {
        Float previous = trailingHealth.get(living);
        float trailing = previous == null ? health : previous;
        if (trailing > health) {
            trailing = Math.max(health, trailing - Math.max(0.05F, (trailing - health) * 0.2F));
        } else {
            trailing = health;
        }
        trailingHealth.put(living, trailing);
        return trailing;
    }

    private static boolean shouldRender(EntityLivingBase living) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.theWorld == null || mc.thePlayer == null) return false;

        ToroHealthConfigs.InWorldBarVisibility visibility = ToroHealthConfigs.inWorldBarVisibility();
        if (visibility == ToroHealthConfigs.InWorldBarVisibility.NONE) return false;
        if (visibility == ToroHealthConfigs.InWorldBarVisibility.WHEN_HOLDING_WEAPON
                && !isHoldingWeapon(mc.thePlayer)) {
            return false;
        }

        if (living == mc.thePlayer || living.isDead) return false;
        if (living.getHealth() <= 0.0F) return false;
        if (living.riddenByEntity != null) return false;
        if (living.isInvisible() && !living.isWearingArmor()) return false;

        if (ToroHealthConfigs.inWorldBarOnlyWhenHurt() && living.getHealth() >= living.getMaxHealth()) {
            return false;
        }
        if (ToroHealthConfigs.inWorldBarOnlyWhenLookingAt() && mc.pointedEntityLiving != living) {
            return false;
        }

        double distance = ToroHealthConfigs.inWorldBarDistance();
        return living.getDistanceSqToEntity(mc.thePlayer) <= distance * distance;
    }

    private static boolean isHoldingWeapon(EntityPlayer player) {
        Item item = player.getHeldItem();
        if (item == null) return false;
        return item instanceof ItemSword
                || item instanceof ItemAxe
                || item instanceof ItemBow
                || item instanceof ItemPotion;
    }
}
