package com.he.cheatclient.mixin;

import com.he.cheatclient.module.combat.Hitboxes;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public class EntityTargetingMarginMixin {
    @Inject(method = "getTargetingMargin", at = @At("RETURN"), cancellable = true)
    private void cheatclient$targetingMargin(CallbackInfoReturnable<Float> info) {
        Hitboxes module = Hitboxes.INSTANCE;
        if (module == null) {
            return;
        }
        float margin = module.marginFor((Entity) (Object) this);
        if (margin != 0.0f) {
            info.setReturnValue(info.getReturnValueF() + margin);
        }
    }
}
