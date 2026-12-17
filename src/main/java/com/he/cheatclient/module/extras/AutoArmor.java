package com.he.cheatclient.module.extras;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.TimerUtil;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.AttributeModifiersComponent;
import net.minecraft.component.type.EquippableComponent;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.slot.SlotActionType;

import java.util.OptionalInt;

/**
 * Equips the best armor found in the main inventory. Replacing worn armor needs
 * three pickup clicks, because quick-move only fills an empty armor slot.
 */
public class AutoArmor extends Module {
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private final NumberSetting delay = add(new NumberSetting("Delay", 250, 50, 2000, 10));
    private final BoolSetting keepElytra = add(new BoolSetting("Keep Elytra", true));

    private final TimerUtil timer = new TimerUtil();

    public AutoArmor() {
        super("AutoArmor", "Подбирает лучшую броню, по умолчанию сохраняет элитры", Category.COMBAT);
    }

    /** A pre-toggle combat profile must not inherit another profile's opt-out. */
    public void restoreLegacyKeepElytraDefault() {
        keepElytra.set(true);
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.interactionManager == null || mc.currentScreen != null) {
            return;
        }

        PlayerScreenHandler handler = mc.player.playerScreenHandler;
        if (mc.player.currentScreenHandler != handler || !handler.getCursorStack().isEmpty()) {
            return;
        }
        for (EquipmentSlot armorSlot : ARMOR_SLOTS) {
            ItemStack equipped = mc.player.getEquippedStack(armorSlot);
            if (armorSlot == EquipmentSlot.CHEST && keepElytra.get() && equipped.isOf(Items.ELYTRA)) {
                continue;
            }
            double bestScore = score(equipped, armorSlot);
            int bestSlot = -1;

            for (int slot = 0; slot < 36; slot++) {
                ItemStack candidate = mc.player.getInventory().getStack(slot);
                if (candidate.isEmpty()) {
                    continue;
                }
                EquippableComponent equippable = candidate.get(DataComponentTypes.EQUIPPABLE);
                if (equippable == null || equippable.slot() != armorSlot) {
                    continue;
                }
                double candidateScore = score(candidate, armorSlot);
                if (candidateScore > bestScore + 0.001) {
                    bestScore = candidateScore;
                    bestSlot = slot;
                }
            }

            if (bestSlot < 0) {
                continue;
            }
            if (!timer.hasElapsed(delay.get().longValue())) {
                return;
            }

            OptionalInt source = handler.getSlotIndex(mc.player.getInventory(), bestSlot);
            OptionalInt target = handler.getSlotIndex(mc.player.getInventory(),
                    inventoryIndex(armorSlot));
            if (source.isEmpty() || target.isEmpty()) {
                return;
            }
            swap(handler, source.getAsInt(), target.getAsInt());
            return;
        }
    }

    /** Moves the candidate onto the cursor, then swaps it with the armor slot. */
    private void swap(PlayerScreenHandler handler, int source, int target) {
        mc.interactionManager.clickSlot(handler.syncId, source, 0,
                SlotActionType.PICKUP, mc.player);
        mc.interactionManager.clickSlot(handler.syncId, target, 0,
                SlotActionType.PICKUP, mc.player);
        if (!handler.getCursorStack().isEmpty()) {
            mc.interactionManager.clickSlot(handler.syncId, source, 0,
                    SlotActionType.PICKUP, mc.player);
        }
    }

    private static double score(ItemStack stack, EquipmentSlot slot) {
        if (stack.isEmpty()) {
            return 0.0;
        }
        AttributeModifiersComponent modifiers = stack.get(DataComponentTypes.ATTRIBUTE_MODIFIERS);
        if (modifiers == null) {
            return 0.0;
        }
        return modifiers.applyOperations(EntityAttributes.ARMOR, 0.0, slot)
                + modifiers.applyOperations(EntityAttributes.ARMOR_TOUGHNESS, 0.0, slot) * 0.5
                + modifiers.applyOperations(EntityAttributes.KNOCKBACK_RESISTANCE, 0.0, slot) * 10.0;
    }

    private static int inventoryIndex(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> 39;
            case CHEST -> 38;
            case LEGS -> 37;
            case FEET -> 36;
            default -> -1;
        };
    }
}
