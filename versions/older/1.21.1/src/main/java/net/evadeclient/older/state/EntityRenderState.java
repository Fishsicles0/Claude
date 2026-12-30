package net.evadeclient.older.state;

import java.util.IdentityHashMap;
import java.util.Map;
import net.evadeclient.older.FabricRenderState;
import net.evadeclient.older.RenderStateDataKey;
import net.evadeclient.util.EntityVisualsDuck;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

/**
 * What an entity is drawn from this frame. The game itself only has this from 1.21.2 on; here {@link States} fills one
 * for the mob being drawn, for the parts of Evade that read it.
 */
public class EntityRenderState implements FabricRenderState, EntityVisualsDuck {
    public Entity entity;
    public float ageInTicks, boundingBoxWidth, boundingBoxHeight;
    public double distanceToCameraSq;
    public boolean isInvisible, isDiscrete;
    public Component nameTag;

    private Map<Object, Object> data;
    private float hurtFade = 1f;
    private Object itemMotion;

    @SuppressWarnings("unchecked")
    @Override public <T> T getData(RenderStateDataKey<T> key) { return data == null ? null : (T) data.get(key); }

    @Override public <T> void setData(RenderStateDataKey<T> key, T value) {
        if (data == null) { if (value == null) return; data = new IdentityHashMap<>(4); }
        if (value == null) data.remove(key); else data.put(key, value);
    }

    @Override public float evade$hurtFade() { return hurtFade; }
    @Override public void evade$setHurtFade(float fade) { hurtFade = fade; }
    @Override public Object evade$itemMotion() { return itemMotion; }
    @Override public void evade$setItemMotion(Object motion) { itemMotion = motion; }
}
