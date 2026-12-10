package com.he.cheatclient.module.misc;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.combat.KillAura;
import com.he.cheatclient.util.SilentAim;
import net.minecraft.text.Text;

/**
 * Panic switch: one keypress turns every module off, drops the spoofed look and
 * forgets the forced aura target. Useful when a server starts watching you.
 */
public final class Panic extends Module {
    public Panic() {
        super("Panic", "Клавиша: выключить все модули и сбросить спуф", Category.MISC);
    }

    @Override
    public void onEnable() {
        if (CheatClient.MODULES != null) {
            for (Module module : CheatClient.MODULES.all()) {
                if (module != this && module.isEnabled()) {
                    module.setEnabled(false);
                }
            }
        }
        SilentAim.clear();
        KillAura.setForcedTarget(null);
        if (mc.player != null) {
            mc.player.sendMessage(Text.literal("[panic] модули выключены"), true);
        }
        // Pressing the bind toggles this module on; switch it back off so the next
        // press does not just disable the panic module itself.
        mc.execute(() -> setEnabled(false));
    }
}
