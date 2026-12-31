package net.evadeclient.util;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Module;
import net.evadeclient.module.mods.AutoClicker;
import net.evadeclient.module.mods.Performance;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

/** The details a helper asks for first, as text to paste. Never a name, a server, a folder or anything typed. */
public final class SupportInfo {
    private SupportInfo() {}

    public static String text() {
        Minecraft mc = Minecraft.getInstance();
        List<String> on = new ArrayList<>(), added = new ArrayList<>();
        if (EvadeClient.modules != null) for (Module m : EvadeClient.modules.all())
            if (m.isEnabled() && !(m instanceof AutoClicker)) on.add(m.getName());
        for (var mod : FabricLoader.getInstance().getAllMods()) {
            var meta = mod.getMetadata();
            // Libraries inside other mods, Fabric's own parts and the game itself say nothing useful.
            if (mod.getContainingMod().isPresent() || meta.getType().equals("builtin") || meta.getId().equals("evade")) continue;
            added.add(meta.getId() + " " + meta.getVersion().getFriendlyString());
        }
        added.sort(String.CASE_INSENSITIVE_ORDER);
        Performance p = EvadeClient.modules == null ? null : EvadeClient.modules.get(Performance.class);
        String gpu = GpuInfo.renderer();
        return "Evade " + EvadeClient.VERSION + ", Minecraft " + SharedConstants.getCurrentVersion().name() + "\n"
                + "Java " + System.getProperty("java.version") + ", " + System.getProperty("os.name") + " " + System.getProperty("os.version") + "\n"
                + "Graphics: " + (gpu.isEmpty() ? "unknown" : gpu) + "\n"
                + "Memory for Minecraft: " + Runtime.getRuntime().maxMemory() / (1024 * 1024) + " MB\n"
                + "Window: " + mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight() + ", GUI scale " + mc.options.guiScale().get()
                + ", render distance " + mc.options.renderDistance().get() + "\n"
                + "FPS: " + mc.getFps() + ", FPS Mode: " + (p == null || !p.isEnabled() ? "off" : p.fpsMode.get()) + "\n"
                + "Evade mods on: " + String.join(", ", on) + "\n"
                + "Other mods: " + (added.isEmpty() ? "none" : String.join(", ", added)) + "\n";
    }
}
