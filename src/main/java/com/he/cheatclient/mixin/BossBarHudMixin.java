package com.he.cheatclient.mixin;

import net.minecraft.client.gui.hud.BossBarHud;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.network.packet.s2c.play.BossBarS2CPacket;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.UUID;

/**
 * Several accounts share one boss bar HUD. When one account's bar is removed, the
 * other account's update packet for the same UUID finds no bar and vanilla NPEs,
 * which kicks the account. Ignore updates for bars we do not have.
 */
@Mixin(BossBarHud.class)
public class BossBarHudMixin {
    @Inject(method = "handlePacket", at = @At("HEAD"), cancellable = true)
    private void cheatclient$skipStaleUpdates(BossBarS2CPacket packet, CallbackInfo info) {
        Map<UUID, BossBar> bars = ((BossBarHudAccessor) this).cheatclient$getBossBars();
        boolean[] missing = {false};
        packet.accept(new BossBarS2CPacket.Consumer() {
            @Override
            public void updateProgress(UUID uuid, float percent) {
                missing[0] |= !bars.containsKey(uuid);
            }

            @Override
            public void updateName(UUID uuid, Text name) {
                missing[0] |= !bars.containsKey(uuid);
            }

            @Override
            public void updateStyle(UUID uuid, BossBar.Color color, BossBar.Style style) {
                missing[0] |= !bars.containsKey(uuid);
            }

            @Override
            public void updateProperties(UUID uuid, boolean darkenSky, boolean dragonMusic, boolean thickenFog) {
                missing[0] |= !bars.containsKey(uuid);
            }
        });
        if (missing[0]) {
            info.cancel();
        }
    }
}
