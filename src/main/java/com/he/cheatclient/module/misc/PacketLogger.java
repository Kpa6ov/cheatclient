package com.he.cheatclient.module.misc;

import com.he.cheatclient.event.PacketEvent;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ModeSetting;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.network.packet.s2c.common.DisconnectS2CPacket;
import net.minecraft.network.packet.s2c.play.GameMessageS2CPacket;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.hit.EntityHitResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

public class PacketLogger extends Module {
    private final ModeSetting direction = add(new ModeSetting("Direction", "Both", "Both", "Outgoing", "Incoming"));
    private final BoolSetting toChat = add(new BoolSetting("ToChat", false));

    private final Path path = FabricLoader.getInstance().getConfigDir().resolve("cheatclient-packets.log");
    private boolean announced;

    public PacketLogger() {
        super("PacketLogger", "Logs sent and received packets", Category.MISC);
    }

    @Override
    public void onEnable() {
        announced = false;
        try {
            Files.writeString(path, "\nSESSION " + Instant.now() + System.lineSeparator(),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
            // Logging must never prevent enabling the module.
        }
        announcePath();
    }

    @Override
    public void onTick() {
        if (!announced) {
            announcePath();
        }
    }

    private void announcePath() {
        if (mc.inGameHud == null || mc.world == null) {
            return;
        }
        mc.inGameHud.getChatHud().addMessage(
                Text.literal("[PacketLogger] " + path.toAbsolutePath()));
        announced = true;
    }

    @Override
    public void onPacket(PacketEvent event) {
        if (direction.is("Outgoing") && !event.outgoing) {
            return;
        }
        if (direction.is("Incoming") && event.outgoing) {
            return;
        }

        String line = (event.outgoing ? "OUT " : "IN  ") + event.packet.getClass().getSimpleName();
        if (event.packet instanceof PlayerInteractEntityC2SPacket interact) {
            TypeProbe probe = new TypeProbe();
            interact.handle(probe);
            line += " | " + probe.type;
            if ("ATTACK".equals(probe.type) && mc.player != null) {
                line += " | time=" + Instant.now() + " tick=" + mc.player.age
                        + " yaw=" + mc.player.getYaw() + " pitch=" + mc.player.getPitch()
                        + " cooldown=" + mc.player.getAttackCooldownProgress(0.5f)
                        + " using=" + mc.player.isUsingItem()
                        + " slot=" + mc.player.getInventory().getSelectedSlot();
                if (mc.crosshairTarget instanceof EntityHitResult hit) {
                    line += " crosshairId=" + hit.getEntity().getId()
                            + " crosshairType=" + hit.getEntity().getType()
                            + " hitDistance=" + mc.player.getEyePos().distanceTo(hit.getPos());
                } else {
                    line += " crosshairId=none";
                }
            }
        } else if (event.packet instanceof DisconnectS2CPacket disconnect) {
            line += " | KICK: " + disconnect.reason().getString();
        } else if (event.packet instanceof GameMessageS2CPacket message) {
            line += " | " + message.content().getString();
        }
        if (toChat.get() && mc.inGameHud != null) {
            String chatLine = line;
            mc.execute(() -> mc.inGameHud.getChatHud().addMessage(Text.literal(chatLine)));
        }

        try {
            Files.writeString(path, line + System.lineSeparator(),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
            // logging must never break the packet pipeline
        }
    }

    /** The packet stores its type as a handler, so probing it is the only way to read it. */
    private static final class TypeProbe implements PlayerInteractEntityC2SPacket.Handler {
        private String type = "?";

        @Override
        public void interact(Hand hand) {
            type = "interact";
        }

        @Override
        public void interactAt(Hand hand, Vec3d pos) {
            type = "interactAt";
        }

        @Override
        public void attack() {
            type = "ATTACK";
        }
    }
}
