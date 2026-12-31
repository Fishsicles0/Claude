package net.evadeclient.older.net;

import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.game.ClientGamePacketListener;

/** This version has no configuration stage; the play stage stands in and nothing is ever recorded under it. */
public final class ConfigurationProtocols {
    private ConfigurationProtocols() {}
    public static final ProtocolInfo<ClientGamePacketListener> CLIENTBOUND = new ProtocolInfo<>(ConnectionProtocol.PLAY);
}
