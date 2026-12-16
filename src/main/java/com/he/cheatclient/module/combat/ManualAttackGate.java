package com.he.cheatclient.module.combat;

import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;

/** Shared policy for manual click filters; never issues or queues an attack. */
public final class ManualAttackGate {
    public enum Result { PASS, BLOCK, BLOCK_WITH_SWING }

    private ManualAttackGate() {
    }

    /** Vanilla melee families; tag-based families also cover compatible data packs. */
    public static boolean isWeapon(ItemStack stack) {
        return !stack.isEmpty() && (stack.isIn(ItemTags.SWORDS) || stack.isIn(ItemTags.AXES)
                || stack.isIn(ItemTags.SPEARS) || stack.isOf(Items.MACE) || stack.isOf(Items.TRIDENT));
    }

    public static Result decide(boolean noMissVeto, boolean noMissSwing,
                                boolean fullChargeVeto, boolean fullChargeSwing) {
        if (!noMissVeto && !fullChargeVeto) return Result.PASS;
        return (noMissVeto && noMissSwing) || (fullChargeVeto && fullChargeSwing)
                ? Result.BLOCK_WITH_SWING : Result.BLOCK;
    }
}
