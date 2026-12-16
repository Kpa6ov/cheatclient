package com.he.cheatclient.module.combat;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.combat.NoMiss.Target;
import com.he.cheatclient.setting.BoolSetting;
import org.lwjgl.glfw.GLFW;

/** Isolated JavaExec: the production category policy and the exact setting names used by saved profiles. */
public final class NoMissCheck {
    private static final String[] KEYS = {
            "Players", "Hostile Mobs", "Passive Mobs", "Other Entities",
            "Block Breaking", "Weapon Only", "Swing Animation"
    };

    private static void require(boolean value, String what) {
        if (!value) throw new AssertionError(what);
    }

    private static BoolSetting flag(NoMiss module, int index) {
        return (BoolSetting) module.settings.get(KEYS[index]);
    }

    public static void main(String[] args) {
        NoMiss module = new NoMiss();
        require(module.category == Category.COMBAT && module.name.equals("No Miss"), "module metadata");
        require(!module.isEnabled() && module.bind.get() == GLFW.GLFW_KEY_UNKNOWN, "off and unbound");
        require(!module.shouldBlock(null) && !module.blocksBlockBreaking(null), "no client while off");
        for (int i = 0; i < KEYS.length; i++) require(flag(module, i).get() == (i < 5), "default " + KEYS[i]);
        Target[] permitted = {Target.PLAYER, Target.HOSTILE, Target.PASSIVE, Target.OTHER, Target.BLOCK};
        module.setEnabled(true);
        for (int mask = 0; mask < (1 << KEYS.length); mask++) {
            NoMiss restored = new NoMiss();
            for (int i = 0; i < KEYS.length; i++) {
                boolean value = (mask & (1 << i)) != 0;
                flag(module, i).set(value);
                flag(restored, i).fromJson(flag(module, i).toJson());
                require(flag(restored, i).get() == value, "round trip: " + KEYS[i]);
            }
            require(!module.shouldBlock(null) && !module.blocksBlockBreaking(null), "no client while on");
            require(restored.rejects(Target.MISS), "a miss is never an allowed category");
            require(restored.wantsSwing() == ((mask & 64) != 0), "independent local swing preference");
            for (int i = 0; i < permitted.length; i++) {
                require(restored.rejects(permitted[i]) == ((mask & (1 << i)) == 0),
                        "mask " + mask + ", target " + permitted[i]);
            }
        }
        module.setEnabled(false);
        require(!module.isEnabled() && !module.shouldBlock(null), "disabled");
        System.out.println("NoMissCheck PASS: defaults, 128 masks, 768 target decisions, settings JSON, no client");
    }
}
