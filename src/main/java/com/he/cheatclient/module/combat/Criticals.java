package com.he.cheatclient.module.combat;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.ModeSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.util.math.Vec3d;

public class Criticals extends Module {
    public static Criticals INSTANCE;

    private final ModeSetting mode = add(new ModeSetting("Mode", "Legit", "Legit", "Packet"));

    public Criticals() {
        super("Criticals", "Forces critical hits", Category.COMBAT);
        INSTANCE = this;
    }

    public static void onAttack(boolean allowPacket) {
        Criticals module = INSTANCE;
        if (module == null || !module.isEnabled() || !allowPacket || !module.mode.is("Packet")) {
            return;
        }
        packetCrit(MinecraftClient.getInstance());
    }

    /**
     * Wait for the fall only while rising after a jump. Waiting on the ground too
     * would stall every attack; a ground hit is a normal, non-critical hit.
     */
    public static boolean shouldWaitForFall(MinecraftClient client) {
        Criticals module = INSTANCE;
        return module != null && module.isEnabled() && module.mode.is("Legit")
                && client.player != null && !client.player.isOnGround()
                && !client.player.isTouchingWater() && !client.player.isClimbing()
                && client.player.getVelocity().y > 0.0;
    }

    /**
     * The server only crits when its own fallDistance is positive. Moving up and
     * then back down in two packets makes that true before the attack packet.
     */
    private static void packetCrit(MinecraftClient client) {
        if (!client.player.isOnGround() || client.player.isTouchingWater()) {
            return;
        }
        double x = client.player.getX();
        double y = client.player.getY();
        double z = client.player.getZ();
        client.player.networkHandler.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(
                x, y + 0.0625, z, false, false));
        client.player.networkHandler.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(
                x, y, z, false, false));
    }
}
