package com.he.cheatclient.relay;

import com.google.common.collect.MapMaker;
import com.google.common.net.InetAddresses;
import net.minecraft.client.network.Address;
import net.minecraft.client.network.AllowedAddressResolver;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;

import java.net.InetSocketAddress;
import java.util.Optional;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/** Keep only the exact vanilla resolution that passed post-consent checks. */
public final class ClientChatAddress {
    // Weak identity, not ServerAddress.equals: a spent request must never fall back to vanilla DNS.
    private static final ConcurrentMap<ServerAddress, Ticket> APPROVED = new MapMaker().weakKeys().makeMap();
    // Vanilla carries this exact ServerInfo through LOGIN -> PLAY. Do not lose the pin on a later kick.
    private static final ConcurrentMap<ServerInfo, ServerAddress> PLAY = new MapMaker().weakKeys().makeMap();
    private static final long TTL = TimeUnit.SECONDS.toNanos(15);
    private enum State { NEW, CHECKING, USED, REPLACED, CHANGED }
    private record Ticket(InetSocketAddress endpoint, long created, boolean retry, AtomicReference<State> state) {
        Ticket(InetSocketAddress endpoint, long created, boolean retry) {
            this(endpoint, created, retry, new AtomicReference<>(State.NEW));
        }
    }

    private ClientChatAddress() {}

    public static InetSocketAddress resolve(ServerAddress address) {
        return AllowedAddressResolver.DEFAULT.resolve(address)
                .map(Address::getInetSocketAddress)
                .filter(remote -> remember(address, remote, System.nanoTime()))
                .orElse(null);
    }

    static boolean remember(ServerAddress address, InetSocketAddress remote, long now) {
        return matches(address, remote) && APPROVED.putIfAbsent(address, new Ticket(remote, now, false)) == null;
    }

    private static boolean matches(ServerAddress address, InetSocketAddress remote) {
        if (remote == null || !ClientChatTarget.publicIp(remote.getAddress())
                || remote.getPort() != address.getPort()) return false;
        String host = address.getAddress();
        if (InetAddresses.isInetAddress(host)) return InetAddresses.forString(host).equals(remote.getAddress());
        // InetSocketAddress.equals alone ignores a changed SRV hostname with the same IP.
        return host.equalsIgnoreCase(remote.getHostString());
    }

    public static void track(ServerInfo info, ServerAddress address) {
        if (APPROVED.containsKey(address)) PLAY.put(info, address);
    }

    public static ServerAddress playAddress(ServerInfo info) {
        ServerAddress pin = PLAY.get(info);
        return pin == null ? ServerAddress.parse(info.address) : pin;
    }

    public static boolean canRetry(ServerAddress address, String displayed) {
        Ticket ticket = APPROVED.get(address);
        return ticket == null || ticket.state.get() == State.USED
                && address.toString().equals(ClientChatTarget.normalize(displayed));
    }

    /** Called only when a live failure screen actually spends its manual/automatic retry. */
    public static ServerAddress retry(ServerAddress address, String displayed) {
        Ticket previous = APPROVED.get(address);
        if (previous == null) return address; // normal server-list login
        if (!canRetry(address, displayed) || !previous.state.compareAndSet(State.USED, State.REPLACED)) return null;
        ServerAddress fresh = new ServerAddress(address.getAddress(), address.getPort());
        APPROVED.put(fresh, new Ticket(previous.endpoint, System.nanoTime(), true));
        return fresh;
    }

    /** null: vanilla request. Empty: an expired or consumed ClientChat request; refuse it. */
    public static Optional<Address> consume(ServerAddress address) {
        return consume(address, lookup -> AllowedAddressResolver.DEFAULT.resolve(lookup));
    }

    static Optional<Address> consume(ServerAddress address, Function<ServerAddress, Optional<Address>> resolver) {
        Ticket ticket = APPROVED.get(address);
        if (ticket == null) return null;
        if (!ticket.state.compareAndSet(State.NEW, State.CHECKING)) return Optional.empty();
        try {
            if (System.nanoTime() - ticket.created > TTL) return Optional.empty();
            if (ticket.retry) {
                // In vanilla's connector thread, not the render thread. This query-only identity
                // goes through the normal block list and SRV checks, never to ConnectScreen.
                ServerAddress lookup = new ServerAddress(address.getAddress(), address.getPort());
                Optional<Address> checked = resolver.apply(lookup);
                if (checked.isEmpty()) return Optional.empty();
                InetSocketAddress remote = checked.get().getInetSocketAddress();
                if (!matches(address, remote) || !ticket.endpoint.equals(remote)) {
                    ticket.state.set(State.CHANGED); // require a new explicit confirmation
                    return Optional.empty();
                }
                if (System.nanoTime() - ticket.created > TTL) return Optional.empty();
            }
            return Optional.of(Address.create(ticket.endpoint));
        } finally {
            ticket.state.compareAndSet(State.CHECKING, State.USED);
        }
    }
}
