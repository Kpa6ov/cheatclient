package com.he.cheatclient.module.combat;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.NumberSetting;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributes;

public class Reach extends Module {
    private final NumberSetting blockReach = add(new NumberSetting("BlockReach", 5.0, 4.5, 7.0, 0.1));
    private final NumberSetting entityReach = add(new NumberSetting("EntityReach", 3.5, 3.0, 6.0, 0.1));

    private Double originalBlock;
    private Double originalEntity;

    public Reach() {
        super("Reach", "Extends block and entity interaction range", Category.COMBAT);
    }

    @Override
    public void onTick() {
        if (mc.player == null) {
            return;
        }
        // Attribute names are the 1.20.5+ form; older mappings prefix these with GENERIC_.
        EntityAttributeInstance block = mc.player.getAttributeInstance(EntityAttributes.BLOCK_INTERACTION_RANGE);
        EntityAttributeInstance entity = mc.player.getAttributeInstance(EntityAttributes.ENTITY_INTERACTION_RANGE);
        if (block == null || entity == null) {
            return;
        }

        if (originalBlock == null) {
            originalBlock = block.getBaseValue();
            originalEntity = entity.getBaseValue();
        }
        block.setBaseValue(blockReach.get());
        entity.setBaseValue(entityReach.get());
    }

    @Override
    public void onDisable() {
        if (mc.player == null || originalBlock == null) {
            return;
        }
        EntityAttributeInstance block = mc.player.getAttributeInstance(EntityAttributes.BLOCK_INTERACTION_RANGE);
        EntityAttributeInstance entity = mc.player.getAttributeInstance(EntityAttributes.ENTITY_INTERACTION_RANGE);
        if (block != null) {
            block.setBaseValue(originalBlock);
        }
        if (entity != null) {
            entity.setBaseValue(originalEntity);
        }
        originalBlock = null;
        originalEntity = null;
    }
}
