package net.evadeclient.older;

/** Extra data on an entity's render state (Fabric has this from 1.21.6); every state gets it from RenderStateDataMixin. */
public interface FabricRenderState {
    <T> T getData(RenderStateDataKey<T> key);
    <T> void setData(RenderStateDataKey<T> key, T value);
}
