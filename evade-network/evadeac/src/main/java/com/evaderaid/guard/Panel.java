package com.evaderaid.guard;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Consumer;

/**
 * The EvadeAC control center (1.1.0): /guard (or /guard menu, /ac).
 * Live dashboard, suspects, a page per player with one-click actions, every check with its settings editable in
 * game, freeze / ghost / alert settings, the flag and freeze logs and the ban wave. Staff can look; changing
 * settings needs evadeguard.admin, evadehcf.admin or evadeac.admin. Every change is saved to config.yml at once.
 */
final class Panel implements Listener {
    private final EvadeGuard g;

    Panel(EvadeGuard g) {
        this.g = g;
        Bukkit.getScheduler().runTaskTimer(g, this::refresh, 20L, 20L);
    }

    // ================================================================ check catalogue

    record Info(String id, String cat, Material icon, String what) {}

    static final List<Info> INFO = List.of(
            new Info("reach", "Combat", Material.IRON_SWORD, "Hits from further than the attack range, with lag allowed for"),
            new Info("aim", "Combat", Material.ENDER_EYE, "Hits on someone they weren't looking at (non-rotating kill aura)"),
            new Info("multiaura", "Combat", Material.IRON_AXE, "Several different targets hit inside half a second"),
            new Info("wallhit", "Combat", Material.BRICKS, "Hits through a solid wall"),
            new Info("criticals", "Combat", Material.BLAZE_POWDER, "Critical hits without really falling"),
            new Info("clicks", "Combat", Material.STONE_BUTTON, "Auto clickers: too regular, too many CPS, random-number spreads, double clicks"),
            new Info("triggerbot", "Combat", Material.TRIPWIRE_HOOK, "Hits on the exact tick a target slides under the crosshair, never missing"),
            new Info("aimassist", "Combat", Material.HAY_BLOCK, "Aim stats make a suspect, an invisible lure confirms it"),
            new Info("killaura", "Combat", Material.DIAMOND_SWORD, "Attacks sent after the movement packet in the same tick: rotate-then-hit kill auras"),
            new Info("misscooldown", "Combat", Material.WOODEN_SWORD, "OFF since 2.0: letting go of the mouse clears the miss cooldown, so it alerted on fair clickers"),
            new Info("keepsprint", "Combat", Material.GOLDEN_BOOTS, "No slow-down after sprint hits (EvadeKit KeepSprint)"),
            new Info("ghost", "Watchers", Material.GHAST_TEAR, "Invisible watcher behind fighters; kill aura hits it"),
            new Info("speed", "Movement", Material.FEATHER, "Moving faster than the game allows"),
            new Info("fly", "Movement", Material.FEATHER, "Hovering or rising without anything holding them up"),
            new Info("groundspoof", "Movement", Material.SLIME_BLOCK, "Says it's on the ground in mid-air (no fall damage)"),
            new Info("velocity", "Movement", Material.PISTON, "Not moving with knockback over the next half second"),
            new Info("hitbox", "Combat", Material.HAY_BLOCK, "Hits that miss the real hitbox but land on a grown one"),
            new Info("jumpreset", "Movement", Material.RABBIT_FOOT, "Jumps on the exact tick of almost every hit to cut knockback"),
            new Info("wtap", "Combat", Material.LEATHER_BOOTS, "Lets go of W with the same timing after nearly every sprint hit"),
            new Info("autopot", "Combat", Material.SPLASH_POTION, "Swap, look down, throw, look back and swap back all within ticks"),
            new Info("superkb", "Combat", Material.PISTON, "Sprint packet sent before the hit in the same tick (Super Knockback)"),
            new Info("kbverify", "Movement", Material.STICKY_PISTON, "Knockback timed with a ping: 0%, a steady 60%, or less upward push"),
            new Info("timer", "Movement", Material.CLOCK, "Sending more than 20 movement ticks a second"),
            new Info("inventorymove", "Movement", Material.CHEST, "Walking with a chest or container open"),
            new Info("omnisprint", "Movement", Material.LEATHER_BOOTS, "Sprinting sideways or backwards (EvadeKit BlatantSprint)"),
            new Info("webspeed", "Movement", Material.COBWEB, "Full speed through cobwebs (EvadeKit WebBounce)"),
            new Info("fakelag", "Movement", Material.REPEATER, "Movement held back then dumped in bursts in fights (alert only, lag looks alike)"),
            new Info("fastbreak", "World", Material.DIAMOND_PICKAXE, "Breaking blocks faster than the tool can"),
            new Info("nuker", "World", Material.TNT, "Many blocks broken in one tick"),
            new Info("fastplace", "World", Material.COBBLESTONE, "Placing more blocks a second than a hand can"),
            new Info("scaffold", "World", Material.LADDER, "Placing on faces they can't see, or snapping the aim down for one tick"),
            new Info("baitore", "World", Material.DIAMOND_ORE, "Fake ores only their game shows; X-ray digs straight to them"),
            new Info("cheststeal", "World", Material.HOPPER, "Emptying chests faster than a hand can click"),
            new Info("autototem", "World", Material.GOLDEN_APPLE, "New totem or armour on faster than a person can open the inventory"),
            new Info("placewhiledig", "World", Material.STONE_PICKAXE, "Placing or using items while breaking a block (EvadeKit PlaceWhileBreak)"),
            new Info("noclose", "World", Material.TRAPPED_CHEST, "Clicking in a container the server already closed (EvadeKit NoScreenClosing)"),
            new Info("step", "Movement", Material.STONE_STAIRS, "Rising further in one update than a jump or step-up allows"),
            new Info("jesus", "Movement", Material.LILY_PAD, "Walking on top of water without sinking"),
            new Info("phase", "Movement", Material.IRON_BARS, "Moving into solid blocks (NoClip / Phase)"),
            new Info("noslow", "Movement", Material.COOKED_BEEF, "Full speed while eating, drinking or drawing a bow"),
            new Info("invalidsprint", "Movement", Material.ROTTEN_FLESH, "Sprinting on 6 or less food, or while blind"),
            new Info("fastuse", "World", Material.BOW, "Eating, drinking or drawing a bow faster than the game allows"),
            new Info("blockreach", "World", Material.STICK, "Placing or breaking blocks from too far away"),
            new Info("autoblock", "Combat", Material.IRON_CHESTPLATE, "Hitting while using an item, which a 1.9+ client can't do"),
            new Info("badpackets", "Watchers", Material.REDSTONE_BLOCK, "Movement packets no real client sends (pitch past 90, NaN)"),
            new Info("aimsnap", "Combat", Material.ARROW, "Head jumps onto the target in the hit's tick, from and back to a dead stop (alert only)"),
            new Info("fastladder", "Movement", Material.LADDER, "Climbs ladders and vines faster than the game allows (alert only)"),
            new Info("clientspoof", "Watchers", Material.NAME_TAG, "Says \"vanilla\" but has mod channels (alert only, a hint)"),
            new Info("aiaura", "Combat", Material.NETHERITE_SWORD, "Combat AI: a neural net scores every 2 s of fighting for kill aura (alert only)"),
            new Info("aitrigger", "Combat", Material.TRIPWIRE_HOOK, "Combat AI: trigger bot score (hits the tick the crosshair lands, never misses)"),
            new Info("aiassist", "Combat", Material.TARGET, "Combat AI: aim assist score (aim pulled with no human reaction delay)"),
            new Info("noswing", "Combat", Material.WOODEN_SWORD, "Hits sent with no arm swing in the same tick"),
            new Info("aimdup", "Watchers", Material.PAPER, "Look packets that don't change the look (rotation spoofing)"),
            new Info("aimwrap", "Watchers", Material.COMPASS, "Yaw jumping a full turn in one tick (yaw reset by a cheat)"),
            new Info("blockaim", "World", Material.SCAFFOLDING, "Placing or breaking a block they weren't looking at (scaffold, ghost hand)"),
            new Info("aimgrid", "Combat", Material.SPYGLASS, "Aim leaves the mouse's sensitivity steps only in fights (aim assist)"),
            new Info("hover", "Movement", Material.PHANTOM_MEMBRANE, "Hangs perfectly still in mid-air (fly hover)"),
            new Info("motion", "Movement", Material.RABBIT_FOOT, "Movement prediction: sideways moves no key combination can make (speed, strafe, bhop)"),
            new Info("gravity", "Movement", Material.FEATHER, "Movement prediction: up/down moves that don't follow gravity (fly, glide, high jump, spider)"),
            new Info("multimove", "Watchers", Material.REPEATER, "Several movement packets in one game tick (packet criticals, mace damage, teleport aura, regen)"),
            new Info("slotswap", "Combat", Material.ITEM_FRAME, "Switched slot, hit and switched back in one tick (attribute swap, silent pot)"),
            new Info("crash", "Watchers", Material.TNT, "Packets made to crash or cheat the server (huge books, impossible clicks, creative items)"),
            new Info("spoof", "Watchers", Material.NAME_TAG, "Claims that can't be true (flying without permission, paddling without a boat)"),
            new Info("multibreak", "World", Material.NETHERITE_PICKAXE, "Several blocks started in one tick, or finished without starting (nuker, packet mine)"),
            new Info("elytra", "Movement", Material.ELYTRA, "Elytra fly / boost: glides in ways the game's flight maths can't, or starts where it can't"),
            new Info("vehicle", "Movement", Material.OAK_BOAT, "Boat fly, boat speed, flying horses"),
            new Info("airplace", "World", Material.GLASS, "Places blocks against thin air"),
            new Info("badface", "World", Material.STONE, "Clicks the side of a block that faces away from them (scaffold, nuker)"),
            new Info("pingspoof", "Watchers", Material.CLOCK, "Fakes a high ping: slow keep-alives, fast real answers"),
            new Info("crystalaura", "Combat", Material.END_CRYSTAL, "Breaks end crystals the moment they appear, every time"),
            new Info("slowtimer", "Movement", Material.SOUL_SAND, "Runs the game steadily slower than 20 ticks a second"),
            new Info("nojumpdelay", "Movement", Material.SLIME_BLOCK, "Jumps again before the game's 10-tick jump delay with the key held"),
            new Info("packetorder", "Watchers", Material.COMPARATOR, "Clicks sent after the tick's movement, which the game never does (post auras)"),
            new Info("screenact", "Combat", Material.CHEST, "Hits, digs or places while a container is open on their screen (aura in a chest)"),
            new Info("anchoraura", "Combat", Material.RESPAWN_ANCHOR, "Places, charges and sets off respawn anchors with no time in between"),
            new Info("surround", "World", Material.OBSIDIAN, "Walls themselves in on all four sides within 3 ticks (auto surround)"),
            new Info("faststab", "Combat", Material.IRON_SWORD, "Stabs with a spear before the game lets them"),
            new Info("clientscan", "Watchers", Material.ENDER_EYE, "Join scan: asks the client's own game which cheat mods it has"));

    private static Info info(String id) {
        for (Info i : INFO) if (i.id().equals(id)) return i;
        return new Info(id, "Other", Material.PAPER, "");
    }

    // ================================================================ pages

    private final class Page implements InventoryHolder {
        final Player viewer;
        final Inventory inv;
        final Map<Integer, Consumer<ClickType>> act = new HashMap<>();
        Runnable live; // re-drawn every second while open

        Page(Player viewer, String title) {
            this.viewer = viewer;
            this.inv = Bukkit.createInventory(this, 54, Alerts.c(title(title)));
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }

        void set(int slot, ItemStack it, Consumer<ClickType> a) {
            inv.setItem(slot, it);
            if (a == null) act.remove(slot);
            else act.put(slot, a);
        }

        void clear() {
            inv.clear();
            act.clear();
        }
    }

    private static ItemStack item(Material m, String name, List<String> lore, boolean glow) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Alerts.c(name).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(Alerts.c(s).decoration(TextDecoration.ITALIC, false));
        meta.lore(l);
        meta.addItemFlags(ItemFlag.values());
        if (glow) meta.setEnchantmentGlintOverride(true);
        it.setItemMeta(meta);
        return it;
    }

    private static ItemStack item(Material m, String name, String... lore) {
        return item(m, name, List.of(lore), false);
    }

    private static ItemStack head(String name, UUID id, String title, List<String> lore) {
        ItemStack it = item(Material.PLAYER_HEAD, title, lore, false);
        SkullMeta sm = (SkullMeta) it.getItemMeta();
        sm.setOwningPlayer(Bukkit.getOfflinePlayer(id));
        it.setItemMeta(sm);
        return it;
    }

    /** Dark frame with red corners, title item and the bottom bar. */
    private void frame(Page p, String back, Runnable backTo) {
        ItemStack dark = item(Material.BLACK_STAINED_GLASS_PANE, " "), red = item(Material.RED_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 9; i++) {
            p.set(i, (i == 0 || i == 8) ? red : dark, null);
            p.set(45 + i, (i == 0 || i == 8) ? red : dark, null);
        }
        for (int r = 1; r < 5; r++) {
            p.set(r * 9, dark, null);
            p.set(r * 9 + 8, dark, null);
        }
        if (backTo != null) p.set(45, item(Material.ARROW, "&f« Back", "&7to " + back), c -> backTo.run());
        p.set(49, item(Material.BARRIER, "&cClose"), c -> p.viewer.closeInventory());
    }

    /**
     * 1.6.0: "&4EvadeAC &8» &f" + the page name, cut so the whole legacy string is at most 31 characters (1.8 clients
     * through ViaRewind cut or reject window titles over 32), never in the middle of a colour code.
     */
    static String title(String name) {
        String t = "&4EvadeAC &8» &f" + (name == null ? "" : name);
        if (t.length() <= 31) return t;
        t = t.substring(0, 31);
        if (t.endsWith("&")) t = t.substring(0, 30);
        return t;
    }

    /** 1.6.0: only plain and shift clicks act; number keys, Q, double-click and the offhand key are ignored. */
    private static boolean realClick(ClickType c) {
        return c == ClickType.LEFT || c == ClickType.RIGHT || c == ClickType.SHIFT_LEFT || c == ClickType.SHIFT_RIGHT;
    }

    private boolean admin(Player p) {
        return p.hasPermission("evadeguard.admin") || p.hasPermission("evadehcf.admin") || p.hasPermission("evadeac.admin");
    }

    private boolean canEdit(Player p) {
        if (admin(p)) return true;
        p.sendMessage(Alerts.c("&c&lEvadeAC &8» &7Only admins can change settings. You can look at everything."));
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.5f, 1f);
        return false;
    }

    private void click(Player p) {
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.4f, 1.4f);
    }

    private void saved(Player p, String what) {
        g.saveConfig();
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.5f, 1.8f);
        g.getLogger().info(p.getName() + " changed " + what + " in the menu");
    }

    private static String bar(double v, double max) {
        int n = (int) Math.round(Math.min(1, v / Math.max(0.01, max)) * 10);
        String col = n >= 8 ? "&c" : n >= 4 ? "&6" : "&a";
        return col + "|".repeat(n) + "&8" + "|".repeat(10 - n);
    }

    private static String f1(double d) {
        return d == Math.floor(d) && Math.abs(d) < 1e7 ? String.valueOf((long) d) : String.format(Locale.ROOT, "%.2f", d);
    }

    private double conf(PData d) {
        return d == null ? 0 : g.alerts.confidence(d, System.currentTimeMillis());
    }

    private String riskLine(PData d) {
        double c = conf(d);
        return "&7Confidence " + bar(c, 1) + " &f" + Math.round(c * 100) + "% " + Alerts.risk(c);
    }

    private static double total(PData d) {
        double s = 0;
        for (double v : d.vl.values()) s += v;
        return s;
    }

    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("h:mm:ss a").withZone(Alerts.ZONE);

    // ================================================================ home

    void home(Player v) {
        Page p = new Page(v, "Control Center");
        p.live = () -> drawHome(p);
        drawHome(p);
        v.openInventory(p.inv);
        v.playSound(v.getLocation(), Sound.BLOCK_ENDER_CHEST_OPEN, 0.4f, 1.6f);
    }

    private void drawHome(Page p) {
        Player v = p.viewer;
        p.clear();
        frame(p, null, null);
        double tps = Math.min(20, Bukkit.getTPS()[0]);
        int on = 0;
        for (Info i : INFO) if (g.getConfig().getBoolean("checks." + i.id() + ".enabled", true)) on++;
        long today = Instant.now().atZone(Alerts.ZONE).toLocalDate().atStartOfDay(Alerts.ZONE).toInstant().toEpochMilli();
        int flagsToday = 0;
        for (Alerts.Flag f : g.alerts.recent) if (f.at() >= today) flagsToday++;
        int freezesToday = 0;
        for (Freeze.Entry e : g.freeze.recent) if (e.at() >= today && e.outcome().startsWith("frozen")) freezesToday++;
        p.set(4, item(Material.ENDER_EYE, "&4&lEVADE&f&lAC &7" + g.getPluginMeta().getVersion(), List.of(
                "&8Own anti-cheat, next to Matrix",
                "",
                "&7Server TPS  " + (tps >= 19 ? "&a" : tps >= 17 ? "&6" : "&c") + String.format(Locale.ROOT, "%.1f", tps) + (g.lagging() ? " &c(checks paused)" : ""),
                "&7Checks on   &f" + on + "&7/" + INFO.size(),
                "&7Flags today &f" + flagsToday + " &8(" + g.alerts.recent.size() + " kept in memory)",
                "&7Freezes today &f" + freezesToday,
                "&7Ghosts      &f" + (g.ghost == null ? "&coff" : g.ghost.active.size() + " watching, " + g.ghost.lures.size() + " lures"),
                "&7Bait ores   &f" + g.deep.baitCount() + " out",
                "&7packetevents " + (g.packetsOn() ? "&aon" : "&coff") + " &8| &7Matrix bridge " + (g.matrixOn() ? "&aon" : "&coff") + " &8| &7Grim bridge " + (g.grim != null ? "&aon" : "&8off"),
                "",
                "&7Freeze mode &f" + g.getConfig().getString("freeze.mode", "smart") + " &8(proof, or several checks agreeing)",
                "&8Never bans by itself. Staff decide."), true), null);

        // suspects: the most flagged people online right now
        List<PData> sus = new ArrayList<>(g.all());
        sus.removeIf(d -> d.vl.isEmpty() || Bukkit.getPlayer(d.id) == null);
        sus.sort(Comparator.comparingDouble((PData x) -> conf(x)).thenComparingDouble(Panel::total).reversed());
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        if (sus.isEmpty())
            p.set(13, item(Material.LIME_STAINED_GLASS_PANE, "&aNobody online is flagged", "&7Suspects show up here, most flagged first."), null);
        for (int i = 0; i < Math.min(slots.length, sus.size()); i++) {
            PData d = sus.get(i);
            Player t = Bukkit.getPlayer(d.id);
            List<String> lore = new ArrayList<>();
            lore.add(riskLine(d));
            lore.add("&7Total flags " + bar(total(d), 20) + " &f" + Math.round(total(d)));
            d.vl.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed()).limit(3)
                    .forEach(e -> lore.add("&8• &c" + Alerts.nice(e.getKey()) + " &f" + (int) Math.ceil(e.getValue())));
            lore.add("&7Ping &f" + (t == null ? "?" : t.getPing()) + " ms" + (g.freeze.isFrozen(d.id) ? " &b&lFROZEN" : ""));
            lore.add("");
            lore.add("&eClick &7for their page");
            p.set(slots[i], head(d.name, d.id, (conf(d) >= 0.75 ? "&c&l" : conf(d) >= 0.5 ? "&6" : "&e") + d.name, lore), c -> player(v, d.id));
        }

        boolean muted = g.alerts.muted.contains(v.getUniqueId());
        p.set(28, item(muted ? Material.GRAY_DYE : Material.LIME_DYE, "&fMy alerts " + (muted ? "&cOFF" : "&aON"), "&7Alerts in your chat, for this login", "", "&eClick &7to switch"),
                c -> {
                    if (!g.alerts.muted.add(v.getUniqueId())) g.alerts.muted.remove(v.getUniqueId());
                    click(v);
                    drawHome(p);
                });
        p.set(29, item(Material.PLAYER_HEAD, "&fEveryone online", "&7All players, most flagged first", "", "&eClick &7to open"), c -> players(v, 0));
        p.set(30, item(Material.WRITABLE_BOOK, "&fRecent flags", "&7Every flag, newest first", "", "&eClick &7to open"), c -> flags(v, 0, null));
        p.set(31, item(Material.PACKED_ICE, "&bFreezes", "&7Who was frozen, why, and what happened", "&8Logouts while frozen are here too", "", "&eClick &7to open"), c -> freezes(v));
        p.set(32, item(Material.IRON_CHESTPLATE, "&fChecks", "&7Turn checks on/off and tune each one", "&8" + on + " of " + INFO.size() + " on", "", "&eClick &7to open"), c -> checks(v, "Combat"));
        p.set(33, item(Material.COMPARATOR, "&fSettings", "&7Freeze, ghost, lure, alerts, lag", "", "&eClick &7to open"), c -> settings(v));
        p.set(34, item(Material.DIAMOND_AXE, "&4Ban wave", "&7Staff queue cheaters; the owner runs it", "&8" + g.waveSize() + " queued", "", "&eClick &7to open"), c -> wave(v));
        p.set(38, item(Material.TARGET, "&b&lCombat AI &8(new)", List.of("&7Neural nets score every fight", "&7for kill aura, trigger bot, aim assist",
                "&7" + aiFighting() + " fighting now", "&8Models: " + (g.ai == null ? "off" : g.ai.modelSource), "", "&eClick &7to open"), true), c -> ai(v));
        p.set(42, item(Material.CONDUIT, "&3&lStaff HQ &8(new)", List.of("&7Player timelines, staff team,", "&7punishments, reports, server health", "", "&eClick &7to open"), true),
                c -> v.performCommand("staffhq"));
        p.set(40, item(Material.HOPPER, "&fReview queue &8(EvadeAC cases)", "&7Cases from John's EvadeAC checks:", "&7confirm, clear or note each one", "", "&eClick &7to open"),
                c -> v.performCommand("evadeac review"));
        p.set(53, item(Material.BOOK, "&fCommands", List.of("&f/guard &8- &7this menu", "&f/guard info <player>", "&f/guard ghost <player> [secs|off]",
                "&f/guard lure <player>", "&f/guard freeze|unfreeze <player>", "&f/guard freezes", "&f/guard debug <player>", "&f/guard wave add <player> [reason]",
                "&f/guard alerts", "&f/evadeac &8- &7review dashboard"), false), null);
    }

    // ================================================================ players

    private void players(Player v, int page) {
        Page p = new Page(v, "Players");
        p.live = () -> drawPlayers(p, page);
        drawPlayers(p, page);
        v.openInventory(p.inv);
        click(v);
    }

    private void drawPlayers(Page p, int page) {
        Player v = p.viewer;
        p.clear();
        frame(p, "the control center", () -> home(v));
        List<Player> all = new ArrayList<>(Bukkit.getOnlinePlayers());
        all.sort(Comparator.comparingDouble((Player x) -> {
            PData d = g.data(x);
            return d == null ? 0 : -total(d);
        }).thenComparing(Player::getName));
        int per = 28, from = page * per;
        int[] inner = innerSlots();
        for (int i = 0; i < per && from + i < all.size(); i++) {
            Player t = all.get(from + i);
            PData d = g.data(t);
            double tot = d == null ? 0 : total(d);
            List<String> lore = new ArrayList<>();
            lore.add(tot > 0 ? riskLine(d) : "&aClean");
            if (tot > 0) lore.add("&7Flags " + bar(tot, 20) + " &f" + Math.round(tot));
            lore.add("&7Ping &f" + t.getPing() + " ms &8| &7" + t.getWorld().getName());
            if (d != null && d.bedrock) lore.add("&bBedrock player");
            if (g.freeze.isFrozen(t.getUniqueId())) lore.add("&b&lFROZEN");
            lore.add("");
            lore.add("&eClick &7for their page");
            p.set(inner[i], head(t.getName(), t.getUniqueId(), (tot > 0 ? "&c" : "&a") + t.getName(), lore), c -> player(v, t.getUniqueId()));
        }
        pager(p, page, all.size(), per, n -> players(v, n));
    }

    private static int[] innerSlots() {
        int[] s = new int[28];
        int k = 0;
        for (int r = 1; r <= 4; r++) for (int c = 1; c <= 7; c++) s[k++] = r * 9 + c;
        return s;
    }

    private void pager(Page p, int page, int size, int per, Consumer<Integer> go) {
        if (page > 0) p.set(48, item(Material.ARROW, "&f« Page " + page), c -> go.accept(page - 1));
        if ((page + 1) * per < size) p.set(50, item(Material.ARROW, "&fPage " + (page + 2) + " »"), c -> go.accept(page + 1));
    }

    void player(Player v, UUID id) {
        Player t = Bukkit.getPlayer(id);
        if (t == null) {
            v.sendMessage(Alerts.c("&c&lEvadeAC &8» &7They left. &f/guard info <name> &7shows their saved flags."));
            return;
        }
        Page p = new Page(v, t.getName());
        p.live = () -> drawPlayer(p, id);
        drawPlayer(p, id);
        v.openInventory(p.inv);
        click(v);
    }

    private void drawPlayer(Page p, UUID id) {
        Player v = p.viewer, t = Bukkit.getPlayer(id);
        PData d = g.data(id);
        if (t == null || d == null) {
            v.closeInventory();
            return;
        }
        p.clear();
        frame(p, "everyone online", () -> players(v, 0));
        double tot = total(d);
        boolean frozen = g.freeze.isFrozen(id);
        p.set(4, head(t.getName(), id, "&f&l" + t.getName(), List.of(
                riskLine(d),
                "&7Flags " + bar(tot, 20) + " &f" + Math.round(tot),
                "&7Ping &f" + t.getPing() + " ms " + (d.unstable(System.currentTimeMillis(), 3000) ? "&c(connection stalling, combat checks paused)" : "&8| &7CPS &f" + d.lastCps),
                "&7World &f" + t.getWorld().getName() + " &8| &7" + t.getGameMode().name().toLowerCase(Locale.ROOT),
                d.bedrock ? "&bBedrock (some checks skipped)" : "&7Java",
                "&7Client &f" + Kit.client(t) + " &8| &7" + d.clientVersion + (d.nativeClient ? "" : " &8(via)"),
                sensLine(d),
                frozen ? "&b&lFROZEN right now" : (d.exemptUntil > System.currentTimeMillis() ? "&eExempt for now" : "&7Being checked"))), null);

        // violation levels, worst first
        List<Map.Entry<String, Double>> vls = new ArrayList<>(d.vl.entrySet());
        vls.sort(Map.Entry.<String, Double>comparingByValue().reversed());
        int[] row = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        if (vls.isEmpty()) p.set(13, item(Material.LIME_STAINED_GLASS_PANE, "&aNo violations", "&7Nothing flagged since they joined."), null);
        for (int i = 0; i < Math.min(row.length, vls.size()); i++) {
            var e = vls.get(i);
            Info inf = info(e.getKey());
            double at = g.getConfig().getDouble("checks." + e.getKey() + ".alert-vl", 3);
            List<String> lore = new ArrayList<>();
            lore.add("&7Level " + bar(e.getValue(), Math.max(at * 2, 4)) + " &f" + f1(Math.ceil(e.getValue())) + " &8(alerts at " + f1(at) + ")");
            int n = 0;
            for (Iterator<Alerts.Flag> it = g.alerts.recent.descendingIterator(); it.hasNext() && n < 3; ) {
                Alerts.Flag f = it.next();
                if (f.id().equals(id) && f.check().equals(e.getKey())) {
                    lore.add("&8" + HM.format(Instant.ofEpochMilli(f.at())) + " &7" + wrap(f.detail(), 46));
                    n++;
                }
            }
            lore.add("");
            lore.add("&eClick &7for all their " + Alerts.nice(e.getKey()) + " flags");
            String ck = e.getKey();
            p.set(row[i], item(inf.icon(), "&c" + Alerts.nice(ck), lore, e.getValue() >= at), c -> flags(v, 0, new String[]{id.toString(), ck}));
        }

        // 1.7.0 combat AI card
        CombatAI.State st = g.ai == null ? null : g.ai.states.get(id);
        List<String> ail = new ArrayList<>();
        if (st == null || st.last == null) ail.add("&8No fight judged yet (needs 2 s of fighting)");
        else {
            for (int k = 0; k < 3; k++)
                ail.add("&7" + pad(CombatAI.NICE[k], 11) + " " + bar(st.last[k], 1) + " &f" + Math.round(st.last[k] * 100) + "% &8" + spark(st, k));
            ail.add("&8Last window " + Math.max(0, (System.currentTimeMillis() - st.lastAt) / 1000) + " s ago, " + st.windowsJudged + " judged");
            if (!st.lastWhy.isEmpty()) ail.add("&7Last alert: &f" + wrap(st.lastWhy, 44));
        }
        ail.add("");
        ail.add("&eClick &7for the Combat AI page");
        p.set(31, item(Material.TARGET, "&b&lCombat AI", ail, st != null && st.last != null && Math.max(st.last[0], Math.max(st.last[1], st.last[2])) >= g.cd("ai.threshold", 0.9)), c -> ai(v));
        p.set(30, item(Material.CONDUIT, "&3Staff HQ timeline", "&7Chat, commands, punishments, reports", "&7and alerts for " + t.getName(), "", "&eClick &7to open"), c -> v.performCommand("staffhq player " + t.getName()));

        // 1.8.0 packet rules card
        String[] pr = {"noswing", "aimdup", "aimwrap", "blockaim", "aimgrid", "badpackets", "autorespawn", "autoarmor", "autofish"};
        List<String> prl = new ArrayList<>();
        prl.add("&8Rules no real client breaks (ideas from");
        prl.add("&8Grim, Hawk, Arctic, TruthfulAC; our code)");
        prl.add("");
        boolean anyPr = false;
        for (String k : pr) {
            double vl = d.vl.getOrDefault(k, 0.0);
            if (vl > 0) anyPr = true;
            prl.add((vl > 0 ? "&c" : "&a") + pad(Alerts.nice(k), 16) + " &f" + Math.round(vl));
        }
        int grimN = 0;
        for (var e : d.vl.entrySet()) if (e.getKey().startsWith("Grim ")) grimN += (int) Math.round(e.getValue());
        prl.add("");
        prl.add(g.grim != null ? "&7Grim flags &f" + grimN : "&8Grim not installed");
        // 1.9.0 client view
        prl.add("");
        prl.add("&8Their own screen (client view):");
        long ago = System.currentTimeMillis() - d.sightAt;
        prl.add(d.sightAt == 0 ? "&7Last hit reach &8none yet"
                : String.format(java.util.Locale.ROOT, "&7Last hit reach &f%.2f &8(limit %.2f, %ds ago)", d.sightReach, d.sightLimit, ago / 1000));
        prl.add(String.format(java.util.Locale.ROOT, "&7Aim delay score &f%.2f &8(watch only)", d.aimTrackScore));
        // 2.0.0 movement prediction
        String ms = g.motion == null ? null : g.motion.summary(t.getUniqueId());
        prl.add("");
        prl.add("&8Movement prediction:");
        prl.add("&7Motion &f" + Math.round(d.vl.getOrDefault("motion", 0.0)) + " &7Gravity &f" + Math.round(d.vl.getOrDefault("gravity", 0.0)));
        if (ms != null) prl.add("&8" + ms);
        p.set(32, item(Material.OBSERVER, "&fPacket rules", prl, anyPr), null);

        // actions
        String n = t.getName();
        boolean spec = g.spectate != null && g.spectate.watching(v);
        p.set(36, item(spec ? Material.ENDER_EYE : Material.SPYGLASS, spec ? "&fStop spectating" : "&fSpectate them",
                spec ? "&7Back to where you were" : "&7Spectator mode behind them;", spec ? "" : "&7click again or &f/guard spectate &7to return", "", "&eClick"), c -> {
            v.closeInventory();
            v.performCommand(spec ? "guard spectate" : "guard spectate " + n);
        });
        p.set(37, item(Material.ENDER_PEARL, "&fTeleport to them", "&7/tp " + n), c -> {
            v.closeInventory();
            v.performCommand("tp " + n);
        });
        p.set(38, item(Material.GHAST_TEAR, "&fSend a ghost &8(2 min)", "&7Invisible watcher behind their back.", "&7Kill aura hits it; a hand can't.", "", "&eClick"),
                c -> run(v, "guard ghost " + n + " 120", p));
        p.set(39, item(Material.HAY_BLOCK, "&fAim-assist lure", "&7Invisible lure 35° to their side, 2.5 s.", "&7Aim pulled onto it = flagged.", "", "&eClick"),
                c -> run(v, "guard lure " + n, p));
        p.set(40, frozen ? item(Material.MAGMA_CREAM, "&aUnfreeze", "&7Let them go now", "", "&eClick")
                        : item(Material.PACKED_ICE, "&bFreeze " + g.getConfig().getLong("freeze.seconds", 5) + " s", "&7Same as an anti-cheat freeze:", "&7no moving, no damage" + (g.getConfig().getBoolean("freeze.logout.kill", false) || !g.getConfig().getString("freeze.logout.command", "").isBlank() ? ", logging out is punished." : "."), "", "&cShift-click &7to freeze"),
                c -> {
                    if (!frozen && !c.isShiftClick()) return; // 1.6.0: freezing needs a shift-click (misclick guard)
                    run(v, (frozen ? "guard unfreeze " : "guard freeze ") + n, p);
                });
        PData me = g.data(v.getUniqueId());
        boolean dbg = me != null && me.debugTo && id.equals(me.debugTarget);
        p.set(41, item(dbg ? Material.REDSTONE_TORCH : Material.LEVER, "&fLive debug " + (dbg ? "&aON" : "&7OFF"), "&7Every check result for them in your chat", "", "&eClick"),
                c -> run(v, "guard debug " + n, p));
        p.set(42, item(Material.NAME_TAG, "&fExempt 10 min", "&7Skips every check for them (admins)", "&7e.g. while testing a plugin with them", "", "&eClick"),
                c -> run(v, "guard exempt " + n + " 10", p));
        p.set(43, item(Material.DIAMOND_AXE, "&4Queue for ban wave", "&7Nothing happens until the owner runs the wave", "", "&cShift-click &7to queue"),
                c -> {
                    if (c.isShiftClick()) run(v, "guard wave add " + n + " Cheating (EvadeAC)", p);
                });
        p.set(44, item(Material.SPONGE, "&aClear flags (false alarm)", "&7Resets their violation levels and", "&7evidence so nothing carries over.", "", "&cShift-click &7to clear"), c -> {
            if (!c.isShiftClick() || !canEdit(v)) return;
            d.vl.clear();
            d.evidence.clear();
            d.proofAt.clear();
            d.buffers.clear();
            saved(v, "cleared flags of " + n);
            drawPlayer(p, id);
        });
        if (Bukkit.getPluginManager().isPluginEnabled("EvadeHCF")) {
            p.set(28, item(Material.ENDER_EYE, "&fLookup", "&7Team, K/D, alts, history"), c -> {
                v.closeInventory();
                v.performCommand("lookup " + n);
            });
            p.set(34, item(Material.COMPASS, "&dReplay", "&7Watch their last saved fight"), c -> {
                v.closeInventory();
                v.performCommand("replay " + n);
            });
        }
    }

    /** 1.8.0: the mouse sensitivity their aim steps point to (from the aim grid rule). */
    private String sensLine(PData d) {
        int sens = g.proto == null ? -1 : g.proto.sensitivity(d);
        if (d.bedrock) return "&8Mouse: Bedrock";
        return sens < 0 ? "&8Mouse sensitivity: not known yet" : "&7Mouse sensitivity &f~" + sens + "% &8(from their aim steps)";
    }

    private static String pad(String s, int n) {
        return s.length() >= n ? s : s + " ".repeat(n - s.length());
    }

    private static final char[] BLOCKS = {'\u2581', '\u2582', '\u2583', '\u2584', '\u2585', '\u2586', '\u2587', '\u2588'};

    /** The last 12 windows of one AI score as a tiny bar chart. */
    private String spark(CombatAI.State st, int k) {
        StringBuilder s = new StringBuilder();
        List<double[]> w = new ArrayList<>(st.windows);
        double thr = g.cd("ai.threshold", 0.9);
        for (int i = Math.max(0, w.size() - 12); i < w.size(); i++) {
            double v = w.get(i)[k + 1];
            s.append(v >= thr ? "&c" : v >= 0.6 ? "&6" : "&7").append(BLOCKS[(int) Math.min(7, Math.floor(v * 8))]);
        }
        return s.toString();
    }

    private int aiFighting() {
        if (g.ai == null) return 0;
        int n = 0;
        long now = System.currentTimeMillis();
        for (CombatAI.State s : g.ai.states.values()) if (s.last != null && now - s.lastAt < 15_000) n++;
        return n;
    }

    // ================================================================ 1.7.0 Combat AI page

    void ai(Player v) {
        Page p = new Page(v, "Combat AI");
        p.live = () -> drawAi(p);
        drawAi(p);
        v.openInventory(p.inv);
        click(v);
    }

    private void drawAi(Page p) {
        Player v = p.viewer;
        p.clear();
        frame(p, "the control center", () -> home(v));
        CombatAI ai = g.ai;
        if (ai == null) {
            p.set(22, item(Material.BARRIER, "&cCombat AI isn't running"), null);
            return;
        }
        double thr = g.cd("ai.threshold", 0.9);
        int need = g.ci("ai.buffer-windows", 4);
        long span = g.cl("ai.buffer-seconds", 60);
        List<String> head = new ArrayList<>(List.of("&8Our own mlsac.net-style AI, on this server",
                "",
                "&7Status   " + (ai.on() ? "&aon" : "&coff"),
                "&7Models   &f" + ai.modelSource,
                "&7Window   &f2 s of fighting, judged every second",
                "&7Confident &f" + f1(thr) + "+ &7| alert after &f" + need + " &7in &f" + span + " s",
                "&7Recorder &f" + ai.recordedFiles() + " days, " + (ai.recordedBytes() / 1024) + " KB, " + ai.labels().size() + " labels",
                "&7Damage dampening " + (g.cb("ai.dampen.enabled", false) ? "&cON" : "&aoff"),
                ""));
        for (String k : com.evaderaid.guard.ai.Ensemble.KINDS) {
            var m = ai.models.models.get(k);
            if (m != null) head.add("&8" + k + ": " + wrap(m.note, 50));
        }
        head.add("&8Alerts only: never freezes, never cancels.");
        p.set(4, item(Material.TARGET, "&b&lCOMBAT AI", head, true), null);

        // who is fighting, highest score first
        List<Map.Entry<UUID, CombatAI.State>> live = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (var e : ai.states.entrySet()) if (e.getValue().last != null && now - e.getValue().lastAt < 60_000 && Bukkit.getPlayer(e.getKey()) != null) live.add(e);
        live.sort(Comparator.comparingDouble((Map.Entry<UUID, CombatAI.State> e) -> -max(e.getValue().last)));
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
        if (live.isEmpty()) p.set(22, item(Material.LIME_STAINED_GLASS_PANE, "&aNobody is fighting right now", "&7Fighters show up here with their", "&7three scores, highest first."), null);
        for (int i = 0; i < Math.min(slots.length, live.size()); i++) {
            UUID id = live.get(i).getKey();
            CombatAI.State st = live.get(i).getValue();
            Player t = Bukkit.getPlayer(id);
            List<String> lore = new ArrayList<>();
            for (int k = 0; k < 3; k++) lore.add("&7" + pad(CombatAI.NICE[k], 11) + " " + bar(st.last[k], 1) + " &f" + Math.round(st.last[k] * 100) + "% &8" + spark(st, k));
            for (int k = 0; k < 3; k++) {
                int c = st.confident.get(k).size();
                if (c > 0) lore.add("&6" + c + "/" + need + " &7confident " + CombatAI.NICE[k] + " windows in the buffer");
            }
            lore.add("&8" + Math.max(0, (now - st.lastAt) / 1000) + " s ago | " + st.windowsJudged + " windows | " + t.getPing() + " ms");
            lore.add("");
            lore.add("&eClick &7for their page &8| &eShift-click &7to teleport");
            double mx = max(st.last);
            p.set(slots[i], head(t.getName(), id, (mx >= thr ? "&c&l" : mx >= 0.6 ? "&6" : "&a") + t.getName(), lore), c -> {
                if (c.isShiftClick()) {
                    v.closeInventory();
                    v.performCommand("tp " + t.getName());
                } else player(v, id);
            });
        }

        // tools
        String last = ai.benchText.isEmpty() ? "&8Not run since the restart" : "&8See chat or plugins/EvadeAC/ai/";
        List<String> bl = new ArrayList<>(List.of("&7The mlsac.net/benchmark method on", "&7YOUR players: label real fights,", "&7then score every window at " + f1(thr) + ".", ""));
        if (!ai.benchText.isEmpty()) for (String line : ai.benchText.split("\n")) if (line.startsWith("legit") || line.contains("killaura") || line.contains("trigger") || line.contains("assist")) bl.add("&8" + line.replaceAll("\\s+", " "));
        bl.add(last);
        bl.add("");
        bl.add("&eClick &7to run");
        p.set(37, item(Material.COMPARATOR, "&fBenchmark", bl, false), c -> {
            v.closeInventory();
            v.performCommand("guard ai bench");
        });
        p.set(38, item(Material.WRITABLE_BOOK, "&fLabel a fight", "&7After a ban or a screenshare, tell the", "&7AI what it saw (admins):", "&f/guard ai label <player> legit", "&f/guard ai label <player> killaura 2",
                "&8(last N hours, default 24)", "&8killaura, triggerbot, aimassist or legit"), null);
        p.set(39, item(Material.ENCHANTING_TABLE, "&fRetrain on Evade Network fights", List.of("&7Trains new models on labelled fights,", "&7tests them on fights they never saw,",
                "&7and keeps them only if no fair player", "&7would be alerted. Needs " + g.ci("ai.train.min-fair-windows", 300) + "+ fair windows.", "",
                ai.candidate != null ? "&aA tested candidate is waiting" : "&8No candidate", "", "&eClick &7to train" + (ai.candidate != null ? " &8| &aShift-click &7to apply it" : "")), ai.candidate != null), c -> {
            if (!canEdit(v)) return;
            v.closeInventory();
            v.performCommand(c.isShiftClick() && ai.candidate != null ? "guard ai train apply" : "guard ai train");
        });
        p.set(40, item(ai.on() ? Material.LIME_DYE : Material.GRAY_DYE, "&fCombat AI " + (ai.on() ? "&aON" : "&cOFF"), "&7Switch the whole AI on or off", "", "&eClick &7to switch"), c -> {
            if (!canEdit(v)) return;
            g.getConfig().set("ai.enabled", !g.cb("ai.enabled", true));
            saved(v, "ai.enabled");
            drawAi(p);
        });
        p.set(41, item(Material.GOLD_NUGGET, "&fConfident at &e" + f1(thr), "&7A window this sure or more counts.", "&7Higher = fewer alerts, fewer catches.", "", "&eLeft &7+0.01 &8| &eRight &7-0.01"), c -> {
            if (!canEdit(v)) return;
            double nv = Math.round((thr + (c.isLeftClick() ? 0.01 : -0.01)) * 100) / 100.0;
            g.getConfig().set("ai.threshold", Math.max(0.8, Math.min(0.99, nv)));
            saved(v, "ai.threshold");
            drawAi(p);
        });
        p.set(42, item(Material.HOPPER, "&fAlert after &e" + need + " &fconfident windows", "&7inside " + span + " s (2 s apart).", "&7More = slower but surer.", "", "&eLeft &7+1 &8| &eRight &7-1"), c -> {
            if (!canEdit(v)) return;
            g.getConfig().set("ai.buffer-windows", Math.max(2, Math.min(12, need + (c.isLeftClick() ? 1 : -1))));
            saved(v, "ai.buffer-windows");
            drawAi(p);
        });
        boolean rec = g.cb("ai.record.enabled", true);
        p.set(43, item(rec ? Material.MUSIC_DISC_CAT : Material.BLACK_DYE, "&fFight recorder " + (rec ? "&aON" : "&cOFF"), "&7Saves fight windows for labels,", "&7benchmarks and retraining.", "&8" + g.cl("ai.record.keep-days", 21) + " days, max " + g.cl("ai.record.max-mb", 500) + " MB", "", "&eClick &7to switch"), c -> {
            if (!canEdit(v)) return;
            g.getConfig().set("ai.record.enabled", !rec);
            saved(v, "ai.record.enabled");
            drawAi(p);
        });
        boolean damp = g.cb("ai.dampen.enabled", false);
        p.set(44, item(damp ? Material.REDSTONE_BLOCK : Material.IRON_BARS, "&fDamage dampening " + (damp ? "&cON" : "&7OFF"), List.of("&7mlsac.net's \"suppression\": after an AI", "&7alert they deal 10% less and take 10%",
                "&7more damage per alert, for " + g.cl("ai.dampen.seconds", 60) + " s.", "&cChanges fights. Off unless the owner says.", "", "&cShift-click &7to switch"), damp), c -> {
            if (!c.isShiftClick() || !canEdit(v)) return;
            g.getConfig().set("ai.dampen.enabled", !damp);
            saved(v, "ai.dampen.enabled");
            drawAi(p);
        });
    }

    private static double max(double[] a) {
        return a == null ? 0 : Math.max(a[0], Math.max(a[1], a[2]));
    }

    private void run(Player v, String cmd, Page p) {
        click(v);
        v.performCommand(cmd);
        if (p.live != null) Bukkit.getScheduler().runTask(g, p.live);
    }

    private static String wrap(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "..";
    }

    // ================================================================ flags + freezes

    /** filter = {uuid, check} or null for everything */
    private void flags(Player v, int page, String[] filter) {
        Page p = new Page(v, filter == null ? "Recent flags" : "Flags: " + Alerts.nice(filter[1]));
        frame(p, filter == null ? "the control center" : "their page", filter == null ? () -> home(v) : () -> player(v, UUID.fromString(filter[0])));
        List<Alerts.Flag> l = new ArrayList<>();
        for (Iterator<Alerts.Flag> it = g.alerts.recent.descendingIterator(); it.hasNext(); ) {
            Alerts.Flag f = it.next();
            if (filter != null && (!f.id().toString().equals(filter[0]) || !f.check().equals(filter[1]))) continue;
            l.add(f);
        }
        int per = 28, from = page * per;
        int[] inner = innerSlots();
        if (l.isEmpty()) p.set(22, item(Material.LIME_STAINED_GLASS_PANE, "&aNo flags yet", "&7Since the last restart."), null);
        for (int i = 0; i < per && from + i < l.size(); i++) {
            Alerts.Flag f = l.get(from + i);
            double at = g.getConfig().getDouble("checks." + f.check() + ".alert-vl", 3);
            List<String> lore = new ArrayList<>();
            lore.add("&8" + HM.format(Instant.ofEpochMilli(f.at())) + Alerts.tz() + " &8| &7level &f" + f1(Math.ceil(f.vl())));
            for (String part : split(f.detail(), 42)) lore.add("&7" + part);
            lore.add("");
            lore.add(Bukkit.getPlayer(f.id()) != null ? "&eClick &7for their page" : "&8(offline)");
            p.set(inner[i], item(info(f.check()).icon(), "&f" + f.name() + " &8» &c" + Alerts.nice(f.check()), lore, f.vl() >= at),
                    c -> player(v, f.id()));
        }
        pager(p, page, l.size(), per, n -> flags(v, n, filter));
        v.openInventory(p.inv);
        click(v);
    }

    private static List<String> split(String s, int w) {
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        for (String word : s.split(" ")) {
            if (b.length() + word.length() + 1 > w && b.length() > 0) {
                out.add(b.toString());
                b.setLength(0);
            }
            if (b.length() > 0) b.append(' ');
            b.append(word);
        }
        if (b.length() > 0) out.add(b.toString());
        return out.size() > 5 ? out.subList(0, 5) : out;
    }

    private void freezes(Player v) {
        Page p = new Page(v, "Freezes");
        frame(p, "the control center", () -> home(v));
        List<Freeze.Entry> l = new ArrayList<>(g.freeze.recent);
        Collections.reverse(l);
        int[] inner = innerSlots();
        if (l.isEmpty()) p.set(22, item(Material.LIME_STAINED_GLASS_PANE, "&aNo freezes since the restart", "&7Older ones: plugins/EvadeAC/freezes.log"), null);
        for (int i = 0; i < Math.min(28, l.size()); i++) {
            Freeze.Entry e = l.get(i);
            boolean bad = e.outcome().contains("while frozen");
            List<String> lore = new ArrayList<>();
            lore.add("&8" + HM.format(Instant.ofEpochMilli(e.at())) + Alerts.tz());
            lore.add("&7Why: &f" + e.check());
            for (String part : split(e.detail(), 42)) lore.add("&8" + part);
            lore.add((bad ? "&c" : "&7") + "Result: " + e.outcome());
            if (bad) {
                lore.add("");
                lore.add("&cShift-click &7if it was a false alarm: &f/unban " + e.name());
            }
            p.set(inner[i], item(bad ? Material.SKELETON_SKULL : e.outcome().startsWith("frozen") ? Material.PACKED_ICE : Material.ICE,
                    (bad ? "&c" : "&b") + e.name(), lore, bad), bad ? c -> {
                if (!c.isShiftClick() || !canEdit(v) || !EvadeGuard.VALID_NAME.matcher(e.name()).matches()) return;
                v.closeInventory();
                v.performCommand("unban " + e.name());
            } : null);
        }
        v.openInventory(p.inv);
        click(v);
    }

    // ================================================================ checks

    private static final List<String> CATS = List.of("Combat", "Movement", "World", "Watchers");

    private void checks(Player v, String cat) {
        Page p = new Page(v, "Checks: " + cat);
        p.live = () -> drawChecks(p, cat);
        drawChecks(p, cat);
        v.openInventory(p.inv);
        click(v);
    }

    private void drawChecks(Page p, String cat) {
        Player v = p.viewer;
        p.clear();
        frame(p, "the control center", () -> home(v));
        Material[] tabIcon = {Material.IRON_SWORD, Material.FEATHER, Material.GRASS_BLOCK, Material.GHAST_TEAR};
        for (int i = 0; i < CATS.size(); i++) {
            String c = CATS.get(i);
            boolean here = c.equals(cat);
            p.set(2 + i + (i >= 2 ? 1 : 0), item(tabIcon[i], (here ? "&c&l" : "&7") + c, List.of(here ? "&8You are here" : "&eClick"), here), x -> checks(v, c));
        }
        int[] inner = innerSlots();
        int k = 0;
        Map<String, Integer> flagsBy = new HashMap<>();
        for (Alerts.Flag f : g.alerts.recent) flagsBy.merge(f.check(), 1, Integer::sum);
        List<String> noFreeze = g.getConfig().getStringList("freeze.except");
        for (Info i : INFO) {
            if (!i.cat().equals(cat)) continue;
            String path = "checks." + i.id();
            boolean on = g.getConfig().getBoolean(path + ".enabled", true);
            boolean fz = !noFreeze.contains(i.id()) && g.getConfig().getBoolean(path + ".freeze", true);
            List<String> lore = new ArrayList<>();
            for (String part : split(i.what(), 40)) lore.add("&7" + part);
            lore.add("");
            lore.add("&7Status " + (on ? "&aON" : "&cOFF") + " &8| &7alerts at level &f" + f1(g.getConfig().getDouble(path + ".alert-vl", 3)));
            lore.add("&7Type " + (Alerts.PROOF.contains(i.id()) ? "&4PROOF &8(the game can't do this)" : "&ePATTERN &8(counts toward confidence " + Math.round(Alerts.weight(i.id()) * 100) + "%)"));
            lore.add("&7Freezes on alert " + (fz ? "&byes" : "&8no"));
            lore.add("&7Flags since restart &f" + flagsBy.getOrDefault(i.id(), 0));
            lore.add("");
            lore.add("&eClick &7for its settings");
            lore.add("&cShift-left-click &7to turn " + (on ? "off" : "on"));
            p.set(inner[k++], item(i.icon(), (on ? "&a" : "&c") + Alerts.nice(i.id()), lore, on), c -> {
                if (c != ClickType.SHIFT_LEFT) { // 1.6.0: a plain click opens; only shift-left switches the check
                    checkSettings(v, i.id(), cat);
                    return;
                }
                if (!canEdit(v)) return;
                g.getConfig().set(path + ".enabled", !on);
                saved(v, path + ".enabled = " + !on);
                drawChecks(p, cat);
            });
        }
    }

    /** Every setting of one check, read straight from its config section: numbers, on/off switches. */
    private void checkSettings(Player v, String id, String cat) {
        Page p = new Page(v, Alerts.nice(id));
        p.live = () -> drawCheckSettings(p, id, cat);
        drawCheckSettings(p, id, cat);
        v.openInventory(p.inv);
        click(v);
    }

    private void drawCheckSettings(Page p, String id, String cat) {
        Player v = p.viewer;
        p.clear();
        frame(p, cat + " checks", () -> checks(v, cat));
        Info inf = info(id);
        String path = "checks." + id;
        boolean on = g.getConfig().getBoolean(path + ".enabled", true);
        List<String> head = new ArrayList<>();
        for (String part : split(inf.what(), 40)) head.add("&7" + part);
        head.add("");
        head.add("&7Status " + (on ? "&aON" : "&cOFF"));
        head.add("&cShift-click &7to turn " + (on ? "off" : "on"));
        p.set(4, item(inf.icon(), "&f&l" + Alerts.nice(id), head, on), c -> {
            if (!c.isShiftClick() || !canEdit(v)) return;
            g.getConfig().set(path + ".enabled", !on);
            saved(v, path + ".enabled = " + !on);
            drawCheckSettings(p, id, cat);
        });
        ConfigurationSection sec = g.getConfig().getConfigurationSection(path);
        int[] inner = innerSlots();
        int k = 0;
        // freeze on this check
        List<String> except = new ArrayList<>(g.getConfig().getStringList("freeze.except"));
        boolean fz = !except.contains(id);
        p.set(inner[k++], item(fz ? Material.PACKED_ICE : Material.WATER_BUCKET, "&fFreeze on its alerts " + (fz ? "&bON" : "&7OFF"),
                "&7When it alerts, freeze them " + g.getConfig().getLong("freeze.seconds", 5) + " s", "&7and tell staff at once.", "", "&eClick &7to switch"), c -> {
            if (!canEdit(v)) return;
            if (fz) except.add(id);
            else except.remove(id);
            g.getConfig().set("freeze.except", except);
            saved(v, "freeze.except " + except);
            drawCheckSettings(p, id, cat);
        });
        if (sec != null) for (String key : sec.getKeys(false)) {
            if (k >= inner.length || key.equals("log") || key.equals("enabled")) continue;
            Object val = sec.get(key);
            String full = path + "." + key;
            if (val instanceof Boolean b) {
                p.set(inner[k++], item(b ? Material.LIME_DYE : Material.GRAY_DYE, "&f" + pretty(key) + " " + (b ? "&aON" : "&cOFF"), "&8" + full, "", "&eClick &7to switch"), c -> {
                    if (!canEdit(v)) return;
                    g.getConfig().set(full, !b);
                    saved(v, full + " = " + !b);
                    drawCheckSettings(p, id, cat);
                });
            } else if (val instanceof Number n) {
                double cur = n.doubleValue();
                boolean whole = val instanceof Integer || val instanceof Long;
                double step = step(key, cur, whole);
                p.set(inner[k++], item(Material.REPEATER, "&f" + pretty(key) + " &e" + f1(cur), List.of("&8" + full, "",
                        "&eLeft &7+" + f1(step) + "   &eRight &7-" + f1(step), "&eShift &7x5 the step"), false), c -> {
                    if (!canEdit(v)) return;
                    double s = step * (c.isShiftClick() ? 5 : 1) * (c.isRightClick() ? -1 : 1);
                    double nv = Math.max(0, Math.round((cur + s) * 1000) / 1000.0);
                    g.getConfig().set(full, whole ? (Object) (long) Math.round(nv) : (Object) nv);
                    saved(v, full + " = " + f1(nv));
                    drawCheckSettings(p, id, cat);
                });
            }
        }
        // exempt names
        List<String> ex = g.getConfig().getStringList("exempt." + id);
        p.set(49 - 1, item(Material.NAME_TAG, "&fNever checked by this", ex.isEmpty() ? List.of("&7Nobody", "&8exempt." + id + " in config.yml") : ex.stream().map(s -> "&f" + s).toList(), false), null);
    }

    private static String pretty(String key) {
        String s = key.replace('-', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static double step(String key, double cur, boolean whole) {
        if (whole) return cur >= 100 ? 10 : 1;
        if (cur >= 20) return 1;
        if (cur >= 2) return 0.5;
        if (cur >= 0.2) return 0.05;
        return 0.005;
    }

    // ================================================================ settings

    private void settings(Player v) {
        Page p = new Page(v, "Settings");
        p.live = () -> drawSettings(p);
        drawSettings(p);
        v.openInventory(p.inv);
        click(v);
    }

    private record Opt(String path, String name, Material icon, String what) {}

    private void drawSettings(Page p) {
        Player v = p.viewer;
        p.clear();
        frame(p, "the control center", () -> home(v));
        var cf = g.getConfig();
        // ---- row 1: freeze
        p.set(10, item(Material.PACKED_ICE, "&b&lFreeze", List.of("&7What happens on a detection.", "&7EvadeAC never bans by itself."), true), null);
        toggle(p, 11, "freeze.enabled", "Freeze on detections", Material.ICE, "Off = alerts only");
        number(p, 12, "freeze.seconds", "Freeze length (s)", Material.CLOCK, 1, 1, 30, true);
        number(p, 13, "freeze.cooldown-seconds", "Freeze cooldown (s)", Material.HOPPER, 10, 0, 600, true);
        toggle(p, 14, "freeze.logout.kill", "Kill if they log out frozen", Material.SKELETON_SKULL, "Their items drop where they stood");
        String cmd = cf.getString("freeze.logout.command", "");
        String len = cmd == null || cmd.isBlank() ? "off" : cmd.replaceAll("^ban \\{player} (\\S+) .*$", "$1");
        List<String> lens = List.of("off", "1h", "12h", "1d", "3d", "7d");
        p.set(15, item(Material.DIAMOND_AXE, "&fBan if they log out frozen: &c" + len, List.of("&7LibertyBans temp ban.", "&8" + (cmd == null ? "" : cmd), "", "&eClick &7to change"), false), c -> {
            if (!canEdit(v)) return;
            String next = lens.get((Math.max(0, lens.indexOf(len)) + 1) % lens.size());
            cf.set("freeze.logout.command", next.equals("off") ? "" : "ban {player} " + next + " EvadeAC: logged out while frozen ({check})");
            saved(v, "freeze.logout.command (" + next + ")");
            drawSettings(p);
        });
        List<String> fc = new ArrayList<>(cf.getStringList("freeze.checks"));
        boolean mx = fc.contains("matrix");
        p.set(16, item(mx ? Material.LIME_DYE : Material.GRAY_DYE, "&fAlso freeze on Matrix alerts " + (mx ? "&aON" : "&7OFF"), "&7Matrix flags go to staff either way", "", "&eClick &7to switch"), c -> {
            if (!canEdit(v)) return;
            if (mx) fc.remove("matrix");
            else fc.add("matrix");
            cf.set("freeze.checks", fc);
            saved(v, "freeze.checks " + fc);
            drawSettings(p);
        });
        // ---- row 2: ghost + lure
        p.set(19, item(Material.GHAST_TEAR, "&f&lGhost watcher", List.of("&7" + (g.ghost == null ? "needs packetevents" : g.ghost.status())), true), null);
        toggle(p, 20, "ghost.enabled", "Ghost watcher", Material.ENDER_EYE, "Invisible watcher behind fighters");
        String w = cf.getString("ghost.watch", "fighters");
        List<String> ws = List.of("fighters", "suspects", "off");
        p.set(21, item(Material.ENDER_EYE, "&fWho gets a ghost: &e" + w, List.of("&7fighters = everyone in a PvP fight", "&7suspects = fighters with combat flags", "&7off = only /guard ghost", "", "&eClick &7to change"), false), c -> {
            if (!canEdit(v)) return;
            cf.set("ghost.watch", ws.get((ws.indexOf(w) + 1) % ws.size()));
            saved(v, "ghost.watch");
            drawSettings(p);
        });
        number(p, 22, "ghost.max-ghosts", "Most ghosts at once", Material.GLOWSTONE, 10, 1, 500, true);
        number(p, 23, "ghost.distance", "Ghost distance (blocks)", Material.LEAD, 0.2, 1.2, 4, false);
        number(p, 24, "ghost.burst-hits", "Facing hits for a burst", Material.IRON_SWORD, 1, 2, 20, true);
        number(p, 25, "ghost.lure-angle", "Lure angle (°)", Material.HAY_BLOCK, 5, 15, 80, true);
        // ---- row 3: alerts + lag
        p.set(28, item(Material.NOTE_BLOCK, "&f&lAlerts", List.of("&7How staff hear about flags"), true), null);
        toggle(p, 29, "alerts.sound", "Alert sound", Material.NOTE_BLOCK, "A soft ding with each alert");
        toggle(p, 30, "alerts.buttons", "Alert buttons", Material.STONE_BUTTON, "[TP] [Replay] [Lookup] on alerts");
        number(p, 31, "alerts.cooldown-seconds", "Same alert again after (s)", Material.CLOCK, 1, 0, 120, true);
        toggle(p, 32, "matrix.read-console", "Read Matrix alerts", Material.DISPENSER, "Matrix flags join the history");
        number(p, 33, "lag.min-tps", "Pause checks under TPS", Material.REDSTONE, 0.5, 10, 20, false);
        number(p, 34, "lag.max-ping", "Skip combat checks over ping", Material.COMPASS, 25, 100, 2000, true);
        // ---- row 4: smart freeze + presets
        List<String> modes = List.of("smart", "proof", "all", "off");
        String fm = cf.getString("freeze.mode", "smart");
        p.set(37, item(Material.COMPASS, "&fFreeze mode: &b" + fm, List.of("&7smart = proof, or several checks agree", "&7proof = only things the game can't do",
                "&7all = every alert (old way)", "&7off = never freeze", "", "&eClick &7to change"), false), c -> {
            if (!canEdit(v)) return;
            cf.set("freeze.mode", modes.get((Math.max(0, modes.indexOf(fm)) + 1) % modes.size()));
            saved(v, "freeze.mode");
            drawSettings(p);
        });
        number(p, 36, "freeze.min-confidence", "Confidence to freeze", Material.EXPERIENCE_BOTTLE, 0.05, 0.4, 1, false);
        number(p, 35, "freeze.max-ping", "No freeze above ping", Material.CLOCK, 25, 50, 1000, true);
        preset(p, 39, "Fair", Material.LIME_DYE, 0.9, 3, 0.8, 300);
        preset(p, 41, "Balanced", Material.YELLOW_DYE, 0.8, 2, 0.5, 250);
        preset(p, 43, "Strict", Material.RED_DYE, 0.65, 2, 0.35, 200);
        // ---- row 5: misc
        toggle(p, 47, "debug-console", "Debug lines in console", Material.COMMAND_BLOCK, "For testing; noisy");
        p.set(46, item(Material.WRITABLE_BOOK, "&fReload config.yml", "&7After editing the file by hand", "", "&cShift-click &7to reload"), c -> {
            if (!c.isShiftClick() || !canEdit(v)) return;
            v.performCommand("guard reload");
            click(v);
            drawSettings(p);
        });
        String dc = cf.getString("discord.channel", "");
        p.set(51, item(Material.QUARTZ, "&fDiscord alerts: " + (dc == null || dc.isBlank() ? "&7off" : "&a" + dc), "&7Set discord.channel in config.yml", "&7(a DiscordSRV channel name)"), null);
    }

    /** One click sets freeze confidence, evidence count, reach cancel margin and the ping limit together. */
    private void preset(Page p, int slot, String name, Material icon, double conf, int checks, double cancelMargin, int ping) {
        Player v = p.viewer;
        p.set(slot, item(icon, "&fPreset: &e" + name, List.of("&7Freeze confidence &f" + Math.round(conf * 100) + "%", "&7Checks that must agree &f" + checks,
                "&7Reach cancel margin &f" + cancelMargin, "&7Ping limit for freezes &f" + ping, "", "&cShift-click &7to apply"), false), c -> {
            if (!c.isShiftClick() || !canEdit(v)) return;
            var cf = g.getConfig();
            cf.set("freeze.mode", "smart");
            cf.set("freeze.min-confidence", conf);
            cf.set("freeze.min-checks", checks);
            cf.set("checks.reach.cancel-margin", cancelMargin);
            cf.set("freeze.max-ping", ping);
            saved(v, "preset " + name);
            drawSettings(p);
        });
    }

    private void toggle(Page p, int slot, String path, String name, Material icon, String what) {
        Player v = p.viewer;
        boolean b = g.getConfig().getBoolean(path, true);
        p.set(slot, item(b ? icon : Material.GRAY_DYE, "&f" + name + " " + (b ? "&aON" : "&cOFF"), List.of("&7" + what, "&8" + path, "", "&eClick &7to switch"), b), c -> {
            if (!canEdit(v)) return;
            g.getConfig().set(path, !b);
            saved(v, path + " = " + !b);
            if (p.live != null) p.live.run();
        });
    }

    private void number(Page p, int slot, String path, String name, Material icon, double step, double min, double max, boolean whole) {
        Player v = p.viewer;
        double cur = g.getConfig().getDouble(path);
        p.set(slot, item(icon, "&f" + name + " &e" + f1(cur), List.of("&8" + path, "", "&eLeft &7+" + f1(step) + "   &eRight &7-" + f1(step), "&eShift &7x5"), false), c -> {
            if (!canEdit(v)) return;
            double s = step * (c.isShiftClick() ? 5 : 1) * (c.isRightClick() ? -1 : 1);
            double nv = Math.max(min, Math.min(max, Math.round((cur + s) * 1000) / 1000.0));
            g.getConfig().set(path, whole ? (Object) (long) Math.round(nv) : (Object) nv);
            saved(v, path + " = " + f1(nv));
            if (p.live != null) p.live.run();
        });
    }

    // ================================================================ ban wave

    private void wave(Player v) {
        Page p = new Page(v, "Ban wave");
        p.live = () -> drawWave(p);
        drawWave(p);
        v.openInventory(p.inv);
        click(v);
    }

    private void drawWave(Page p) {
        Player v = p.viewer;
        p.clear();
        frame(p, "the control center", () -> home(v));
        var q = g.waveQueue();
        int[] inner = innerSlots();
        int k = 0;
        if (q == null || q.getKeys(false).isEmpty())
            p.set(22, item(Material.LIME_STAINED_GLASS_PANE, "&aThe wave is empty", "&7Queue someone from their page,", "&7or &f/guard wave add <player> [reason]"), null);
        else for (String key : q.getKeys(false)) {
            if (k >= inner.length) break;
            String name = q.getString(key + ".name", key);
            var off = Bukkit.getOfflinePlayerIfCached(name);
            List<String> lore = List.of("&7Reason &f" + q.getString(key + ".reason", "?"), "&7Queued by &f" + q.getString(key + ".by", "?"),
                    "&8" + HM.format(Instant.ofEpochMilli(q.getLong(key + ".at"))) + Alerts.tz(), "", "&eShift-click &7to take them off");
            ItemStack it = off != null ? head(name, off.getUniqueId(), "&c" + name, lore) : item(Material.SKELETON_SKULL, "&c" + name, lore, false);
            p.set(inner[k++], it, c -> {
                if (!c.isShiftClick()) return;
                run(v, "guard wave remove " + name, p);
            });
        }
        int n = q == null ? 0 : q.getKeys(false).size();
        p.set(53, item(Material.TNT, "&4&lRun the wave", List.of("&7Bans all " + n + " with:", "&8" + g.getConfig().getString("wave.command"), "&7Owner/admins only.", "", "&eShift-click &7twice to run"), false), c -> {
            if (!c.isShiftClick() || !canEdit(v)) return;
            if (!armed.remove(v.getUniqueId())) {
                armed.add(v.getUniqueId());
                v.sendMessage(Alerts.c("&4&lEvadeAC &8» &7Shift-click &fRun the wave &7again within 10 s to ban all " + n + "."));
                Bukkit.getScheduler().runTaskLater(g, () -> armed.remove(v.getUniqueId()), 200L);
                return;
            }
            v.closeInventory();
            v.performCommand("guard wave run confirm");
        });
    }

    private final Set<UUID> armed = new HashSet<>();

    // ================================================================ plumbing

    private void refresh() {
        for (Player v : Bukkit.getOnlinePlayers()) {
            if (v.getOpenInventory().getTopInventory().getHolder(false) instanceof Page p && p.live != null) p.live.run();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Page p)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != p.inv || !(e.getWhoClicked() instanceof Player v) || v != p.viewer) return;
        if (!EvadeGuard.staff(v)) {
            v.closeInventory();
            return;
        }
        var a = p.act.get(e.getRawSlot());
        if (a != null && realClick(e.getClick())) a.accept(e.getClick());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof Page) e.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        armed.remove(e.getPlayer().getUniqueId());
    }

    void closeAll() {
        for (Player v : Bukkit.getOnlinePlayers())
            if (v.getOpenInventory().getTopInventory().getHolder(false) instanceof Page) v.closeInventory();
    }
}


