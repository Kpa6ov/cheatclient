package com.he.cheatclient.event;

import net.minecraft.network.packet.Packet;

public final class PacketEvent {
    public final Packet<?> packet;
    public final boolean outgoing;

    public PacketEvent(Packet<?> packet, boolean outgoing) {
        this.packet = packet;
        this.outgoing = outgoing;
    }
}
