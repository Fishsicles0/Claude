package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.*;

/**
 * More at spawn: the Black Market (rotating cheap stock, and it pays more for your loot than the Merchant), the
 * Blacksmith (repairs armour and tools for shards), and the Key Master (your keys, the daily free key, keys for shards).
 */
final class SpawnShops implements Listener {
    static final String SHOP = "hcf_shopnpc_";
    private final EvadeHCF hcf;

    // black market
    record Deal(Material icon, String name, int cost, ItemStack[] items) {
    }

    private final List<Deal> pool = new ArrayList<>();
    List<Deal> stock = new ArrayList<>();
    private long restockAt;
    private final Map<String, Integer> bought = new HashMap<>(); // uuid:index -> buys this rotation
    private static final int PER_ROTATION = 3;

    // selling: material, units per shard at the Merchant
    private static final Object[][] SELL = {
            {Material.DIAMOND, 1}, {Material.EMERALD, 1}, {Material.GOLD_INGOT, 4}, {Material.IRON_INGOT, 8},
            {Material.LAPIS_LAZULI, 16}, {Material.REDSTONE, 32}, {Material.COAL, 32}, {Material.QUARTZ, 16},
            {Material.NETHERITE_SCRAP, 1}, {Material.SUGAR_CANE, 32}, {Material.NETHER_WART, 32}, {Material.ENDER_PEARL, 2},
            {Material.BLAZE_ROD, 4}, {Material.GHAST_TEAR, 1}, {Material.GUNPOWDER, 16}, {Material.STRING, 32},
    };
    private final Map<UUID, Integer> soldToday = new HashMap<>();
    private String soldDay = "";
    private final double bmRate;

    // key master
    private final Map<UUID, Long> daily = new HashMap<>();

    SpawnShops(EvadeHCF hcf) {
        this.hcf = hcf;
        bmRate = hcf.getConfig().getDouble("black-market.sell-bonus", 1.5);
        YamlConfiguration y = hcf.pendingKoth;
        if (y != null) {
            ConfigurationSection s = y.getConfigurationSection("daily");
            if (s != null) for (String k : s.getKeys(false)) daily.put(UUID.fromString(k), s.getLong(k));
        }
        deal(Material.ENDER_PEARL, "&f8 Ender Pearls", 12, st(Material.ENDER_PEARL, 8));
        deal(Material.GOLDEN_APPLE, "&f4 Golden Apples", 12, st(Material.GOLDEN_APPLE, 4));
        deal(Material.SPLASH_POTION, "&f6 Splash Healing II", 33, pots(PotionType.STRONG_HEALING, 6));
        deal(Material.OBSIDIAN, "&f64 Obsidian", 14, st(Material.OBSIDIAN, 64));
        deal(Material.EXPERIENCE_BOTTLE, "&f64 Bottles o' Enchanting", 36, st(Material.EXPERIENCE_BOTTLE, 64));
        deal(Material.BLAZE_POWDER, "&f16 Blaze Powder", 13, st(Material.BLAZE_POWDER, 16));
        deal(Material.IRON_INGOT, "&f64 Iron Ingots", 14, st(Material.IRON_INGOT, 64));
        deal(Material.GOLD_INGOT, "&f64 Gold Ingots", 26, st(Material.GOLD_INGOT, 64));
        deal(Material.DIAMOND, "&f12 Diamonds", 20, st(Material.DIAMOND, 12));
        deal(Material.SUGAR_CANE, "&f64 Sugar Cane", 4, st(Material.SUGAR_CANE, 64));
        deal(Material.NETHER_WART, "&f64 Nether Wart", 4, st(Material.NETHER_WART, 64));
        deal(Material.GLOWSTONE_DUST, "&f64 Glowstone Dust", 4, st(Material.GLOWSTONE_DUST, 64));
        deal(Material.GLISTERING_MELON_SLICE, "&f16 Glistering Melon", 5, st(Material.GLISTERING_MELON_SLICE, 16));
        deal(Material.GUNPOWDER, "&f32 Gunpowder", 4, st(Material.GUNPOWDER, 32));
        deal(Material.SUGAR, "&f64 Sugar", 4, st(Material.SUGAR, 64));
        deal(Material.FEATHER, "&f32 Feathers", 3, st(Material.FEATHER, 32));
        deal(Material.MAGMA_CREAM, "&f16 Magma Cream", 6, st(Material.MAGMA_CREAM, 16));
        deal(Material.GHAST_TEAR, "&f4 Ghast Tears", 8, st(Material.GHAST_TEAR, 4));
        restock();
        Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            if (System.currentTimeMillis() >= restockAt) {
                restock();
                Bukkit.broadcast(EvadeHCF.c("&8&lBlack Market &7has new stock at spawn."));
            }
        }, 200L, 200L);
    }

    void save(YamlConfiguration y) {
        long cut = System.currentTimeMillis() - 2 * 86_400_000L;
        daily.forEach((u, t) -> {
            if (t > cut) y.set("daily." + u, t);
        });
    }

    List<Deal> allDeals() {
        return pool;
    }

    private void deal(Material m, String n, int cost, ItemStack[] items) {
        pool.add(new Deal(m, n, cost, items));
    }

    private static ItemStack[] st(Material m, int n) {
        return new ItemStack[]{new ItemStack(m, n)};
    }

    private static ItemStack[] pots(PotionType t, int n) {
        ItemStack[] out = new ItemStack[n];
        for (int i = 0; i < n; i++) {
            ItemStack it = new ItemStack(Material.SPLASH_POTION);
            PotionMeta pm = (PotionMeta) it.getItemMeta();
            pm.setBasePotionType(t);
            it.setItemMeta(pm);
            out[i] = it;
        }
        return out;
    }

    private void restock() {
        List<Deal> l = new ArrayList<>(pool);
        Collections.shuffle(l);
        stock = new ArrayList<>(l.subList(0, Math.min(7, l.size())));
        bought.clear();
        restockAt = System.currentTimeMillis() + hcf.getConfig().getInt("black-market.restock-minutes", 60) * 60_000L;
    }

    // ================================================================ placing

    void place(World w, Location c, Set<Long> used, SpawnExtras sx) {
        npc(w, hcf.districts.slot("market", 5.0, used), hcf.districts.center("market"), "blackmarket", "EvadeBlackMarket", "efe", Material.NETHER_STAR,
                "&8&lᴛʜᴇ ʙʟᴀᴄᴋ ᴍᴀʀᴋᴇᴛ\n&7Cheap stock, better sell prices\n&e&lʀɪɢʜᴛ-ᴄʟɪᴄᴋ", Color.fromRGB(20, 20, 20));
        npc(w, hcf.districts.slot("market", 5.0, used), hcf.districts.center("market"), "blacksmith", "EvadeBlacksmith", "steve", Material.ANVIL,
                "&6&lᴛʜᴇ ʙʟᴀᴄᴋꜱᴍɪᴛʜ\n&7Repairs armour and tools\n&e&lʀɪɢʜᴛ-ᴄʟɪᴄᴋ", Color.fromRGB(90, 50, 20));
        npc(w, hcf.districts.slot("crates", 5.0, used), hcf.districts.center("crates"), "keymaster", "EvadeKeyMaster", "sunny", Material.TRIPWIRE_HOOK,
                "&e&lᴛʜᴇ ᴋᴇʏ ᴍᴀꜱᴛᴇʀ\n&7Your keys, a free daily key\n&e&lʀɪɢʜᴛ-ᴄʟɪᴄᴋ", Color.fromRGB(0xB3, 0x20, 0x2A));
        npc(w, hcf.districts.slot("market", 5.0, used), hcf.districts.center("market"), "collector", "EvadeCollector", "kai", Material.BUNDLE,
                "&6&lᴛʜᴇ ᴄᴏʟʟᴇᴄᴛᴏʀ\n&7One grind item a day for a Rare key\n&e&lʀɪɢʜᴛ-ᴄʟɪᴄᴋ", Color.fromRGB(0xC0, 0x8A, 0x20));
    }

    private void npc(World w, Location at, Location c, String id, String name, String skin, Material hand, String label, Color tunic) {
        if (at == null) {
            hcf.getLogger().warning("No room for the " + id + " NPC.");
            return;
        }
        double dx = c.getX() - at.getX(), dz = c.getZ() - at.getZ();
        at.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));
        try {
            w.spawn(at, Mannequin.class, m -> {
                m.addScoreboardTag(Guide.TAG);
                m.addScoreboardTag(SHOP + id);
                m.setPersistent(true);
                m.setInvulnerable(true);
                m.setGravity(false);
                m.setImmovable(true);
                m.setSilent(true);
                m.setCollidable(false);
                m.setProfile(io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile().name(name)
                        .skinPatch(sp -> sp.body(net.kyori.adventure.key.Key.key("minecraft", "entity/player/wide/" + skin))).build());
                m.setDescription(net.kyori.adventure.text.Component.empty());
                EntityEquipment eq = m.getEquipment();
                ItemStack ch = new ItemStack(Material.LEATHER_CHESTPLATE);
                if (ch.getItemMeta() instanceof org.bukkit.inventory.meta.LeatherArmorMeta lm) {
                    lm.setColor(tunic);
                    ch.setItemMeta(lm);
                }
                eq.setChestplate(ch);
                eq.setItemInMainHand(new ItemStack(hand));
                for (EquipmentSlot s : EquipmentSlot.values()) {
                    try {
                        eq.setDropChance(s, 0f);
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable t) {
            hcf.getLogger().warning("Couldn't spawn the " + id + " NPC: " + t);
            return;
        }
        w.spawn(at.clone().add(0, 2.35, 0), TextDisplay.class, t -> {
            t.addScoreboardTag(Guide.TAG);
            t.text(EvadeHCF.c(label));
            t.setBillboard(Display.Billboard.VERTICAL);
            t.setAlignment(TextDisplay.TextAlignment.CENTER);
            t.setShadowed(true);
            t.setBackgroundColor(Color.fromARGB(110, 10, 0, 0));
            t.setViewRange(0.4f);
            t.setPersistent(true);
            t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.9f, 0.9f, 0.9f), new AxisAngle4f()));
        });
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onClick(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        for (String t : e.getRightClicked().getScoreboardTags()) {
            if (!t.startsWith(SHOP)) continue;
            e.setCancelled(true);
            Player p = e.getPlayer();
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_TRADE, 0.6f, 0.9f);
            switch (t.substring(SHOP.length())) {
                case "blackmarket" -> blackMarket(p);
                case "blacksmith" -> blacksmith(p);
                case "keymaster" -> keyMaster(p);
                case "collector" -> {
                    if (hcf.collector != null) hcf.collector.open(p);
                }
            }
            return;
        }
    }

    // ================================================================ menus

    private Guide.Menu frame(String id, String title, int rows) {
        Guide.Menu m = new Guide.Menu(id);
        m.inv = Bukkit.createInventory(m, rows * 9, EvadeHCF.c(title));
        ItemStack black = Guide.item(Material.BLACK_STAINED_GLASS_PANE, " "), red = Guide.item(Material.RED_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < rows * 9; i++) {
            int r = i / 9, col = i % 9;
            if (r == 0 || r == rows - 1 || col == 0 || col == 8) m.inv.setItem(i, (r + col) % 2 == 0 ? red : black);
        }
        return m;
    }

    private int shards(Player p) {
        return hcf.shop.get(p.getUniqueId());
    }

    private boolean pay(Player p, int cost) {
        int have = shards(p);
        if (have < cost) {
            EvadeHCF.bad(p, "You need " + cost + " shards (you have " + have + ").");
            return false;
        }
        hcf.shop.shards.put(p.getUniqueId(), have - cost);
        hcf.shop.spent(cost);
        return true;
    }

    private static int free(Player p) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) if (it == null || it.getType().isAir()) n++;
        return n;
    }

    void blackMarket(Player p) {
        Guide.Menu m = frame("blackmarket", "&8&lʙʟᴀᴄᴋ ᴍᴀʀᴋᴇᴛ &8» &0" + shards(p) + " shards", 5);
        m.inv.setItem(4, Guide.item(Material.CLOCK, "&8&lNew stock in &f" + EvadeHCF.time(Math.max(0, (restockAt - System.currentTimeMillis()) / 1000)),
                "&7Cheaper than the Merchant.", "&7The stock rotates. No buy limit."));
        for (int i = 0; i < stock.size(); i++) {
            Deal d = stock.get(i);
            int idx = i;
            m.inv.setItem(10 + i, Guide.item(d.icon(), d.name(), "&7Cost: &b" + d.cost() + " shards", "", "&e» Click to buy"));
            m.actions.put(10 + i, (pl, c) -> buyDeal(pl, idx));
        }
        m.inv.setItem(22, Guide.item(Material.HOPPER, "&a&lSell loot &7(" + bmRate + "x Merchant price)",
                "&7The Black Market pays more for", "&7ores and drops than the Merchant.", "&7No daily limit.", "", "&e» Click to sell"));
        m.actions.put(22, (pl, c) -> sellMenu(pl, bmRate));
        p.openInventory(m.inv);
    }

    private void buyDeal(Player p, int i) {
        if (i >= stock.size()) return;
        Deal d = stock.get(i);
        String k = p.getUniqueId() + ":" + i;
        if (free(p) < d.items().length) {
            EvadeHCF.bad(p, "Make room for " + d.items().length + " stack(s) first.");
            return;
        }
        if (!pay(p, d.cost())) return;
        bought.merge(k, 1, Integer::sum);
        ItemStack[] copy = new ItemStack[d.items().length];
        for (int j = 0; j < copy.length; j++) copy[j] = d.items()[j].clone();
        p.getInventory().addItem(copy);
        p.playSound(p.getLocation(), Sound.ENTITY_WANDERING_TRADER_YES, 0.7f, 1f);
        EvadeHCF.msg(p, "Bought " + d.name() + "&a for &b" + d.cost() + " shards&a.");
        hcf.save();
        blackMarket(p);
    }

    /** Sell menu. rate 1.0 is the Merchant, the Black Market pays more. */
    void sellMenu(Player p, double rate) {
        String day = java.time.LocalDate.now(hcf.extras.zone).toString();
        if (!day.equals(soldDay)) {
            soldDay = day;
            soldToday.clear();
        }
        Guide.Menu m = frame("sell", (rate > 1 ? "&8&lʙʟᴀᴄᴋ ᴍᴀʀᴋᴇᴛ" : "&4&lᴍᴇʀᴄʜᴀɴᴛ") + " &8» &0Sell", 5);
        int slot = 10;
        for (Object[] s : SELL) {
            if (slot % 9 == 8) slot += 2;
            Material mat = (Material) s[0];
            int per = (int) s[1];
            int have = count(p, mat);
            int pays = (int) Math.floor(have / (double) per * rate);
            String price = rate == 1 ? per + " for 1 shard" : String.format(Locale.ROOT, "%d for %.1f shards", per, rate);
            m.inv.setItem(slot, Guide.item(mat, "&f" + nice(mat), "&7Price: &b" + price, "&7You have &f" + have + " &7(pays &b" + pays + "&7)", "",
                    have >= per ? "&e» Click to sell all" : "&8Nothing to sell"));
            m.actions.put(slot, (pl, c) -> sell(pl, mat, per, rate));
            slot++;
        }
        p.openInventory(m.inv);
    }

    /** What these items would sell for at this rate (only plain items sell). */
    static int sellValue(Iterable<ItemStack> items, double rate) {
        Map<Material, Integer> n = new EnumMap<>(Material.class);
        for (ItemStack it : items) if (it != null && !it.hasItemMeta()) n.merge(it.getType(), it.getAmount(), Integer::sum);
        double v = 0;
        for (Object[] s : SELL) v += n.getOrDefault((Material) s[0], 0) / (int) s[1] * rate;
        return (int) Math.floor(v);
    }

    double sellRate() {
        return bmRate;
    }

    private static int count(Player p, Material m) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) if (it != null && it.getType() == m && !it.hasItemMeta()) n += it.getAmount();
        return n;
    }

    /** For [Sell] signs: how much of this pay fits under today's sell limit (recorded as sold). 0 if none. */
    int claimSell(Player p, int pay) {
        String day = java.time.LocalDate.now(hcf.extras.zone).toString();
        if (!day.equals(soldDay)) {
            soldDay = day;
            soldToday.clear();
        }
        soldToday.merge(p.getUniqueId(), pay, Integer::sum);
        return pay;
    }

    private void sell(Player p, Material mat, int per, double rate) {
        String day = java.time.LocalDate.now(hcf.extras.zone).toString();
        if (!day.equals(soldDay)) {
            soldDay = day;
            soldToday.clear();
        }
        int used = soldToday.getOrDefault(p.getUniqueId(), 0);
        int have = count(p, mat);
        int bundles = have / per;
        if (bundles <= 0) {
            EvadeHCF.bad(p, "You need at least " + per + " " + nice(mat) + ".");
            return;
        }
        int pay = (int) Math.floor(bundles * rate);
        if (pay <= 0) return;
        p.getInventory().removeItem(new ItemStack(mat, bundles * per));
        soldToday.put(p.getUniqueId(), used + pay);
        hcf.shop.add(p, pay, "sold " + bundles * per + " " + nice(mat).toLowerCase(Locale.ROOT));
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        hcf.save();
        sellMenu(p, rate);
    }

    private static String nice(Material m) {
        String[] w = m.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder b = new StringBuilder();
        for (String x : w) b.append(b.length() == 0 ? "" : " ").append(Character.toUpperCase(x.charAt(0))).append(x.substring(1));
        return b.toString();
    }

    // ---------------------------------------------------------------- blacksmith

    private List<ItemStack> damaged(Player p, boolean handOnly) {
        List<ItemStack> l = new ArrayList<>();
        if (handOnly) {
            ItemStack it = p.getInventory().getItemInMainHand();
            if (dmg(it) > 0) l.add(it);
            return l;
        }
        for (ItemStack it : p.getInventory().getArmorContents()) if (dmg(it) > 0) l.add(it);
        for (ItemStack it : p.getInventory().getStorageContents()) if (dmg(it) > 0) l.add(it);
        if (dmg(p.getInventory().getItemInOffHand()) > 0) l.add(p.getInventory().getItemInOffHand());
        return l;
    }

    private static int dmg(ItemStack it) {
        if (it == null || it.getType().isAir() || it.getType().getMaxDurability() <= 0) return 0;
        return it.getItemMeta() instanceof Damageable d ? d.getDamage() : 0;
    }

    private int cost(List<ItemStack> l) {
        int per = Math.max(1, hcf.getConfig().getInt("blacksmith.durability-per-shard", 60));
        int total = 0;
        for (ItemStack it : l) total += dmg(it);
        return total == 0 ? 0 : Math.max(1, (int) Math.ceil(total / (double) per));
    }

    void blacksmith(Player p) {
        Guide.Menu m = frame("blacksmith", "&6&lʙʟᴀᴄᴋꜱᴍɪᴛʜ &8» &0" + shards(p) + " shards", 3);
        List<ItemStack> hand = damaged(p, true), all = damaged(p, false);
        int ch = cost(hand), ca = cost(all);
        ItemStack held = p.getInventory().getItemInMainHand();
        m.inv.setItem(11, Guide.item(held.getType().isAir() ? Material.BARRIER : held.getType(), "&e&lRepair what you're holding",
                ch == 0 ? "&7Nothing to repair in your hand." : "&7Cost: &b" + ch + " shards", "", ch == 0 ? "" : "&e» Click to repair"));
        m.actions.put(11, (pl, c) -> repair(pl, true));
        m.inv.setItem(13, Guide.item(Material.ANVIL, "&6&lRepair everything",
                "&7Armour you're wearing and every damaged", "&7tool or weapon in your inventory (" + all.size() + " items).",
                ca == 0 ? "&7Nothing needs repairing." : "&7Cost: &b" + ca + " shards", "", ca == 0 ? "" : "&e» Click to repair"));
        m.actions.put(13, (pl, c) -> repair(pl, false));
        m.inv.setItem(15, Guide.item(Material.BOOK, "&f&lPrices", "&71 shard for every " + hcf.getConfig().getInt("blacksmith.durability-per-shard", 60),
                "&7points of durability. Enchantments are kept.", "&7Earn shards by playing: &f/shards"));
        p.openInventory(m.inv);
    }

    private void repair(Player p, boolean handOnly) {
        if (hcf.tagged(p)) {
            EvadeHCF.bad(p, "You can't repair while combat tagged.");
            return;
        }
        List<ItemStack> l = damaged(p, handOnly);
        int c = cost(l);
        if (c == 0) {
            EvadeHCF.bad(p, "Nothing to repair.");
            return;
        }
        if (!pay(p, c)) return;
        org.bukkit.inventory.PlayerInventory inv = p.getInventory();
        if (handOnly) inv.setItemInMainHand(fixed(inv.getItemInMainHand()));
        else {
            for (int s = 0; s < inv.getSize(); s++) {
                ItemStack it = inv.getItem(s);
                if (dmg(it) > 0) inv.setItem(s, fixed(it));
            }
            ItemStack[] arm = inv.getArmorContents();
            for (int s = 0; s < arm.length; s++) if (dmg(arm[s]) > 0) arm[s] = fixed(arm[s]);
            inv.setArmorContents(arm);
            if (dmg(inv.getItemInOffHand()) > 0) inv.setItemInOffHand(fixed(inv.getItemInOffHand()));
        }
        p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 0.7f, 1.1f);
        EvadeHCF.msg(p, "Repaired " + l.size() + " item" + (l.size() == 1 ? "" : "s") + " for &b" + c + " shards&a.");
        hcf.save();
        blacksmith(p);
    }

    private static ItemStack fixed(ItemStack it) {
        ItemStack c = it.clone();
        ItemMeta meta = c.getItemMeta();
        if (meta instanceof Damageable d) {
            d.setDamage(0);
            c.setItemMeta(meta);
        }
        return c;
    }

    // ---------------------------------------------------------------- key master

    void keyMaster(Player p) {
        SpawnExtras sx = hcf.spawnExtras;
        Guide.Menu m = frame("keymaster", "&e&lᴋᴇʏ ᴍᴀꜱᴛᴇʀ &8» &0" + shards(p) + " shards", 4);
        m.inv.setItem(4, Guide.item(Material.CHEST, "&e&lYour keys", "&fCommon &7" + sx.keys(p, 0), "&bRare &7" + sx.keys(p, 1), "&cLegendary &7" + sx.keys(p, 2),
                "", "&7Open them at the crates next to me."));
        long next = daily.getOrDefault(p.getUniqueId(), 0L) + 20 * 3_600_000L - System.currentTimeMillis();
        m.inv.setItem(11, Guide.item(Material.SUNFLOWER, "&a&lDaily key", next > 0 ? "&7Come back in &f" + EvadeHCF.time(next / 1000 + 1) : "&7A free &fCommon &7key every day.",
                "", next > 0 ? "&8Already claimed" : "&e» Click to claim"));
        m.actions.put(11, (pl, c) -> claimDaily(pl));
        int cc = hcf.getConfig().getInt("shards.common-key-cost", 40), rc = hcf.getConfig().getInt("shards.rare-key-cost", 120);
        m.inv.setItem(13, Guide.item(Material.TRIPWIRE_HOOK, "&fBuy a Common key", "&7Cost: &b" + cc + " shards", "", "&e» Click to buy"));
        m.actions.put(13, (pl, c) -> {
            if (pay(pl, cc)) {
                sx.giveKey(pl, 0, 1, "Key Master");
                hcf.save();
                keyMaster(pl);
            }
        });
        m.inv.setItem(15, Guide.item(Material.TRIPWIRE_HOOK, "&bBuy a Rare key", "&7Cost: &b" + rc + " shards", "", "&e» Click to buy"));
        m.actions.put(15, (pl, c) -> {
            if (pay(pl, rc)) {
                sx.giveKey(pl, 1, 1, "Key Master");
                hcf.save();
                keyMaster(pl);
            }
        });
        m.inv.setItem(22, Guide.item(Material.BELL, "&6&lEvents that give keys",
                "&fCommon &7every hour you're active, daily claim,", "&7  and inside care packages",
                "&bRare &7KOTH win, tournament win (each member)",
                "&cLegendary &7Conquest win, Citadel win",
                "", "&8Keys are never sold for real money."));
        p.openInventory(m.inv);
    }

    private void claimDaily(Player p) {
        long next = daily.getOrDefault(p.getUniqueId(), 0L) + 20 * 3_600_000L - System.currentTimeMillis();
        if (next > 0) {
            EvadeHCF.bad(p, "Your next daily key is in " + EvadeHCF.time(next / 1000 + 1) + ".");
            return;
        }
        daily.put(p.getUniqueId(), System.currentTimeMillis());
        hcf.spawnExtras.giveKey(p, 0, 1, "daily");
        if (hcf.plus != null) hcf.plus.dailyStreak(p);
        hcf.save();
        keyMaster(p);
    }

    static final NamespacedKey VOUCHER = new NamespacedKey("evadehcf", "key_voucher");

    /** A physical crate key: right-click to add it to your keys. Found in care packages; can be traded. */
    static ItemStack voucher(int tier) {
        ItemStack it = Guide.item(Material.TRIPWIRE_HOOK, SpawnExtras.TIER_NAME[tier] + " Crate Key", "&7Right-click to add it to your keys,", "&7then open it at the crates at spawn.");
        ItemMeta m = it.getItemMeta();
        m.getPersistentDataContainer().set(VOUCHER, org.bukkit.persistence.PersistentDataType.INTEGER, tier);
        m.setEnchantmentGlintOverride(true);
        it.setItemMeta(m);
        return it;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onVoucher(org.bukkit.event.player.PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !e.getAction().isRightClick()) return;
        ItemStack it = e.getItem();
        if (it == null || !it.hasItemMeta()) return;
        Integer tier = it.getItemMeta().getPersistentDataContainer().get(VOUCHER, org.bukkit.persistence.PersistentDataType.INTEGER);
        if (tier == null || tier < 0 || tier > 2) return;
        e.setCancelled(true);
        it.setAmount(it.getAmount() - 1);
        hcf.spawnExtras.giveKey(e.getPlayer(), tier, 1, "key item");
        hcf.save();
    }

    void dailyCommand(CommandSender s) {
        if (s instanceof Player p) claimDaily(p);
    }
}
