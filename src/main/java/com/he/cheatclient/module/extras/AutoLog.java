package com.he.cheatclient.module.extras;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.Friends;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.text.Text;

/** Leaves the server before a fight can kill the account. */
public class AutoLog extends Module {
    private final NumberSetting health = add(new NumberSetting("Health", 6, 1, 20, 0.5));
    private final BoolSetting players = add(new BoolSetting("Players", false));
    private final NumberSetting radius = add(new NumberSetting("Radius", 24, 4, 64, 1));
    private final BoolSetting ignoreFriends = add(new BoolSetting("Ignore Friends", true));
    private final BoolSetting noTotem = add(new BoolSetting("Require No Totem", true));

    public AutoLog() {
        super("AutoLog", "Disconnects when your health is low", Category.COMBAT);
        radius.visibleWhen(players::get);
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.world == null || mc.getNetworkHandler() == null) {
            return;
        }
        // A singleplayer death screen is handled by AutoRespawn; there is no server to leave.
        if (mc.isInSingleplayer() || mc.getCurrentServerEntry() == null) {
            return;
        }
        if (!mc.player.isAlive() || health() > health.get()) {
            return;
        }
        if (noTotem.get() && hasTotem()) {
            return;
        }
        if (players.get() && !playerNearby()) {
            return;
        }

        AutoReconnect.suppressNext();
        mc.disconnect(Text.literal("AutoLog: low health"));
    }

    private float health() {
        return mc.player.getHealth() + mc.player.getAbsorptionAmount();
    }

    private boolean playerNearby() {
        for (PlayerEntity player : mc.world.getPlayers()) {
            if (player == mc.player || !player.isAlive() || player.isSpectator()) {
                continue;
            }
            if (ignoreFriends.get() && Friends.contains(player.getName().getString())) {
                continue;
            }
            if (mc.player.distanceTo(player) <= radius.get()) {
                return true;
            }
        }
        return false;
    }

    private boolean hasTotem() {
        if (mc.player.getOffHandStack().isOf(Items.TOTEM_OF_UNDYING)) {
            return true;
        }
        for (int slot = 0; slot < 36; slot++) {
            if (mc.player.getInventory().getStack(slot).isOf(Items.TOTEM_OF_UNDYING)) {
                return true;
            }
        }
        return false;
    }
}
