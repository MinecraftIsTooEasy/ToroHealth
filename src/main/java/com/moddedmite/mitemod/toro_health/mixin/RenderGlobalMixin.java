package com.moddedmite.mitemod.toro_health.mixin;

import com.moddedmite.mitemod.toro_health.display.InWorldHealthBarRenderer;
import net.minecraft.EntityLivingBase;
import net.minecraft.RenderGlobal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RenderGlobal.class)
public class RenderGlobalMixin {

    @Inject(method = "sortAndRender", at = @At("RETURN"))
    private void toroHealth$renderInWorldHealthBars(EntityLivingBase player, int pass, double partialTicks,
                                                    CallbackInfoReturnable<Integer> info) {
        // pass 1 为半透明方块（水、玻璃等）渲染阶段，在其之后绘制避免血条被水覆盖
        if (pass == 1) {
            InWorldHealthBarRenderer.renderAll((float) partialTicks);
        }
    }
}
