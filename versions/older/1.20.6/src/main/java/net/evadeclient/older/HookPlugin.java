package net.evadeclient.older;

import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Leaves out hooks another mod's version of the same method makes impossible. On 1.20.6 and older Sodium replaces the
 * whole particle drawing method, and Mixin stops the game when a second mod hooks into a replaced method. Sodium's
 * version doesn't make the throwaway rotations either, so nothing is lost.
 */
public final class HookPlugin implements IMixinConfigPlugin {
    private static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium");

    @Override public boolean shouldApplyMixin(String target, String mixin) {
        return !(SODIUM && mixin.endsWith(".ParticleQuatMixin"));
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
