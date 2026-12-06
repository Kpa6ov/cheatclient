package com.he.cheatclient.module.misc;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.event.PacketEvent;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.network.packet.s2c.common.CustomPayloadS2CPacket;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Names the anti-cheat a server is running without needing /plugins.
 *
 * <p>Every plug-in that talks to the client has to register a custom payload channel,
 * and those channels are not hidden from the client: they arrive as ordinary
 * {@code custom_payload} packets during play. The identifiers carry the plug-in name
 * ({@code vulcan:...}, {@code grim:...}, {@code matrix:...}), so the channel list alone
 * identifies the anti-cheat even on servers that block every command.
 */
public class ServerProbe extends Module {
    /** Channel prefixes seen in the wild, mapped to the name a user recognises. */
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
            Map.entry("anticheat", "Generic anti-cheat"),
            Map.entry("ncp", "NoCheatPlus"),
            Map.entry("karhu", "Karhu"),
            Map.entry("negativity", "Negativity"),
            Map.entry("sentinel", "Sentinel"),
            Map.entry("reflex", "Reflex"),
            Map.entry("horizon", "Horizon"),
            Map.entry("watchdog", "Watchdog"));

    private final BoolSetting printOnEnable = add(new BoolSetting("Print On Enable", true));
    private final BoolSetting logNew = add(new BoolSetting("Log New Channels", true));

    private final Map<String, Integer> channels = new TreeMap<>();
    private final Set<String> logged = new LinkedHashSet<>();
    private boolean printed;

    public ServerProbe() {
        super("ServerProbe", "Показывает, какой античит стоит на сервере, по каналам плагинов",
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
        if (!printOnEnable.get() || printed || mc.player == null || channels.isEmpty()) {
            return;
        }
        printed = true;
        print();
    }

    /** Dumps the channel list and the best guess to chat. Also callable from a command. */
    public void print() {
        if (mc.inGameHud == null) {
            return;
        }
        StringBuilder body = new StringBuilder("[ServerProbe] ");
        if (mc.getCurrentServerEntry() != null) {
            body.append(mc.getCurrentServerEntry().address).append(" · ");
        }
        body.append(channels.size()).append(" каналов");
        String guess = guess();
        if (guess != null) {
            body.append(" · похоже на ").append(guess);
        }
        mc.inGameHud.getChatHud().addMessage(Text.literal(body.toString()));

        if (channels.isEmpty()) {
            mc.inGameHud.getChatHud().addMessage(
                    Text.literal("[ServerProbe] каналов пока нет — подожди пару секунд в игре"));
            return;
        }
        for (String channel : channels.keySet()) {
            mc.inGameHud.getChatHud().addMessage(Text.literal("  " + channel));
        }
    }

    /** Best guess from the channel prefixes, or null when nothing matches. */
    public String guess() {
        for (String channel : channels.keySet()) {
            String namespace = channel.toLowerCase(Locale.ROOT);
            int colon = namespace.indexOf(':');
            if (colon > 0) {
                namespace = namespace.substring(0, colon);
            }
            for (Map.Entry<String, String> known : KNOWN.entrySet()) {
                if (namespace.contains(known.getKey())) {
                    return known.getValue();
                }
            }
        }
        return null;
    }

    public int channelCount() {
        return channels.size();
    }
}
