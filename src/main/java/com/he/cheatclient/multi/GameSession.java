package com.he.cheatclient.multi;

import net.minecraft.client.input.Input;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.network.ClientConnection;

import java.util.UUID;

/** One offline account: its own connection, world, player and interaction manager. */
public final class GameSession {
    public final String name;
    public final UUID uuid;
    public final Input idleInput = new Input();

    public String address;
    public ClientConnection connection;
    public ClientPlayNetworkHandler handler;
    public ClientWorld world;
    public ClientPlayerEntity player;
    public ClientPlayerInteractionManager interactionManager;
    public final long startedAt = System.currentTimeMillis();
    public boolean stopping;
    public int antiAfkTicks;
    public int respawnTicks;

    public GameSession(String name, UUID uuid) {
        this.name = name;
        this.uuid = uuid;
    }

    public boolean playable() {
        return connection != null && connection.isOpen() && handler != null && world != null && player != null;
    }

    public void clear() {
        connection = null;
        handler = null;
        world = null;
        player = null;
        interactionManager = null;
    }
}
