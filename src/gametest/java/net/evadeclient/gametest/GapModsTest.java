package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Module;
import net.evadeclient.module.hud.AfkTimerHud;
import net.evadeclient.module.hud.SmoothHotbar;
import net.evadeclient.module.visuals.BetterTooltips;
import net.evadeclient.module.visuals.DynamicLights;
import net.evadeclient.module.visuals.NoRender;
import net.evadeclient.module.visuals.PlayerAnimations;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.TooltipScroll;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/** The mods added in the "better than every other client" round. -Devade.suites=GapModsTest runs only this. */
final class GapModsTest {
    private GapModsTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    private static <T extends Module> T mod(Class<T> c) { return EvadeClient.modules.get(c); }

    private static void on(ClientGameTestContext ctx, Class<? extends Module> c, boolean on) { ctx.runOnClient(x -> mod(c).setEnabled(on)); }

    /** The ground in the middle of the picture: no toast, chat or HUD there. */
    private static double brightness(Path png) {
        try {
            BufferedImage img = ImageIO.read(png.toFile());
            double sum = 0;
            int n = 0;
            for (int y = img.getHeight() / 2; y < img.getHeight() * 7 / 10; y += 4) for (int x = img.getWidth() * 2 / 5; x < img.getWidth() * 3 / 5; x += 4, n++) {
                int p = img.getRGB(x, y);
                sum += ((p >> 16 & 255) * 2 + (p >> 8 & 255) * 5 + (p & 255)) / 8.0;
            }
            return sum / n;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** How much of the ground at your feet (above the hotbar) looks different in the two pictures, 0 to 1. */
    private static double changedAtFeet(Path a, Path b) {
        try {
            BufferedImage p = ImageIO.read(a.toFile()), q = ImageIO.read(b.toFile());
            int n = 0, changed = 0;
            for (int y = p.getHeight() * 3 / 4; y < p.getHeight() * 9 / 10; y += 4) for (int x = p.getWidth() * 35 / 100; x < p.getWidth() * 65 / 100; x += 4, n++) {
                int c = p.getRGB(x, y), d = q.getRGB(x, y);
                if (Math.abs((c >> 16 & 255) - (d >> 16 & 255)) + Math.abs((c >> 8 & 255) - (d >> 8 & 255)) + Math.abs((c & 255) - (d & 255)) > 60) changed++;
            }
            return changed / (double) n;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        ctx.runOnClient(c -> { c.setScreen(null); c.options.setCameraType(CameraType.FIRST_PERSON); });
        sp.getServer().runCommand("gamerule send_command_feedback false");
        sp.getServer().runCommand("gamerule show_advancement_messages false");
        String part = System.getProperty("evade.gap", ""); // -Devade.gap=body: only that part
        if (part.isEmpty() || part.equals("lights")) dynamicLights(ctx, sp);
        if (part.isEmpty() || part.equals("items")) { tooltips(ctx, sp); hotbar(ctx, sp); }
        if (part.isEmpty() || part.equals("afk")) { afk(ctx, sp); spawners(ctx, sp); }
        if (part.isEmpty() || part.equals("poses")) animations(ctx, sp);
        if (part.isEmpty() || part.equals("body")) body(ctx, sp);
        if (part.isEmpty() || part.equals("panorama")) panorama(ctx, sp);
        if (part.isEmpty() || part.equals("input")) inputDelay(ctx, sp);
        if (part.isEmpty() || part.equals("team")) teamHud(ctx, sp);
        if (part.isEmpty() || part.equals("text")) plainText(ctx);
        sp.getServer().runCommand("time set day");
        sp.getServer().runCommand("clear @a");
        sp.getServer().runCommand("gamemode creative @a");
        ctx.runOnClient(c -> c.options.setCameraType(CameraType.FIRST_PERSON));
    }

    // ------------------------------------------------------------------ text without the bidirectional reordering

    /** The game's own reordering, step by step, as FormattedBidiReorder does it (which Evade's shortcut hooks). */
    private static net.minecraft.util.FormattedCharSequence reordered(net.minecraft.network.chat.FormattedText text) {
        var source = net.minecraft.network.chat.SubStringSource.create(text, com.ibm.icu.lang.UCharacter::getMirror, s -> {
            try {
                return new com.ibm.icu.text.ArabicShaping(com.ibm.icu.text.ArabicShaping.LETTERS_SHAPE).shape(s);
            } catch (com.ibm.icu.text.ArabicShapingException e) {
                return s;
            }
        });
        var bidi = new com.ibm.icu.text.Bidi(source.getPlainText(), com.ibm.icu.text.Bidi.LEVEL_DEFAULT_LTR);
        bidi.setReorderingMode(com.ibm.icu.text.Bidi.REORDER_DEFAULT);
        java.util.List<net.minecraft.util.FormattedCharSequence> out = new java.util.ArrayList<>();
        for (int i = 0; i < bidi.countRuns(); i++) {
            var run = bidi.getVisualRun(i);
            out.addAll(source.substring(run.getStart(), run.getLength(), run.isOddRun()));
        }
        return net.minecraft.util.FormattedCharSequence.composite(out);
    }
    /** Every character a sequence draws, with its style. */
    private static String drawn(net.minecraft.util.FormattedCharSequence seq) {
        StringBuilder b = new StringBuilder();
        seq.accept((index, style, c) -> {
            b.append(Integer.toHexString(c)).append(style.getColor() == null ? "" : "#" + style.getColor()).append(style.isBold() ? "b" : "").append(style.isUnderlined() ? "u" : "").append(' ');
            return true;
        });
        return b.toString();
    }

    private static void plainText(ClientGameTestContext ctx) {
        String[] pieces = {"a", "Z", "7", " ", "-", "(", ")", "<", "[", "]", "{", "»", "«", "≤", "é", "e\u0301", "ñ", "ß", "Ж", "я", "Ω", "ğ", "漢", "字", "カ", "한", "ไ", "นี่", "अ", "क्षि",
                "\ud83d\ude00", "\ud83d\udc68\u200d\ud83d\udc69", "\u2694", "\u2764\ufe0f", "★", "█", "\u200b", "\u200e", "\u200f", "\u202a", "\u202c", "\u2067", "\n", "\t", "%", "$", "+", ",", ".", ":", "/", "#",
                "§a", "§l", "§r", "§n", "§x", "§", "\ud83d", "\ufffd", "\ue000", "\ufb01", "א", "ש", "م", "ر", "١", "ﷺ", "\u061c", "\u07c1", "\ud83a\udd00", "\ud802\udc00"};
        java.util.Random r = new java.util.Random(11);
        int[] counts = new int[2];
        String wrong = ctx.computeOnClient(c -> {
            for (int n = 0; n < 40_000; n++) {
                boolean rtl = n % 4 == 0; // three in four stay clear of the right-to-left pieces, as nearly all text does
                net.minecraft.network.chat.MutableComponent text = Component.empty();
                for (int part = 1 + r.nextInt(3); part > 0; part--) {
                    StringBuilder b = new StringBuilder();
                    for (int k = r.nextInt(8); k > 0; k--) b.append(pieces[r.nextInt(rtl ? pieces.length : 61)]);
                    int col = r.nextInt(4);
                    text.append(Component.literal(b.toString()).withStyle(st -> col == 0 ? st : st.withColor(col * 0x334455).withBold(col == 2)));
                }
                var quick = net.evadeclient.util.Fast.plainOrder(text);
                if (quick == null) { counts[1]++; continue; }
                counts[0]++;
                if (!drawn(quick).equals(drawn(reordered(text)))) return text.getString().codePoints().mapToObj(Integer::toHexString).collect(java.util.stream.Collectors.joining(" ")) + "  ->  " + drawn(quick) + "  not  " + drawn(reordered(text));
            }
            return null;
        });
        check(wrong == null, "Text: the shortcut past the right-to-left reordering draws exactly what the game would (" + (wrong == null ? counts[0] + " texts, " + counts[1] + " left to the game" : wrong) + ")");
        check(counts[0] > 5_000 && counts[1] > 5_000, "Text: both plain and right-to-left texts were tried");
    }

    // ------------------------------------------------------------------ dynamic lights

    private static void dynamicLights(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var s = sp.getServer();
        s.runCommand("kill @e[type=!player]");
        s.runCommand("gamemode creative @a");
        s.runCommand("clear @a");
        // Go there first: an earlier test may have ended far away, and nothing can be built where the world isn't loaded.
        s.runCommand("tp @a 46.5 -60 46.5 0 20");
        ctx.waitFor(c -> c.player.distanceToSqr(46.5, -60, 46.5) < 4, 200);
        sp.getClientWorld().waitForChunksRender();
        // Two dark rooms with a wall between them.
        s.runCommand("fill 40 -60 40 62 -52 56 minecraft:stone");
        s.runCommand("fill 41 -60 41 51 -54 55 minecraft:air");
        s.runCommand("fill 53 -60 41 61 -54 55 minecraft:air");
        s.runCommand("setblock 46 -60 53 minecraft:chest");
        s.runCommand("tp @a 46.5 -60 46.5 0 20");
        ctx.waitFor(c -> c.player.distanceToSqr(46.5, -60, 46.5) < 1, 100);
        sp.getClientWorld().waitForChunksRender();
        on(ctx, DynamicLights.class, true);
        ctx.waitTicks(20);
        double dark = brightness(ctx.takeScreenshot("dynamic-lights-dark"));
        s.runCommand("item replace entity @a weapon.mainhand with torch");
        ctx.waitTicks(20);
        sp.getClientWorld().waitForChunksRender();
        double lit = brightness(ctx.takeScreenshot("dynamic-lights-torch"));
        check(lit > dark + 8, String.format(Locale.ROOT, "Dynamic Lights: a torch in your hand lights a dark room (brightness %.1f, %.1f without)", lit, dark));
        ctx.runOnClient(c -> { c.options.ambientOcclusion().set(false); redrawWorld(c); });
        ctx.waitTicks(20);
        sp.getClientWorld().waitForChunksRender();
        double flat = brightness(ctx.takeScreenshot("dynamic-lights-no-smooth-lighting"));
        check(flat > dark + 8, String.format(Locale.ROOT, "Dynamic Lights: the same without smooth lighting (brightness %.1f)", flat));
        ctx.runOnClient(c -> { c.options.ambientOcclusion().set(true); redrawWorld(c); });
        ctx.waitTicks(20);
        sp.getClientWorld().waitForChunksRender();
        int[] l = ctx.computeOnClient(c -> new int[]{
                DynamicLights.at(new BlockPos(46, -60, 48)), DynamicLights.at(new BlockPos(51, -59, 46)), DynamicLights.at(new BlockPos(53, -59, 46)),
                c.level.getBrightness(LightLayer.BLOCK, new BlockPos(46, -60, 48))});
        check(l[0] >= 7 && l[1] >= 3 && l[2] == 0, "Dynamic Lights: the light reaches the wall and not the room behind it (" + l[0] + ", " + l[1] + ", " + l[2] + ")");
        check(l[3] == 0, "Dynamic Lights: the world's real light stays as it was (" + l[3] + ")");
        ctx.runOnClient(c -> mod(DynamicLights.class).countsForTest());
        ctx.waitTicks(40);
        int[] still = ctx.computeOnClient(c -> mod(DynamicLights.class).countsForTest());
        check(still[0] == 1 && still[1] == 0, "Dynamic Lights: standing still redraws nothing (" + still[1] + " chunk sections in 2 seconds)");
        s.runCommand("tp @a 48.5 -60 46.5 0 20");
        ctx.waitTicks(20);
        int[] moved = ctx.computeOnClient(c -> mod(DynamicLights.class).countsForTest());
        check(moved[1] > 0 && moved[1] <= 30, "Dynamic Lights: a step redraws only the few sections around it (" + moved[1] + ")");

        s.runCommand("item replace entity @a weapon.mainhand with stone");
        ctx.waitTicks(20);
        sp.getClientWorld().waitForChunksRender();
        double after = brightness(ctx.takeScreenshot("dynamic-lights-put-away"));
        check(ctx.computeOnClient(c -> DynamicLights.at(new BlockPos(48, -60, 48))) == 0 && Math.abs(after - dark) < 4,
                String.format(Locale.ROOT, "Dynamic Lights: putting the torch away brings the dark back (brightness %.1f, %.1f before)", after, dark));

        s.runCommand("summon item 46.5 -60 50.5 {Item:{id:\"minecraft:glowstone\",count:1},PickupDelay:32767,Age:-32768}");
        s.runCommand("summon pig 42.5 -60 51.5 {NoAI:1b,Silent:1b,Invulnerable:1b,HasVisualFire:1b,Rotation:[120f,0f]}");
        ctx.waitTicks(30);
        sp.getClientWorld().waitForChunksRender();
        ctx.takeScreenshot("dynamic-lights-dropped");
        check(ctx.computeOnClient(c -> DynamicLights.at(new BlockPos(46, -60, 50))) >= 13, "Dynamic Lights: glowstone on the ground glows");

        // Outside at noon nothing you could see changes, so nothing is worked out.
        s.runCommand("kill @e[type=!player]");
        s.runCommand("item replace entity @a weapon.mainhand with torch");
        s.runCommand("time set noon");
        s.runCommand("tp @a 30.5 -60 30.5 0 20");
        ctx.waitTicks(40);
        int day = ctx.computeOnClient(c -> mod(DynamicLights.class).countsForTest()[0]);
        s.runCommand("time set midnight");
        ctx.waitTicks(40);
        sp.getClientWorld().waitForChunksRender();
        int night = ctx.computeOnClient(c -> mod(DynamicLights.class).countsForTest()[0]);
        ctx.takeScreenshot("dynamic-lights-night");
        check(day == 0 && night == 1, "Dynamic Lights: rests in daylight and works at night (" + day + ", " + night + ")");
        on(ctx, DynamicLights.class, false);
        ctx.waitTicks(5);
        check(ctx.computeOnClient(c -> DynamicLights.at(c.player.blockPosition())) == 0, "Dynamic Lights: off, everything is as the game draws it");
        s.runCommand("time set noon");
    }

    // ------------------------------------------------------------------ tooltips

    private static List<String> lines(Minecraft c, ItemStack stack) {
        return stack.getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(c.level), c.player, net.minecraft.world.item.TooltipFlag.NORMAL)
                .stream().map(Component::getString).toList();
    }

    private static void tooltips(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var s = sp.getServer();
        s.runCommand("clear @a");
        s.runCommand("gamemode survival @a"); // the creative inventory has no hotbar row where a survival one does
        s.runCommand("item replace entity @a hotbar.0 with enchanted_book[stored_enchantments={mending:1,\"swift_sneak\":3}]");
        s.runCommand("item replace entity @a hotbar.1 with diamond_sword[enchantments={sharpness:5,looting:3},damage=300]");
        StringBuilder lore = new StringBuilder();
        for (int i = 1; i <= 60; i++) lore.append(i > 1 ? "," : "").append("\"Line ").append(i).append("\"");
        s.runCommand("item replace entity @a hotbar.2 with paper[lore=[" + lore + "]]");
        ctx.waitFor(c -> !c.player.getInventory().getItem(2).isEmpty(), 60);
        on(ctx, BetterTooltips.class, true);
        List<String> book = ctx.computeOnClient(c -> lines(c, c.player.getInventory().getItem(0)));
        int at = book.indexOf("Mending");
        check(at > 0 && book.get(at + 1).startsWith(" Experience you pick up"), "Better Tooltips: an enchanted book says what Mending does, under its name " + book);
        List<String> sword = ctx.computeOnClient(c -> lines(c, c.player.getInventory().getItem(1)));
        check(sword.stream().noneMatch(x -> x.contains("More damage with every hit")), "Better Tooltips: a sword keeps its short tooltip " + sword);
        String missing = ctx.computeOnClient(c -> {
            StringBuilder b = new StringBuilder();
            c.level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).listElements()
                    .filter(e -> net.evadeclient.module.visuals.tooltip.EnchantmentInfo.of(e) == null).forEach(e -> b.append(e.key()).append(' '));
            return b.toString();
        });
        check(missing.isEmpty(), "Better Tooltips: every enchantment of the game is explained " + missing);

        ctx.runOnClient(c -> c.setScreen(new InventoryScreen(c.player)));
        ctx.waitTicks(3);
        hover(ctx, 2);
        ctx.waitTicks(5);
        ctx.takeScreenshot("tooltip-long-top");
        int[] top = ctx.computeOnClient(c -> TooltipScroll.forTest());
        ctx.getInput().scroll(-3);
        ctx.waitTicks(3);
        int[] down = ctx.computeOnClient(c -> TooltipScroll.forTest());
        check(top[0] == 0 && top[1] > 50 && down[0] == 60, "Better Tooltips: a tooltip taller than the screen starts at the top and scrolls (" + top[0] + " of " + top[1] + ", then " + down[0] + ")");
        ctx.getInput().scroll(-500);
        ctx.waitTicks(3);
        ctx.takeScreenshot("tooltip-long-end");
        hover(ctx, 0);
        ctx.waitTicks(5);
        ctx.takeScreenshot("tooltip-enchantments");
        ctx.runOnClient(c -> c.setScreen(null));
    }

    /** Puts the mouse on a hotbar slot of the open inventory. */
    private static void hover(ClientGameTestContext ctx, int slot) {
        double[] at = ctx.computeOnClient(c -> {
            int left = (c.screen.width - 176) / 2, top = (c.screen.height - 166) / 2;
            double scale = c.getWindow().getGuiScale();
            return new double[]{(left + 16 + slot * 18) * scale, (top + 150) * scale};
        });
        ctx.getInput().setCursorPos(at[0], at[1]);
    }

    // ------------------------------------------------------------------ hotbar

    private static void hotbar(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        on(ctx, SmoothHotbar.class, true);
        ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(4));
        ctx.waitTicks(10);
        float[] off = ctx.computeOnClient(c -> {
            float rest = SmoothHotbar.offset(4), start = SmoothHotbar.offset(1), ends;
            c.player.getInventory().setSelectedSlot(1);
            try { Thread.sleep(300); } catch (InterruptedException e) { throw new IllegalStateException(e); }
            float done = SmoothHotbar.offset(1);
            SmoothHotbar.offset(8);
            try { Thread.sleep(300); } catch (InterruptedException e) { throw new IllegalStateException(e); }
            SmoothHotbar.offset(8);
            ends = SmoothHotbar.offset(0);
            SmoothHotbar.offset(1);
            return new float[]{rest, start, done, ends};
        });
        check(off[0] == 0 && off[1] > 2.5f && off[1] <= 3 && off[2] == 0 && off[3] == 0,
                "Smooth Hotbar: the box starts where it was, arrives, and jumps from 9 to 1 (" + off[0] + ", " + off[1] + ", " + off[2] + ", " + off[3] + ")");
        List<String> d = ctx.computeOnClient(c -> mod(SmoothHotbar.class).detailsOf(c.player.getInventory().getItem(1)));
        check(d.size() == 2 && d.get(0).contains("Sharpness V") && d.get(0).contains("Looting III") && d.get(1).equals("81%"), "Smooth Hotbar: the name says enchantments and wear " + d);
        ctx.waitTicks(4);
        ctx.takeScreenshot("smooth-hotbar");
        on(ctx, SmoothHotbar.class, false);
    }

    // ------------------------------------------------------------------ away from the keyboard

    private static void idle(ClientGameTestContext ctx, long ms) {
        ctx.runOnClient(c -> {
            var lim = c.getFramerateLimitTracker();
            if (ms == 0) { lim.onInputReceived(); return; }
            try { lim.getClass().getMethod("evade$pretendIdle", long.class).invoke(lim, ms); }
            catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        });
    }

    private static void afk(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var s = sp.getServer();
        s.runCommand("gamemode survival @a");
        s.runCommand("effect give @a instant_health 1 5");
        ctx.runOnClient(c -> { c.setScreen(null); Notifications.clear(); mod(AfkTimerHud.class).setEnabled(true); });
        idle(ctx, 0);
        ctx.waitTicks(3);
        check(!ctx.computeOnClient(c -> mod(AfkTimerHud.class).away()), "AFK Timer: not away while you play");
        idle(ctx, 125_000);
        ctx.waitTicks(3);
        check(ctx.computeOnClient(c -> mod(AfkTimerHud.class).away()), "AFK Timer: away after a minute without input");
        s.runCommand("damage @p 4");
        ctx.waitTicks(15);
        ctx.takeScreenshot("afk-timer");
        s.runCommand("damage @p 3");
        ctx.waitTicks(10);
        idle(ctx, 0);
        ctx.waitTicks(3);
        String toast = ctx.computeOnClient(c -> String.join(" / ", Notifications.snapshot()));
        check(toast.contains("Welcome back") && toast.contains("Away for 2:0") && toast.contains("Hit 2 times"), "AFK Timer: coming back says what happened (" + toast + ")");
        ctx.waitTicks(10);
        ctx.takeScreenshot("afk-welcome-back");
        ctx.runOnClient(c -> { mod(AfkTimerHud.class).setEnabled(false); Notifications.clear(); });
        check(AfkTimerHud.clock(3_845_000).equals("1:04:05") && AfkTimerHud.clock(245_000).equals("4:05"), "AFK Timer: hours, minutes and seconds read right");
        s.runCommand("gamemode creative @a");
    }

    // ------------------------------------------------------------------ spawners

    private static void spawners(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var s = sp.getServer();
        s.runCommand("clear @a");
        s.runCommand("setblock 30 -59 34 minecraft:spawner{SpawnData:{entity:{id:\"minecraft:zombie\"}},RequiredPlayerRange:0s}");
        s.runCommand("tp @a 30.5 -60 31.5 0 10");
        ctx.waitTicks(20);
        //#if MC1218
        //$$ java.util.function.BooleanSupplier drawn = () -> ctx.computeOnClient(c -> {
        //$$     boolean[] any = {false};
        //$$     try (var memory = new com.mojang.blaze3d.vertex.ByteBufferBuilder(65536)) {
        //$$         var own = net.minecraft.client.renderer.MultiBufferSource.immediate(memory);
        //$$         c.getBlockEntityRenderDispatcher().render(c.level.getBlockEntity(new BlockPos(30, -59, 34)), 0f, new com.mojang.blaze3d.vertex.PoseStack(), type -> { any[0] = true; return own.getBuffer(type); });
        //$$         own.endBatch();
        //$$     }
        //$$     return any[0];
        //$$ });
        //#else
        java.util.function.BooleanSupplier drawn = () -> ctx.computeOnClient(c -> c.getBlockEntityRenderDispatcher().tryExtractRenderState(c.level.getBlockEntity(new BlockPos(30, -59, 34)), 0f, null) != null);
        //#endif
        on(ctx, NoRender.class, true);
        boolean before = drawn.getAsBoolean();
        ctx.takeScreenshot("spawner-mob");
        ctx.runOnClient(c -> mod(NoRender.class).spawnerMobs.set(true));
        boolean after = drawn.getAsBoolean();
        ctx.waitTicks(3);
        ctx.takeScreenshot("spawner-mob-hidden");
        ctx.runOnClient(c -> { mod(NoRender.class).spawnerMobs.reset(); mod(NoRender.class).setEnabled(false); });
        check(before && !after, "No Render: Spawner Mobs hides the mob inside a spawner, off by default");
        s.runCommand("setblock 30 -59 34 minecraft:air");
    }

    // ------------------------------------------------------------------ player animations

    private static void animations(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var s = sp.getServer();
        s.runCommand("gamemode survival @a");
        s.runCommand("tp @a 30.5 -60 31.5 0 0");
        s.runCommand("item replace entity @a armor.chest with iron_chestplate");
        on(ctx, PlayerAnimations.class, true);
        ctx.runOnClient(c -> { c.player.getInventory().setSelectedSlot(0); c.options.setCameraType(CameraType.THIRD_PERSON_FRONT); });
        ctx.waitTicks(5);
        s.runCommand("item replace entity @a weapon.mainhand with filled_map");
        ctx.waitTicks(15);
        ctx.takeScreenshot("player-map");
        s.runCommand("item replace entity @a weapon.mainhand with golden_apple 8");
        ctx.waitTicks(10);
        ctx.getInput().holdKey(o -> o.keyUse);
        ctx.waitTicks(14);
        check(ctx.computeOnClient(c -> c.player.isUsingItem()), "Player Animations: the test player is eating");
        ctx.takeScreenshot("player-eating");
        ctx.getInput().releaseKey(o -> o.keyUse);
        s.runCommand("clear @a");
        s.runCommand("fill 29 -60 35 33 -50 35 minecraft:stone");
        s.runCommand("fill 31 -60 34 31 -50 34 minecraft:ladder[facing=north]");
        s.runCommand("tp @a 31.5 -57 34.3 0 0");
        ctx.waitTicks(2);
        ctx.getInput().holdKey(o -> o.keyJump);
        ctx.runOnClient(c -> c.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        ctx.waitTicks(8);
        check(ctx.computeOnClient(c -> c.player.onClimbable()), "Player Animations: the test player is on a ladder");
        ctx.takeScreenshot("player-climbing");
        ctx.getInput().releaseKey(o -> o.keyJump);
        s.runCommand("fill 29 -60 34 33 -50 35 minecraft:air");
        s.runCommand("tp @a 30.5 -60 31.5 0 0");
        s.runCommand("summon oak_boat 30.5 -60 31.5");
        ctx.waitTicks(5);
        s.runCommand("ride @p mount @e[type=oak_boat,limit=1]");
        ctx.waitTicks(5);
        ctx.runOnClient(c -> c.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
        ctx.getInput().holdKey(o -> o.keyUp);
        ctx.waitTicks(12);
        ctx.takeScreenshot("player-rowing");
        ctx.getInput().releaseKey(o -> o.keyUp);
        s.runCommand("ride @p dismount");
        s.runCommand("kill @e[type=!player]");
        check(ctx.computeOnClient(c -> net.evadeclient.util.Guard.CAUGHT.stream().noneMatch(x -> x.contains("Player Animations"))), "Player Animations: no movement fails");
        on(ctx, PlayerAnimations.class, false);
    }

    /** Builds every loaded piece of the world again. */
    private static void redrawWorld(net.minecraft.client.Minecraft c) {
        //#if MC26
        //$$ c.levelRenderer.invalidateCompiledGeometry(c.level, c.options, c.gameRenderer.mainCamera(), c.getBlockColors());
        //#else
        c.levelRenderer.allChanged();
        //#endif
    }

    // ------------------------------------------------------------------ first-person body

    /** Team HUD, energy meters and the build check, as a server sends them. */
    private static void teamHud(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var s = sp.getServer();
        s.runCommand("tp @a 30.5 -60 31.5 0 10");
        ctx.getInput().resizeWindow(1920, 1080);
        ctx.waitTicks(20);
        ctx.runOnClient(c -> { c.gui.getChat().clearMessages(false); Notifications.clear(); });
        var hud = ctx.computeOnClient(c -> { c.options.setCameraType(CameraType.FIRST_PERSON); return mod(net.evadeclient.module.hud.TeamHud.class); });
        check(ctx.computeOnClient(c -> { net.evadeclient.api.ServerApi.clear(); hud.setEnabled(true); return hud.shown().isEmpty(); }), "Team HUD: empty until a server shares your team");
        String team = """
                {"type":"team.status","color":"#3BE37A","members":[
                {"id":"069a79f4-44e9-4726-a5be-fca90e38aaf5","name":"Notch","health":18.5,"max":20,"absorption":4,"ping":31,"note":"Bard","x":30.5,"y":-60,"z":151.5,"dimension":"overworld"},
                {"id":"853c80ef-3c37-49fd-aa49-938b674adae6","name":"jeb_","health":4.2,"max":20,"ping":88,"x":-9.5,"y":-60,"z":31.5,"dimension":"overworld"},
                {"id":"61699b2e-d327-4a01-9f1e-0ea8c3f06bc6","name":"Dinnerbone","health":9,"max":20,"ping":12,"x":10,"y":70,"z":10,"dimension":"nether"},
                {"id":"e6b5c088-0680-44df-9e1b-9bf11792291b","name":"Grumm","health":0,"max":20,"ping":45,"note":"Dead"},
                {"id":"not-a-player","name":"X","health":1}]}""";
        long[] sent = new long[1];
        String order = ctx.computeOnClient(c -> {
            sent[0] = System.currentTimeMillis();
            check(net.evadeclient.api.ServerApi.handle(team) == 1, "Team HUD: the message is taken");
            net.evadeclient.api.ServerApi.handle("""
                    [{"type":"meter.set","id":"energy","label":"Bard Energy","value":40,"max":100,"perSecond":10,"color":"gold","marks":[45,30,30,100,-5,"x"]},
                     {"type":"timer.set","id":"koth","label":"KOTH Ruins","seconds":245,"color":"#5B8CFF"}]""");
            return String.join(" ", hud.shown().stream().map(net.evadeclient.api.ApiTeamStatus.Mate::name).toList());
        });
        check(ctx.computeOnClient(c -> net.evadeclient.api.ApiWidgets.meters().get(0).marks()).equals(java.util.List.of(30.0, 45.0)), "Meter: ability marks in order, without doubles or ones outside the bar");
        check(order.equals("jeb_ Dinnerbone Notch Grumm"), "Team HUD: the lowest health first, the dead last, no made-up players (" + order + ")");
        check(ctx.computeOnClient(c -> String.join(" ", hud.shown().stream().map(m -> net.evadeclient.module.hud.TeamHud.hp(m, true) + "=" + net.evadeclient.module.hud.TeamHud.hp(m, false)).toList()))
                .equals("2.5=5 4.5=9 11.5=23 0=0"), "Team HUD: health in hearts, golden ones added, or out of 20");
        var compass = ctx.computeOnClient(c -> mod(net.evadeclient.module.hud.CompassHud.class));
        ctx.runOnClient(c -> compass.setEnabled(true));
        ctx.waitTicks(20);
        ctx.takeScreenshot("team-hud");
        int ahead = ctx.computeOnClient(c -> compass.teamOnStrip());
        check(ahead == 1, "Compass: the one team mate in front has their face on it, not the dead or the ones in another dimension (" + ahead + ")");
        check(ctx.computeOnClient(c -> {
            var bar = mod(net.evadeclient.module.hud.EnergyBarHud.class);
            var card = mod(net.evadeclient.module.hud.TargetHud.class);
            int sh = net.evadeclient.hud.HudDraw.screenHeight(), y = bar.resolveY(sh);
            return bar.isShowing() && !bar.drewNothing() && y + bar.scaledHeight() <= sh - 73 && card.resolveY(sh) + card.scaledHeight() <= y;
        }), "Energy Bar: above the hearts, with the Target HUD above it");
        double energy = ctx.computeOnClient(c -> net.evadeclient.api.ApiWidgets.meters().get(0).now(System.currentTimeMillis())), secs = (System.currentTimeMillis() - sent[0]) / 1000.0;
        check(energy > 40 && Math.abs(energy - Math.min(100, 40 + 10 * secs)) < 5, String.format(Locale.ROOT, "Meter: energy fills by itself (%.0f of 100 %.1f seconds after 40)", energy, secs));
        ctx.runOnClient(c -> { hud.showPing.set(true); hud.scale.set(2.0); });
        s.runCommand("tp @a 30.5 -60 31.5 90 10");
        ctx.waitTicks(10);
        ctx.runOnClient(c -> net.evadeclient.api.ServerApi.handle(team));
        ctx.waitTicks(5);
        ctx.takeScreenshot("team-hud-ping-big");
        ctx.runOnClient(c -> hud.compact.set(true));
        ctx.waitTicks(5);
        ctx.takeScreenshot("team-hud-compact");
        ctx.runOnClient(c -> { hud.compact.set(false); hud.showPing.set(false); hud.scale.set(1.0); mod(net.evadeclient.module.hud.MinimapHud.class).setEnabled(true); });
        ctx.waitTicks(20);
        ctx.takeScreenshot("team-minimap");
        ctx.runOnClient(c -> { mod(net.evadeclient.module.hud.MinimapHud.class).setEnabled(false); net.evadeclient.gui.WorldMapScreen.open(null); });
        ctx.waitTicks(10);
        ctx.runOnClient(c -> net.evadeclient.api.ServerApi.handle(team));
        ctx.takeScreenshot("team-world-map");
        ctx.runOnClient(c -> c.setScreen(null));
        // A server that stops sending: gone after 10 seconds.
        ctx.waitTicks(210);
        check(ctx.computeOnClient(c -> { int n = compass.teamOnStrip(); compass.setEnabled(false); return n == 0; }), "Compass: the faces go with the Team HUD");
        check(ctx.computeOnClient(c -> hud.shown().isEmpty()), "Team HUD: gone when the server stops sending it");
        ctx.runOnClient(c -> net.evadeclient.api.ServerApi.clear());
        check(ctx.computeOnClient(c -> net.evadeclient.api.ApiWidgets.meters().isEmpty()), "Meter: gone after leaving");
        // The build check: the same answer as the server plugin's own test, and an answer to a real question.
        ctx.runOnClient(c -> {
            try {
                byte[] jar = new byte[32];
                java.util.Arrays.fill(jar, (byte) 0x11);
                String mac = net.evadeclient.guard.BuildProof.answer(jar, "ab".repeat(32), java.util.UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5"), "3.10.0", true);
                check(mac.equals("9b248726a5cbd1b4339c3b9576bece868bf0d830a69007416cfbc59e43a0c35a"), "Build check: the client and the server plugin work out the same answer");
            } catch (Exception e) { throw new AssertionError(e); }
        });
        java.util.concurrent.atomic.AtomicReference<String> got = new java.util.concurrent.atomic.AtomicReference<>();
        check(ctx.computeOnClient(c -> {
            var o = new com.google.gson.JsonObject();
            o.addProperty("nonce", "XYZ");
            boolean bad = net.evadeclient.guard.BuildProof.handle(o, r -> {});
            o.addProperty("nonce", "0f".repeat(32));
            return !bad && net.evadeclient.guard.BuildProof.handle(o, r -> got.set(r.toString()));
        }), "Build check: only a proper question is taken");
        ctx.waitFor(c -> got.get() != null, 100);
        check(got.get().contains("\"type\":\"proof\"") && got.get().contains("0f0f"), "Build check: answered (" + got.get() + ")");
    }

    /** Clicks at 40 random moments between ticks: how long until the arm moves, by the game's swing and on screen. */
    private static double[] clicks(ClientGameTestContext ctx, java.util.function.Function<net.minecraft.client.Options, net.minecraft.client.KeyMapping> key, int n) {
        var rnd = new java.util.Random(7);
        double[] sum = new double[4];
        for (int i = 0; i < n; i++) {
            long[] at = new long[1];
            long wait = rnd.nextInt(50_000_000);
            ctx.runOnClient(c -> {
                net.evadeclient.util.InputDelay.gameMoved = net.evadeclient.util.InputDelay.drawnMoved = 0;
                Thread t = new Thread(() -> {
                    java.util.concurrent.locks.LockSupport.parkNanos(wait);
                    c.execute(() -> {
                        at[0] = System.nanoTime();
                        net.minecraft.client.KeyMapping.click(net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.getBoundKeyOf(key.apply(c.options)));
                    });
                });
                t.setDaemon(true);
                t.start();
            });
            ctx.waitTicks(16);
            double game = (net.evadeclient.util.InputDelay.gameMoved - at[0]) / 1e6, drawn = (net.evadeclient.util.InputDelay.drawnMoved - at[0]) / 1e6;
            if (at[0] == 0 || game < 0 || drawn < 0) { sum[3]++; continue; }
            sum[0] += game;
            sum[1] += drawn;
            sum[2] = Math.max(sum[2], drawn);
        }
        sum[0] /= n - sum[3];
        sum[1] /= n - sum[3];
        return sum;
    }

    private static void inputDelay(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var s = sp.getServer();
        s.runCommand("tp @a 30.5 -60 31.5 0 -40");
        s.runCommand("clear @a");
        s.runCommand("item replace entity @a weapon.mainhand with diamond_sword");
        ctx.runOnClient(c -> {
            c.options.setCameraType(CameraType.FIRST_PERSON);
            var p = EvadeClient.modules.get(net.evadeclient.module.mods.Performance.class);
            p.setEnabled(true);
            p.instantSwing.set(true);
        });
        ctx.waitTicks(20);
        double[] a = clicks(ctx, o -> o.keyAttack, 40);
        EvadeClient.LOG.info(String.format(Locale.ROOT, "[gametest] INPUT click to arm moving: game %.1f ms, Instant Swing %.1f ms (worst %.1f), missed %.0f", a[0], a[1], a[2], a[3]));
        check(a[3] == 0 && a[1] < a[0] / 2, String.format(Locale.ROOT, "Instant Swing: the arm moves %.1f ms after a click, not %.1f", a[1], a[0]));
        s.runCommand("item replace entity @a weapon.mainhand with snowball 16");
        ctx.waitTicks(20);
        double[] t = clicks(ctx, o -> o.keyUse, 12);
        check(t[3] == 0 && t[1] < t[0] / 2, String.format(Locale.ROOT, "Instant Swing: throwing moves it %.1f ms after the click, not %.1f", t[1], t[0]));
        // Something that doesn't swing when used: left alone.
        s.runCommand("item replace entity @a weapon.mainhand with bread");
        ctx.waitTicks(20);
        int before = net.evadeclient.util.InputDelay.shown;
        ctx.runOnClient(c -> net.minecraft.client.KeyMapping.click(net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.getBoundKeyOf(c.options.keyUse)));
        ctx.waitTicks(5);
        check(net.evadeclient.util.InputDelay.shown == before, "Instant Swing: eating and blocking don't swing");
        // The swing on screen ends at rest and gives the arm back to the game.
        check(ctx.computeOnClient(c -> net.evadeclient.util.InputDelay.swing(0f)) == 0f, "Instant Swing: the arm comes back to rest");
        //#if MC26
        //#else
        // Smooth Pacing: input is read after the wait. (Before, it was as old as the wait was long.)
        double[] ages = new double[2];
        ctx.runOnClient(c -> {
            var p = EvadeClient.modules.get(net.evadeclient.module.mods.Performance.class);
            c.options.enableVsync().set(false);
            p.smoothPacing.set(true);
            try {
                var f = com.mojang.blaze3d.systems.RenderSystem.class.getDeclaredField("pollEventsWaitStart");
                f.setAccessible(true);
                var polled = (java.util.concurrent.atomic.AtomicLong) f.get(null);
                for (int i = 0; i < 30; i++) {
                    com.mojang.blaze3d.systems.RenderSystem.limitDisplayFPS(60);
                    ages[0] += net.evadeclient.util.FramePacer.lastWait / 30e6;
                    ages[1] += (net.minecraft.util.Util.getMillis() - polled.get()) / 30.0;
                }
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            p.smoothPacing.set(false);
        });
        check(ages[0] > 8 && ages[1] < 2, String.format(Locale.ROOT, "Smooth Pacing: at 60 FPS the mouse is read %.1f ms before the frame starts, not %.1f", ages[1], ages[0]));
        // Low Latency: works with the graphics driver and frames keep coming.
        int f0 = fps(ctx);
        ctx.runOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.mods.Performance.class).lowLatency.set(true));
        int f1 = fps(ctx);
        ctx.runOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.mods.Performance.class).lowLatency.set(false));
        check(f1 > f0 / 2, "Low Latency: frames keep coming (" + f0 + " FPS without, " + f1 + " with, software renderer)");
        //#endif
    }

    private static int fps(ClientGameTestContext ctx) {
        ctx.waitTicks(60);
        return ctx.computeOnClient(Minecraft::getFps);
    }

    private static void body(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var s = sp.getServer();
        s.runCommand("clear @a");
        s.runCommand("tp @a 30.5 -60 31.5 0 75");
        ctx.runOnClient(c -> { c.options.setCameraType(CameraType.FIRST_PERSON); });
        ctx.waitFor(c -> c.player.getXRot() > 70, 60);
        ctx.waitTicks(10);
        Path grass = ctx.takeScreenshot("body-off");
        on(ctx, net.evadeclient.module.visuals.FirstPersonBody.class, true);
        ctx.waitTicks(5);
        double body = changedAtFeet(grass, ctx.takeScreenshot("body-skin"));
        check(body > 0.3, String.format(Locale.ROOT, "First-Person Body: looking down shows you (%.0f%% of the ground at your feet)", body * 100));
        for (String p : new String[]{"head helmet", "chest chestplate", "legs leggings", "feet boots"})
            s.runCommand("item replace entity @a armor." + p.split(" ")[0] + " with diamond_" + p.split(" ")[1]);
        s.runCommand("item replace entity @a weapon.mainhand with diamond_sword");
        ctx.waitTicks(10);
        ctx.takeScreenshot("body-armour");
        ctx.getInput().holdKey(o -> o.keyShift);
        ctx.waitTicks(10);
        ctx.takeScreenshot("body-sneaking");
        ctx.getInput().releaseKey(o -> o.keyShift);
        s.runCommand("tp @a 30.5 -60 31.5 0 0");
        ctx.waitTicks(10);
        ctx.takeScreenshot("body-ahead");
        ctx.runOnClient(c -> c.setScreen(new InventoryScreen(c.player)));
        ctx.waitTicks(5);
        ctx.takeScreenshot("body-inventory");
        ctx.runOnClient(c -> { c.setScreen(null); c.options.setCameraType(CameraType.THIRD_PERSON_FRONT); });
        ctx.waitTicks(5);
        ctx.takeScreenshot("body-third-person");
        ctx.runOnClient(c -> c.options.setCameraType(CameraType.FIRST_PERSON));
        s.runCommand("summon horse 30.5 -60 31.5 {Tame:1b,NoAI:1b,Silent:1b,equipment:{saddle:{id:\"minecraft:saddle\",count:1}}}");
        ctx.waitTicks(5);
        s.runCommand("ride @p mount @e[type=horse,limit=1]");
        s.runCommand("rotate @p 0 55");
        ctx.waitTicks(10);
        ctx.takeScreenshot("body-horse");
        s.runCommand("ride @p dismount");
        s.runCommand("kill @e[type=!player]");
        on(ctx, net.evadeclient.module.visuals.FirstPersonBody.class, false);
        check(ctx.computeOnClient(c -> net.evadeclient.util.Guard.CAUGHT.stream().noneMatch(x -> x.contains("First-Person Body"))), "First-Person Body: standing, sneaking, riding and the inventory work");
    }

    // ------------------------------------------------------------------ your own panorama

    private static void panorama(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var s = sp.getServer();
        s.runCommand("gamemode creative @a");
        s.runCommand("tp @a 30.5 -60 31.5 0 0");
        String[] walls = {"27 -60 41 33 -55 41 blue", "20 -60 28 20 -55 34 yellow", "27 -60 21 33 -55 21 red", "41 -60 28 41 -55 34 lime"};
        for (String w : walls) s.runCommand("fill " + w + "_concrete");
        on(ctx, net.evadeclient.module.visuals.FirstPersonBody.class, true);
        ctx.waitTicks(60); // the clouds of the horse and mobs before this are gone
        var title = net.evadeclient.module.misc.TitleScreenModule.class;
        ctx.runOnClient(c -> { c.player.setXRot(20); c.player.setYRot(0); mod(title).background.set("Panorama"); c.setScreen(new net.evadeclient.gui.EvadeTitleScreen()); });
        ctx.waitTicks(20);
        ctx.takeScreenshot("panorama-game");
        long before = net.evadeclient.gui.title.OwnPanorama.takenAt();
        ctx.runOnClient(c -> mod(title).takePanorama.clickAction().run());
        ctx.waitFor(c -> mod(title).background.is("My Panorama") && net.evadeclient.gui.title.OwnPanorama.takenAt() > before, 800);
        check(ctx.computeOnClient(c -> Math.abs(c.player.getXRot() - 20) < 0.1 && !net.evadeclient.util.GameUi.hudHidden() && c.getMainRenderTarget().width == c.getWindow().getWidth()),
                "My Panorama: your view and the window are as they were after taking one");
        ctx.takeScreenshot("panorama-taken");
        Path dir = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("evade/panorama");
        try {
            BufferedImage front = ImageIO.read(dir.resolve("panorama_0.png").toFile());
            int mid = front.getRGB(front.getWidth() / 2, front.getHeight() * 45 / 100);
            check(front.getWidth() == net.evadeclient.gui.title.OwnPanorama.SIZE && front.getHeight() == front.getWidth(), "My Panorama: pictures are " + front.getWidth() + " px square");
            check((mid & 255) > (mid >> 16 & 255) * 2, "My Panorama: the first picture looks the way you faced (" + Integer.toHexString(mid) + ")");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        ctx.runOnClient(c -> c.setScreen(new net.evadeclient.gui.EvadeTitleScreen()));
        ctx.waitTicks(30);
        for (int turn = 0; turn < 360; turn += 90) {
            float t = turn;
            ctx.runOnClient(c -> { if (c.gameRenderer.getPanorama() instanceof net.evadeclient.mixin.RotatingCubeMapAccessor a) a.evade$setTurn(t); });
            ctx.waitTicks(1);
            ctx.takeScreenshot("panorama-mine-" + turn);
        }
        ctx.runOnClient(c -> mod(title).background.set("Panorama"));
        ctx.waitTicks(5);
        ctx.takeScreenshot("panorama-back");
        ctx.runOnClient(c -> c.setScreen(null));
        on(ctx, net.evadeclient.module.visuals.FirstPersonBody.class, false);
        for (String w : walls) s.runCommand("fill " + w.substring(0, w.lastIndexOf(' ')) + " air");
    }
}
