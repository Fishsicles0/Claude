package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.FurnaceStartSmeltEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Small HCF extras from the top servers: chainmail and glistering melon recipes, faster smelting and brewing, more XP,
 * XP bottles, temporary cobwebs, head drops, sword kill trackers, lighter armour wear, no pearling through string, /mapkit.
 */
final class HcfPlus implements Listener {

    private final EvadeHCF hcf;
    private final NamespacedKey xpKey;
    private final Random rnd = new Random();

    HcfPlus(EvadeHCF hcf) {
        this.hcf = hcf;
        this.xpKey = new NamespacedKey(hcf, "bottled_xp");
    }

    void load() {
        nextMeteor = System.currentTimeMillis() + (6 + new Random().nextInt(5)) * 3600_000L;
        Bukkit.getScheduler().runTaskTimer(hcf, this::meteorTick, 20 * 60L, 20L);
        Bukkit.getScheduler().runTaskTimer(hcf, this::countMapMinutes, 20 * 60L, 20 * 60L);
        // chainmail from iron bars (otherwise Rogue and Mage gear only comes from crates)
        recipe("chain_helmet", Material.CHAINMAIL_HELMET, "BBB", "B B");
        recipe("chain_chestplate", Material.CHAINMAIL_CHESTPLATE, "B B", "BBB", "BBB");
        recipe("chain_leggings", Material.CHAINMAIL_LEGGINGS, "BBB", "B B", "B B");
        recipe("chain_boots", Material.CHAINMAIL_BOOTS, "B B", "B B");
        // a cheap glistering melon, so Healing pots fit the wart-to-potions loop
        NamespacedKey mk = new NamespacedKey(hcf, "easy_glistering_melon");
        if (Bukkit.getRecipe(mk) == null) {
            ShapelessRecipe r = new ShapelessRecipe(mk, new ItemStack(Material.GLISTERING_MELON_SLICE));
            r.addIngredient(Material.GOLD_NUGGET);
            r.addIngredient(Material.MELON_SLICE);
            Bukkit.addRecipe(r);
        }
    }

    private void recipe(String id, Material out, String... shape) {
        NamespacedKey k = new NamespacedKey(hcf, id);
        if (Bukkit.getRecipe(k) != null) return;
        ShapedRecipe r = new ShapedRecipe(k, new ItemStack(out));
        r.shape(shape);
        r.setIngredient('B', Material.IRON_BARS);
        Bukkit.addRecipe(r);
    }

    private boolean map(Location l) {
        return l != null && hcf.inMap(l);
    }

    // ---------------------------------------------------------------- smelting and brewing

    /** Furnaces cook 4x faster on the map. */
    @EventHandler(ignoreCancelled = true)
    public void onSmelt(FurnaceStartSmeltEvent e) {
        if (map(e.getBlock().getLocation())) e.setTotalCookTime(Math.max(1, e.getTotalCookTime() / 4));
    }

    /** Brewing stands take 10 seconds instead of 20. */
    @EventHandler(ignoreCancelled = true)
    public void onBrewStart(org.bukkit.event.block.BrewingStartEvent e) {
        if (map(e.getBlock().getLocation())) e.setBrewingTime(200);
    }

    // ---------------------------------------------------------------- XP

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOre(BlockBreakEvent e) {
        if (e.getExpToDrop() > 0 && map(e.getBlock().getLocation()) && e.getBlock().getType().name().endsWith("_ORE")) e.setExpToDrop(e.getExpToDrop() * 3);
    }

    // ---------------------------------------------------------------- kills: XP, heads, sword tracker

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onKill(PlayerDeathEvent e) {
        Player v = e.getEntity(), k = v.getKiller();
        if (k == null || k == v || !map(v.getLocation()) || e.getKeepInventory()) return;
        k.giveExp(50);
        String date = LocalDate.now().format(DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH));
        // the victim's head, signed
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta sm) {
            sm.setOwningPlayer(v);
            sm.displayName(EvadeHCF.c("&c" + v.getName() + "'s head").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            sm.lore(List.of(EvadeHCF.c("&7Killed by &f" + k.getName() + " &7on " + date).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)));
            head.setItemMeta(sm);
        }
        e.getDrops().add(head);
        // a kill line on the killer's sword or axe (last 5 kept)
        ItemStack w = k.getInventory().getItemInMainHand();
        String t = w.getType().name();
        if (t.endsWith("_SWORD") || t.endsWith("_AXE")) {
            ItemMeta im = w.getItemMeta();
            List<net.kyori.adventure.text.Component> lore = im.hasLore() ? new ArrayList<>(Objects.requireNonNull(im.lore())) : new ArrayList<>();
            lore.removeIf(c -> net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(c).startsWith("Kills: "));
            int kills = 1;
            Integer had = im.getPersistentDataContainer().get(new NamespacedKey(hcf, "kills"), PersistentDataType.INTEGER);
            if (had != null) kills += had;
            im.getPersistentDataContainer().set(new NamespacedKey(hcf, "kills"), PersistentDataType.INTEGER, kills);
            List<net.kyori.adventure.text.Component> lines = new ArrayList<>();
            for (var c : lore) if (net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(c).contains(" was slain by ")) lines.add(c);
            lore.removeAll(lines);
            lines.add(EvadeHCF.c("&c" + v.getName() + " &7was slain by &f" + k.getName() + "&7, " + date).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            while (lines.size() > 5) lines.remove(0);
            lore.add(EvadeHCF.c("&6Kills: &f" + kills).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            lore.addAll(lines);
            im.lore(lore);
            w.setItemMeta(im);
        }
    }

    // ---------------------------------------------------------------- armour, cobwebs, pearls

    /** Armour wears 30% slower on the map, so a Prot II set lasts a few fights. */
    @EventHandler(ignoreCancelled = true)
    public void onWear(PlayerItemDamageEvent e) {
        String t = e.getItem().getType().name();
        if (!(t.endsWith("_HELMET") || t.endsWith("_CHESTPLATE") || t.endsWith("_LEGGINGS") || t.endsWith("_BOOTS"))) return;
        if (!map(e.getPlayer().getLocation())) return;
        int d = e.getDamage(), keep = 0;
        for (int i = 0; i < d; i++) if (rnd.nextDouble() >= 0.3) keep++;
        if (keep == 0) e.setCancelled(true);
        else e.setDamage(keep);
    }

    /** Cobwebs placed outside a claim vanish after 30 seconds. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWeb(BlockPlaceEvent e) {
        Block b = e.getBlockPlaced();
        if (b.getType() != Material.COBWEB || !map(b.getLocation()) || hcf.claimAt(b.getLocation()) != null) return;
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (b.getType() == Material.COBWEB) b.setType(Material.AIR);
        }, 600L);
    }

    private static final Set<Material> STRING = EnumSet.of(Material.STRING, Material.TRIPWIRE, Material.TRIPWIRE_HOOK);

    /** No pearling through string or tripwire (the classic glitch into a base): the pearl comes back. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPearl(PlayerTeleportEvent e) {
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL || !map(e.getFrom())) return;
        Location a = e.getFrom().clone().add(0, 1, 0), b = e.getTo().clone().add(0, 1, 0);
        if (a.getWorld() != b.getWorld()) return;
        Vector step = b.toVector().subtract(a.toVector());
        double len = step.length();
        if (len < 0.01) return;
        step.normalize().multiply(0.25);
        Location c = a.clone();
        for (double d = 0; d <= len; d += 0.25, c.add(step))
            for (int dy = -1; dy <= 0; dy++)
                if (STRING.contains(c.getWorld().getBlockAt(c.getBlockX(), c.getBlockY() + dy, c.getBlockZ()).getType())) {
                    e.setCancelled(true);
                    e.getPlayer().getInventory().addItem(new ItemStack(Material.ENDER_PEARL));
                    e.getPlayer().setCooldown(Material.ENDER_PEARL, 0);
                    EvadeHCF.bad(e.getPlayer(), "Pearls can't pass through string. Your pearl was refunded.");
                    return;
                }
    }

    // ---------------------------------------------------------------- /bottle

    private static int xpFor(int level) {
        if (level <= 16) return level * level + 6 * level;
        if (level <= 31) return (int) (2.5 * level * level - 40.5 * level + 360);
        return (int) (4.5 * level * level - 162.5 * level + 2220);
    }

    private static int toNext(int level) {
        return level <= 15 ? 2 * level + 7 : level <= 30 ? 5 * level - 38 : 9 * level - 158;
    }

    void bottle(Player p) {
        int total = xpFor(p.getLevel()) + Math.round(p.getExp() * toNext(p.getLevel()));
        if (total <= 0) {
            EvadeHCF.bad(p, "You have no XP to bottle.");
            return;
        }
        if (p.getInventory().firstEmpty() < 0) {
            EvadeHCF.bad(p, "Make room in your inventory first.");
            return;
        }
        int levels = p.getLevel();
        p.setLevel(0);
        p.setExp(0);
        p.setTotalExperience(0);
        ItemStack it = new ItemStack(Material.EXPERIENCE_BOTTLE);
        ItemMeta im = it.getItemMeta();
        im.displayName(EvadeHCF.c("&a&lBottled XP &7(" + levels + " levels)").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        im.lore(List.of(EvadeHCF.c("&7" + total + " XP. Right-click to drink it.").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false),
                EvadeHCF.c("&7Bottled by &f" + p.getName()).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)));
        im.getPersistentDataContainer().set(xpKey, PersistentDataType.INTEGER, total);
        im.setEnchantmentGlintOverride(true);
        it.setItemMeta(im);
        p.getInventory().addItem(it);
        EvadeHCF.msg(p, "Bottled &a" + levels + " levels&7. It drops if you die, so spend it or stash it.");
        p.playSound(p.getLocation(), Sound.ITEM_BOTTLE_FILL, 1f, 1f);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrink(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack it = e.getItem();
        if (it == null || it.getType() != Material.EXPERIENCE_BOTTLE || !it.hasItemMeta()) return;
        Integer xp = it.getItemMeta().getPersistentDataContainer().get(xpKey, PersistentDataType.INTEGER);
        if (xp == null) return;
        e.setCancelled(true);
        it.setAmount(it.getAmount() - 1);
        e.getPlayer().giveExp(xp);
        e.getPlayer().playSound(e.getPlayer().getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
    }

    // ---------------------------------------------------------------- login streak (/daily)

    private org.bukkit.configuration.file.YamlConfiguration streaks;
    private java.io.File streakFile;

    /** Claiming /daily on back-to-back days builds a streak: every 7th day gives a Rare key. Missing a day resets it. */
    void dailyStreak(Player p) {
        if (streaks == null) {
            streakFile = new java.io.File(hcf.getDataFolder(), "streaks.yml");
            streaks = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(streakFile);
        }
        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneId.of("America/New_York"));
        String b = p.getUniqueId().toString();
        String last = streaks.getString(b + ".last");
        int n = streaks.getInt(b + ".streak", 0);
        if (today.toString().equals(last)) return;
        n = today.minusDays(1).toString().equals(last) ? n + 1 : 1;
        streaks.set(b + ".last", today.toString());
        streaks.set(b + ".streak", n);
        streaks.set(b + ".best", Math.max(n, streaks.getInt(b + ".best", 0)));
        try {
            streaks.save(streakFile);
        } catch (java.io.IOException ignored) {
        }
        if (n % 7 == 0) {
            hcf.spawnExtras.giveKey(p, 1, 1, n + "-day login streak");
            if (n >= 30) EvadeHCF.hcfCast(EvadeHCF.c("&6&lSTREAK &f" + p.getName() + " &7has claimed /daily &6" + n + " days in a row&7!"));
        }
        EvadeHCF.msg(p, "Login streak: &6" + n + " day" + (n == 1 ? "" : "s") + "&7. " + (n % 7 == 0 ? "&aBonus Rare key!" : "Day &f" + ((n / 7 + 1) * 7) + " &7gives a Rare key.") + " &8(miss a day and it resets)");
    }

    // ---------------------------------------------------------------- /claim mailbox (H91)

    private org.bukkit.configuration.file.YamlConfiguration mail;
    private java.io.File mailFile;

    private org.bukkit.configuration.file.YamlConfiguration mail() {
        if (mail == null) {
            mailFile = new java.io.File(hcf.getDataFolder(), "mailbox.yml");
            mail = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(mailFile);
        }
        return mail;
    }

    @SuppressWarnings("unchecked")
    private List<ItemStack> box(UUID u) {
        List<ItemStack> out = new ArrayList<>();
        long cut = System.currentTimeMillis() - 7L * 24 * 3600_000L;
        for (Object o : mail().getList(u + ".items", List.of())) if (o instanceof ItemStack it) out.add(it);
        if (mail().getLong(u + ".since", System.currentTimeMillis()) < cut) out.clear(); // rewards wait 7 days
        return out;
    }

    private void saveBox(UUID u, List<ItemStack> items) {
        mail().set(u + ".items", items.isEmpty() ? null : items);
        mail().set(u + ".since", items.isEmpty() ? null : System.currentTimeMillis());
        try {
            mail().save(mailFile);
        } catch (java.io.IOException ignored) {
        }
    }

    /** Gives reward items; whatever doesn't fit goes to the /claim mailbox instead of the floor. */
    void give(Player p, List<ItemStack> items) {
        List<ItemStack> left = new ArrayList<>(p.getInventory().addItem(items.toArray(new ItemStack[0])).values());
        if (left.isEmpty()) return;
        List<ItemStack> b = box(p.getUniqueId());
        b.addAll(left);
        saveBox(p.getUniqueId(), b);
        EvadeHCF.msg(p, "Your inventory is full: &f" + left.size() + " &7reward stack" + (left.size() == 1 ? "" : "s") + " went to your mailbox. &f/claim &7in your claim or at spawn.");
    }

    void claim(org.bukkit.command.CommandSender s) {
        if (!(s instanceof Player p)) return;
        List<ItemStack> b = box(p.getUniqueId());
        if (b.isEmpty()) {
            EvadeHCF.msg(p, "Your mailbox is empty. Rewards that don't fit in your inventory wait here for 7 days.");
            return;
        }
        Team own = hcf.claimAt(p.getLocation());
        boolean ok = hcf.inSafezone(p.getLocation()) || own != null && own == hcf.team(p) || !hcf.inMap(p.getLocation());
        if (!ok || hcf.tagged(p)) {
            EvadeHCF.bad(p, "Use /claim in your own claim or at spawn, out of combat.");
            return;
        }
        List<ItemStack> left = new ArrayList<>(p.getInventory().addItem(b.toArray(new ItemStack[0])).values());
        saveBox(p.getUniqueId(), left);
        EvadeHCF.msg(p, "Collected &f" + (b.size() - left.size()) + " &7stack" + (b.size() - left.size() == 1 ? "" : "s") + (left.isEmpty() ? "." : ". &f" + left.size() + " &7still waiting: make room and /claim again."));
    }

    // ---------------------------------------------------------------- Gulag (H97)

    private org.bukkit.configuration.file.YamlConfiguration gulagData;
    private java.io.File gulagFile;
    private UUID gulagWaiting;
    private long gulagSince;

    private org.bukkit.configuration.file.YamlConfiguration gulag() {
        if (gulagData == null) {
            gulagFile = new java.io.File(hcf.getDataFolder(), "gulag.yml");
            gulagData = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(gulagFile);
        }
        String map = String.valueOf(hcf.sotwEnd);
        if (!map.equals(gulagData.getString("map"))) { // a new map: everyone gets their one Gulag back
            gulagData.set("map", map);
            gulagData.set("used", new ArrayList<String>());
            gulagData.set("mins", null);     // MOTW minutes are per map
            gulagData.set("diamonds", null); // Miner diamond count is per map
        }
        return gulagData;
    }

    /** Diamonds mined this map (Miner class rewards). */
    int mapDiamonds(UUID u) {
        return gulag().getInt("diamonds." + u);
    }

    int addDiamond(UUID u) {
        int n = mapDiamonds(u) + 1;
        gulag().set("diamonds." + u, n);
        return n;
    }

    /**
     * Your first death of the map: you wait up to 90 s in KitPvP for the next deathbanned player. Win the 1v1 and the
     * deathban is gone (the team's DTR stays lost). Nobody comes, or you lose: the normal deathban.
     */
    // ---------------------------------------------------------------- MOTW (middle-of-the-week protection)

    /** Minutes each player has spent on the HCF map this map, counted once a minute (saved with the Gulag file). */
    void countMapMinutes() {
        World w = hcf.world();
        if (w == null) return;
        boolean any = false;
        for (Player p : w.getPlayers()) {
            String k = "mins." + p.getUniqueId();
            gulag().set(k, gulag().getInt(k) + 1);
            any = true;
        }
        if (any) try { gulagData.save(gulagFile); } catch (java.io.IOException ignored) { }
    }

    long meteorSecs() {
        return Math.max(0, (nextMeteor - System.currentTimeMillis()) / 1000);
    }

    boolean meteorLive() {
        return impactAt > 0;
    }

    boolean huntLive() {
        return huntChest != null;
    }

    static long huntSecs() {
        return EventsPlus.secsUntil(List.of("17:00"), java.time.ZoneId.of("America/New_York"));
    }

    /** "live, ends in 4h 40m" during the MOTW window, "opens in 20m" before it. */
    static String motwState() {
        var et = java.time.ZonedDateTime.now(java.time.ZoneId.of("America/New_York"));
        if (motwWindow()) return "&alive&7, ends in &f" + EvadeHCF.time(java.time.Duration.between(et, et.withHour(17).withMinute(0).withSecond(0)).getSeconds());
        var open = et.with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.MONDAY)).withHour(12).withMinute(0).withSecond(0).withNano(0);
        if (!open.isAfter(et)) open = open.plusWeeks(1);
        return "&7opens in &f" + EvadeHCF.time(java.time.Duration.between(et, open).getSeconds());
    }

    static boolean motwWindow() {
        var et = java.time.ZonedDateTime.now(java.time.ZoneId.of("America/New_York"));
        return et.getDayOfWeek() == java.time.DayOfWeek.MONDAY && et.getHour() >= 12 && et.getHour() < 17;
    }

    /**
     * Monday 12:00-17:00 ET: a player with under 5 hours on this map gets one fresh 30-minute PvP timer, once per map,
     * so people who join mid-map get a fair start.
     */
    void motw(Player p) {
        if (!motwWindow() || hcf.sotw() || hcf.eotw || hcf.staff(p)) return;
        String u = p.getUniqueId().toString();
        List<String> used = new ArrayList<>(gulag().getStringList("motw"));
        if (used.contains(u) || gulag().getInt("mins." + u) >= 300) return;
        Integer left = hcf.pvpTimer.get(p.getUniqueId());
        if (left != null && left >= 30 * 60) return;
        used.add(u);
        gulag().set("motw", used);
        try { gulagData.save(gulagFile); } catch (java.io.IOException ignored) { }
        hcf.pvpTimer.put(p.getUniqueId(), 30 * 60);
        EvadeHCF.msg(p, "&a&lMOTW &7Late to the map? You get a fresh &a30 minute PvP timer &7(once per map). &f/pvp enable &7to drop it.");
    }

    void gulagOffer(Player p) {
        if (hcf.kitpvp == null || !hcf.kitpvp.ready() || hcf.kitpvp.duels == null) return;
        List<String> used = new ArrayList<>(gulag().getStringList("used"));
        if (used.contains(p.getUniqueId().toString())) return;
        used.add(p.getUniqueId().toString());
        gulag().set("used", used);
        try {
            gulagData.save(gulagFile);
        } catch (java.io.IOException ignored) {
        }
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (!p.isOnline() || hcf.banLeft(p.getUniqueId()) <= 0) return;
            Player o = gulagWaiting == null ? null : Bukkit.getPlayer(gulagWaiting);
            if (o != null && o != p && o.isOnline() && hcf.banLeft(o.getUniqueId()) > 0 && System.currentTimeMillis() - gulagSince < 90_000L) {
                gulagWaiting = null;
                java.util.function.Consumer<Player> win = w -> {
                    hcf.deathban.remove(w.getUniqueId());
                    EvadeHCF.msg(w, "&a&lGULAG WON! &7Your deathban is gone. &f/hcf join &7to go back (empty inventory, your team's DTR stays lost).");
                    EvadeHCF.hcfCast(EvadeHCF.c("&4&lGULAG &f" + w.getName() + " &7fought their way out of the Gulag."));
                };
                if (hcf.kitpvp.duels.gulag(o, p, win)) {
                    for (Player x : List.of(o, p)) EvadeHCF.msg(x, "&4&lGULAG &7Win this 1v1 to skip your deathban. Lose and it stands.");
                    return;
                }
            }
            gulagWaiting = p.getUniqueId();
            gulagSince = System.currentTimeMillis();
            EvadeHCF.msg(p, "&4&lGULAG &7Your first death this map: if another deathbanned player shows up in the next &f90 s&7, you fight them 1v1. Win and your deathban is gone.");
            UUID me = p.getUniqueId();
            Bukkit.getScheduler().runTaskLater(hcf, () -> {
                if (me.equals(gulagWaiting)) {
                    gulagWaiting = null;
                    Player q = Bukkit.getPlayer(me);
                    if (q != null) EvadeHCF.msg(q, "&4&lGULAG &7Nobody came in time, so the normal deathban stands. Play KitPvP: each kill takes a minute off.");
                }
            }, 90 * 20L);
        }, 60L);
    }

    // ---------------------------------------------------------------- Treasure Hunt (H90)

    private Block huntChest;
    private long huntStart;
    private int huntBox, huntBx, huntBz;
    private String huntDay = "";

    private void huntTick(long now) {
        var et = java.time.ZonedDateTime.now(java.time.ZoneId.of("America/New_York"));
        // 17:00 ET, or as soon after as the event gap allows (until 17:59)
        if (huntChest == null && et.getHour() == 17 && !huntDay.equals(et.toLocalDate().toString()) && hcf.autoEventOk()) {
            huntDay = et.toLocalDate().toString();
            hcf.autoEventStarted();
            treasure(null);
        }
        if (huntChest == null) return;
        long sec = (now - huntStart) / 1000;
        if (huntChest.getType() != Material.CHEST || sec > 30 * 60) {
            if (huntChest.getType() == Material.CHEST) {
                huntChest.setType(Material.AIR, false);
                EvadeHCF.hcfCast(EvadeHCF.c("&e&lTREASURE HUNT &7Nobody found it. The chest crumbles away."));
            }
            huntChest = null;
            return;
        }
        int stage = sec < 300 ? 0 : 1 + (int) ((sec - 300) / 180);
        int want = stage == 0 ? 0 : Math.max(40, 200 - (stage - 1) * 20);
        if (stage > 0 && want != huntBox) {
            huntBox = want;
            Random r = new Random();
            // a box of huntBox around the chest, with the chest somewhere inside it (not in the middle)
            huntBx = huntChest.getX() - r.nextInt(huntBox - 8) - 4;
            huntBz = huntChest.getZ() - r.nextInt(huntBox - 8) - 4;
            EvadeHCF.hcfCast(EvadeHCF.c("&e&lTREASURE HUNT &7The chest is between &fx " + huntBx + " &7and &f" + (huntBx + huntBox) + "&7, &fz " + huntBz + " &7and &f" + (huntBz + huntBox) + "&7."));
        }
    }

    /** Hides a chest in the warzone and narrows down where it is: North or South first, then a shrinking box. */
    void treasure(org.bukkit.command.CommandSender by) {
        World w = hcf.world();
        if (w == null) return;
        if (huntChest != null) {
            if (by != null) EvadeHCF.bad(by, "A treasure hunt is already on.");
            return;
        }
        Random r = new Random();
        for (int tries = 0; tries < 80; tries++) {
            int R = Math.max(150, hcf.warzoneRadius - 10);
            int x = r.nextInt(R * 2) - R, z = r.nextInt(R * 2) - R;
            if (Math.abs(x) < 60 && Math.abs(z) < 60 || Math.abs(x) < 6 || Math.abs(z) < 6) continue;
            Location l = new Location(w, x, 64, z);
            if (hcf.inSafezone(l) || hcf.claimAt(l) != null) continue;
            Block top = w.getHighestBlockAt(x, z);
            if (top.isLiquid()) continue;
            Block b = top.getRelative(0, 1, 0);
            b.setType(Material.CHEST, false);
            if (b.getState() instanceof org.bukkit.block.Chest ch) {
                ch.customName(EvadeHCF.c("&e&lTreasure"));
                ch.update();
                var inv = ((org.bukkit.block.Chest) b.getState()).getBlockInventory();
                inv.setItem(13, SpawnShops.voucher(1));
                Material[] gear = {Material.DIAMOND_HELMET, Material.DIAMOND_BOOTS, Material.DIAMOND_LEGGINGS, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_SWORD};
                ItemStack g = new ItemStack(gear[r.nextInt(gear.length)]);
                ItemMeta gm = g.getItemMeta();
                gm.addEnchant(g.getType() == Material.DIAMOND_SWORD ? Enchantment.SHARPNESS : Enchantment.PROTECTION, 2, true);
                gm.addEnchant(Enchantment.UNBREAKING, 3, true);
                g.setItemMeta(gm);
                inv.setItem(11, g);
                inv.setItem(15, new ItemStack(Material.ENDER_PEARL, 8));
                inv.setItem(22, new ItemStack(Material.GOLDEN_APPLE, 4));
            }
            huntChest = b;
            huntFound = false;
            huntStart = System.currentTimeMillis();
            huntBox = 0;
            EvadeHCF.hcfCast(EvadeHCF.c("&e&m        &r &e&lTREASURE HUNT &e&m        "));
            EvadeHCF.hcfCast(EvadeHCF.c(" &7A chest with a &9Rare key &7and diamond gear is hidden in the &fwarzone&7, somewhere to the &f" + (z < 0 ? "NORTH" : "SOUTH") + "&7."));
            EvadeHCF.hcfCast(EvadeHCF.c(" &7In 5 minutes you get a 200x200 box, then it shrinks every 3 minutes."));
            EvadeHCF.discord(":moneybag: Treasure Hunt: a chest is hidden in the HCF warzone (" + (z < 0 ? "north" : "south") + ").");
            if (by != null) EvadeHCF.msg(by, "Treasure hidden at " + x + ", " + b.getY() + ", " + z + ".");
            return;
        }
        if (by != null) EvadeHCF.bad(by, "No spot found for the treasure.");
    }

    @EventHandler(ignoreCancelled = true)
    public void onTreasure(org.bukkit.event.inventory.InventoryOpenEvent e) {
        if (huntChest == null || !(e.getInventory().getHolder() instanceof org.bukkit.block.Chest ch) || !ch.getBlock().equals(huntChest)) return;
        if (e.getPlayer() instanceof Player p && !huntFound) {
            huntFound = true;
            EvadeHCF.hcfCast(EvadeHCF.c("&e&lTREASURE HUNT &f" + p.getName() + " &7found the treasure at &f" + huntChest.getX() + ", " + huntChest.getZ() + "&7!"));
            if (hcf.eventsMax != null) hcf.eventsMax.won("treasure", "Treasure Hunt", hcf.team(p), p, null);
        }
    }

    private boolean huntFound;

    @EventHandler(ignoreCancelled = true)
    public void onTreasureEmpty(org.bukkit.event.inventory.InventoryCloseEvent e) {
        if (huntChest == null || !(e.getInventory().getHolder() instanceof org.bukkit.block.Chest ch) || !ch.getBlock().equals(huntChest)) return;
        if (!e.getInventory().isEmpty()) return;
        huntChest.setType(Material.AIR, false);
        huntChest = null;
        huntFound = false;
    }

    // ---------------------------------------------------------------- /free

    void free(org.bukkit.command.CommandSender s) {
        String[] l = {
                "&4&m          &r &c&lEVERYTHING IS EARNED &4&m          ",
                " &7Evade Network has &fno store&7. Nothing here is for sale, ever.",
                " &c&lHCF",
                "  &8• &f/daily &7a Common key every day, a Rare key every 7-day streak",
                "  &8• &7Playtime: a Common key every hour you're active",
                "  &8• &7KOTH, Citadel, Conquest, Stairway, Destroy the Core: keys, shards, lives",
                "  &8• &7Care packages in the wilderness",
                "  &8• &7Lives: earn them in events, or &f/lives send &7to a friend",
                " &c&lKitPvP",
                "  &8• &7Kills give coins and XP (shared by damage), assists too",
                "  &8• &7Daily quests, levels, arena events every few minutes",
                "  &8• &7Kit mastery and the event trophy are earned in the fight",
                " &c&lPractice",
                "  &8• &7Win duels for coins, climb ranked ELO, tiers and divisions",
                " &c&lCosmetics",
                "  &8• &7Playtime ranks unlock chat colours and tags (&f/rank&7)",
                "  &8• &7Evade Client capes and tags go to contest winners",
                " &7See times with &f/schedule&7."};
        for (String x : l) s.sendMessage(EvadeHCF.c(x));
    }

    // ---------------------------------------------------------------- meteor shower (H86)

    Location meteorAt;
    private long nextMeteor, impactAt, meteorGone;
    private final List<Block> meteorOres = new ArrayList<>();
    /** Every block the meteor changed, as it was before: put back after 45 minutes so no scars build up. */
    private final Map<Block, org.bukkit.block.data.BlockData> meteorLog = new LinkedHashMap<>();
    private static final Material[] SHELL = {Material.MAGMA_BLOCK, Material.OBSIDIAN, Material.COBBLESTONE};

    /** On a restart: fill the meteor crater back in and take away an unfound treasure chest. */
    void shutdown() {
        for (Map.Entry<Block, org.bukkit.block.data.BlockData> en : meteorLog.entrySet()) en.getKey().setBlockData(en.getValue(), false);
        meteorLog.clear();
        if (huntChest != null && huntChest.getType() == Material.CHEST) {
            if (huntChest.getState() instanceof org.bukkit.block.Chest ch) ch.getBlockInventory().clear();
            huntChest.setType(Material.AIR, false);
        }
    }

    private void meteorTick() {
        long now = System.currentTimeMillis();
        if (impactAt > 0) {
            long left = (impactAt - now) / 1000;
            if (left == 60 || left == 30 || left == 10) EvadeHCF.hcfCast(EvadeHCF.c("&6&lMETEOR &7impact in &f" + left + "s &7at &f" + meteorAt.getBlockX() + ", " + meteorAt.getBlockZ()));
            if (now >= impactAt) {
                impactAt = 0;
                impact();
            }
            return;
        }
        if (meteorGone > 0 && now >= meteorGone) {
            meteorGone = 0;
            for (Map.Entry<Block, org.bukkit.block.data.BlockData> en : meteorLog.entrySet()) en.getKey().setBlockData(en.getValue(), false);
            meteorLog.clear();
            meteorOres.clear();
            EvadeHCF.hcfCast(EvadeHCF.c("&6&lMETEOR &7The crater has filled back in."));
            meteorAt = null;
        }
        huntTick(now);
        if (now >= nextMeteor) {
            if (hcf.autoEventOk()) {
                nextMeteor = now + (6 + new Random().nextInt(5)) * 3600_000L;
                hcf.autoEventStarted();
                meteor(null);
            } else nextMeteor = now + 20 * 60_000L; // try again in 20 minutes
        }
    }

    /** Picks a wilderness spot 400 to 900 blocks out (inside the border, never in a claim or on a road) and warns for 2 minutes. */
    void meteor(org.bukkit.command.CommandSender by) {
        World w = hcf.world();
        if (w == null || impactAt > 0) {
            if (by != null) EvadeHCF.bad(by, "A meteor is already on its way.");
            return;
        }
        Random r = new Random();
        int hi = Math.min(900, hcf.borderRadius - 30), lo = Math.min(400, hi - 50);
        lo = Math.max(lo, hcf.warzoneRadius + 20);
        for (int tries = 0; tries < 60; tries++) {
            double a = r.nextDouble() * Math.PI * 2, d = lo + r.nextDouble() * Math.max(10, hi - lo);
            int x = (int) (Math.cos(a) * d), z = (int) (Math.sin(a) * d);
            boolean clear = true;
            for (int dx = -10; dx <= 10 && clear; dx += 5)
                for (int dz = -10; dz <= 10 && clear; dz += 5) if (hcf.claimAt(new Location(w, x + dx, 64, z + dz)) != null) clear = false;
            if (!clear || Math.abs(x) < 12 || Math.abs(z) < 12) continue; // the roads run along the axes
            int y = w.getHighestBlockYAt(x, z);
            if (w.getBlockAt(x, y, z).isLiquid()) continue;
            meteorAt = new Location(w, x + 0.5, y, z + 0.5);
            impactAt = System.currentTimeMillis() + 120_000L;
            EvadeHCF.hcfCast(EvadeHCF.c("&6&m        &r &6&lMETEOR SHOWER &6&m        "));
            EvadeHCF.hcfCast(EvadeHCF.c(" &7A meteor will hit &f" + x + ", " + z + " &7in &f2 minutes&7. Its core is full of ore. First come, first served."));
            EvadeHCF.discord(":comet: A meteor will hit the HCF map at " + x + ", " + z + " in 2 minutes.");
            for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.ENTITY_WITHER_AMBIENT, 0.5f, 0.6f);
            if (by != null) EvadeHCF.msg(by, "Meteor coming down at " + x + ", " + z + ".");
            return;
        }
        if (by != null) EvadeHCF.bad(by, "Couldn't find open wilderness for a meteor.");
    }

    private void impact() {
        World w = meteorAt.getWorld();
        Random r = new Random();
        int cx = meteorAt.getBlockX(), cy = meteorAt.getBlockY(), cz = meteorAt.getBlockZ();
        w.createExplosion(meteorAt, 0f, false, false);
        w.spawnParticle(Particle.EXPLOSION_EMITTER, meteorAt, 4, 2, 1, 2);
        w.playSound(meteorAt, Sound.ENTITY_GENERIC_EXPLODE, 6f, 0.5f);
        for (Player p : w.getPlayers()) if (p.getLocation().distanceSquared(meteorAt) < 64 * 64) p.playSound(p.getLocation(), Sound.ENTITY_DRAGON_FIREBALL_EXPLODE, 1f, 0.6f);
        // crater: a bowl of radius 6 carved out, then a rock of radius 3 sitting in it
        int R = 6;
        for (int dx = -R; dx <= R; dx++)
            for (int dz = -R; dz <= R; dz++)
                for (int dy = -R; dy <= 4; dy++) {
                    double d = Math.sqrt(dx * dx + dz * dz + (dy < 0 ? dy * dy * 1.6 : 0));
                    if (d > R) continue;
                    Block b = w.getBlockAt(cx + dx, cy + dy, cz + dz);
                    if (b.getType() == Material.BEDROCK || b.getType() == Material.CHEST || hcf.claimAt(b.getLocation()) != null) continue;
                    meteorLog.putIfAbsent(b, b.getBlockData());
                    b.setType(Material.AIR, false);
                }
        int ry = cy - 3;
        double[] cut = {0.05, 0.30, 0.55, 0.90}; // emerald, diamond, gold, iron (else plain shell)
        Material[] ore = {Material.EMERALD_ORE, Material.DIAMOND_ORE, Material.GOLD_ORE, Material.IRON_ORE};
        for (int dx = -4; dx <= 4; dx++)
            for (int dz = -4; dz <= 4; dz++)
                for (int dy = -4; dy <= 4; dy++) {
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (d > 4.2) continue;
                    Block b = w.getBlockAt(cx + dx, ry + dy, cz + dz);
                    if (b.getType() == Material.BEDROCK || b.getType() == Material.CHEST || hcf.claimAt(b.getLocation()) != null) continue;
                    meteorLog.putIfAbsent(b, b.getBlockData());
                    if (d <= 3) {
                        double roll = r.nextDouble();
                        Material m = Material.STONE;
                        for (int i = 0; i < cut.length; i++)
                            if (roll < cut[i]) {
                                m = ore[i];
                                break;
                            }
                        b.setType(m, false);
                        if (m != Material.STONE) meteorOres.add(b);
                    } else b.setType(SHELL[r.nextInt(SHELL.length)], false);
                }
        EvadeHCF.hcfCast(EvadeHCF.c("&6&lMETEOR &7has landed at &f" + cx + ", " + cy + ", " + cz + "&7! The crater fills back in after &f45 minutes&7."));
        meteorGone = System.currentTimeMillis() + 45 * 60_000L;
    }

    // ---------------------------------------------------------------- anti-clean

    /** side -> {the side it is fighting, until when}. A side is a team id, or a player's id when they have no team. */
    private final Map<String, Map.Entry<String, Long>> fights = new HashMap<>();
    static final long CLEAN_MS = 45_000L;

    private String side(Player p) {
        Team t = hcf.team(p);
        return t != null ? "t:" + t.id : "p:" + p.getUniqueId();
    }

    /**
     * Anti-clean: once two sides are fighting, a third can't hit either of them (or be hit by them) for 45 seconds.
     * Every hit between the two refreshes the timer.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClean(org.bukkit.event.entity.EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player v)) return;
        Player a = EvadeHCF.attacker(e.getDamager());
        if (a == null || a == v || !map(v.getLocation())) return;
        String sa = side(a), sv = side(v);
        if (sa.equals(sv)) return;
        long now = System.currentTimeMillis();
        Map.Entry<String, Long> fa = fights.get(sa), fv = fights.get(sv);
        boolean aBusy = fa != null && fa.getValue() > now && !fa.getKey().equals(sv);
        boolean vBusy = fv != null && fv.getValue() > now && !fv.getKey().equals(sa);
        if (aBusy || vBusy) {
            e.setCancelled(true);
            a.sendActionBar(EvadeHCF.c(vBusy ? "&cAnti-clean: " + v.getName() + " is already in a fight with another team." : "&cAnti-clean: finish your own fight first."));
            return;
        }
        fights.put(sa, Map.entry(sv, now + CLEAN_MS));
        fights.put(sv, Map.entry(sa, now + CLEAN_MS));
        if (fights.size() > 500) fights.values().removeIf(x -> x.getValue() < now);
    }

    // ---------------------------------------------------------------- crate gear

    /** Crate armour and weapons are marked: they can't be repaired in an anvil, so crates don't replace the grind. */
    static void markCrateGear(EvadeHCF hcf, ItemStack it) {
        if (it == null || it.getType().getMaxDurability() <= 0 || !it.hasItemMeta() && it.getItemMeta() == null) return;
        ItemMeta im = it.getItemMeta();
        im.getPersistentDataContainer().set(new NamespacedKey(hcf, "crate_gear"), PersistentDataType.BYTE, (byte) 1);
        List<net.kyori.adventure.text.Component> lore = im.hasLore() ? new ArrayList<>(Objects.requireNonNull(im.lore())) : new ArrayList<>();
        lore.add(EvadeHCF.c("&8Crate gear: can't be repaired").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        im.lore(lore);
        it.setItemMeta(im);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRepair(org.bukkit.event.inventory.PrepareAnvilEvent e) {
        ItemStack a = e.getInventory().getItem(0), b = e.getInventory().getItem(1);
        if (a == null || b == null || !a.hasItemMeta() || b.getType() == Material.ENCHANTED_BOOK) return;
        if (a.getItemMeta().getPersistentDataContainer().has(new NamespacedKey(hcf, "crate_gear"), PersistentDataType.BYTE)) e.setResult(null);
    }

    // ---------------------------------------------------------------- /mapkit

    void mapkit(org.bukkit.command.CommandSender s) {
        StringBuilder sb = new StringBuilder("&c&lMAP KIT &8» &7this map's limits");
        List<String> caps = new ArrayList<>(), off = new ArrayList<>();
        for (Map.Entry<Enchantment, Integer> e : hcf.enchantCaps.entrySet()) {
            String n = e.getKey().getKey().getKey().replace('_', ' ');
            n = Character.toUpperCase(n.charAt(0)) + n.substring(1);
            if (e.getValue() <= 0) off.add(n);
            else caps.add(n + " " + roman(e.getValue()));
        }
        Collections.sort(caps);
        Collections.sort(off);
        sb.append("\n &8• &7Highest enchants: &f").append(String.join("&7, &f", caps));
        sb.append("\n &8• &7Removed: &c").append(String.join("&7, &c", off));
        sb.append("\n &8• &7Banned potions: &cStrength II&7, &cInvisibility&7, &cTurtle Master&7, &cSlow Falling");
        sb.append("\n &8• &7Golden apple cooldown &f").append(hcf.getConfig().getInt("golden-apple-cooldown-seconds", 60)).append("s&7, god apple &f")
                .append(hcf.getConfig().getInt("enchanted-golden-apple-cooldown-seconds", 3600) / 60).append(" min");
        sb.append("\n &8• &7Deathban &f").append(hcf.banRule()).append("&7, KOTH cap &f2 min");
        sb.append("\n &8• &7Chainmail: craft it from iron bars. Glistering melon: 1 gold nugget + 1 melon slice.");
        s.sendMessage(EvadeHCF.c(sb.toString()));
    }

    private static String roman(int n) {
        return switch (n) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            default -> String.valueOf(n);
        };
    }
}
