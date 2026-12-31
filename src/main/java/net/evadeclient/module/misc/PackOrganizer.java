package net.evadeclient.module.misc;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.StringSetting;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.network.chat.Component;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Favourite resource packs in the game's resource pack screen (which already has a search box): right-click a pack
 * to star it, starred packs sit at the top of the Available list, and the ★ button next to the search box shows only
 * favourites. The Selected list is never reordered, since its order is the packs' load order. Data pack screens are
 * left alone.
 *
 * <p>Pack Features: the "?" button next to the star lists what each pack needs beyond vanilla (connected textures,
 * custom item textures, random entities, entity models, custom skies; see {@link PackFeatures}) and whether the mod
 * that reads it is installed. Turning on a pack that needs a missing mod, or one that makes stone see-through, gives a
 * one-time notice. Nothing is ever blocked.
 *
 * <p>Hooks: {@code PackListWidgetMixin} (order and filter), {@code PackEntryMixin} (the star and right-click),
 * {@code PackScreenAccessor} (the screen's folder and list refresh).
 */
public class PackOrganizer extends Module {
    private static final String SEP = "|";

    public final BooleanSetting favouritesFirst = add(new BooleanSetting("Favourites First", true)
            .describe("Put starred packs at the top of the Available list."));
    public final BooleanSetting favouritesOnly = add(new BooleanSetting("Favourites Only", false)
            .describe("Show only starred packs in the Available list. The ★ button next to the search box switches this."));
    /** Starred pack ids ("file/My Pack.zip"), separated by '|' (a character pack file names can't hold on Windows). */
    private final StringSetting favourites = add(new StringSetting("Favourite Packs", "", "").maxLength(8192).hidden());
    public final BooleanSetting featureCheck = add(new BooleanSetting("Pack Feature Check", true)
            .describe("Tells you when a pack you turn on uses connected textures, custom items, entity models or skies that no installed mod reads, and warns about packs that make stone see-through. The ? button in the pack screen lists every pack."));

    /** Packs already noticed this session (so each notice shows once). */
    private final Set<String> noticed = new HashSet<>();

    private static PackOrganizer INSTANCE;
    /** The open pack screen's lists need rebuilding (after a star changed); done on its next tick, not mid-click. */
    private static boolean dirty;

    private Set<String> cache;
    private String cacheFor;

    public PackOrganizer() {
        super("Pack Organiser", "Star resource packs to keep them at the top of the list.", Category.MISC);
        setEnabled(true); // its pack feature check helps everyone; favourites change nothing until you star a pack
        INSTANCE = this;
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof PackSelectionScreen ps) onPackScreen(ps);
        });
    }

    @Override
    protected boolean alwaysRunHooks() { return true; }

    public static PackOrganizer active() {
        PackOrganizer p = INSTANCE;
        return p != null && p.isEnabled() ? p : null;
    }

    /** Whether the module is on and {@code screen} is the resource pack screen (not a data pack one). */
    public static boolean appliesTo(Screen screen) {
        if (active() == null || !(screen instanceof PackSelectionScreen)) return false;
        if (!(screen instanceof net.evadeclient.mixin.PackScreenAccessor a)) return false;
        Path file = a.evade$getFile();
        Path dir = mc.getResourcePackDirectory();
        try {
            return file != null && dir != null && file.toAbsolutePath().normalize().equals(dir.toAbsolutePath().normalize());
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ favourites

    private Set<String> favourites() {
        String raw = favourites.get();
        if (cache == null || !raw.equals(cacheFor)) {
            Set<String> s = new LinkedHashSet<>();
            for (String id : raw.split("\\|")) if (!id.isBlank()) s.add(id);
            cache = s;
            cacheFor = raw;
        }
        return cache;
    }

    public static boolean isFavourite(String packId) {
        PackOrganizer p = active();
        return p != null && packId != null && p.favourites().contains(packId);
    }

    /** Stars or un-stars {@code packId} and asks the open screen to rebuild its lists. */
    public static void toggleFavourite(String packId) {
        PackOrganizer p = active();
        if (p == null || packId == null || packId.contains(SEP)) return;
        Set<String> s = new LinkedHashSet<>(p.favourites());
        if (!s.remove(packId)) s.add(packId);
        String joined = String.join(SEP, s);
        if (joined.length() > p.favourites.getMaxLength()) return; // full: keep what's there
        p.favourites.set(joined);
        dirty = true;
        if (EvadeClient.config != null) EvadeClient.config.save();
    }

    /**
     * PackListWidgetMixin, HEAD of PackListWidget.set: the packs to list. Lists with an enabled pack are the Selected
     * list (load order) and are left as they are; the Available list gets favourites first / favourites only.
     */
    public static Stream<PackSelectionModel.Entry> arrange(Screen screen, Stream<PackSelectionModel.Entry> packs) {
        PackOrganizer p = active();
        if (p == null || !appliesTo(screen)) return packs;
        List<PackSelectionModel.Entry> all = packs.toList();
        for (PackSelectionModel.Entry pack : all) if (pack.isSelected()) return all.stream();
        Set<String> fav = p.favourites();
        List<PackSelectionModel.Entry> out = new ArrayList<>(all.size());
        if (p.favouritesFirst.get() || p.favouritesOnly.get())
            for (PackSelectionModel.Entry pack : all) if (fav.contains(pack.getId())) out.add(pack);
        if (!p.favouritesOnly.get())
            for (PackSelectionModel.Entry pack : all) if (!p.favouritesFirst.get() || !fav.contains(pack.getId())) out.add(pack);
        return out.stream();
    }

    // ------------------------------------------------------------------ screen

    private void onPackScreen(PackSelectionScreen screen) {
        if (!appliesTo(screen)) return;
        dirty = false;
        EditBox search = null;
        for (AbstractWidget w : Screens.getButtons(screen)) if (w instanceof EditBox t) search = t;
        int x = search != null ? search.getX() + search.getWidth() + 4 : screen.width - 48; // no search box before 1.21.9: beside the title
        int y = search != null ? search.getY() - 2 : 6;
        Button star = Button.builder(starLabel(), b -> {
                    favouritesOnly.toggle();
                    b.setMessage(starLabel());
                    dirty = true;
                })
                .bounds(x, y, 20, 20)
                .tooltip(Tooltip.create(Component.literal("Show only favourite packs. Right-click a pack to star it.")))
                .build();
        Screens.getButtons(screen).add(star);
        Button info = Button.builder(Component.literal("?"), b -> mc.setScreen(new net.evadeclient.gui.PackFeaturesScreen(screen)))
                .bounds(x + 22, y, 20, 20)
                .tooltip(Tooltip.create(Component.literal("What your packs need: connected textures, custom items, entity models, skies, and whether the mods for them are installed.")))
                .build();
        Screens.getButtons(screen).add(info);
        if (featureCheck.get()) checkSelected();
        ScreenEvents.afterTick(screen).register(s -> {
            if (!dirty) return;
            dirty = false;
            if (s instanceof net.evadeclient.mixin.PackScreenAccessor a) a.evade$updatePackLists(null);
        });
    }

    /**
     * One-time notices for packs that are turned on: a format no installed mod reads, or see-through stone. Scanned off
     * the render thread.
     */
    private void checkSelected() {
        List<Path> on = new ArrayList<>();
        Path dir = mc.getResourcePackDirectory();
        for (String id : mc.getResourcePackRepository().getSelectedIds()) {
            if (!id.startsWith("file/")) continue;
            String name = id.substring(5);
            if (noticed.contains(name) || name.contains("/") || name.contains("\\")) continue;
            on.add(dir.resolve(name));
        }
        if (on.isEmpty()) return;
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            for (Path p : on) {
                PackFeatures.Report r = PackFeatures.scan(p);
                if (r == null) continue;
                List<PackFeatures.Feature> missing = r.missing();
                mc.execute(() -> {
                    if (!noticed.add(r.name())) return;
                    if (r.xray()) net.evadeclient.util.Notifications.push(r.name(), "Makes stone see-through (x-ray). Most servers ban packs like this.", false);
                    else if (r.fixableByInstaller()) net.evadeclient.util.Notifications.push(r.name(),
                            "Uses " + missing.stream().filter(f -> f.modId != null).findFirst().orElse(missing.get(0)).label.toLowerCase(java.util.Locale.ROOT) + ": turn on Resource pack features in the Evade Launcher. Press ? for more.", false);
                });
            }
        }, net.minecraft.util.Util.ioPool());
    }

    private Component starLabel() {
        return Component.literal(favouritesOnly.get() ? "§e★" : "☆");
    }
}
