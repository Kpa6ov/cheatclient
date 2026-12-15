package com.he.cheatclient.module.extras;

import com.he.cheatclient.gui.Nameplate;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.Friends;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;

/** Collects only the visible player's current data. OverheadHud owns the shared head anchor. */
public class Nametags extends Module {
    public final NumberSetting range = add(new NumberSetting("Range", 64, 8, 128, 4));
    public final BoolSetting health = add(new BoolSetting("Health", true));
    public final BoolSetting distance = add(new BoolSetting("Distance", true));
    public final BoolSetting ping = add(new BoolSetting("Ping", true));
    public final BoolSetting prefix = add(new BoolSetting("Prefix", true));
    public final NumberSetting plateOpacity = add(new NumberSetting("PlateOpacity", 82, 0, 100, 1));

    public Nametags() {
        super("Nametags", "Custom player labels with health and distance", Category.RENDER);
    }

    /** TargetHUD and vanilla replacement must agree on who is eligible. */
    public boolean labelsPlayer(AbstractClientPlayerEntity player) {
        return isEnabled() && player != null && mc.player != null && mc.world != null
                && player != mc.player && player.isAlive() && !player.isSpectator()
                && !player.isInvisible() && !player.isInvisibleTo(mc.player)
                && mc.player.distanceTo(player) <= range.get();
    }

    public Nameplate.Data nameplate(AbstractClientPlayerEntity player) {
        if (!labelsPlayer(player)) return null;

        String name = player.getName().getString();
        var team = prefix.get() ? player.getScoreboardTeam() : null;
        String rank = team == null ? "" : team.getPrefix().asTruncatedString(128);
        // Some servers decorate the tab-list name instead of supplying a team prefix.
        // A nickname, suffix or unmatched alias must never be treated as a rank.
        PlayerListEntry entry = null;
        if ((ping.get() || prefix.get() && rank.isBlank()) && mc.getNetworkHandler() != null) {
            entry = mc.getNetworkHandler().getPlayerListEntry(player.getUuid());
        }
        if (prefix.get() && rank.isBlank() && entry != null && entry.getDisplayName() != null) {
            rank = Nameplate.tabPrefix(name, entry.getDisplayName().asTruncatedString(128));
        }
        return new Nameplate.Data(name, rank, ping.get() && entry != null ? entry.getLatency() : null,
                health.get() ? player.getHealth() + player.getAbsorptionAmount() : null,
                distance.get() ? (double) mc.player.distanceTo(player) : null, Friends.contains(name));
    }
}
