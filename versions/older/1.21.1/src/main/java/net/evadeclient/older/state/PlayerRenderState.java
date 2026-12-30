package net.evadeclient.older.state;

import net.minecraft.client.resources.PlayerSkin;

public class PlayerRenderState extends HumanoidRenderState {
    public int id, arrowCount, stingerCount;
    public PlayerSkin skin;
    public boolean isSpectator, showCape = true, showHat = true, showJacket = true, showLeftSleeve = true, showRightSleeve = true,
            showLeftPants = true, showRightPants = true;
    public float capeFlap, capeLean, capeLean2, elytraRotX, elytraRotY, elytraRotZ;
}
