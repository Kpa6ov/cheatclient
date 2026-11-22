package com.he.cheatclient.command;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.misc.Multiacc;
import com.he.cheatclient.util.Friends;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;

import java.util.Arrays;
import java.util.Locale;

/**
 * Messages starting with "-" are handled locally and never leave the client,
 * so the server cannot see them.
 */
public final class ChatCommands {
    private ChatCommands() {
    }

    /** Registered on ClientSendMessageEvents.ALLOW_CHAT; false cancels sending. */
    public static boolean handle(String message) {
        String trimmed = message.trim();
        if (!trimmed.startsWith("-")) {
            return true;
        }
        String[] parts = trimmed.split("\\s+");
        switch (parts[0].toLowerCase(Locale.ROOT)) {
            case "-friend", "-f" -> friends(parts);
            case "-acc", "-multi", "-account" -> accounts(parts);
            case "-help" -> reply("-friend add|remove|list <name>; -acc add|remove|list|server|connect|quick|stop|switch|chat|chatall");
            default -> reply("Unknown command. Try -help");
        }
        return false;
    }

    private static void accounts(String[] parts) {
        Multiacc multiacc = CheatClient.MODULES == null ? null : CheatClient.MODULES.get(Multiacc.class);
        if (multiacc == null) {
            reply("Multiacc unavailable");
            return;
        }
        if (!multiacc.isEnabled()) {
            reply("Enable Multiacc in the ClickGUI first");
            return;
        }
        if (parts.length < 2) {
            reply("Usage: -acc " + multiacc.help());
            return;
        }
        String action = parts[1].toLowerCase(Locale.ROOT);
        String argument = join(parts, 2);
        switch (action) {
            case "add" -> reply(multiacc.addAccount(argument));
            case "remove" -> reply(multiacc.removeAccount(argument));
            case "list" -> reply(multiacc.status());
            case "server" -> reply(multiacc.server(argument));
            case "connect" -> reply(multiacc.connect(argument));
            case "quick" -> reply(multiacc.connectAndSwitch(argument));
            case "stop" -> reply(multiacc.stop(argument));
            case "switch", "play" -> reply(multiacc.switchAccount(argument));
            case "chat" -> reply(multiacc.chat(argument, false));
            case "chatall" -> reply(multiacc.chat(argument, true));
            default -> reply("Usage: -acc " + multiacc.help());
        }
    }

    private static String join(String[] parts, int from) {
        return parts.length <= from ? "" : String.join(" ", Arrays.copyOfRange(parts, from, parts.length));
    }

    private static void friends(String[] parts) {
        if (parts.length < 2) {
            reply("Usage: -friend add|remove|list [name]");
            return;
        }
        String action = parts[1].toLowerCase(Locale.ROOT);
        if (action.equals("list")) {
            reply(Friends.all().isEmpty() ? "Friends: none" : "Friends: " + String.join(", ", Friends.all()));
            return;
        }
        if (parts.length < 3) {
            reply("Usage: -friend add|remove <name>");
            return;
        }
        String name = parts[2];
        if (action.equals("add")) {
            reply(Friends.add(name) ? "Added friend " + name : name + " is already a friend");
        } else if (action.equals("remove")) {
            reply(Friends.remove(name) ? "Removed friend " + name : name + " is not a friend");
        } else {
            reply("Usage: -friend add|remove|list [name]");
            return;
        }
        CheatClient.CONFIG.save();
    }

    private static void reply(String message) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.inGameHud != null) {
            client.inGameHud.getChatHud().addMessage(Text.literal("[CheatClient] " + message));
        }
    }
}
