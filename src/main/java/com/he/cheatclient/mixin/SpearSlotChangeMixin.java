package com.he.cheatclient.mixin;

import com.he.cheatclient.module.combat.PerfectDelay;
import com.he.cheatclient.module.combat.SpearSwap;
import net.minecraft.entity.player.PlayerInventory;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe a real, validated selection change, including away-and-back within one tick. */
@Mixin(PlayerInventory.class)
public abstract class SpearSlotChangeMixin {
    @Inject(method = "setSelectedSlot", at = @At(value = "FIELD",
            target = "Lnet/minecraft/entity/player/PlayerInventory;selectedSlot:I", opcode = Opcodes.PUTFIELD))
    private void cheatclient$cancelSlotWork(int next, CallbackInfo info) {
        PlayerInventory inventory = (PlayerInventory) (Object) this;
        if (inventory.getSelectedSlot() != next) {
            SpearSwap.selectedSlotChanged(inventory);
            PerfectDelay.selectedSlotChanged(inventory);
        }
    }
}
