package net.evadeclient.mixin;

import net.evadeclient.util.EntityVisualsDuck;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Fields on every entity render state for Hit Color (hurt flash fade), Item Physics (a dropped item's motion) and
 * Player Animations (what a player is doing) and First-Person Body.
 * Render states are rebuilt every frame from their entity, so this is the only way to carry per-entity values from
 * updateRenderState to the draw without allocating anything per frame.
 */
@Mixin(EntityRenderState.class)
public abstract class EntityVisualsRenderStateMixin implements EntityVisualsDuck {
    @Unique private float evade$hurtFade = 1f;
    @Unique private Object evade$itemMotion;
    @Unique private Object evade$pose;
    @Unique private boolean evade$bodyOnly;

    @Override public float evade$hurtFade() { return evade$hurtFade; }
    @Override public void evade$setHurtFade(float fade) { evade$hurtFade = fade; }
    @Override public Object evade$itemMotion() { return evade$itemMotion; }
    @Override public void evade$setItemMotion(Object motion) { evade$itemMotion = motion; }
    @Override public Object evade$pose() { return evade$pose; }
    @Override public void evade$setPose(Object pose) { evade$pose = pose; }
    @Override public boolean evade$bodyOnly() { return evade$bodyOnly; }
    @Override public void evade$setBodyOnly(boolean only) { evade$bodyOnly = only; }
}
