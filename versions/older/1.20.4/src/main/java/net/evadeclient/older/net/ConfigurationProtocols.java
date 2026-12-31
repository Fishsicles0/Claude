package net.evadeclient.older.net;

import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.configuration.ClientConfigurationPacketListener;

public final class ConfigurationProtocols {
    private ConfigurationProtocols() {}
    public static final ProtocolInfo<ClientConfigurationPacketListener> CLIENTBOUND = new ProtocolInfo<>(ConnectionProtocol.CONFIGURATION);
}
