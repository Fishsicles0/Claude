package net.evadeclient.util;

import net.evadeclient.EvadeClient;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.phys.Vec3;

/**
 * Hits you take on servers before 1.19.4 (through a version bridge): they only say that you were hurt, not by whom or
 * from where. The knockback that arrives with a hit tells it from a fall, fire or poison, and which way you were
 * thrown. Every mod that asks keeps its own one and hands it every packet, after the game has applied it.
 */
public final class NamelessHit {
    /** Ticks after the damage in which knockback still belongs to it, and how strong it must be. */
    private static final int WINDOW = 3;
    private static final double MIN_KNOCKBACK = 0.15;
    /** The client tick you were last hurt in without being told by what. */
    private long hurtAt = -1000;

    /** Which way you were thrown, when this packet completes a hit from somebody on such a server; otherwise null. */
    public Vec3 read(Packet<?> packet) {
        var player = Minecraft.getInstance().player;
        if (player == null) return null;
        if (packet instanceof ClientboundDamageEventPacket p && p.entityId() == player.getId()) {
            if (p.sourceCauseId() < 0 && p.sourceType().is(DamageTypes.GENERIC)) hurtAt = EvadeClient.ticks;
        } else if (packet instanceof ClientboundSetEntityMotionPacket p && p.getId() == player.getId()
                && EvadeClient.ticks - hurtAt <= WINDOW) {
            Vec3 push = player.getDeltaMovement();
            if (push.horizontalDistanceSqr() < MIN_KNOCKBACK * MIN_KNOCKBACK) return null; // a fall, fire, poison
            hurtAt = -1000;
            return push;
        }
        return null;
    }
}
