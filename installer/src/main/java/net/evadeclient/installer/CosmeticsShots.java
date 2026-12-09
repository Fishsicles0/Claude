package net.evadeclient.installer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * --screenshots with -Devade.shots.only=cosmetics and -Devade.cosmeticsDir=site-src/cosmetics: the Cosmetics page
 * (Featured, Bundles, Collections, Categories, a category, a collection, a bundle, an item, Wearing, search) from the
 * real catalogue, in a throwaway folder.
 */
final class CosmeticsShots {
    private CosmeticsShots() {}

    static void render(Path out) throws Exception {
        Files.createDirectories(out);
        Path tmp = Files.createTempDirectory("cosshots");
        LauncherView v = new LauncherView();
        Path mc = tmp.resolve(".minecraft");
        v.settings.minecraftDir = mc.toString();
        InstallerCore.Installed now = new InstallerCore.Installed(LauncherInfo.VERSION, "0.18.6", "0.141.6+1.21.11");
        Launcher.Instance main = Screenshots.instance("default", mc.resolve("evade"), "Main", now, 4, 16);
        v.instances = new ArrayList<>(List.of(main));
        v.settings.selected = "default";
        v.news = Screenshots.sampleNews();
        v.newsLoading = false;
        CosmeticsStore s = CosmeticsStore.load();
        v.cosmetics.use(s);
        v.cosmetics.clock = 1_000_450L;
        // something worn already, so the ticks and the Wearing tab show
        CosmeticsStore.queue(List.of(main.dir), Map.of("WINGS", "glacier_wings", "HAT", "frost_crown", "PET", "ember_fox", "AURA", "galaxy_swirl"), Set.of());
        v.page = LauncherView.Page.COSMETICS;
        v.cosmetics.shown();
        String[][] views = {{"01-featured", "featured"}, {"02-bundles", "bundles"}, {"03-collections", "collections"},
                {"04-categories", "categories"}, {"05-category-wings", "categories", "cat:WINGS"}, {"06-collection-inferno", "collections", "col:inferno"},
                {"07-bundle-frost", "bundles", "bundle:frost_set"}, {"08-item-blaze-wings", "featured", "item:blaze_wings"},
                {"09-wearing", "wearing"}, {"11-item-smls-cape", "featured", "item:smls_cape"}};
        for (String[] view : views) {
            v.cosmetics.open(java.util.Arrays.copyOfRange(view, 1, view.length));
            v.resetScroll("cos");
            warm(v);
            Screenshots.save(v, out, view[0]);
        }
        // scrolled down the Featured page
        v.cosmetics.open("featured");
        warm(v);
        v.wheel(new java.awt.Point(600, 400), 9);
        for (int i = 0; i < 60; i++) v.snapshot(1f);
        Screenshots.save(v, out, "10-featured-scrolled");
        InstallerCore.deleteTree(tmp);
    }

    /** Paints until every picture on screen has loaded (they load on worker threads). */
    private static void warm(LauncherView v) throws Exception {
        for (int i = 0; i < 30; i++) {
            v.snapshot(1f);
            Thread.sleep(120);
            javax.swing.SwingUtilities.invokeAndWait(() -> { });
        }
    }
}
