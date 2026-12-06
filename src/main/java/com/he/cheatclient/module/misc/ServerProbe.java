package com.he.cheatclient.module.misc;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.event.PacketEvent;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.mojang.brigadier.tree.CommandNode;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.network.ClientCommandSource;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.network.packet.s2c.common.CustomPayloadS2CPacket;
import net.minecraft.network.packet.s2c.common.DisconnectS2CPacket;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Identifies what a server runs without /plugins.
 *
 * <p>Sources: custom payload channels (plug-in names appear in the identifier), the
 * command tree the server sends to the client, the server brand, and the exact text of
 * every disconnect, because custom cores name their checks in the kick reason
 * ("AnticheatKick Reach"). Everything is also dumped to {@code config/cheatclient/probe.txt}
 * so the chat is not flooded.
 */
public class ServerProbe extends Module {
    private static final Map<String, String> KNOWN = Map.ofEntries(
            Map.entry("vulcan", "Vulcan"),
            Map.entry("grim", "GrimAC"),
            Map.entry("matrix", "Matrix"),
            Map.entry("spartan", "Spartan"),
            Map.entry("themis", "Themis"),
            Map.entry("intave", "Intave"),
            Map.entry("polar", "Polar"),
            Map.entry("verus", "Verus"),
            Map.entry("aac", "AAC"),
            Map.entry("ncp", "NoCheatPlus"),
            Map.entry("karhu", "Karhu"),
            Map.entry("negativity", "Negativity"),
            Map.entry("sentinel", "Sentinel"),
            Map.entry("reflex", "Reflex"),
            Map.entry("horizon", "Horizon"),
            Map.entry("watchdog", "Watchdog"),
            Map.entry("anticheat", "Generic anti-cheat"),
            Map.entry("vv", "ViaVersion (protocol translation)"));

    private final BoolSetting printOnEnable = add(new BoolSetting("Print On Enable", true));
    private final BoolSetting dumpToFile = add(new BoolSetting("Dump To File", true));

    private final Map<String, Integer> channels = new TreeMap<>();
    private final Set<String> kicks = new LinkedHashSet<>();
    private final List<String> lastCommands = new ArrayList<>();
    private boolean printed;

    public ServerProbe() {
        super("ServerProbe", "Определяет античит сервера: каналы, команды, причины киков",
                Category.MISC);
    }

    @Override
    public void onDisable() {
        printed = false;
    }

    @Override
    public void onEnable() {
        printed = false;
        channels.clear();
        kicks.clear();
    }

    @Override
    public void onPacket(PacketEvent event) {
        if (event.outgoing) {
            return;
        }
        if (event.packet instanceof DisconnectS2CPacket disconnect) {
            String reason = disconnect.reason() == null ? "?" : disconnect.reason().getString();
            if (kicks.add(reason)) {
                CheatClient.LOGGER.info("[probe] kick reason: {}", reason);
            }
            dump("kick");
            return;
        }
        if (!(event.packet instanceof CustomPayloadS2CPacket packet)) {
            return;
        }
        CustomPayload payload = packet.payload();
        if (payload == null) {
            return;
        }
        Identifier id = payload.getId().id();
        if (id != null) {
            channels.merge(id.toString(), 1, Integer::sum);
        }
    }

    @Override
    public void onTick() {
        if (!printOnEnable.get() || printed || mc.player == null) {
            return;
        }
        printed = true;
        print();
    }

    /** Chat summary; the full dump goes to the file. */
    public void print() {
        if (mc.inGameHud == null) {
            return;
        }
        lastCommands.clear();
        if (mc.getNetworkHandler() != null) {
            try {
                for (CommandNode<ClientCommandSource> node
                        : mc.getNetworkHandler().getCommandDispatcher().getRoot().getChildren()) {
                    lastCommands.add(node.getName());
                }
            } catch (RuntimeException ignored) {
                // No command tree available.
            }
        }
        String guess = guess();
        StringBuilder head = new StringBuilder("[ServerProbe] ");
        if (mc.getCurrentServerEntry() != null) {
            head.append(mc.getCurrentServerEntry().address).append(" · ");
        }
        String brand = brand();
        if (brand != null && !brand.isEmpty()) {
            head.append(brand).append(" · ");
        }
        head.append(channels.size()).append(" каналов · ")
                .append(lastCommands.size()).append(" команд");
        if (guess != null) {
            head.append(" · похоже на ").append(guess);
        }
        mc.inGameHud.getChatHud().addMessage(Text.literal(head.toString()));
        for (String channel : channels.keySet()) {
            mc.inGameHud.getChatHud().addMessage(Text.literal("  ch " + channel));
        }
        if (!kicks.isEmpty()) {
            mc.inGameHud.getChatHud().addMessage(Text.literal(
                    "  киков записано: " + kicks.size()));
        }
        Path file = dump("print");
        if (file != null) {
            mc.inGameHud.getChatHud().addMessage(Text.literal(
                    "[ServerProbe] полный дамп: " + file));
        }
    }

    /** Writes brand, channels, commands and kick reasons; returns the path. */
    public Path dump(String why) {
        if (!dumpToFile.get()) {
            return null;
        }
        Path dir = FabricLoader.getInstance().getGameDir().resolve("config/cheatclient");
        Path file = dir.resolve("probe.txt");
        StringBuilder body = new StringBuilder();
        body.append("=== ").append(Instant.now()).append(" (").append(why).append(")\n");
        if (mc.getCurrentServerEntry() != null) {
            body.append("address: ").append(mc.getCurrentServerEntry().address).append('\n');
        }
        body.append("brand: ").append(brand()).append('\n');
        body.append("guess: ").append(guess()).append('\n');
        body.append("channels (").append(channels.size()).append("):\n");
        for (Map.Entry<String, Integer> entry : channels.entrySet()) {
            body.append("  ").append(entry.getKey()).append(" x").append(entry.getValue()).append('\n');
        }
        body.append("commands (").append(lastCommands.size()).append("):\n");
        for (String command : lastCommands) {
            body.append("  /").append(command).append('\n');
        }
        body.append("kick reasons:\n");
        for (String kick : kicks) {
            body.append("  ").append(kick).append('\n');
        }
        body.append('\n');
        try {
            Files.createDirectories(dir);
            Files.writeString(file, body.toString(), StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
            return file;
        } catch (IOException exception) {
            CheatClient.LOGGER.warn("ServerProbe dump failed", exception);
            return null;
        }
    }

    private String brand() {
        if (mc.getNetworkHandler() == null) {
            return null;
        }
        try {
            return mc.getNetworkHandler().getBrand();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** Best guess from channels first, then from command names, then from kick text. */
    public String guess() {
        for (String channel : channels.keySet()) {
            String hit = mapName(channel.toLowerCase(Locale.ROOT));
            if (hit != null) {
                return hit;
            }
        }
        for (String command : lastCommands) {
            String hit = mapName(command.toLowerCase(Locale.ROOT));
            if (hit != null) {
                return hit;
            }
        }
        for (String kick : kicks) {
            String lower = kick.toLowerCase(Locale.ROOT);
            String hit = mapName(lower);
            if (hit != null) {
                return hit;
            }
            if (lower.contains("anticheatkick")) {
                return "собственный античит ядра (AnticheatKick)";
            }
        }
        return null;
    }

    private static String mapName(String text) {
        for (Map.Entry<String, String> known : KNOWN.entrySet()) {
            String key = known.getKey();
            if (key.length() < 3) {
                continue;
            }
            if (text.contains(key)) {
                return known.getValue();
            }
        }
        return null;
    }

    public int channelCount() {
        return channels.size();
    }
}
