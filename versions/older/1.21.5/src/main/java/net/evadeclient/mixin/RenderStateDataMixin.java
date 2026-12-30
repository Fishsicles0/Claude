package net.evadeclient.mixin;

import java.util.IdentityHashMap;
import java.util.Map;
import net.evadeclient.older.FabricRenderState;
import net.evadeclient.older.RenderStateDataKey;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Room for Evade's own data (cosmetics, 3D skin layers) on what an entity is drawn from. */
@Mixin(EntityRenderState.class)
public abstract class RenderStateDataMixin implements FabricRenderState {
    @Unique private Map<Object, Object> evade$data;

    @SuppressWarnings("unchecked")
    @Override public <T> T getData(RenderStateDataKey<T> key) { return evade$data == null ? null : (T) evade$data.get(key); }

    @Override public <T> void setData(RenderStateDataKey<T> key, T value) {
        if (evade$data == null) { if (value == null) return; evade$data = new IdentityHashMap<>(4); }
        if (value == null) evade$data.remove(key); else evade$data.put(key, value);
    }
}
