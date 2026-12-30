package net.evadeclient.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.mods.Performance;
import net.evadeclient.util.PvpPack;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Evade PvP Essentials (the built-in resource pack): off by default, switched on and off from Performance, its models
 * and particle sprites win over vanilla's while it's on, it hides the fire on your screen, and it leaves the player's
 * other packs alone. -Devade.pvppackonly=true runs only this, with screenshots of held items with and without it
 * (-Devade.pvppackshots=DIR copies them out).
 */
public final class PvpPackTest {
    private PvpPackTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        boolean[] start = ctx.computeOnClient(c -> new boolean[]{PvpPack.available(), PvpPack.isOn(),
                c.options.resourcePacks.contains(PvpPack.PROFILE)});
        check(start[0], "PvP Essentials is in the pack list");
        check(ctx.computeOnClient(c -> c.getResourcePackRepository().getPack(PvpPack.PROFILE).getCompatibility().isCompatible()),
                "PvP Essentials is made for this Minecraft version (not listed in red)");
        check(!start[1] && !start[2], "PvP Essentials is off until the player turns it on");
        String vanillaScale = ctx.computeOnClient(c -> firstPersonScale(c, "models/item/handheld.json"));
        check("0.68".equals(vanillaScale), "Without the pack, swords are vanilla size (" + vanillaScale + ")");

        shots(ctx, sp, "vanilla");
        // The packs in use, not options.txt: on a first start Fabric lists every mod's own built-in pack there until the next save.
        java.util.List<String> before = ctx.computeOnClient(c -> new java.util.ArrayList<>(c.getResourcePackRepository().getSelectedIds()));

        switchTo(ctx, true);
        Object[] on = ctx.computeOnClient(c -> new Object[]{PvpPack.isOn(), c.options.resourcePacks.contains(PvpPack.PROFILE),
                firstPersonScale(c, "models/item/handheld.json"), firstPersonScale(c, "models/block/block.json"),
                particleTexture(c, "crit"), c.getResourcePackRepository().getSelectedIds().containsAll(before),
                c.getResourceManager().getResource(Identifier.fromNamespaceAndPath("evade", "textures/particle/pvp_clear.png")).isPresent()});
        check((boolean) on[0] && (boolean) on[1], "Performance > PvP Essentials Pack turns the pack on and saves it to options.txt");
        check(Double.parseDouble((String) on[2]) < 0.6, "With the pack, swords and tools are smaller in first person (" + on[2] + ")");
        check(Double.parseDouble((String) on[3]) < 0.35, "With the pack, held blocks are smaller in first person (" + on[3] + ")");
        check("evade:pvp_clear".equals(on[4]) && (boolean) on[6], "With the pack, crit particles use the clear sprite");
        check((boolean) on[5], "Turning the pack on keeps the player's other packs");
        check(PvpPack.hidesFire(), "With the pack, the fire on your screen is hidden");

        shots(ctx, sp, "pvp");
        if (System.getProperty("evade.pvppackshots") != null) { // how it looks in the game's Resource Packs screen
            ctx.runOnClient(c -> c.setScreen(new net.minecraft.client.gui.screens.packs.PackSelectionScreen(c.getResourcePackRepository(),
                    m -> {}, c.getResourcePackDirectory(), net.minecraft.network.chat.Component.translatable("resourcePack.title"))));
            ctx.waitTicks(10);
            copyOut(ctx.takeScreenshot("pvppack-resource-packs"));
            ctx.runOnClient(c -> c.setScreen(null));
            ctx.waitTicks(2);
        }

        switchTo(ctx, false);
        Object[] off = ctx.computeOnClient(c -> new Object[]{PvpPack.isOn(), c.options.resourcePacks.contains(PvpPack.PROFILE),
                firstPersonScale(c, "models/item/handheld.json")});
        check(!(boolean) off[0] && !(boolean) off[1] && "0.68".equals(off[2]), "Clicking again turns the pack off and swords are vanilla size again");
        check(!PvpPack.hidesFire(), "With the pack off, the fire overlay follows NoRender again");
        check(ctx.computeOnClient(c -> PvpPack.set(false)).contains("already off"), "Switching off twice is harmless");
    }

    /** Clicks the Performance row, as the player would, and waits for the resource reload. */
    private static void switchTo(ClientGameTestContext ctx, boolean wanted) {
        ctx.runOnClient(c -> {
            var row = EvadeClient.modules.get(Performance.class).pvpPack;
            if (PvpPack.isOn() != wanted) row.clickAction().run();
        });
        ctx.waitTicks(2);
        ctx.waitFor(c -> c.getOverlay() == null, 1200);
        ctx.waitTicks(5);
    }

    /** The first-person right-hand scale (x) of a model as the resource manager serves it now. */
    private static String firstPersonScale(Minecraft c, String path) {
        try (Reader r = c.getResourceManager().getResourceOrThrow(Identifier.withDefaultNamespace(path)).openAsReader()) {
            JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
            return o.getAsJsonObject("display").getAsJsonObject("firstperson_righthand").getAsJsonArray("scale").get(0).getAsString();
        } catch (Exception e) {
            return "error: " + e;
        }
    }

    private static String particleTexture(Minecraft c, String particle) {
        try (Reader r = c.getResourceManager().getResourceOrThrow(Identifier.withDefaultNamespace("particles/" + particle + ".json")).openAsReader()) {
            return JsonParser.parseReader(r).getAsJsonObject().getAsJsonArray("textures").get(0).getAsString();
        } catch (Exception e) {
            return "error: " + e;
        }
    }

    private static final String[][] HELD = {
            {"diamond_sword", "totem_of_undying"},
            {"netherite_axe", "shield"},
            {"ender_pearl", "golden_apple"},
            {"cobblestone", "splash_potion"},
            {"bow", "fishing_rod"},
            {"diamond_spear", "air"},
            {"mace", "air"},
    };

    /** First-person shots of each pair of held items (main hand, off hand). */
    private static void shots(ClientGameTestContext ctx, TestSingleplayerContext sp, String tag) {
        var server = sp.getServer();
        server.runCommand("tp @a 0 -60 0 0 10");
        for (String[] pair : HELD) {
            server.runCommand("item replace entity @a weapon.mainhand with " + pair[0]);
            server.runCommand("item replace entity @a weapon.offhand with " + pair[1]);
            ctx.waitTicks(40); // the held item dips until the attack cooldown recharges (a mace takes 1.2 s)
            Path shot = ctx.takeScreenshot("pvppack-" + tag + "-" + pair[0]);
            copyOut(shot);
        }
        server.runCommand("item replace entity @a weapon.mainhand with air");
        server.runCommand("item replace entity @a weapon.offhand with air");
    }

    private static void copyOut(Path shot) {
        String dir = System.getProperty("evade.pvppackshots");
        if (dir == null || shot == null) return;
        try {
            Path d = Path.of(dir);
            Files.createDirectories(d);
            Files.copy(shot, d.resolve(shot.getFileName()), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            EvadeClient.LOG.warn("[gametest] couldn't copy {}", shot, e);
        }
    }
}
