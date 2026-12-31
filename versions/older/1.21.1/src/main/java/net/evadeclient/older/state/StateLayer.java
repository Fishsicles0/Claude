package net.evadeclient.older.state;

import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.older.DrawnMob;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

/** A player layer that is drawn from the player's {@link PlayerRenderState}. */
public abstract class StateLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    protected StateLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> on) { super(on); }

    @Override
    public final void render(PoseStack m, MultiBufferSource q, int light, AbstractClientPlayer who, float walk, float walkSpeed, float tick,
                             float age, float yaw, float pitch) {
        if (DrawnMob.of(who) instanceof PlayerRenderState s) render(m, q, light, s, yaw, pitch);
    }

    public abstract void render(PoseStack m, MultiBufferSource q, int light, PlayerRenderState s, float yaw, float pitch);
}
