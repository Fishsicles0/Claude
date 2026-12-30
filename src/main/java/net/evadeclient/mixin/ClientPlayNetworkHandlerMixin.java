package net.evadeclient.mixin;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Mixin(ClientPacketListener.class)
public abstract class ClientPlayNetworkHandlerMixin {

    /** Modules whose onServerPacket already failed once (logged once each, never rethrown). */
    @Unique
    private static final Set<String> evade$failed = ConcurrentHashMap.newKeySet();

    /**
     * Hands a server packet vanilla has just applied to every module's {@link Module#onServerPacket}, on the client
     * thread only. A module that throws is logged once (and recorded in ModuleManager.CRASHED for the tests) but
     * stays on: it must never break the network handler.
     */
    @Unique
    private static void evade$dispatch(Packet<?> packet) {
        if (EvadeClient.modules == null || !Minecraft.getInstance().isSameThread()) return;
        for (Module m : EvadeClient.modules.all()) {
            try {
                m.onServerPacket(packet);
            } catch (Throwable t) {
                if (evade$failed.add(m.getName())) {
                    EvadeClient.LOG.error("Module {} failed handling a server packet", m.getName(), t);
                    net.evadeclient.module.ModuleManager.CRASHED.add(m.getName() + " (server packet): " + t);
                }
            }
        }
    }

    /**
     * Totem pops (entity status 35), after vanilla has handled the packet on the main thread. Notifier only hears
     * about your own pops; Clips decides for itself which pops are worth a clip.
     */
    @Inject(method = "handleEntityEvent", at = @At("TAIL"))
    private void evade$pop(net.minecraft.network.protocol.game.ClientboundEntityEventPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (packet.getEventId() == 35 && mc.level != null && mc.isSameThread()) {
            var e = packet.getEntity(mc.level);
            if (e != null && e == mc.player) net.evadeclient.module.misc.Notifier.onPop(e);
            net.evadeclient.module.misc.Clips.onPop(e);
        }
    }

    /**
     * Server time: modules see it first (Clock, Server and Time Changer read the real time here), then Time Changer
     * re-applies our time straight after the server's update.
     */
    @Inject(method = "handleSetTime", at = @At("TAIL"))
    private void evade$keepTime(net.minecraft.network.protocol.game.ClientboundSetTimePacket packet, CallbackInfo ci) {
        evade$dispatch(packet);
        if (EvadeClient.modules == null || !Minecraft.getInstance().isSameThread()) return;
        var tc = EvadeClient.modules.get(net.evadeclient.module.mods.TimeChanger.class);
        if (tc != null && tc.isEnabled()) tc.apply();
    }

    /** Damage dealt to any entity, after vanilla has applied it. */
    @Inject(method = "handleDamageEvent", at = @At("TAIL"))
    private void evade$entityDamage(ClientboundDamageEventPacket packet, CallbackInfo ci) {
        evade$dispatch(packet);
    }

    /** The side you were hit from, as the game's own camera tilt gets it, after vanilla has applied it. */
    @Inject(method = "handleHurtAnimation", at = @At("TAIL"))
    private void evade$hurtSide(net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket packet, CallbackInfo ci) {
        evade$dispatch(packet);
    }

    /** Knockback on the local player only (the packet is far too common for other entities to pass on). */
    @Inject(method = "handleSetEntityMotion", at = @At("TAIL"))
    private void evade$knockback(net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
        var player = Minecraft.getInstance().player;
        if (player != null && packet.getId() == player.getId()) evade$dispatch(packet);
    }

    /** The local player's health, food and saturation, after vanilla has applied them. */
    @Inject(method = "handleSetHealth", at = @At("TAIL"))
    private void evade$healthUpdate(ClientboundSetHealthPacket packet, CallbackInfo ci) {
        evade$dispatch(packet);
    }

    /** Rain, thunder, game mode and other game state changes, after vanilla has applied them. */
    @Inject(method = "handleGameEvent", at = @At("TAIL"))
    private void evade$gameStateChange(ClientboundGameEventPacket packet, CallbackInfo ci) {
        evade$dispatch(packet);
    }
}
