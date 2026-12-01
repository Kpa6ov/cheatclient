package com.he.cheatclient.command;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.misc.Multiacc;
import com.he.cheatclient.util.Friends;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Suggestions for the local "-" commands. The vanilla command dispatcher never
 * sees these messages, so the argument tree has to mirror {@link ChatCommands}
 * here. Returning null means "not a local command, leave vanilla alone".
 */
public final class CheatCommandCompletions {
    private static final List<Root> ROOTS = List.of(
            new Root("-friend", List.of("-friend", "-f")),
            new Root("-acc", List.of("-acc", "-multi", "-account")),
            new Root("-cfg", List.of("-cfg", "-config", "-profile")),
            new Root("-help", List.of("-help"))
    );

    private static final List<String> FRIEND_ACTIONS = List.of("add", "remove", "list");
    private static final List<String> ACC_ACTIONS = List.of(
            "add", "remove", "list", "server", "connect",
            "quick", "stop", "switch", "chat", "chatall");
    private static final List<String> CFG_ACTIONS = List.of(
            "save", "load", "delete", "list", "next", "prev",
            "bind", "unbind", "bindings", "auto", "status");

    private CheatCommandCompletions() {
    }

    public static Suggestions suggest(String input, int cursor) {
        if (input == null || !input.startsWith("-")) {
            return null;
        }
        int end = Math.max(0, Math.min(cursor, input.length()));
        String before = input.substring(0, end);
        List<Token> tokens = tokenize(before);

        Token current;
        List<Token> previous;
        if (!tokens.isEmpty() && tokens.get(tokens.size() - 1).end() == before.length()) {
            current = tokens.get(tokens.size() - 1);
            previous = tokens.subList(0, tokens.size() - 1);
        } else {
            current = new Token("", before.length(), before.length());
            previous = tokens;
        }

        SuggestionsBuilder builder = new SuggestionsBuilder(before, current.start());
        if (previous.isEmpty()) {
            addRoots(builder, current.text());
            return builder.build();
        }

        String root = canonicalRoot(previous.getFirst().text());
        if (root == null) {
            return builder.build();
        }
        switch (root) {
            case "-friend" -> completeFriend(builder, previous, current);
            case "-acc" -> completeAccounts(builder, previous, current);
            case "-cfg" -> completeConfigs(builder, previous, current);
            default -> {
                // -help has no arguments
            }
        }
        return builder.build();
    }

    private static void addRoots(SuggestionsBuilder builder, String partial) {
        String prefix = partial.toLowerCase(Locale.ROOT);
        Set<String> added = new LinkedHashSet<>();
        for (Root root : ROOTS) {
            boolean matches = root.aliases().stream().anyMatch(alias -> alias.startsWith(prefix));
            if (matches && added.add(root.name())) {
                builder.suggest(root.name());
            }
        }
    }

    private static void completeFriend(SuggestionsBuilder builder, List<Token> previous, Token current) {
        if (previous.size() == 1) {
            addMatching(builder, current.text(), FRIEND_ACTIONS);
            return;
        }
        if (previous.size() != 2) {
            return;
        }
        switch (previous.get(1).text().toLowerCase(Locale.ROOT)) {
            case "add" -> addMatching(builder, current.text(), onlinePlayers());
            case "remove" -> addMatching(builder, current.text(), Friends.all());
            default -> {
            }
        }
    }

    private static void completeAccounts(SuggestionsBuilder builder, List<Token> previous, Token current) {
        if (previous.size() == 1) {
            addMatching(builder, current.text(), ACC_ACTIONS);
            return;
        }
        if (previous.size() != 2) {
            return;
        }
        String action = previous.get(1).text().toLowerCase(Locale.ROOT);
        List<String> roster = roster();
        switch (action) {
            case "add" -> addMatching(builder, current.text(), onlinePlayers());
            case "remove" -> addMatching(builder, current.text(), roster);
            case "connect", "stop" -> addMatching(builder, current.text(), withAll(roster));
            case "quick" -> addMatching(builder, current.text(), roster);
            case "switch" -> addMatching(builder, current.text(), withNext(roster));
            case "server" -> addMatching(builder, current.text(), serverAddresses());
            default -> {
                // list and chat/chatall take no suggestions
            }
        }
    }

    private static void completeConfigs(SuggestionsBuilder builder, List<Token> previous, Token current) {
        if (previous.size() == 1) {
            addMatching(builder, current.text(), CFG_ACTIONS);
            return;
        }
        String action = previous.get(1).text().toLowerCase(Locale.ROOT);
        if (previous.size() == 2) {
            switch (action) {
                case "save", "load", "delete" -> addMatching(builder, current.text(), profileNames());
                case "bind" -> addMatching(builder, current.text(), bindTargets());
                case "unbind" -> addMatching(builder, current.text(), bindingServers());
                case "auto" -> addMatching(builder, current.text(), List.of("on", "off"));
                default -> {
                    // list, next, prev, bindings and status take no arguments
                }
            }
            return;
        }
        if (previous.size() == 3 && action.equals("bind")) {
            addMatching(builder, current.text(), profileNames());
        }
    }

    private static void addMatching(SuggestionsBuilder builder, String partial, Collection<String> candidates) {
        String prefix = partial.toLowerCase(Locale.ROOT);
        Set<String> added = new LinkedHashSet<>();
        for (String candidate : candidates) {
            if (candidate == null || candidate.isBlank()) {
                continue;
            }
            if (!candidate.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                continue;
            }
            if (added.add(candidate)) {
                builder.suggest(candidate);
            }
        }
    }

    private static List<String> onlinePlayers() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.getNetworkHandler() == null) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        for (PlayerListEntry entry : client.getNetworkHandler().getPlayerList()) {
            String name = entry.getProfile().name();
            if (name != null && !name.isBlank()) {
                names.add(name);
            }
        }
        return names;
    }

    private static List<String> roster() {
        Multiacc multiacc = CheatClient.MODULES == null ? null : CheatClient.MODULES.get(Multiacc.class);
        if (multiacc == null) {
            return List.of();
        }
        List<String> names = multiacc.accounts.get();
        return names == null ? List.of() : names;
    }

    private static List<String> profileNames() {
        return CheatClient.CONFIG == null ? List.of() : CheatClient.CONFIG.profiles();
    }

    private static List<String> bindingServers() {
        if (CheatClient.CONFIG == null) {
            return List.of();
        }
        List<String> servers = new ArrayList<>(CheatClient.CONFIG.serverBindings().keySet());
        servers.sort(String.CASE_INSENSITIVE_ORDER);
        return servers;
    }

    private static List<String> bindTargets() {
        Set<String> targets = new LinkedHashSet<>(bindingServers());
        String current = currentServer();
        if (!current.isBlank()) {
            targets.add(current);
        }
        return List.copyOf(targets);
    }

    private static List<String> serverAddresses() {
        Set<String> addresses = new LinkedHashSet<>();
        String current = currentServer();
        if (!current.isBlank()) {
            addresses.add(current);
        }
        if (CheatClient.CONFIG != null) {
            addresses.addAll(CheatClient.CONFIG.serverBindings().keySet());
        }
        return List.copyOf(addresses);
    }

    private static List<String> withAll(List<String> names) {
        List<String> result = new ArrayList<>(names.size() + 1);
        result.add("all");
        result.addAll(names);
        return result;
    }

    private static List<String> withNext(List<String> names) {
        List<String> result = new ArrayList<>(names.size() + 1);
        result.add("next");
        result.addAll(names);
        return result;
    }

    private static String currentServer() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return "";
        }
        if (client.isInSingleplayer()) {
            return "singleplayer";
        }
        return client.getCurrentServerEntry() == null ? "" : client.getCurrentServerEntry().address;
    }

    private static String canonicalRoot(String token) {
        return switch (token.toLowerCase(Locale.ROOT)) {
            case "-friend", "-f" -> "-friend";
            case "-acc", "-multi", "-account" -> "-acc";
            case "-cfg", "-config", "-profile" -> "-cfg";
            case "-help" -> "-help";
            default -> null;
        };
    }

    private static List<Token> tokenize(String input) {
        List<Token> tokens = new ArrayList<>();
        int index = 0;
        while (index < input.length()) {
            while (index < input.length() && Character.isWhitespace(input.charAt(index))) {
                index++;
            }
            if (index >= input.length()) {
                break;
            }
            int start = index;
            while (index < input.length() && !Character.isWhitespace(input.charAt(index))) {
                index++;
            }
            tokens.add(new Token(input.substring(start, index), start, index));
        }
        return tokens;
    }

    private record Root(String name, List<String> aliases) {
    }

    private record Token(String text, int start, int end) {
    }
}
