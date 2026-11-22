package com.he.cheatclient.module.world;

import com.he.cheatclient.mixin.MinecraftClientAccessor;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;

public class FastPlace extends Module {
    public FastPlace() {
        super("FastPlace", "Removes the item use cooldown", Category.WORLD);
    }

    @Override
    public void onTick() {
        ((MinecraftClientAccessor) mc).cheatclient$setItemUseCooldown(0);
    }
}
