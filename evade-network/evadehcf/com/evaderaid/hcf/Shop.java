package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

import java.util.*;

/**
 * Things that keep a map going without anything for sale:
 * shards earned by active playtime, kills and KOTHs, spent at the Merchant;
 * an AFK kick; and care packages that drop in the wilderness.
 */
final class Shop implements Listener {
    private final EvadeHCF hcf;
    final Map<UUID, Integer> shards = new HashMap<>();
    private final Map<UUID, Long> lastActive = new HashMap<>();
    private final Map<UUID, Integer> activeSecs = new HashMap<>();
    private final Map<String, Long> killPair = new HashMap<>();
    private final int perMinutes, perPlaytime, perKill, perKoth, afkKickMin, packageMin, packageMinPlayers;
    private long nextPackage;
    private Location packageAt;
    private int tick;

    record Offer(Material icon, String name, int cost, java.util.function.Supplier<ItemStack[]> give) {
    }

    final List<Offer> offers = new ArrayList<>();

    Shop(EvadeHCF hcf) {
        this.hcf = hcf;
        var c = hcf.getConfig();
        perMinutes = Math.max(1, c.getInt("shards.playtime-minutes", 5));
        perPlaytime = c.getInt("shards.per-playtime", 1);
        perKill = c.getInt("shards.per-kill", 3);
        perKoth = c.getInt("shards.per-koth", 25);
        afkKickMin = c.getInt("afk-kick-minutes", 15);
        packageMin = c.getInt("care-package.every-minutes", 45);
        packageMinPlayers = c.getInt("care-package.min-players", 4);
        nextPackage = System.currentTimeMillis() + packageMin * 60_000L;
        YamlConfiguration y = hcf.pendingKoth;
        if (y != null) {
            ConfigurationSection s = y.getConfigurationSection("shards");
            if (s != null) for (String k : s.getKeys(false)) shards.put(UUID.fromString(k), s.getInt(k));
            ConfigurationSection l = y.getConfigurationSection("shard-ledger");
            if (l != null) for (String k : l.getKeys(true)) if (l.isInt(k)) ledger.put(k, l.getInt(k));
        }
        offers.add(new Offer(Material.ENDER_PEARL, "&f4 Ender Pearls", 10, () -> st(Material.ENDER_PEARL, 4)));
        offers.add(new Offer(Material.GOLDEN_APPLE, "&f2 Golden Apples", 10, () -> st(Material.GOLDEN_APPLE, 2)));
        offers.add(new Offer(Material.SPLASH_POTION, "&f4 Splash Healing II", hcf.getConfig().getInt("prices.merchant-healing", 36), /* O35, was 12 */ () -> pots(Material.SPLASH_POTION, PotionType.STRONG_HEALING, 4)));
        offers.add(new Offer(Material.POTION, "&f2 Speed II", hcf.getConfig().getInt("prices.merchant-speed", 24), /* O35, was 8 */ () -> pots(Material.POTION, PotionType.STRONG_SWIFTNESS, 2)));
        offers.add(new Offer(Material.MAGMA_CREAM, "&f2 Fire Resistance", hcf.getConfig().getInt("prices.merchant-fire-res", 18), /* O35, was 6 */ () -> pots(Material.POTION, PotionType.LONG_FIRE_RESISTANCE, 2)));
        offers.add(new Offer(Material.OBSIDIAN, "&f32 Obsidian", 12, () -> st(Material.OBSIDIAN, 32)));
        offers.add(new Offer(Material.STONE_BRICKS, "&f128 Stone Bricks", 4, () -> new ItemStack[]{new ItemStack(Material.STONE_BRICKS, 64), new ItemStack(Material.STONE_BRICKS, 64)}));
        offers.add(new Offer(Material.EXPERIENCE_BOTTLE, "&f32 Bottles o' Enchanting", hcf.getConfig().getInt("prices.merchant-xp32", 30), /* O36, was 10 */ () -> st(Material.EXPERIENCE_BOTTLE, 32)));
        offers.add(new Offer(Material.SUGAR, "&fBard pack &7(16 sugar, 8 iron, 8 feathers)", 6,
                () -> new ItemStack[]{new ItemStack(Material.SUGAR, 16), new ItemStack(Material.IRON_INGOT, 8), new ItemStack(Material.FEATHER, 8)}));
        offers.add(new Offer(Material.BLAZE_POWDER, "&f8 Blaze Powder &7(bard strength)", 12, () -> st(Material.BLAZE_POWDER, 8)));
        offers.add(new Offer(Material.SPIDER_EYE, "&fMage pack &7(8 coal, 8 slime, 8 spider eyes)", 10,
                () -> new ItemStack[]{new ItemStack(Material.COAL, 8), new ItemStack(Material.SLIME_BALL, 8), new ItemStack(Material.SPIDER_EYE, 8)}));
        offers.add(new Offer(Material.NETHER_WART, "&f64 Nether Wart &7(plant it to brew potions)", 4, () -> st(Material.NETHER_WART, 64)));
        offers.add(new Offer(Material.BREWING_STAND, "&fBrewing Stand + 16 Glass Bottles", 5,
                () -> new ItemStack[]{new ItemStack(Material.BREWING_STAND), new ItemStack(Material.GLASS_BOTTLE, 16)}));
        offers.add(new Offer(Material.TRIPWIRE_HOOK, "&fCommon Crate Key", c.getInt("shards.common-key-cost", 40), () -> key(0)));
        offers.add(new Offer(Material.TRIPWIRE_HOOK, "&bRare Crate Key", c.getInt("shards.rare-key-cost", 120), () -> key(1)));
        offers.add(new Offer(Material.TOTEM_OF_UNDYING, "&c+1 Life &7(max " + hcf.extras.maxLives + ")", c.getInt("shards.life-cost", 150), () -> null));
        // 1.61.0: a one-use spawner crowbar (spawners go back down only in your own claim)
        offers.add(new Offer(Material.IRON_HOE, "&eSpawner Crowbar &7(1 use)", c.getInt("guide51.crowbar-cost", 200),
                () -> hcf.guide51 == null ? new ItemStack[0] : new ItemStack[]{hcf.guide51.crowbar()}));
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L, 20L);
    }

    private Player buyer;

    private ItemStack[] key(int tier) {
        if (buyer != null) hcf.spawnExtras.giveKey(buyer, tier, 1, "Merchant");
        return new ItemStack[0];
    }

    private static ItemStack[] st(Material m, int n) {
        return new ItemStack[]{new ItemStack(m, n)};
    }

    private static ItemStack[] pots(Material m, PotionType t, int n) {
        ItemStack[] out = new ItemStack[n];
        for (int i = 0; i < n; i++) {
            ItemStack it = new ItemStack(m);
            PotionMeta pm = (PotionMeta) it.getItemMeta();
            pm.setBasePotionType(t);
            it.setItemMeta(pm);
            out[i] = it;
        }
        return out;
    }

    void save(YamlConfiguration y) {
        shards.forEach((u, n) -> {
            if (n > 0) y.set("shards." + u, n);
        });
        ledger.forEach((k, n) -> y.set("shard-ledger." + k, n));
    }

    /** Weekly shard ledger (earned vs spent, by ISO week in New York time) so the economy can be tuned from real numbers. */
    final Map<String, Integer> ledger = new HashMap<>();

    private static String week() {
        var d = java.time.LocalDate.now(java.time.ZoneId.of("America/New_York"));
        return d.get(java.time.temporal.IsoFields.WEEK_BASED_YEAR) + "-W" + d.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    /** Call wherever shards are spent. */
    void spent(int n) {
        if (n > 0) ledger.merge(week() + ".spent", n, Integer::sum);
    }

    int get(UUID u) {
        return shards.getOrDefault(u, 0);
    }

    /** Shards for someone who may be offline (no action bar). */
    void add(UUID u, int n) {
        if (n <= 0) return;
        shards.merge(u, n, Integer::sum);
        ledger.merge(week() + ".earned", n, Integer::sum);
    }

    void add(Player p, int n, String why) {
        if (n <= 0) return;
        shards.merge(p.getUniqueId(), n, Integer::sum);
        ledger.merge(week() + ".earned", n, Integer::sum);
        p.sendActionBar(EvadeHCF.c("&b+" + n + " shard" + (n == 1 ? "" : "s") + " &7(" + why + ") &8• &f" + get(p.getUniqueId())));
    }

    // ================================================================ activity, AFK and playtime shards

    private void active(Player p) {
        lastActive.put(p.getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (e.getFrom().getYaw() != e.getTo().getYaw() || e.getFrom().getPitch() != e.getTo().getPitch()) active(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChat(io.papermc.paper.event.player.AsyncChatEvent e) {
        lastActive.put(e.getPlayer().getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCmd(PlayerCommandPreprocessEvent e) {
        // commands alone don't count as being active: a command macro shouldn't farm playtime shards or dodge the AFK kick
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        active(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        lastActive.remove(e.getPlayer().getUniqueId());
    }

    boolean afk(Player p) {
        return System.currentTimeMillis() - lastActive.getOrDefault(p.getUniqueId(), System.currentTimeMillis()) > 3 * 60_000L;
    }

    private void tick() {
        tick++;
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID u = p.getUniqueId();
            long idle = now - lastActive.getOrDefault(u, now);
            if (afkKickMin > 0 && idle > afkKickMin * 60_000L && !EvadeHCF.staff(p) && !hcf.tagged(p)) {
                p.kick(EvadeHCF.c("&cKicked for being AFK for " + afkKickMin + " minutes.\n&7Rejoin any time."));
                continue;
            }
            if (idle > 3 * 60_000L || !hcf.inMap(p.getLocation())) continue;
            int s = activeSecs.merge(u, 1, Integer::sum);
            if (s >= perMinutes * 60) {
                activeSecs.put(u, 0);
                add(p, perPlaytime, "playtime");
            }
        }
        // care packages
        if (packageMin > 0 && now >= nextPackage) {
            nextPackage = now + packageMin * 60_000L;
            if (Bukkit.getOnlinePlayers().size() >= packageMinPlayers && !hcf.sotw()) dropPackage(null);
        }
        if (packageAt != null && tick % 2 == 0) {
            World w = packageAt.getWorld();
            if (w != null && w.isChunkLoaded(packageAt.getBlockX() >> 4, packageAt.getBlockZ() >> 4)) {
                if (packageAt.getBlock().getType() != Material.CHEST) packageAt = null;
                else w.spawnParticle(Particle.FIREWORK, packageAt.clone().add(0.5, 1.5, 0.5), 6, 0.2, 2, 0.2, 0.02);
            }
        }
    }

    void onKill(Player killer, Player victim) {
        if (victim != null) onKill(killer, victim.getUniqueId());
    }

    void onKill(Player killer, UUID victimId) {
        org.bukkit.OfflinePlayer victim = Bukkit.getOfflinePlayer(victimId);
        if (killer == null || killer.getUniqueId().equals(victimId)) return;
        if (hcf.recentMates(killer.getUniqueId(), victim.getUniqueId())) return;
        String pair = killer.getUniqueId() + ">" + victim.getUniqueId();
        long now = System.currentTimeMillis();
        if (now - killPair.getOrDefault(pair, 0L) < 15 * 60_000L) return; // no farming the same player
        killPair.put(pair, now);
        add(killer, perKill, "kill");
    }

    void onKoth(Team t) {
        for (Player m : Extras.took(hcf, t, null)) {
            add(m, perKoth, "KOTH");
            if (hcf.spawnExtras != null) hcf.spawnExtras.giveKey(m, 1, 1, "KOTH win");
        }
    }

    // ================================================================ the Merchant

    void open(Player p) {
        int n = offers.size();
        int rows = Math.min(6, 2 + (n + 6) / 7);
        Guide.Menu m = new Guide.Menu("shop");
        m.inv = Bukkit.createInventory(m, rows * 9, EvadeHCF.c("&4&lᴍᴇʀᴄʜᴀɴᴛ &8» &0" + get(p.getUniqueId()) + " shards"));
        ItemStack black = Guide.item(Material.BLACK_STAINED_GLASS_PANE, " "), red = Guide.item(Material.RED_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < rows * 9; i++) {
            int r = i / 9, col = i % 9;
            if (r == 0 || r == rows - 1 || col == 0 || col == 8) m.inv.setItem(i, (r + col) % 2 == 0 ? red : black);
        }
        m.inv.setItem(4, Guide.item(Material.PRISMARINE_SHARD, "&b&lYour shards: &f" + get(p.getUniqueId()),
                "&7Earn them by playing, never by paying:",
                "&f +" + perPlaytime + " &7every " + perMinutes + " active minutes on the map",
                "&f +" + perKill + " &7per kill &8(once per player per 15 min)",
                "&f +" + perKoth + " &7each for your team on a KOTH win"));
        int slot = 10;
        for (Offer o : offers) {
            if (slot % 9 == 8) slot += 2;
            int have = get(p.getUniqueId());
            m.inv.setItem(slot, Guide.item(o.icon(), o.name(), "&7Cost: &b" + o.cost() + " shards", "",
                    have >= o.cost() ? "&e» Click to buy" : "&cYou need " + (o.cost() - have) + " more"));
            m.actions.put(slot, (pl, c) -> buy(pl, o));
            slot++;
        }
        m.inv.setItem(rows * 9 - 5, Guide.item(Material.HOPPER, "&a&lSell loot", "&7Sell ores and drops for shards.", "&8The Black Market pays more.", "", "&e» Click to sell"));
        m.actions.put(rows * 9 - 5, (pl, c) -> hcf.spawnShops.sellMenu(pl, 1.0));
        p.openInventory(m.inv);
    }

    private void buy(Player p, Offer o) {
        UUID u = p.getUniqueId();
        int have = get(u);
        if (have < o.cost()) {
            EvadeHCF.bad(p, "You need " + o.cost() + " shards (you have " + have + ").");
            return;
        }
        buyer = p;
        ItemStack[] items = o.give().get();
        buyer = null;
        if (items == null) {
            if (hcf.extras.lives.getOrDefault(u, 0) >= hcf.extras.maxLives) {
                EvadeHCF.bad(p, "You already have the most lives (" + hcf.extras.maxLives + ").");
                return;
            }
            hcf.extras.giveLife(u, 1);
        } else {
            int free = 0;
            for (ItemStack it : p.getInventory().getStorageContents()) if (it == null || it.getType().isAir()) free++;
            if (free < items.length) {
                EvadeHCF.bad(p, "Make room for " + items.length + " stack(s) first.");
                return;
            }
            p.getInventory().addItem(items);
        }
        shards.put(u, have - o.cost());
        spent(o.cost());
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_YES, 0.7f, 1.1f);
        EvadeHCF.msg(p, "Bought " + o.name() + "&a for &b" + o.cost() + " shards&a.");
        hcf.save();
        open(p);
    }

    void command(CommandSender s, String label, String[] a) {
        if (label.equalsIgnoreCase("shop")) {
            if (s instanceof Player p) {
                if (hcf.tagged(p) && !EvadeHCF.staff(p)) EvadeHCF.bad(p, "You can't use the shop while combat tagged.");
                else open(p);
            }
            return;
        }
        if (a.length >= 3 && a[0].equalsIgnoreCase("give") && EvadeHCF.staff(s)) {
            Player t = Bukkit.getPlayerExact(a[1]);
            if (t == null) {
                EvadeHCF.bad(s, "Not online.");
                return;
            }
            add(t, Integer.parseInt(a[2]), "staff");
            EvadeHCF.msg(s, "Gave " + a[2] + " shards to " + t.getName() + ".");
            return;
        }
        if (a.length >= 1 && a[0].equalsIgnoreCase("drop") && EvadeHCF.staff(s)) {
            dropPackage(s);
            return;
        }
        if (!(s instanceof Player p)) return;
        EvadeHCF.msg(p, "You have &b" + get(p.getUniqueId()) + " shards&a. Spend them at the &cMerchant&a or with &f/shop&a.");
    }

    // ================================================================ care packages

    private static final Material[][] LOOT = {
            {Material.ENDER_PEARL}, {Material.GOLDEN_APPLE}, {Material.DIAMOND}, {Material.IRON_INGOT}, {Material.EXPERIENCE_BOTTLE},
            {Material.OBSIDIAN}, {Material.GOLD_INGOT}, {Material.COOKED_BEEF}, {Material.ARROW}, {Material.BLAZE_POWDER}, {Material.SUGAR}};
    private static final int[][] LOOT_N = {{2, 6}, {1, 3}, {2, 8}, {8, 24}, {8, 24}, {8, 16}, {4, 12}, {16, 32}, {16, 32}, {2, 6}, {8, 16}};

    void dropPackage(CommandSender by) {
        World w = hcf.world();
        if (w == null) return;
        Random r = new Random();
        int lo = hcf.warzoneRadius + 20, hi = Math.max(lo + 50, hcf.borderRadius - 50);
        for (int tries = 0; tries < 40; tries++) {
            double a = r.nextDouble() * Math.PI * 2, d = lo + r.nextDouble() * (hi - lo);
            int x = (int) (Math.cos(a) * d), z = (int) (Math.sin(a) * d);
            if (hcf.claimAt(new Location(w, x, 64, z)) != null) continue;
            Block top = w.getHighestBlockAt(x, z);
            if (top.isLiquid() || top.getType() == Material.LAVA) continue;
            Block b = top.getRelative(0, 1, 0);
            b.setType(Material.CHEST);
            if (b.getState() instanceof Chest ch) {
                ch.customName(EvadeHCF.c("&c&lCare Package"));
                ch.update();
                var inv = ((Chest) b.getState()).getBlockInventory();
                int n = 5 + r.nextInt(4);
                for (int i = 0; i < n; i++) {
                    int k = r.nextInt(LOOT.length);
                    inv.setItem(r.nextInt(27), new ItemStack(LOOT[k][0], LOOT_N[k][0] + r.nextInt(LOOT_N[k][1] - LOOT_N[k][0] + 1)));
                }
                inv.addItem(SpawnShops.voucher(r.nextInt(4) == 0 ? 1 : 0));
            }
            packageAt = b.getLocation();
            w.strikeLightningEffect(packageAt);
            EvadeHCF.hcfCast(EvadeHCF.c("&4&m        &r &c&lCARE PACKAGE &4&m        "));
            EvadeHCF.hcfCast(EvadeHCF.c(" &7A supply chest landed at &f" + x + ", " + (b.getY()) + ", " + z + "&7. First come, first served."));
            for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 0.7f, 0.8f);
            if (by != null) EvadeHCF.msg(by, "Care package dropped at " + x + ", " + z + ".");
            return;
        }
        if (by != null) EvadeHCF.bad(by, "Couldn't find open wilderness for a package.");
    }

    @EventHandler(ignoreCancelled = true)
    public void onPackageEmpty(InventoryCloseEvent e) {
        if (packageAt == null || !(e.getInventory().getHolder() instanceof Chest ch)) return;
        if (!ch.getLocation().equals(packageAt) || !e.getInventory().isEmpty()) return;
        packageAt.getBlock().setType(Material.AIR);
        packageAt = null;
    }

    @EventHandler(ignoreCancelled = true)
    public void onPackageBreak(BlockBreakEvent e) {
        if (packageAt != null && e.getBlock().getLocation().equals(packageAt)) packageAt = null;
    }
}
