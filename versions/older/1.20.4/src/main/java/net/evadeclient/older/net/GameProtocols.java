package net.evadeclient.older.net;

import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.game.ClientGamePacketListener;

public final class GameProtocols {
    private GameProtocols() {}
    public static final ProtocolInfo<ClientGamePacketListener> CLIENTBOUND_TEMPLATE = new ProtocolInfo<>(ConnectionProtocol.PLAY);
}
