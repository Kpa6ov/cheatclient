package com.he.cheatclient.module.movement;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.NumberSetting;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributes;

public class Step extends Module {
    private final NumberSetting height = add(new NumberSetting("Height", 1.0, 0.6, 2.5, 0.1));

    private Double original;

    public Step() {
        super("Step", "Raises step height", Category.MOVEMENT);
    }

    @Override
    public void onTick() {
        if (mc.player == null) {
            return;
        }
        // 1.20.5+ name; older mappings use GENERIC_STEP_HEIGHT.
        EntityAttributeInstance attribute = mc.player.getAttributeInstance(EntityAttributes.STEP_HEIGHT);
        if (attribute == null) {
            return;
        }
        if (original == null) {
            original = attribute.getBaseValue();
        }
        attribute.setBaseValue(height.get());
    }

    @Override
    public void onDisable() {
        if (mc.player == null || original == null) {
            return;
        }
        EntityAttributeInstance attribute = mc.player.getAttributeInstance(EntityAttributes.STEP_HEIGHT);
        if (attribute != null) {
            attribute.setBaseValue(original);
        }
        original = null;
    }
}
