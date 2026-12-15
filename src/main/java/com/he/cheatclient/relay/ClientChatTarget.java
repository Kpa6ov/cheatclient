package com.he.cheatclient.relay;

import com.google.common.net.InetAddresses;

import java.net.IDN;
import java.net.InetAddress;
import java.util.Locale;
import java.util.regex.Pattern;

/** Captures the exact destination shown to the user. No address parsing here invokes DNS. */
public record ClientChatTarget(String room, long session, String peer, String address, long requestedAt) {
    private static final long MAX_AGE = 65_000;
    private static final Pattern PORT = Pattern.compile("[0-9]{1,5}");
    private static final Pattern NUMERIC = Pattern.compile("[0-9.]+");

    public static boolean inWorld(String mode) {
        return "world".equals(mode) || "dead".equals(mode);
    }

    /** Called both at approval and on the game thread after explicit address resolution. */
    public boolean current(String active, long epoch, String self, String currentServer,
                           String id, String destination, String mode, long seen, long now) {
        return session == epoch && room.equals(active) && peer.equals(id)
                && !peer.isBlank() && !peer.equalsIgnoreCase(self) && inWorld(mode)
                && requestedAt <= now && requestedAt >= now - MAX_AGE
                && seen <= now && seen >= now - MAX_AGE
                && !address.isEmpty() && address.equals(normalize(destination))
                && !address.equals(normalize(currentServer));
    }

    /** Return a canonical, printable host:port or an empty string. Never fall back to another port. */
    public static String normalize(String value) {
        if (value == null || value.isBlank() || value.length() > 259
                || value.chars().anyMatch(c -> c <= 32 || c == 127 || c == '%' || c == '\u00a7')) return "";
        String host;
        int port = 25565;
        int split = value.indexOf(':');
        boolean ipv6 = value.startsWith("[");
        if (ipv6) {
            int end = value.indexOf(']');
            if (end < 2 || (end + 1 < value.length() && value.charAt(end + 1) != ':')) return "";
            host = value.substring(1, end);
            split = end + 1 < value.length() ? end + 1 : -1;
        } else {
            host = split < 0 ? value : value.substring(0, split);
        }
        if (split >= 0) {
            String suffix = value.substring(split + 1);
            if (!PORT.matcher(suffix).matches()) return "";
            port = Integer.parseInt(suffix);
            if (port < 1 || port > 65535) return "";
        }
        if (ipv6 || NUMERIC.matcher(host).matches()) {
            if (!InetAddresses.isInetAddress(host)) return "";
            InetAddress ip = InetAddresses.forString(host);
            if ((ip.getAddress().length == 16) != ipv6 || !publicIp(ip)) return "";
            host = InetAddresses.toAddrString(ip);
            if (ipv6) host = "[" + host + "]";
        } else {
            try {
                host = IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
            } catch (IllegalArgumentException invalid) {
                return "";
            }
            int dot = host.lastIndexOf('.');
            if (host.length() > 253 || dot <= 0 || dot == host.length() - 1
                    || !host.substring(dot + 1).matches("[a-z][a-z0-9-]+")
                    || host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".localdomain")
                    || host.endsWith(".localhost") || host.endsWith(".internal")
                    || host.endsWith(".home") || host.endsWith(".home.arpa")) return "";
        }
        return host + ":" + port;
    }

    /** Additionally check the actual connected/resolved socket, not only its advertised name. */
    public static boolean publicIp(InetAddress ip) {
        if (ip == null || ip.isLoopbackAddress() || ip.isAnyLocalAddress() || ip.isLinkLocalAddress()
                || ip.isSiteLocalAddress() || ip.isMulticastAddress()) return false;
        byte[] address = ip.getAddress();
        int a = address[0] & 255, b = address[1] & 255, c = address[2] & 255;
        if (address.length == 16) {
            // Global unicast only. Exclude transition and documentation ranges.
            return (a & 0xe0) == 0x20 && !(a == 0x20 && b == 2)
                    && !(a == 0x20 && b == 1 && (c == 0 || c == 0x0d && (address[3] & 255) == 0xb8));
        }
        return a != 0 && a < 224 && !(a == 100 && b >= 64 && b < 128)
                && !(a == 192 && b == 0 && (c == 0 || c == 2))
                && !(a == 198 && (b == 18 || b == 19 || b == 51 && c == 100))
                && !(a == 203 && b == 0 && c == 113);
    }
}
