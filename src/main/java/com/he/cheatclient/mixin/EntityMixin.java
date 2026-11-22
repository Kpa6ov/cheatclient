package com.he.cheatclient.mixin;

import com.he.cheatclient.module.combat.Velocity;
import com.he.cheatclient.module.misc.NameProtect;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public class EntityMixin {
    @Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true)
    private void cheatclient$displayName(CallbackInfoReturnable<Text> info) {
        NameProtect protect = NameProtect.INSTANCE;
        if (protect == null || !protect.isEnabled()) {
            return;
        }
        String original = info.getReturnValue().getString();
        String replaced = protect.protect(original);
        if (!replaced.equals(original)) {
            info.setReturnValue(Text.literal(replaced));
        }
    }

    @Inject(method = "setVelocityClient", at = @At("HEAD"), cancellable = true)
    private void cheatclient$velocity(Vec3d velocity, CallbackInfo info) {
        if ((Object) this != MinecraftClient.getInstance().player) {
            return;
        }
        Velocity module = Velocity.INSTANCE;
        if (module == null || !module.isEnabled()) {
            return;
        }
        Vec3d modified = module.apply(velocity);
        if (modified.equals(velocity)) {
            return;
        }
        ((Entity) (Object) this).setVelocity(modified);
        info.cancel();
    }
}
