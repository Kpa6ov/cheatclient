package com.he.cheatclient.module.misc;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.event.PacketEvent;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.client.network.ClientCommandSource;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.network.packet.s2c.common.CustomPayloadS2CPacket;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Names the anti-cheat a server runs without needing /plugins.
 *
 * <p>Two independent sources, because either can be empty on a given server:
 * <ul>
 *   <li>custom payload channels — every plug-in that talks to the client registers one,
 *       and the identifier carries the plug-in name ({@code vulcan:...}, {@code grim:...});</li>
 *   <li>the command tree — the server sends every command the player may use, so
 *       anti-cheat commands ({@code /ac}, {@code /vulcan}, {@code /matrix}) show up even
 *       when the channel list is empty.</li>
 * </ul>
 */
public class ServerProbe extends Module {
    /** Prefixes seen in the wild, mapped to the name a user recognises. */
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
            Map.entry("ac", "Generic anti-cheat"));

    private final BoolSetting printOnEnable = add(new BoolSetting("Print On Enable", true));
    private final BoolSetting logNew = add(new BoolSetting("Log New Channels", true));

    private final Map<String, Integer> channels = new TreeMap<>();
    private final Set<String> logged = new LinkedHashSet<>();
    private boolean printed;

    public ServerProbe() {
        super("ServerProbe", "Показывает, какой античит стоит на сервере, по каналам и командам",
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
        logged.clear();
    }

    @Override
    public void onPacket(PacketEvent event) {
        if (event.outgoing || !(event.packet instanceof CustomPayloadS2CPacket packet)) {
            return;
        }
        CustomPayload payload = packet.payload();
        if (payload == null) {
            return;
        }
        Identifier id = payload.getId().id();
        if (id == null) {
            return;
        }
        String key = id.toString();
        int count = channels.merge(key, 1, Integer::sum);
        if (logNew.get() && count == 1 && logged.add(key)) {
            CheatClient.LOGGER.info("[probe] channel {}", key);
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

    /** Dumps channels, commands and the best guess to chat. Also used by {@code -probe}. */
    public void print() {
        if (mc.inGameHud == null) {
            return;
        }
        List<String> commands = suspiciousCommands();
        String guess = guess(commands);

        StringBuilder head = new StringBuilder("[ServerProbe] ");
        if (mc.getCurrentServerEntry() != null) {
            head.append(mc.getCurrentServerEntry().address).append(" · ");
        }
        String brand = brand();
        if (brand != null && !brand.isEmpty()) {
            head.append(brand).append(" · ");
        }
        head.append(channels.size()).append(" каналов · ")
                .append(commands.size()).append(" команд");
        if (guess != null) {
            head.append(" · похоже на ").append(guess);
        }
        mc.inGameHud.getChatHud().addMessage(Text.literal(head.toString()));

        for (String channel : channels.keySet()) {
            mc.inGameHud.getChatHud().addMessage(Text.literal("  ch " + channel));
        }
        for (String command : commands) {
            mc.inGameHud.getChatHud().addMessage(Text.literal("  cmd /" + command));
        }
        if (channels.isEmpty() && commands.isEmpty()) {
            mc.inGameHud.getChatHud().addMessage(Text.literal(
                    "[ServerProbe] ничего не нашлось: сервер не шлёт каналов и не отдаёт команд"));
        }
    }

    /** The server brand string, e.g. "Paper" or "vanilla". */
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

    /** Command names from the sent command tree that look like anti-cheat tooling. */
    private List<String> suspiciousCommands() {
        List<String> result = new ArrayList<>();
        if (mc.getNetworkHandler() == null) {
            return result;
        }
        try {
            for (CommandNode<ClientCommandSource> node
                    : mc.getNetworkHandler().getCommandDispatcher().getRoot().getChildren()) {
                String name = node.getName().toLowerCase(Locale.ROOT);
                if (isSuspicious(name)) {
                    result.add(name);
                }
            }
        } catch (RuntimeException ignored) {
            // A server without a command tree (or a proxy) simply yields nothing.
        }
        return result;
    }

    private static boolean isSuspicious(String name) {
        for (String key : KNOWN.keySet()) {
            if (key.equals("ac") || key.length() < 3) {
                continue;
            }
            if (name.contains(key)) {
                return true;
            }
        }
        return name.equals("ac") || name.equals("acp") || name.equals("alerts");
    }

    /** Best guess from channels first, then from the command names. */
    public String guess() {
        return guess(suspiciousCommands());
    }

    private String guess(List<String> commands) {
        for (String channel : channels.keySet()) {
            String namespace = channel.toLowerCase(Locale.ROOT);
            int colon = namespace.indexOf(':');
            if (colon > 0) {
                namespace = namespace.substring(0, colon);
            }
            String hit = mapName(namespace);
            if (hit != null) {
                return hit;
            }
        }
        for (String command : commands) {
            String hit = mapName(command);
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    private static String mapName(String text) {
        for (Map.Entry<String, String> known : KNOWN.entrySet()) {
            if (text.contains(known.getKey())) {
                return known.getValue();
            }
        }
        return null;
    }

    public int channelCount() {
        return channels.size();
    }
}
