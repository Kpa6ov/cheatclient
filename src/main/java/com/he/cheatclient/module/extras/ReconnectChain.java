package com.he.cheatclient.module.extras;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Supplier;

/**
 * One explicit foreground choice. Vanilla keeps the same ServerInfo through transfers,
 * but not the same socket. Neither one alone proves that a disconnect belongs to us.
 * Confined to the client thread; the connector publishes its socket through a volatile field.
 */
final class ReconnectChain<T> {
    // ClientConnection uses object identity. Never retain old connections or their worlds.
    private final Set<Object> retired = Collections.newSetFromMap(new WeakHashMap<>());
    private Object owner;
    private Object entry;
    private Supplier<?> connection;
    private T source;

    void start(Object account, Object entry, Supplier<?> connection, T source) {
        clear();
        if (source == null || account == null || entry == null) return;
        this.owner = account;
        this.entry = entry;
        this.connection = connection;
        this.source = source;
    }

    /** The play handler is absent during LOGIN, reconfiguration, and on the failure screen. */
    T current(Object account, Object playConnection) {
        if (source == null || !owner.equals(account)) return null;
        return playConnection == null || playConnection == connection.get() ? source : null;
    }

    T transfer(Object account, Object socket, Object entry) {
        return matches(socket, entry) ? current(account, socket) : null;
    }

    boolean matches(Object socket, Object entry) {
        return socket != null && connection != null && socket == connection.get() && entry == this.entry;
    }

    boolean retired(Object socket) {
        return retired.contains(socket);
    }

    boolean bind(Object socket, Object entry) {
        if (!matches(socket, entry)) return false;
        // Don't retain the ConnectScreen or the detached world while the failure UI is open.
        // PLAY -> CONFIGURATION -> PLAY and a pending transfer still own their live socket.
        connection = new WeakReference<>(socket)::get;
        return true;
    }

    void clear() {
        Object socket = connection == null ? null : connection.get();
        if (socket != null) retired.add(socket);
        connection = null;
        owner = null;
        entry = null;
        source = null;
    }
}
