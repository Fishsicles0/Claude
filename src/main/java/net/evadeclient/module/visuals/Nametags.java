package net.evadeclient.module.visuals;

import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * Name tags: see your own above your head in third person, make every tag bigger or smaller, set how dark the
 * see-through box behind it is, and give the text a shadow. Only how tags look changes: which tags the server lets
 * you see (teams, invisible players, sneaking) stays exactly vanilla.
 */
public class Nametags extends Module {
    private static Nametags INSTANCE;
    /** Test hook: how often each game hook ran (own tag, size, background, shadow), so a test sees they're wired. */
    public static final long[] hookCalls = new long[4];

    public final BooleanSetting showOwn = add(new BooleanSetting("Show Own Nametag", true)
            .describe("Your own name tag shows above your head in third person (F5), as other players see it."));
    public final NumberSetting scale = add(new NumberSetting("Scale %", 100, 50, 200, 5)
            .describe("Size of every name tag. 100 is vanilla."));
    public final NumberSetting background = add(new NumberSetting("Background Opacity %", 25, 0, 100, 5)
            .describe("How dark the box behind a name tag is. 25 is vanilla, 0 hides the box."));
    public final BooleanSetting textShadow = add(new BooleanSetting("Text Shadow", false)
            .describe("A drop shadow under the name, easier to read against bright skies."));

    public Nametags() {
        super("Nametags", "Shows your own name tag in third person; name tag size, background and shadow.", Category.VISUALS);
        INSTANCE = this;
    }

    private static Nametags active() {
        Nametags n = INSTANCE;
        return n != null && n.isEnabled() ? n : null;
    }

    /** Whether to show {@code entity}'s tag although vanilla hides it: only your own player, in third person. */
    public static boolean showOwnTag(Entity entity) {
        hookCalls[0]++;
        Nametags n = active();
        if (n == null || !n.showOwn.get()) return false;
        Minecraft mc = Minecraft.getInstance();
        return entity != null && entity == mc.player && entity == mc.getCameraEntity()
                && !mc.options.getCameraType().isFirstPerson()
                //#if MC26
                //$$ && !mc.gui.hud.isHidden()
                //#else
                && Minecraft.renderNames()
                //#endif
                && !entity.isInvisibleTo(mc.player) && !entity.isVehicle();
    }

    /** Multiplier for the tag's size (1 = vanilla). */
    public static float scale() {
        hookCalls[1]++;
        Nametags n = active();
        return n == null ? 1f : (float) (n.scale.get() / 100.0);
    }

    /** The background box's opacity (0..1), or {@code vanilla} with the module off. */
    public static float backgroundOpacity(float vanilla) {
        hookCalls[2]++;
        Nametags n = active();
        return n == null ? vanilla : (float) (n.background.get() / 100.0);
    }

    /** The tag's packed ARGB background with its alpha set by {@link #backgroundOpacity}; 0 (no box) stays 0. */
    public static int backgroundColor(int vanilla) {
        if (vanilla == 0) return 0;
        float a = backgroundOpacity((vanilla >>> 24) / 255f);
        return (Math.round(Math.max(0f, Math.min(1f, a)) * 255f) << 24) | (vanilla & 0xFFFFFF);
    }

    public static boolean textShadow() {
        hookCalls[3]++;
        Nametags n = active();
        return n != null && n.textShadow.get();
    }
}
