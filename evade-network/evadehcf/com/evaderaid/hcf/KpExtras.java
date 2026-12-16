package com.evaderaid.hcf;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;

import java.io.File;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Supplier;

/**
 * KitPvP extras: levels and coins, daily quests, a shop (potions and extras only, never gear or weapons),
 * keys and crates (keys only come from events, quests, levels and votes), arena events, the spawn island NPCs
 * and the corner leaderboards. Shop buys go in your loot bag for your next drop; crate wins go straight into your inventory.
 * Lose the fight and you lose it.
 */
final class KpExtras implements Listener, CommandExecutor {
    private static final String TAG = "evade_kpnpc";
    private static final ZoneId ET = ZoneId.of("America/New_York");

    private final EvadeHCF hcf;
    private final KitPvp kp;
    private final File file;
    private final YamlConfiguration data;
    private World world;

    KpExtras(EvadeHCF hcf, KitPvp kp) {
        this.hcf = hcf;
        this.kp = kp;
        file = new File(hcf.getDataFolder(), "kitpvp-extras.yml");
        data = YamlConfiguration.loadConfiguration(file);
    }

    /** X56: coins, XP and keys are written by SafeStore every 60 s and on shutdown, never lost to a crash for long. */
    void save() {
        SafeStore.mark(data, file);
    }

    private String k(UUID u, String key) {
        return "players." + u + "." + key;
    }

    // ================================================================ start up

    void load(World w) {
        world = w;
        if (world == null) return;
        if (data.getInt("stairs-built", 0) < 1) {
            buildStairs();
            data.set("stairs-built", 1);
            save();
        }
        if (data.getInt("stairs-built", 0) < 2) {
            buildGiantStairs();
            data.set("stairs-built", 2);
            stairsTop = null;
            save();
        }
        for (Outpost o : outposts) {
            // the Gold outpost was first saved under "outpost"; newer builds save every outpost under "outposts.<id>"
            boolean have = data.contains("outposts." + o.id) || o.id.equals("gold") && data.contains("outpost");
            if (!have && !data.getBoolean("outposts-off." + o.id, false)) {
                buildOutpost(o);
                save();
            }
        }
        for (int cx = -4; cx <= 3; cx++) for (int cz = -4; cz <= 3; cz++) world.getChunkAt(cx, cz).addPluginChunkTicket(hcf);
        Bukkit.getScheduler().runTaskLater(hcf, this::spawnAll, 40L);
        Bukkit.getScheduler().runTaskTimer(hcf, this::refresh, 100L, 40L);
        Bukkit.getScheduler().runTaskTimer(hcf, this::eventTick, 20L, 20L);
        hcf.getLogger().info("KitPvP extras ready: levels, quests, shop, crates, events.");
    }

    // ================================================================ coins, xp and levels

    int coins(UUID u) {
        return data.getInt(k(u, "coins"), 0);
    }

    void addCoins(Player p, int n) {
        addCoins(p.getUniqueId(), n);
    }

    void addCoins(UUID u, int n) {
        data.set(k(u, "coins"), Math.max(0, coins(u) + n));
    }

    long xp(UUID u) {
        return data.getLong(k(u, "xp"), 0);
    }

    static long need(int level) {
        return 100 + 25L * (level - 1);
    }

    static int levelFor(long xp) {
        int lvl = 1;
        while (lvl < 100 && xp >= need(lvl)) {
            xp -= need(lvl);
            lvl++;
        }
        return lvl;
    }

    static long into(long xp) {
        int lvl = 1;
        while (lvl < 100 && xp >= need(lvl)) {
            xp -= need(lvl);
            lvl++;
        }
        return xp;
    }

    int level(UUID u) {
        return levelFor(xp(u));
    }

    KpPrestige prestige;
    /** Kit of the Week bonus and the rest of the KitPvP plus pack (set by KitPvp). */
    KpPlus plus;

    void addXp(Player p, long n) {
        UUID u = p.getUniqueId();
        int before = level(u);
        long xb = xp(u);
        data.set(k(u, "xp"), xb + n);
        if (prestige != null) prestige.xpChanged(p, xb, xb + n);
        int after = level(u);
        for (int l = before + 1; l <= after; l++) levelUp(p, l);
    }

    private void levelUp(Player p, int l) {
        int c = 20 * l;
        addCoins(p, c);
        StringBuilder extra = new StringBuilder("&e+" + c + " coins");
        if (l % 5 == 0) {
            Key key = l == 100 ? Key.LEGENDARY : l % 25 == 0 ? Key.EPIC : l % 10 == 0 ? Key.RARE : Key.COMMON;
            giveKey(p.getUniqueId(), key, 1);
            extra.append(" &7and a ").append(key.color).append(key.title).append(" Key");
        }
        p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&c&lLEVEL " + l), EvadeHCF.c(extra.toString())));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.1f);
        EvadeHCF.msg(p, "&c&lLevel up! &7You're now &fLevel " + l + "&7. " + extra);
        if (l % 10 == 0) for (Player o : world.getPlayers()) if (o != p) o.sendMessage(EvadeHCF.c("&c&lKITPVP &8» &f" + p.getName() + " &7reached &cLevel " + l + "&7!"));
    }

    private String bar(long have, long of) {
        int filled = (int) Math.round(12.0 * have / Math.max(1, of));
        return "&c" + "|".repeat(Math.max(0, filled)) + "&8" + "|".repeat(Math.max(0, 12 - filled));
    }

    // ================================================================ keys

    enum Key {
        COMMON("Common", "&a", Material.CHEST, Material.TRIPWIRE_HOOK),
        RARE("Rare", "&9", Material.ENDER_CHEST, Material.TRIPWIRE_HOOK),
        EPIC("Epic", "&5", Material.PURPLE_SHULKER_BOX, Material.TRIPWIRE_HOOK),
        LEGENDARY("Legendary", "&6", Material.RED_SHULKER_BOX, Material.TRIPWIRE_HOOK);

        final String title, color;
        final Material block, icon;

        Key(String title, String color, Material block, Material icon) {
            this.title = title;
            this.color = color;
            this.block = block;
            this.icon = icon;
        }

        static Key of(String s) {
            for (Key k : values()) if (k.name().equalsIgnoreCase(s) || k.title.equalsIgnoreCase(s)) return k;
            return null;
        }
    }

    int keys(UUID u, Key key) {
        return data.getInt(k(u, "keys." + key.name()), 0);
    }

    int allKeys(UUID u) {
        int n = 0;
        for (Key key : Key.values()) n += keys(u, key);
        return n;
    }

    /** The player who took the top prize of the latest arena event: a trophy by their name until the next one. */
    UUID champion() {
        String s = data.getString("champion");
        try {
            return s == null ? null : UUID.fromString(s);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    void giveKey(UUID u, Key key, int n) {
        if (ev != null && n > 0 && (key == Key.LEGENDARY || key == Key.EPIC) && !u.toString().equals(data.getString("champion"))) {
            data.set("champion", u.toString());
            Player cp = Bukkit.getPlayer(u);
            if (cp != null) EvadeHCF.msg(cp, "&6\u2655 &7You hold the &6event trophy &7by your name in KitPvP chat until the next event winner.");
        }
        data.set(k(u, "keys." + key.name()), Math.max(0, keys(u, key) + n));
        Player p = Bukkit.getPlayer(u);
        if (p != null && n > 0) {
            p.playSound(p.getLocation(), Sound.BLOCK_CHAIN_PLACE, 1f, 1.4f);
            EvadeHCF.msg(p, "&7You got " + (n > 1 ? n + "x " : "a ") + key.color + "&l" + key.title + " Key&7. Open it at the crates on the KitPvP island.");
        }
    }

    // ================================================================ the loot bag

    private List<ItemStack> bag(UUID u) {
        List<ItemStack> out = new ArrayList<>();
        for (Object o : data.getList(k(u, "bag"), List.of())) if (o instanceof ItemStack it) out.add(it);
        return out;
    }

    void addToBag(Player p, ItemStack... items) {
        List<ItemStack> b = bag(p.getUniqueId());
        for (ItemStack it : items) if (it != null) b.add(it);
        data.set(k(p.getUniqueId(), "bag"), b);
        if (!kp.safe(p.getLocation())) deliver(p);
    }

    /** Crate wins (John, Dec 16): straight into the inventory, marked so picking a kit keeps them. */
    static final org.bukkit.NamespacedKey WON = new org.bukkit.NamespacedKey("evadehcf", "crate_won");

    /** Puts a won item on (if it beats the kit's) or in the inventory; a full inventory drops it at the feet. Returns how many stacks dropped. */
    int giveNow(Player p, ItemStack it) {
        if (it == null || it.getType().isAir()) return 0;
        ItemMeta im = it.getItemMeta();
        if (im != null) {
            im.getPersistentDataContainer().set(WON, org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
            it.setItemMeta(im);
        }
        if (wear(p, it)) return 0;
        int dropped = 0;
        for (ItemStack left : p.getInventory().addItem(it).values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), left).setOwner(p.getUniqueId());
            dropped++;
        }
        return dropped;
    }

    /** Takes the crate wins out of the inventory (before a kit clears it), to give back after. */
    List<ItemStack> takeWon(Player p) {
        List<ItemStack> out = new ArrayList<>();
        var inv = p.getInventory();
        ItemStack[] c = inv.getContents();
        for (int i = 0; i < c.length; i++) {
            ItemStack it = c[i];
            if (it == null || !it.hasItemMeta() || !it.getItemMeta().getPersistentDataContainer().has(WON)) continue;
            out.add(it);
            inv.setItem(i, null);
        }
        return out;
    }

    /** Called when the player drops off the island with their kit on: the bag goes into their inventory. */
    void deliver(Player p) {
        List<ItemStack> b = bag(p.getUniqueId());
        if (b.isEmpty()) return;
        List<ItemStack> left = new ArrayList<>();
        for (ItemStack it : b) if (!wear(p, it)) left.addAll(p.getInventory().addItem(it).values());
        data.set(k(p.getUniqueId(), "bag"), left.isEmpty() ? null : left);
        save();
        EvadeHCF.msg(p, "&6Loot bag: &7" + (b.size() - left.size()) + " item" + (b.size() - left.size() == 1 ? "" : "s") + " added to your inventory. &8(Die and they're gone.)"
                + (left.isEmpty() ? "" : " &cNo room for " + left.size() + ", they wait for next time."));
    }

    // ================================================================ items

    private static ItemStack named(Material m, int n, String name, String... lore) {
        ItemStack it = new ItemStack(m, n);
        ItemMeta im = it.getItemMeta();
        im.displayName(EvadeHCF.c(name).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        List<net.kyori.adventure.text.Component> l = new ArrayList<>();
        for (String s : lore) l.add(EvadeHCF.c(s).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        im.lore(l);
        im.addItemFlags(ItemFlag.values());
        it.setItemMeta(im);
        return it;
    }

    private static ItemStack potion(Material m, PotionType t, int n) {
        ItemStack it = new ItemStack(m, n);
        PotionMeta pm = (PotionMeta) it.getItemMeta();
        pm.setBasePotionType(t);
        it.setItemMeta(pm);
        return it;
    }

    private static ItemStack custom(Material m, String name, Color c, PotionEffect... fxs) {
        ItemStack it = new ItemStack(m);
        PotionMeta pm = (PotionMeta) it.getItemMeta();
        pm.setColor(c);
        for (PotionEffect fx : fxs) pm.addCustomEffect(fx, true);
        pm.displayName(EvadeHCF.c(name).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        it.setItemMeta(pm);
        return it;
    }

    // ================================================================ the shop

    record Offer(String id, String name, int price, Supplier<ItemStack> item) {}

    private static final List<Offer> SHOP = List.of(
            new Offer("heal", "&d3x Splash Healing II", 30, () -> potion(Material.SPLASH_POTION, PotionType.STRONG_HEALING, 3)),
            new Offer("speed", "&bSpeed II (1:30)", 25, () -> potion(Material.POTION, PotionType.STRONG_SWIFTNESS, 1)),
            new Offer("fire", "&6Fire Resistance (8:00)", 15, () -> potion(Material.POTION, PotionType.LONG_FIRE_RESISTANCE, 1)),
            new Offer("strength", "&cStrength I (1:30)", org.bukkit.plugin.java.JavaPlugin.getPlugin(EvadeHCF.class).getConfig().getInt("prices.kitpvp-strength", 150), /* O66 */ () -> custom(Material.POTION, "&cStrength I &7(1:30)", Color.fromRGB(147, 36, 35), new PotionEffect(PotionEffectType.STRENGTH, 1800, 0))),
            new Offer("regen", "&dRegeneration (0:45)", 35, () -> potion(Material.POTION, PotionType.REGENERATION, 1)),
            new Offer("pearls", "&52x Ender Pearl", 30, () -> new ItemStack(Material.ENDER_PEARL, 2)),
            new Offer("snow", "&f16x Snowball", 10, () -> new ItemStack(Material.SNOWBALL, 16)),
            new Offer("arrows", "&716x Arrow", 10, () -> new ItemStack(Material.ARROW, 16)));
            // cobwebs removed: blocks can't be placed in KitPvP, so they did nothing (and O67 keeps webs out of KOTS/Hardpoint)

    /** Guide 13 "rotating daily shop": one offer a day is 30% off (same for everyone, changes at midnight ET). */
    static final int DEAL_OFF = 30;

    Offer dealToday() {
        Random r = new Random(today().toEpochDay() * 4447L + 11);
        return SHOP.get(r.nextInt(SHOP.size()));
    }

    int price(Offer o) {
        return o == dealToday() ? Math.max(1, (int) Math.round(o.price() * (100 - DEAL_OFF) / 100.0)) : o.price();
    }

    void openShop(Player p) {
        Menu m = new Menu(54, "&8KitPvP Shop");
        frame(m);
        m.set(4, named(Material.SUNFLOWER, 1, "&e&lYour coins: &f" + coins(p.getUniqueId()), "&7Earn coins from kills, streaks,", "&7quests, events and crates.",
                "&6Today's deal: &f" + dealToday().name() + " &6" + DEAL_OFF + "% off"), null);
        int[] slots = {19, 20, 21, 22, 23, 24, 25, 29, 31};
        for (int i = 0; i < SHOP.size() && i < slots.length; i++) {
            Offer o = SHOP.get(i);
            ItemStack show = o.item().get().clone();
            ItemMeta im = show.getItemMeta();
            im.displayName(EvadeHCF.c(o.name()).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            boolean deal = o == dealToday();
            if (deal) im.displayName(EvadeHCF.c("&6&lDEAL &r" + o.name()).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            im.lore(List.of(EvadeHCF.c(deal ? "&7Price: &m" + o.price() + "&r &e" + price(o) + " coins &6(" + DEAL_OFF + "% off today)" : "&7Price: &e" + o.price() + " coins").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false),
                    EvadeHCF.c("&8Goes in your loot bag for your next drop.").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false),
                    EvadeHCF.c("&e» Click to buy").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)));
            im.addItemFlags(ItemFlag.values());
            show.setItemMeta(im);
            m.set(slots[i], show, () -> buy(p, o));
        }
        m.set(49, named(Material.BARRIER, 1, "&cClose"), p::closeInventory);
        p.openInventory(m.inv);
    }

    private void buy(Player p, Offer o) {
        UUID u = p.getUniqueId();
        int cost = price(o);
        if (coins(u) < cost) {
            EvadeHCF.bad(p, "You need &f" + cost + " coins &cfor that (you have " + coins(u) + ").");
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1f);
            return;
        }
        addCoins(p, -cost);
        addToBag(p, o.item().get());
        quest(p, "shop", 1);
        save();
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
        EvadeHCF.msg(p, "Bought " + o.name() + "&7. It's in your loot bag for your next drop.");
        openShop(p);
    }

    // ================================================================ crates

    record Loot(int weight, String name, Supplier<ItemStack> item, int coins, Key key) {}

    private static final Map<Key, List<Loot>> LOOT = new EnumMap<>(Key.class);

    static {
        // gear prizes: better than any kit, kept until you die
        Supplier<ItemStack> ironProt2 = () -> gear(new Material[]{Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS}, Enchantment.PROTECTION, 2);
        Supplier<ItemStack> diaPiece = () -> gear(new Material[]{Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS}, Enchantment.PROTECTION, 1);
        Supplier<ItemStack> diaProt2 = () -> gear(new Material[]{Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS}, Enchantment.PROTECTION, 2);
        LOOT.put(Key.COMMON, List.of(
                new Loot(12, "&fIron Sword &7(Sharp II)", () -> gear(new Material[]{Material.IRON_SWORD}, Enchantment.SHARPNESS, 2), 0, null),
                new Loot(30, "&d2x Splash Healing II", () -> potion(Material.SPLASH_POTION, PotionType.STRONG_HEALING, 2), 0, null),
                new Loot(20, "&bSpeed II", () -> potion(Material.POTION, PotionType.STRONG_SWIFTNESS, 1), 0, null),
                new Loot(20, "&52x Ender Pearl", () -> new ItemStack(Material.ENDER_PEARL, 2), 0, null),
                new Loot(15, "&e30 coins", null, 30, null),
                new Loot(10, "&6Golden Apple", () -> new ItemStack(Material.GOLDEN_APPLE), 0, null),
                new Loot(5, "&6Fire Resistance &7(3:00) &f+ 15 coins", () -> potion(Material.POTION, PotionType.FIRE_RESISTANCE, 1), 15, null)));
        LOOT.put(Key.RARE, List.of(
                new Loot(25, "&62x Golden Apple", () -> new ItemStack(Material.GOLDEN_APPLE, 2), 0, null),
                new Loot(20, "&cStrength I", () -> potion(Material.POTION, PotionType.STRENGTH, 1), 0, null),
                new Loot(20, "&d4x Splash Healing II", () -> potion(Material.SPLASH_POTION, PotionType.STRONG_HEALING, 4), 0, null),
                new Loot(15, "&54x Ender Pearl", () -> new ItemStack(Material.ENDER_PEARL, 4), 0, null),
                new Loot(15, "&e80 coins", null, 80, null),
                new Loot(5, "&aCommon Key &f+ 40 coins", null, 40, Key.COMMON),
                new Loot(15, "&fIron Armour Piece &7(Prot II)", ironProt2, 0, null),
                new Loot(10, "&bDiamond Sword", () -> gear(new Material[]{Material.DIAMOND_SWORD}, null, 0), 0, null)));
        LOOT.put(Key.EPIC, List.of(
                new Loot(25, "&64x Golden Apple", () -> new ItemStack(Material.GOLDEN_APPLE, 4), 0, null),
                new Loot(15, "&cStrength I &7(8:00)", () -> potion(Material.POTION, PotionType.LONG_STRENGTH, 1), 0, null),
                new Loot(15, "&dRegeneration II", () -> potion(Material.POTION, PotionType.STRONG_REGENERATION, 1), 0, null),
                new Loot(15, "&56x Ender Pearl", () -> new ItemStack(Material.ENDER_PEARL, 6), 0, null),
                new Loot(20, "&e200 coins", null, 200, null),
                new Loot(10, "&9Rare Key", null, 0, Key.RARE),
                new Loot(20, "&bDiamond Armour Piece &7(Prot I)", diaPiece, 0, null),
                new Loot(12, "&bDiamond Sword &7(Sharp I)", () -> gear(new Material[]{Material.DIAMOND_SWORD}, Enchantment.SHARPNESS, 1), 0, null),
                new Loot(8, "&aBow &7(Power III, Punch I)", () -> gearBow(), 0, null)));
        LOOT.put(Key.LEGENDARY, List.of(
                new Loot(15, "&616x Golden Apple", () -> new ItemStack(Material.GOLDEN_APPLE, 16), 0, null),
                new Loot(20, "&68x Golden Apple", () -> new ItemStack(Material.GOLDEN_APPLE, 8), 0, null),
                new Loot(20, "&4Berserker Brew &7(Strength I, Speed II, Resistance I)", () -> custom(Material.POTION, "&4&lBerserker Brew", Color.fromRGB(150, 0, 0),
                        new PotionEffect(PotionEffectType.STRENGTH, 20 * 90, 0), new PotionEffect(PotionEffectType.SPEED, 20 * 90, 1), new PotionEffect(PotionEffectType.RESISTANCE, 20 * 90, 0)), 0, null),
                new Loot(20, "&e500 coins", null, 500, null),
                new Loot(15, "&5Epic Key", null, 0, Key.EPIC),
                new Loot(10, "&f&lResistance Draught &7(Resistance I 2:00)", () -> custom(Material.POTION, "&f&lResistance Draught", Color.fromRGB(150, 150, 170),
                        new PotionEffect(PotionEffectType.RESISTANCE, 20 * 120, 0)), 0, null),
                new Loot(25, "&b&lDiamond Armour Piece &7(Prot II)", diaProt2, 0, null),
                new Loot(15, "&b&lDiamond Sword &7(Sharp II)", () -> gear(new Material[]{Material.DIAMOND_SWORD}, Enchantment.SHARPNESS, 2), 0, null)));
    }

    private static final Random GEAR_RND = new Random();

    /** One random piece from the list, unbreakable, with the enchant. Marked so the loot bag knows to wear it. */
    private static ItemStack gear(Material[] pick, Enchantment e, int lvl) {
        ItemStack it = new ItemStack(pick[GEAR_RND.nextInt(pick.length)]);
        ItemMeta im = it.getItemMeta();
        if (e != null && lvl > 0) im.addEnchant(e, lvl, true);
        im.setUnbreakable(true);
        im.lore(List.of(EvadeHCF.c("&cCrate gear &8• &7lost when you die").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)));
        it.setItemMeta(im);
        return it;
    }

    private static ItemStack gearBow() {
        ItemStack b = gear(new Material[]{Material.BOW}, Enchantment.POWER, 3);
        ItemMeta im = b.getItemMeta();
        im.addEnchant(Enchantment.PUNCH, 1, true);
        b.setItemMeta(im);
        return b;
    }

    private static int tier(ItemStack it) {
        if (it == null) return -1;
        String n = it.getType().name();
        int base = n.startsWith("DIAMOND") ? 50 : n.startsWith("IRON") ? 40 : n.startsWith("CHAINMAIL") ? 30 : n.startsWith("GOLDEN") ? 20 : n.startsWith("STONE") ? 15 : n.startsWith("LEATHER") ? 10 : 0;
        return base + it.getEnchantmentLevel(Enchantment.PROTECTION) * 3 + it.getEnchantmentLevel(Enchantment.SHARPNESS) * 3 + it.getEnchantmentLevel(Enchantment.POWER);
    }

    /** Crate gear goes straight on when it beats what the kit gave you. Returns true when it was used. */
    private boolean wear(Player p, ItemStack it) {
        var inv = p.getInventory();
        String n = it.getType().name();
        org.bukkit.inventory.EquipmentSlot slot = n.endsWith("_HELMET") ? org.bukkit.inventory.EquipmentSlot.HEAD : n.endsWith("_CHESTPLATE") ? org.bukkit.inventory.EquipmentSlot.CHEST
                : n.endsWith("_LEGGINGS") ? org.bukkit.inventory.EquipmentSlot.LEGS : n.endsWith("_BOOTS") ? org.bukkit.inventory.EquipmentSlot.FEET : null;
        if (slot != null) {
            if (tier(inv.getItem(slot)) >= tier(it)) return false;
            inv.setItem(slot, it);
            return true;
        }
        if (n.endsWith("_SWORD") || n.equals("BOW")) {
            for (int s = 0; s < 9; s++) {
                ItemStack cur = inv.getItem(s);
                if (cur != null && cur.getType().name().endsWith(n.equals("BOW") ? "BOW" : "_SWORD")) {
                    if (tier(cur) >= tier(it)) return false;
                    inv.setItem(s, it);
                    return true;
                }
            }
        }
        return false;
    }

    private static int rolls(Key k) {
        return switch (k) {
            case COMMON -> 2;
            case RARE, EPIC -> 3;
            case LEGENDARY -> 4;
        };
    }

    private final Map<Location, Key> crateAt = new HashMap<>();
    private final Set<UUID> opening = new HashSet<>();
    private final Random rnd = new Random();

    /** Event chat for KitPvP players only, so HCF and the hub aren't spammed. */
    /** KitPvP and hub only: HCF players are mid-grind and don't need arena news. */
    private void realmCast(net.kyori.adventure.text.Component c) {
        for (Player o : Bukkit.getOnlinePlayers()) if (o.getWorld().getName().equals(KitPvp.WORLD)) o.sendMessage(c); // KitPvP only: not HCF, not the Hub
        Bukkit.getConsoleSender().sendMessage(c);
    }

    private void kpCast(net.kyori.adventure.text.Component c) {
        if (world != null) for (Player o : world.getPlayers()) o.sendMessage(c);
    }

    void openCrate(Player p, Key key) {
        UUID u = p.getUniqueId();
        if (opening.contains(u)) return;
        if (keys(u, key) <= 0) {
            EvadeHCF.bad(p, "You don't have a " + key.title + " Key. Win events, finish daily quests, level up or vote to earn keys.");
            p.playSound(p.getLocation(), Sound.BLOCK_CHEST_LOCKED, 0.8f, 1f);
            return;
        }
        giveKey(u, key, -1);
        opening.add(u);
        List<Loot> table = LOOT.get(key);
        int total = table.stream().mapToInt(Loot::weight).sum();
        List<Loot> won = new ArrayList<>();
        for (int i = 0; i < rolls(key); i++) {
            int r = rnd.nextInt(total);
            for (Loot l : table) {
                r -= l.weight();
                if (r < 0) {
                    won.add(l);
                    break;
                }
            }
        }
        // a short roll: clicks, then the reveal
        for (int i = 0; i < 8; i++) {
            int t = i;
            Bukkit.getScheduler().runTaskLater(hcf, () -> {
                if (!p.isOnline()) return;
                Loot show = table.get(rnd.nextInt(table.size()));
                p.sendActionBar(EvadeHCF.c(key.color + "&l" + key.title + " Crate &8» &f" + show.name()));
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.8f + t * 0.1f);
            }, i * 3L);
        }
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            opening.remove(u);
            if (!p.isOnline()) { // logged off mid-roll: give the key back rather than lose it
                giveKey(u, key, 1);
                save();
                return;
            }
            StringBuilder names = new StringBuilder();
            int dropped = 0;
            for (Loot l : won) {
                if (l.coins() > 0) addCoins(p, l.coins());
                if (l.key() != null) giveKey(u, l.key(), 1);
                if (l.item() != null) dropped += giveNow(p, l.item().get());
                names.append("\n &8» ").append(l.name());
            }
            quest(p, "crate", 1);
            // guide 13 "pity counter": every 10th crate of a kind also gives the next key up (Legendary: 500 coins)
            int opened = data.getInt(k(u, "crates-opened." + key.name()), 0) + 1;
            data.set(k(u, "crates-opened." + key.name()), opened);
            if (opened % PITY == 0) {
                Key up = key.ordinal() + 1 < Key.values().length ? Key.values()[key.ordinal() + 1] : null;
                if (up != null) giveKey(u, up, 1);
                else addCoins(p, 500);
                names.append("\n &6&l» LUCKY ").append(PITY).append("TH CRATE: ").append(up != null ? up.color + "&l" + up.title + " Key" : "&e&l500 coins");
            }
            save();
            p.sendMessage(EvadeHCF.c(key.color + "&l" + key.title.toUpperCase() + " CRATE &7You won:" + names + (won.stream().anyMatch(l -> l.item() != null) ? "\n&7Items are in your inventory." + (dropped > 0 ? " &cInventory full: " + dropped + (dropped == 1 ? " item" : " items") + " dropped at your feet." : "") : "")));
            p.playSound(p.getLocation(), key == Key.LEGENDARY ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
            p.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, p.getLocation().add(0, 1, 0), 40, 0.5, 0.8, 0.5, 0.3);
            if (key == Key.LEGENDARY || key == Key.EPIC)
                for (Player o : world.getPlayers()) if (o != p) o.sendMessage(EvadeHCF.c("&c&lKITPVP &8» &f" + p.getName() + " &7opened a " + key.color + "&l" + key.title + " Crate&7!"));
        }, 26L);
    }

    static final int PITY = 10;

    void preview(Player p, Key key) {
        Menu m = new Menu(36, key.color + key.title + " Crate rewards");
        frame(m);
        int slot = 10;
        int total = LOOT.get(key).stream().mapToInt(Loot::weight).sum();
        for (Loot l : LOOT.get(key)) {
            ItemStack show = l.item() != null ? l.item().get() : l.key() != null ? new ItemStack(Material.TRIPWIRE_HOOK) : new ItemStack(Material.SUNFLOWER);
            ItemMeta im = show.getItemMeta();
            im.displayName(EvadeHCF.c(l.name()).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            im.lore(List.of(EvadeHCF.c("&7Chance per roll: &f" + Math.round(100.0 * l.weight() / total) + "%").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)));
            im.addItemFlags(ItemFlag.values());
            show.setItemMeta(im);
            m.set(slot++, show, null);
            if (slot == 17) slot = 19;
        }
        m.set(31, named(Material.TRIPWIRE_HOOK, 1, key.color + "&lYou have " + keys(p.getUniqueId(), key) + " " + key.title + " Key" + (keys(p.getUniqueId(), key) == 1 ? "" : "s"),
                "&7Each crate rolls &f" + rolls(key) + " &7rewards.", "&7Keys come from events, daily quests,", "&7levelling up and voting. Never sold.",
                "&6Every " + PITY + "th " + key.title + " crate: &f+" + (key == Key.LEGENDARY ? "500 coins" : Key.values()[key.ordinal() + 1].title + " Key")
                        + " &8(" + (PITY - data.getInt(k(p.getUniqueId(), "crates-opened." + key.name()), 0) % PITY) + " to go)"), null);
        p.openInventory(m.inv);
    }

    void openKeys(Player p) {
        Menu m = new Menu(27, "&8Your keys");
        frame(m);
        int s = 10;
        for (Key key : Key.values()) {
            int n = keys(p.getUniqueId(), key);
            m.set(s, named(key.block, Math.max(1, Math.min(64, n)), key.color + "&l" + key.title + " Keys: &f" + n,
                    "&7Open at the " + key.title + " crate on the island.", "&e» Click to see the rewards"), () -> preview(p, key));
            s += 2;
        }
        m.set(22, named(Material.BOOK, 1, "&c&lHow to get keys",
                "&7» &fEvents &7(King of the Stairs, Kill Rush, Bounty Hunt)", "&7» &fDaily quests &7(talk to the Quest Master)",
                "&7» &fLevelling up &7(every 5 levels)", "&7» &fVoting &7for the server", "&8Keys are never sold."), null);
        p.openInventory(m.inv);
    }

    // ================================================================ daily quests

    record Quest(String type, int goal, String text) {}

    private static final List<Quest> POOL = List.of(
            new Quest("kill", 5, "Get 5 kills"), new Quest("kill", 10, "Get 10 kills"), new Quest("kill", 20, "Get 20 kills"),
            new Quest("streak", 3, "Reach a 3 kill streak"), new Quest("streak", 5, "Reach a 5 kill streak"), new Quest("streak", 8, "Reach an 8 kill streak"),
            new Quest("event", 1, "Fight in an arena event"), new Quest("crate", 1, "Open a crate"), new Quest("shop", 1, "Buy something from the shop"),
            new Quest("drop", 5, "Drop into the arena 5 times"), new Quest("kill", 15, "Get 15 kills"), new Quest("event", 2, "Fight in 2 arena events"));

    private LocalDate today() {
        return LocalDate.now(ET);
    }

    List<Quest> todays() {
        Random r = new Random(today().toEpochDay() * 7919L);
        List<Quest> pool = new ArrayList<>(POOL);
        Collections.shuffle(pool, r);
        List<Quest> out = new ArrayList<>();
        Set<String> types = new HashSet<>();
        for (Quest q : pool) {
            if (types.add(q.type())) out.add(q);
            if (out.size() == 3) break;
        }
        return out;
    }

    private String qk(UUID u, int i) {
        return k(u, "quests." + today() + "." + i);
    }

    void quest(Player p, String type, int value) {
        UUID u = p.getUniqueId();
        List<Quest> qs = todays();
        boolean any = false;
        for (int i = 0; i < qs.size(); i++) {
            Quest q = qs.get(i);
            if (!q.type().equals(type)) continue;
            int have = data.getInt(qk(u, i), 0);
            if (have >= q.goal()) continue;
            int now = type.equals("streak") ? Math.max(have, value) : have + value;
            data.set(qk(u, i), Math.min(now, q.goal()));
            if (now >= q.goal()) {
                any = true;
                addCoins(p, 40);
                giveKey(u, Key.COMMON, 1);
                addXp(p, 60);
                p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.3f);
                EvadeHCF.msg(p, "&a&lQuest done: &f" + q.text() + " &7(+40 coins, +60 xp, Common Key)");
                boolean all = true;
                for (int j = 0; j < qs.size(); j++) if (data.getInt(qk(u, j), 0) < qs.get(j).goal()) all = false;
                if (all) {
                    giveKey(u, Key.RARE, 1);
                    EvadeHCF.msg(p, "&6&lAll daily quests done! &7Bonus: a &9&lRare Key&7. New quests tomorrow.");
                }
            }
        }
        if (any) save();
    }

    void openQuests(Player p) {
        UUID u = p.getUniqueId();
        Menu m = new Menu(45, "&8Daily quests & level");
        frame(m);
        int lvl = level(u);
        long in = into(xp(u)), of = need(lvl);
        m.set(4, named(Material.EXPERIENCE_BOTTLE, 1, "&c&lLevel " + lvl, bar(in, of) + " &7" + in + "/" + of + " xp",
                "&7Kills give &f10 xp&7, streaks and quests give more.", "&7Every level gives coins. Every &f5 &7levels gives a key.", prestige == null ? "" : prestige.progress(u)), null);
        List<Quest> qs = todays();
        int[] slots = {20, 22, 24};
        for (int i = 0; i < qs.size(); i++) {
            Quest q = qs.get(i);
            int have = data.getInt(qk(u, i), 0);
            boolean done = have >= q.goal();
            m.set(slots[i], named(done ? Material.LIME_DYE : Material.PAPER, 1, (done ? "&a&l✔ " : "&e&l") + q.text(),
                    bar(have, q.goal()) + " &7" + have + "/" + q.goal(), "&7Reward: &e40 coins&7, &b60 xp&7, &aCommon Key"), null);
        }
        m.set(31, named(Material.CLOCK, 1, "&7New quests at midnight ET", "&7Finish all three for a bonus &9Rare Key&7."), null);
        m.set(40, named(Material.BARRIER, 1, "&cClose"), p::closeInventory);
        p.openInventory(m.inv);
    }

    // ================================================================ kills (called by KitPvp)

    /** killer|victim -> recent kill times, for the anti-farming rule */
    private final Map<String, Deque<Long>> recentKills = new HashMap<>();

    /** True when this kill should pay nothing: same IP, or the same victim killed 3+ times in 10 minutes. */
    boolean farmed(Player killer, Player victim) {
        try {
            if (killer.getAddress() != null && victim.getAddress() != null
                    && killer.getAddress().getAddress().equals(victim.getAddress().getAddress())) return true;
        } catch (Throwable ignored) {
        }
        long now = System.currentTimeMillis();
        Deque<Long> d = recentKills.computeIfAbsent(killer.getUniqueId() + "|" + victim.getUniqueId(), x -> new ArrayDeque<>());
        while (!d.isEmpty() && now - d.peekFirst() > 10 * 60_000L) d.pollFirst();
        d.addLast(now);
        if (recentKills.size() > 2000) { // prune stale pairs only; recent history keeps the anti-farm check working
            recentKills.values().removeIf(q -> {
                while (!q.isEmpty() && now - q.peekFirst() > 10 * 60_000L) q.pollFirst();
                return q.isEmpty();
            });
        }
        return d.size() > 3;
    }

    void onKill(Player killer, Player victim, int streak) {
        onKill(killer, victim, streak, 1.0);
    }

    /** An assist: coins and XP by the share of damage dealt, so helping in a fight pays too. */
    void onAssist(Player a, Player victim, double share) {
        if (a == null || farmed(a, victim)) return;
        int c = Math.max(1, (int) Math.round(5 * share)), xp = Math.max(1, (int) Math.round(10 * share));
        addCoins(a, c);
        addXp(a, xp);
        a.sendActionBar(EvadeHCF.c("&7Assist on &f" + victim.getName() + " &8(" + Math.round(share * 100) + "%) &e+" + c + " coins &8• &b+" + xp + " xp"));
    }

    /** share: the killer's part of the damage; a kill stolen with the last hit pays less. Never under 30%. */
    void onKill(Player killer, Player victim, int streak, double share) {
        if (killer == null) return;
        onKill(killer, victim, streak, share, farmed(killer, victim));
    }

    /** farmed: the result of one farmed() call by the caller (calling it twice would count the kill twice). */
    void onKill(Player killer, Player victim, int streak, double share, boolean farmed) {
        if (killer == null) return;
        share = Math.max(0.3, Math.min(1.0, share));
        if (farmed) {
            killer.sendActionBar(EvadeHCF.c("&7No rewards: same player too often (or same network)."));
            return;
        }
        int c = 5 + (streak % 5 == 0 ? 25 : 0);
        int xp = 10 + Math.min(streak, 10);
        boolean op = holdsOutpost(killer);
        if (op) {
            c = (int) Math.round(c * 1.5);
            xp = (int) Math.round(xp * 1.5);
        }
        if (ev instanceof Golden) {
            c *= 2;
            xp *= 2;
        }
        int kotw = plus == null ? 0 : plus.weekly.bonusPct(killer); // X16 Kit of the Week
        if (kotw > 0) {
            c = (int) Math.round(c * (1 + kotw / 100.0));
            xp = (int) Math.round(xp * (1 + kotw / 100.0));
        }
        c = Math.max(1, (int) Math.round(c * share));
        xp = Math.max(1, (int) Math.round(xp * share));
        int up = level(victim.getUniqueId()) - level(killer.getUniqueId());
        if (up > 0) xp += Math.min(10, up); // beating a higher level pays a little more (farmed() already blocks teammates and the same IP)
        try {
            killFx(killer, victim.getLocation());
        } catch (Throwable ignored) {
        }
        addCoins(killer, c);
        addXp(killer, xp);
        killer.sendActionBar(EvadeHCF.c("&e+" + c + " coins &8• &b+" + xp + " xp" + (op ? " &4(Outpost +50%)" : "") + (kotw > 0 ? " &6(Kit of the Week +" + kotw + "%)" : "")));
        quest(killer, "kill", 1);
        quest(killer, "streak", streak);
        if (ev != null) ev.kill(killer, victim);
        save();
    }

    void onDeath(Player victim) {
        if (ev != null) ev.died(victim);
        outpostDeath(victim, victim.getKiller());
    }

    /** O91: dying drops every outpost you hold; the killer takes one of them if they hold fewer than 2 (and the kill isn't farmed). */
    private void outpostDeath(Player v, Player k) {
        List<Outpost> lost = new ArrayList<>();
        for (Outpost o : outposts) if (v.getUniqueId().equals(o.owner)) lost.add(o);
        if (lost.isEmpty()) return;
        for (Outpost o : lost) {
            o.owner = null;
            o.capper = null;
            o.progress = 0;
        }
        Outpost took = null;
        if (k != null && k != v && kp.in(k) && held(k.getUniqueId()) < OUTPOST_MAX && !farmed(k, v)) {
            took = lost.get(0);
            took.owner = k.getUniqueId();
        }
        StringBuilder names = new StringBuilder();
        for (Outpost o : lost) names.append(names.length() > 0 ? "&7, " : "").append(o.name);
        String msg = "&f" + v.getName() + " &7died and dropped " + names + "&7." + (took != null ? " &c" + k.getName() + " &7took " + took.name + "&7." : "");
        for (Player w : world.getPlayers()) w.sendMessage(EvadeHCF.c(msg));
    }

    void onDrop(Player p) {
        quest(p, "drop", 1);
        if (ev != null && !ev.played.contains(p.getUniqueId())) {
            ev.played.add(p.getUniqueId());
            quest(p, "event", 1);
        }
        deliver(p);
    }

    // ================================================================ events

    private abstract class Ev {
        final String id, name, about;
        final BossBar bar = BossBar.bossBar(net.kyori.adventure.text.Component.empty(), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        final Set<UUID> played = new HashSet<>();
        int left;

        Ev(String id, String name, String about, int seconds) {
            this.id = id;
            this.name = name;
            this.about = about;
            this.left = seconds;
        }

        abstract void tick();

        /** Runs once when the event really starts (make() also builds events just to read their names). */
        void begin() {}

        void kill(Player k, Player v) {}

        void died(Player v) {}

        void hit(Player a, Player v, double dmg) {}

        /** Staff stopped it early: take away anything it placed, no prizes. */
        void clear() {}

        abstract void end(boolean timeUp);

        void show(String text, float progress) {
            bar.name(EvadeHCF.c(text));
            bar.progress(Math.max(0f, Math.min(1f, progress)));
            for (Player p : world.getPlayers()) p.showBossBar(bar);
        }

        void hide() {
            for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(bar);
        }
    }

    private Ev ev;

    /** True while a KitPvP arena event runs: the map rotation waits for it. */
    boolean eventLive() {
        return ev != null;
    }

    /** Events 2.0: one arena event win for this player, counted on /kpevent top and the weekly recap. */
    private void evWin(UUID u) {
        if (ev != null && u != null && hcf.eventsMax != null) hcf.eventsMax.kpWin(u, ev.id, ev.name);
    }
    private int nextIn = 15 * 60, rotation;
    private static final int GAP = 20 * 60;

    private Location stairsTop;

    /** King of the Stairs: an original stepped tower on the south road. Stand alone on top to rule. */
    private void buildStairs() {
        int cx = -2, cz = 54;
        int base = 40;
        for (int y = 100; y > 0; y--) {
            Material m = world.getBlockAt(cx, y, cz).getType();
            if (m.isSolid() && !m.name().contains("LEAVES") && !m.name().contains("LOG")) {
                base = y;
                break;
            }
        }
        if (base < 30 || base > 60) base = 40;
        for (int x = cx - 6; x <= cx + 6; x++)
            for (int z = cz - 6; z <= cz + 6; z++)
                for (int y = base + 1; y <= base + 14; y++) world.getBlockAt(x, y, z).setType(Material.AIR, false);
        for (int i = 0; i <= 5; i++) {
            int r = 6 - i, y = base + 1 + i;
            for (int x = cx - r; x <= cx + r; x++)
                for (int z = cz - r; z <= cz + r; z++) {
                    boolean ex = Math.abs(x - cx) == r, ez = Math.abs(z - cz) == r;
                    Block b = world.getBlockAt(x, y, z);
                    if (r > 0 && ex && ez) b.setType(i % 2 == 0 ? Material.CHISELED_STONE_BRICKS : Material.RED_NETHER_BRICKS, false);
                    else if (r > 0 && (ex || ez)) {
                        b.setType(i % 2 == 0 ? Material.STONE_BRICK_STAIRS : Material.POLISHED_ANDESITE_STAIRS, false);
                        Stairs s = (Stairs) b.getBlockData();
                        s.setFacing(ex ? (x < cx ? BlockFace.EAST : BlockFace.WEST) : (z < cz ? BlockFace.SOUTH : BlockFace.NORTH));
                        b.setBlockData(s, false);
                    } else b.setType(r == 0 ? Material.GOLD_BLOCK : (x + z) % 2 == 0 ? Material.STONE_BRICKS : Material.POLISHED_ANDESITE, false);
                }
        }
        for (int[] c : new int[][]{{-6, -6}, {6, -6}, {-6, 6}, {6, 6}}) {
            world.getBlockAt(cx + c[0], base + 2, cz + c[1]).setType(Material.POLISHED_BLACKSTONE_BRICK_WALL, false);
            world.getBlockAt(cx + c[0], base + 3, cz + c[1]).setType(Material.LANTERN, false);
        }
        data.set("stairs", List.of(cx, base + 7, cz));
        hcf.getLogger().info("King of the Stairs tower built at " + cx + "," + (base + 6) + "," + cz + ".");
    }

    /**
     * The giant King of the Stairs: a two-turn spiral staircase around a dark pillar on the north lawn, about 30 blocks tall.
     * Some steps are missing (jump the gap) and some have holes. The gold-centred platform on top is the throne.
     */
    private void buildGiantStairs() {
        // take down the old small stepped tower on the south road so there's only one King of the Stairs
        List<Integer> old = data.getIntegerList("stairs");
        if (old.size() == 3 && old.get(2) > 0) {
            int ox = old.get(0), oz = old.get(2), ob = old.get(1) - 7;
            for (int x = ox - 6; x <= ox + 6; x++)
                for (int z = oz - 6; z <= oz + 6; z++)
                    for (int y = ob + 1; y <= ob + 7; y++) world.getBlockAt(x, y, z).setType(Material.AIR, false);
        }
        int cx = 20, cz = -110;
        int base = groundY(cx, cz);
        if (base < 18 || base > 60) base = 24;
        final int H = 30, R = 6;
        // clear a cylinder for the build (trees, bushes)
        for (int x = cx - R - 3; x <= cx + R + 3; x++)
            for (int z = cz - R - 3; z <= cz + R + 3; z++) {
                if (Math.hypot(x - cx, z - cz) > R + 3) continue;
                for (int y = base + 1; y <= base + H + 8; y++) world.getBlockAt(x, y, z).setType(Material.AIR, false);
            }
        // a dark stone floor ring round the foot so it reads as one build
        for (int x = cx - R - 2; x <= cx + R + 2; x++)
            for (int z = cz - R - 2; z <= cz + R + 2; z++) {
                double d = Math.hypot(x - cx, z - cz);
                if (d > R + 2) continue;
                world.getBlockAt(x, base, z).setType(d > R + 1 ? Material.BLACK_CONCRETE : (x + z) % 2 == 0 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.RED_NETHER_BRICKS, false);
            }
        // the pillar
        for (int y = base + 1; y <= base + H; y++)
            for (int x = cx - 1; x <= cx + 1; x++)
                for (int z = cz - 1; z <= cz + 1; z++)
                    world.getBlockAt(x, y, z).setType(y % 6 == 0 ? Material.RED_NETHER_BRICKS : Material.POLISHED_BLACKSTONE_BRICKS, false);
        // the spiral: two full turns, rising H blocks, path 3 wide (radius 4 to 6)
        Random r = new Random(7);
        double turns = 2.0, total = turns * Math.PI * 2;
        Set<Long> done = new HashSet<>();
        for (double a = 0; a <= total; a += 0.004) {
            int step = (int) Math.floor(a / total * H);
            boolean gap = step % 5 == 4 && (a / total * H - step) < 0.55; // a missing chunk every 5th step
            for (int rr = 4; rr <= R; rr++) {
                int x = cx + (int) Math.round(Math.cos(a) * rr), z = cz + (int) Math.round(Math.sin(a) * rr), y = base + 1 + step;
                long key = (((long) x & 0xFFFF) << 32) | (((long) z & 0xFFFF) << 16) | (y & 0xFFFF);
                if (!done.add(key)) continue;
                if (gap) continue;
                if (step > 2 && rr != 5 && r.nextInt(9) == 0) continue; // holes on the edges
                world.getBlockAt(x, y, z).setType(step % 10 < 5 ? Material.STONE_BRICKS : Material.RED_NETHER_BRICKS, false);
            }
        }
        // the throne platform on top
        int ty = base + H + 1;
        for (int x = cx - 3; x <= cx + 3; x++)
            for (int z = cz - 3; z <= cz + 3; z++) {
                double d = Math.hypot(x - cx, z - cz);
                if (d > 3.3) continue;
                world.getBlockAt(x, ty, z).setType(x == cx && z == cz ? Material.GOLD_BLOCK : d > 2.4 ? Material.BLACK_CONCRETE : Material.RED_CONCRETE, false);
            }
        world.getBlockAt(cx, ty - 1, cz).setType(Material.GLOWSTONE, false);
        data.set("stairs", List.of(cx, ty + 1, cz));
        hcf.getLogger().info("Giant King of the Stairs built at " + cx + "," + ty + "," + cz + ".");
    }

    private Location top() {
        if (stairsTop == null) {
            List<Integer> s = data.getIntegerList("stairs");
            stairsTop = s.size() == 3 ? new Location(world, s.get(0) + 0.5, s.get(1), s.get(2) + 0.5) : new Location(world, -1.5, 47, 54.5);
        }
        return stairsTop;
    }

    private final class Kots extends Ev {
        final Map<UUID, Integer> held = new HashMap<>(), most = new HashMap<>();
        static final int WIN = 10;

        Kots() {
            super("kots", "&6&lKing of the Stairs", "Climb the giant staircase on the north lawn. Jump the gaps, mind the holes. First to hold the top alone for 10 seconds wins a key.", 8 * 60);
        }

        @Override
        void tick() {
            Location t = top();
            List<Player> on = new ArrayList<>();
            for (Player p : world.getPlayers())
                if (!kp.safe(p.getLocation()) && p.getGameMode() == GameMode.SURVIVAL && !p.isDead()
                        && Math.hypot(p.getX() - t.getX(), p.getZ() - t.getZ()) <= 3.4 && p.getY() >= t.getY() - 1.2 && p.getY() <= t.getY() + 3) on.add(p);
            world.spawnParticle(Particle.DUST, t.clone().add(0, 0.2, 0), 16, 2.4, 0.1, 2.4, new Particle.DustOptions(Color.fromRGB(220, 30, 30), 1.4f));
            if (on.size() == 1) {
                Player k = on.get(0);
                held.keySet().removeIf(u -> !u.equals(k.getUniqueId()));
                int h = held.merge(k.getUniqueId(), 1, Integer::sum);
                most.merge(k.getUniqueId(), h, Math::max);
                show("&6&lKING OF THE STAIRS &8» &f" + k.getName() + " &7rules &e" + h + "/" + WIN + "s", h / (float) WIN);
                if (h == 5) for (Player o : world.getPlayers()) o.sendMessage(EvadeHCF.c("&6&lSTAIRS &8» &f" + k.getName() + " &7has ruled for &e" + h + "s&7."));
                if (h >= WIN) {
                    win(k);
                    finish();
                }
            } else if (on.size() > 1) {
                held.clear();
                show("&6&lKING OF THE STAIRS &8» &cContested! &7(" + on.size() + " on top)", 1f);
            } else {
                held.clear();
                UUID best = most.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
                show("&6&lKING OF THE STAIRS &8» &7The top is empty" + (best == null ? "" : " &8• &7best: &f" + Bukkit.getOfflinePlayer(best).getName() + " " + most.get(best) + "s") + " &8• &f" + EvadeHCF.time(left), left / (8f * 60));
            }
        }

        void win(Player k) {
            evWin(k.getUniqueId());
            giveKey(k.getUniqueId(), Key.LEGENDARY, 1);
            addCoins(k, 150);
            addXp(k, 200);
            kpCast(EvadeHCF.c("&6&lKING OF THE STAIRS &8» &f" + k.getName() + " &7is the &6King of the Stairs&7! &8(&6Legendary Key&8, &e150 coins&8)"));
            world.playSound(top(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 2f, 1f);
        }

        @Override
        void end(boolean timeUp) {
            if (!timeUp) return;
            UUID best = most.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
            Player p = best == null ? null : Bukkit.getPlayer(best);
            if (p != null && most.get(best) >= 5) {
                evWin(best);
                giveKey(best, Key.EPIC, 1);
                addCoins(p, 75);
                kpCast(EvadeHCF.c("&6&lKING OF THE STAIRS &8» &7Time's up. &f" + p.getName() + " &7ruled longest (" + most.get(best) + "s) and takes an &5Epic Key&7."));
            } else kpCast(EvadeHCF.c("&6&lKING OF THE STAIRS &8» &7Time's up. Nobody claimed the throne."));
        }
    }

    private final class Rush extends Ev {
        final Map<UUID, Integer> kills = new HashMap<>();

        Rush() {
            super("rush", "&c&lKill Rush", "Five minutes. Most kills wins. Top 3 get keys.", 5 * 60);
        }

        @Override
        void kill(Player k, Player v) {
            int n = kills.merge(k.getUniqueId(), 1, Integer::sum);
            k.sendActionBar(EvadeHCF.c("&c&lKILL RUSH &8» &f" + n + " &7kills"));
        }

        @Override
        void tick() {
            List<Map.Entry<UUID, Integer>> top = new ArrayList<>(kills.entrySet());
            top.sort((a, b) -> b.getValue() - a.getValue());
            String lead = top.isEmpty() ? "&7No kills yet" : "&f" + Bukkit.getOfflinePlayer(top.get(0).getKey()).getName() + " &c" + top.get(0).getValue();
            show("&c&lKILL RUSH &8» &7Leader: " + lead + " &8• &f" + EvadeHCF.time(left), left / (5f * 60));
        }

        @Override
        void end(boolean timeUp) {
            List<Map.Entry<UUID, Integer>> top = new ArrayList<>(kills.entrySet());
            top.sort((a, b) -> b.getValue() - a.getValue());
            Key[] prize = {Key.EPIC, Key.RARE, Key.COMMON};
            StringBuilder sb = new StringBuilder("&c&lKILL RUSH &8» &7Over!");
            for (int i = 0; i < Math.min(3, top.size()); i++) {
                UUID u = top.get(i).getKey();
                if (i == 0) evWin(u);
                giveKey(u, prize[i], 1);
                Player p = Bukkit.getPlayer(u);
                if (p != null) addCoins(p, 100 - 30 * i);
                sb.append("\n &8#").append(i + 1).append(" &f").append(Bukkit.getOfflinePlayer(u).getName()).append(" &c").append(top.get(i).getValue())
                        .append(" kills &8» ").append(prize[i].color).append(prize[i].title).append(" Key");
            }
            if (top.isEmpty()) sb.append(" &7Nobody got a kill.");
            kpCast(EvadeHCF.c(sb.toString()));
        }
    }

    private final class Bounty extends Ev {
        UUID target;
        int survived;

        Bounty() {
            super("bounty", "&4&lBounty Hunt", "One fighter gets a glowing bounty. Kill them for a Rare Key. Survive 3 minutes as the target for an Epic Key.", 3 * 60);
        }

        Player pick() {
            List<Player> c = new ArrayList<>();
            for (Player p : world.getPlayers()) if (!kp.safe(p.getLocation()) && p.getGameMode() == GameMode.SURVIVAL && !p.isDead()) c.add(p);
            return c.isEmpty() ? null : c.get(rnd.nextInt(c.size()));
        }

        @Override
        void tick() {
            Player t = target == null ? null : Bukkit.getPlayer(target);
            if (t == null || !kp.in(t) || kp.safe(t.getLocation())) {
                Player n = pick();
                if (n == null) {
                    show("&4&lBOUNTY HUNT &8» &7Waiting for someone in the arena... &8• &f" + EvadeHCF.time(left), left / 180f);
                    return;
                }
                if (t != null) t.removePotionEffect(PotionEffectType.GLOWING);
                target = n.getUniqueId();
                left = 180;
                t = n;
                t.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 20 * 200, 0, false, false));
                for (Player o : world.getPlayers()) o.sendMessage(EvadeHCF.c("&4&lBOUNTY &8» &f" + n.getName() + " &7has a bounty! They glow. Kill them for a &9Rare Key&7."));
                t.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&4&lYOU'RE THE BOUNTY"), EvadeHCF.c("&7Survive 3 minutes for an &5Epic Key")));
            }
            show("&4&lBOUNTY HUNT &8» &f" + t.getName() + " &7is the target &8• &f" + EvadeHCF.time(left), left / 180f);
        }

        @Override
        void kill(Player k, Player v) {
            if (!v.getUniqueId().equals(target)) return;
            evWin(k.getUniqueId());
            giveKey(k.getUniqueId(), Key.RARE, 1);
            addCoins(k, 100);
            kpCast(EvadeHCF.c("&4&lBOUNTY &8» &f" + k.getName() + " &7claimed the bounty on &f" + v.getName() + "&7! &8(&9Rare Key&8, &e100 coins&8)"));
            target = null;
            finish();
        }

        @Override
        void end(boolean timeUp) {
            Player t = target == null ? null : Bukkit.getPlayer(target);
            if (t != null) {
                t.removePotionEffect(PotionEffectType.GLOWING);
                if (timeUp) {
                    evWin(target);
                    giveKey(target, Key.EPIC, 1);
                    addCoins(t, 150);
                    kpCast(EvadeHCF.c("&4&lBOUNTY &8» &f" + t.getName() + " &7survived the hunt! &8(&5Epic Key&8, &e150 coins&8)"));
                }
            }
        }
    }

    // ---------------------------------------------------------------- the temple, the outpost and the newer events

    private Location templeAt;
    /** The temple in the middle of the Agora arena, right under the drop hole. */
    private Location temple() {
        if (templeAt == null) {
            int y = 44;
            for (int yy = 60; yy >= 35; yy--) {
                Material m = world.getBlockAt(-2, yy, 26).getType();
                if (m.isSolid() && !m.name().contains("LEAVES")) {
                    y = yy;
                    break;
                }
            }
            templeAt = new Location(world, -1.5, y + 1, 26.5);
        }
        return templeAt;
    }

    /** Ground level at x,z: the first solid block that isn't part of a tree, scanning down. */
    private int groundY(int x, int z) {
        for (int y = 130; y >= 10; y--) {
            Material m = world.getBlockAt(x, y, z).getType();
            String n = m.name();
            if (m.isSolid() && !n.contains("LEAVES") && !n.contains("LOG") && !n.endsWith("_WOOD") && !n.contains("FENCE")) return y;
        }
        return 24;
    }

    /** One capture pad. Each gives its holder a different perk. A player can hold at most two. */
    final class Outpost {
        final String id, name, perk;
        final Material icon, tile;
        final Color color;
        final PotionEffectType fx;
        final int amp, x, z;
        Location at;
        UUID owner, capper;
        int progress;

        Outpost(String id, String name, String perk, Material icon, Material tile, Color color, PotionEffectType fx, int amp, int x, int z) {
            this.id = id;
            this.name = name;
            this.perk = perk;
            this.icon = icon;
            this.tile = tile;
            this.color = color;
            this.fx = fx;
            this.amp = amp;
            this.x = x;
            this.z = z;
        }

        Location at() {
            if (at == null) {
                List<Integer> s = data.getIntegerList("outposts." + id);
                if (s.size() != 3 && id.equals("gold")) s = data.getIntegerList("outpost");
                at = s.size() == 3 ? new Location(world, s.get(0) + 0.5, s.get(1), s.get(2) + 0.5) : new Location(world, x + 0.5, groundY(x, z) + 1, z + 0.5);
            }
            return at;
        }

        String holo() {
            return id.equals("gold") ? "arena_outpost" : "arena_outpost_" + id;
        }
    }

    // ================================================================ launch pads
    // A classic arena touch: gold plates on red blocks round the temple fling you toward the far outposts,
    // so fights spread over the whole map. No fall damage from a launch. Every block changed is logged:
    // /kpevent pads remove puts them back.

    private final Map<String, double[]> pads = new HashMap<>(); // "x y z" of the plate -> target x, z
    private final Map<UUID, Long> padCd = new HashMap<>();
    private final Map<UUID, Long> launched = new HashMap<>(); // player -> when the fall shield runs out

    private void loadPads() {
        pads.clear();
        for (String s : data.getStringList("pads.at")) {
            String[] q = s.split(" ");
            if (q.length == 5) pads.put(q[0] + " " + q[1] + " " + q[2], new double[]{Double.parseDouble(q[3]), Double.parseDouble(q[4])});
        }
    }

    String buildPads() {
        if (!data.getStringList("pads.at").isEmpty()) return "Launch pads are already in (" + data.getStringList("pads.at").size() + ").";
        Location c = temple();
        List<String> at = new ArrayList<>(), orig = new ArrayList<>(), why = new ArrayList<>();
        for (Outpost o : outposts) {
            if (!built(o)) continue;
            Location to = o.at();
            double dx = to.getX() - c.getX(), dz = to.getZ() - c.getZ(), d = Math.hypot(dx, dz);
            if (d < 60) continue; // the gold outpost is a short walk
            boolean ok = false;
            for (int r = 16; r <= 26 && !ok; r += 2) {
                int x = (int) Math.floor(c.getX() + dx / d * r), z = (int) Math.floor(c.getZ() + dz / d * r);
                // scan near the arena floor only: the floating island above would fool a top-down scan
                int y = Integer.MIN_VALUE;
                for (int yy = c.getBlockY() + 12; yy >= c.getBlockY() - 14; yy--) {
                    Material m = world.getBlockAt(x, yy, z).getType();
                    String n = m.name();
                    if (m.isSolid() && !n.contains("LEAVES") && !n.contains("LOG") && !n.endsWith("_WOOD") && !n.contains("FENCE")) {
                        y = yy;
                        break;
                    }
                }
                if (y == Integer.MIN_VALUE) continue;
                Block base = world.getBlockAt(x, y, z), plate = base.getRelative(BlockFace.UP);
                Material pm = plate.getType(), um = plate.getRelative(BlockFace.UP).getType();
                boolean clearAbove = (pm.isAir() || (!pm.isSolid() && plate.getBlockData() instanceof org.bukkit.block.data.Levelled == false && !pm.name().contains("WATER")))
                        && (um.isAir() || !um.isSolid());
                if (!base.getType().isSolid() || base.getType().name().contains("PATH") || base.getType().name().contains("SLAB") || base.getType().name().contains("STAIRS") || !clearAbove || Math.abs(y + 1 - c.getY()) > 14) continue;
                orig.add(x + " " + y + " " + z + "|" + base.getBlockData().getAsString());
                orig.add(x + " " + (y + 1) + " " + z + "|" + plate.getBlockData().getAsString());
                base.setType(Material.REDSTONE_BLOCK, false);
                plate.setType(Material.LIGHT_WEIGHTED_PRESSURE_PLATE, false);
                at.add(x + " " + (y + 1) + " " + z + " " + to.getX() + " " + to.getZ());
                ok = true;
            }
            if (!ok) why.add(o.id);
        }
        data.set("pads.at", at);
        data.set("pads.orig", orig);
        save();
        loadPads();
        return "Launch pads in: " + at.size() + (why.isEmpty() ? "." : " (no flat open ground toward " + String.join(", ", why) + ")") + " Temple y " + c.getBlockY() + ".";
    }

    String removePads() {
        List<String> orig = new ArrayList<>(data.getStringList("pads.orig"));
        Collections.reverse(orig);
        int n = 0;
        for (String s : orig) {
            int i = s.indexOf('|');
            String[] q = s.substring(0, i).split(" ");
            try {
                world.getBlockAt(Integer.parseInt(q[0]), Integer.parseInt(q[1]), Integer.parseInt(q[2])).setBlockData(Bukkit.createBlockData(s.substring(i + 1)), false);
                n++;
            } catch (Exception ignored) {
            }
        }
        data.set("pads", null);
        save();
        pads.clear();
        return "Launch pads removed (" + n + " blocks put back).";
    }

    @EventHandler(ignoreCancelled = false)
    public void onPad(PlayerInteractEvent e) {
        if (e.getAction() != org.bukkit.event.block.Action.PHYSICAL || e.getClickedBlock() == null) return;
        Block b = e.getClickedBlock();
        if (b.getType() != Material.LIGHT_WEIGHTED_PRESSURE_PLATE || world == null || !b.getWorld().equals(world)) return;
        if (pads.isEmpty()) loadPads();
        double[] to = pads.get(b.getX() + " " + b.getY() + " " + b.getZ());
        if (to == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (kp.busy(p)) return;
        if (kp.tagged(p)) {
            p.sendActionBar(EvadeHCF.c("&cCan't use launch pads in combat"));
            return;
        }
        long now = System.currentTimeMillis();
        if (padCd.getOrDefault(p.getUniqueId(), 0L) > now) return;
        padCd.put(p.getUniqueId(), now + 2000);
        double dx = to[0] - p.getX(), dz = to[1] - p.getZ(), d = Math.hypot(dx, dz);
        p.setVelocity(new org.bukkit.util.Vector(dx / d * 1.2, 1.3, dz / d * 1.2));
        launched.put(p.getUniqueId(), now + 16000);
        // far outposts are 150-300 blocks out: keep carrying the player in a glide until about 15 blocks short,
        // then let them float down. Any hit, a combat tag or touching the ground ends the ride.
        UUID id = p.getUniqueId();
        new org.bukkit.scheduler.BukkitRunnable() {
            int ticks;
            double hp = p.getHealth();

            @Override
            public void run() {
                ticks += 2;
                if (!p.isOnline() || p.isDead() || !kp.in(p) || !launched.containsKey(id) || kp.tagged(p) || p.getHealth() < hp
                        || (ticks > 10 && (((org.bukkit.entity.Entity) p).isOnGround() || p.isInWater())) || ticks > 240) {
                    if (p.isOnline() && !((org.bukkit.entity.Entity) p).isOnGround()) p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 60, 0, true, false, false));
                    cancel();
                    return;
                }
                double rx = to[0] - p.getX(), rz = to[1] - p.getZ(), rd = Math.hypot(rx, rz);
                if (rd < 15) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 80, 0, true, false, false));
                    cancel();
                    return;
                }
                if (ticks < 8) return; // let the first hop clear the temple
                double vy = ticks < 20 ? 0.05 : -0.03; // a level glide that sinks gently, never a climb
                p.setVelocity(new org.bukkit.util.Vector(rx / rd * 1.5, vy, rz / rd * 1.5));
                p.setFallDistance(0);
                if (ticks % 6 == 0) world.spawnParticle(Particle.CLOUD, p.getLocation(), 3, 0.2, 0.1, 0.2, 0.01);
            }
        }.runTaskTimer(hcf, 2L, 2L);
        world.playSound(p.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1f, 0.9f);
        world.spawnParticle(Particle.CLOUD, p.getLocation(), 20, 0.3, 0.1, 0.3, 0.05);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPadFall(org.bukkit.event.entity.EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Long until = launched.get(p.getUniqueId());
        if (until == null) return;
        if (until < System.currentTimeMillis()) {
            launched.remove(p.getUniqueId());
            return;
        }
        if (e.getCause() == org.bukkit.event.entity.EntityDamageEvent.DamageCause.FALL) {
            e.setCancelled(true);
            launched.remove(p.getUniqueId());
        } else if (e instanceof org.bukkit.event.entity.EntityDamageByEntityEvent) launched.remove(p.getUniqueId()); // knocked out of the air: normal rules
    }

    /** Back on the ground (after the first half second of flight): the fall shield is gone. */
    @EventHandler(ignoreCancelled = true)
    public void onPadLand(org.bukkit.event.player.PlayerMoveEvent e) {
        if (launched.isEmpty()) return;
        Long until = launched.get(e.getPlayer().getUniqueId());
        if (until == null) return;
        if (until < System.currentTimeMillis() || (until - System.currentTimeMillis() < 7500 && (((org.bukkit.entity.Entity) e.getPlayer()).isOnGround() || e.getPlayer().isInWater())))
            launched.remove(e.getPlayer().getUniqueId());
    }

    private static final int OUTPOST_CAP = 15, OUTPOST_MAX = 2;
    private final List<Outpost> outposts = List.of(
            new Outpost("gold", "&6&lGold Outpost", "&e+50% coins & XP", Material.GOLD_INGOT, Material.YELLOW_CONCRETE, Color.fromRGB(240, 190, 30), null, 0, 40, 26),
            new Outpost("swift", "&b&lSwift Outpost", "&bSpeed I", Material.SUGAR, Material.LIGHT_BLUE_CONCRETE, Color.fromRGB(80, 200, 255), PotionEffectType.SPEED, 0, 30, 136),
            new Outpost("vital", "&d&lVital Outpost", "&dRegeneration I", Material.GLISTERING_MELON_SLICE, Material.PINK_CONCRETE, Color.fromRGB(255, 110, 200), PotionEffectType.REGENERATION, 0, 150, -20),
            new Outpost("leap", "&5&lLeap Outpost", "&5Jump Boost II", Material.RABBIT_FOOT, Material.PURPLE_CONCRETE, Color.fromRGB(150, 60, 220), PotionEffectType.JUMP_BOOST, 1, -150, -20),
            new Outpost("guard", "&7&lGuard Outpost", "&7Resistance I", Material.IRON_CHESTPLATE, Material.LIGHT_GRAY_CONCRETE, Color.fromRGB(200, 200, 210), PotionEffectType.RESISTANCE, 0, -80, 130),
            // the far ring (added Dec 14): same effects as an inner outpost stack, so two Speed outposts give Speed II
            new Outpost("gale", "&3&lGale Outpost", "&3Speed I &7(stacks with Swift)", Material.FEATHER, Material.CYAN_CONCRETE, Color.fromRGB(40, 170, 190), PotionEffectType.SPEED, 0, 185, 195),
            new Outpost("mend", "&c&lMend Outpost", "&cRegeneration I &7(max level I)", Material.GOLDEN_CARROT, Material.MAGENTA_CONCRETE, Color.fromRGB(220, 60, 160), PotionEffectType.REGENERATION, 0, -180, 180),
            new Outpost("bulwark", "&8&lBulwark Outpost", "&8Resistance I &7(max level I)", Material.SHIELD, Material.GRAY_CONCRETE, Color.fromRGB(120, 120, 130), PotionEffectType.RESISTANCE, 0, 200, -150),
            new Outpost("spring", "&a&lSpring Outpost", "&aJump Boost I &7(stacks with Leap)", Material.SLIME_BALL, Material.LIME_CONCRETE, Color.fromRGB(120, 220, 60), PotionEffectType.JUMP_BOOST, 0, -175, -160),
            new Outpost("ember", "&6&lEmber Outpost", "&6Fire Resistance", Material.MAGMA_CREAM, Material.ORANGE_CONCRETE, Color.fromRGB(255, 130, 30), PotionEffectType.FIRE_RESISTANCE, 0, 40, -175),
            new Outpost("haste", "&e&lHaste Outpost", "&eHaste II &7(faster swings)", Material.GOLDEN_PICKAXE, Material.YELLOW_TERRACOTTA, Color.fromRGB(230, 220, 60), PotionEffectType.HASTE, 1, 15, 232),
            // John asked for a Strength outpost (2026-12-14); capped at Strength I like Resistance and Regen
            new Outpost("might", "&4&lMight Outpost", "&4Strength I &7(never stacks)", Material.BLAZE_POWDER, Material.RED_CONCRETE, Color.fromRGB(170, 20, 20), PotionEffectType.STRENGTH, 0, -70, -110));
    private static final Set<String> FAR = Set.of("gale", "mend", "bulwark", "spring", "ember", "haste", "might");
    /** O92 (John: yes): these never stack past level I; Speed and Jump still reach II with two outposts. */
    private static final Set<PotionEffectType> CAP_ONE = Set.of(PotionEffectType.RESISTANCE, PotionEffectType.REGENERATION, PotionEffectType.STRENGTH);

    /** A 7x7 pad in the outpost's colour, levelled onto the ground with the trees cleared around it. */
    private void buildOutpost(Outpost o) {
        int cx = o.x, cz = o.z, fy = groundY(cx, cz);
        List<String> undo = null;
        if (FAR.contains(o.id)) {
            int[] f = openNear(o.x, o.z, 70, 5);
            // rough or watery edge: try a smaller footprint, then nearby fallback spots on the same side of the map
            if (f == null) f = openNear(o.x, o.z, 70, 3);
            for (int[] alt : new int[][]{{o.x - 70, o.z + 10}, {o.x + 70, o.z + 10}, {o.x, o.z + 60}, {o.x / 2, o.z / 2}})
                if (f == null) f = openNear(alt[0], alt[1], 40, 3);
            if (f == null) {
                hcf.getLogger().warning("KitPvP " + o.id + " outpost: no open flat ground near " + o.x + "," + o.z + ", not built.");
                return;
            }
            cx = f[0];
            fy = f[1];
            cz = f[2];
            undo = new ArrayList<>();
            for (int x = cx - 5; x <= cx + 5; x++)
                for (int z = cz - 5; z <= cz + 5; z++)
                    for (int y = fy - 6; y <= fy + 9; y++) {
                        Block b = world.getBlockAt(x, y, z);
                        undo.add(x + " " + y + " " + z + "|" + b.getBlockData().getAsString());
                    }
        }
        if (fy < 20 || fy > 70) fy = 30;
        for (int x = cx - 5; x <= cx + 5; x++)
            for (int z = cz - 5; z <= cz + 5; z++)
                for (int y = fy + 1; y <= fy + 9; y++) {
                    Block b = world.getBlockAt(x, y, z);
                    String n = b.getType().name();
                    boolean pad = Math.abs(x - cx) <= 3 && Math.abs(z - cz) <= 3;
                    if (pad && y <= fy + 4 || n.contains("LEAVES") || n.contains("LOG") || n.endsWith("_WOOD") || n.equals("SHORT_GRASS") || n.equals("TALL_GRASS")) b.setType(Material.AIR, false);
                }
        for (int x = cx - 3; x <= cx + 3; x++)
            for (int z = cz - 3; z <= cz + 3; z++) {
                boolean edge = Math.abs(x - cx) == 3 || Math.abs(z - cz) == 3;
                world.getBlockAt(x, fy, z).setType(x == cx && z == cz ? Material.LODESTONE : edge ? Material.BLACK_CONCRETE : (x + z) % 2 == 0 ? o.tile : Material.RED_CONCRETE, false);
                for (int y = fy - 1; y >= fy - 6; y--) {
                    Block b = world.getBlockAt(x, y, z);
                    if (b.getType().isSolid()) break;
                    b.setType(Material.STONE_BRICKS, false);
                }
            }
        for (int[] c : new int[][]{{-3, -3}, {3, -3}, {-3, 3}, {3, 3}}) {
            world.getBlockAt(cx + c[0], fy + 1, cz + c[1]).setType(Material.STONE_BRICK_WALL, false);
            world.getBlockAt(cx + c[0], fy + 2, cz + c[1]).setBlockData(Bukkit.createBlockData("minecraft:redstone_lamp[lit=true]"), false);
        }
        data.set("outposts." + o.id, List.of(cx, fy + 1, cz));
        if (undo != null) data.set("outpost-undo." + o.id, undo);
        o.at = null;
        hcf.getLogger().info("KitPvP " + o.id + " outpost built at " + cx + "," + (fy + 1) + "," + cz + ".");
    }

    boolean fighting(Player p) {
        return !kp.safe(p.getLocation()) && p.getGameMode() == GameMode.SURVIVAL && !p.isDead() && !kp.busy(p);
    }

    /** A duel win pays a little: coins and XP, a bit more for ranked. Never keys, so duels can't be farmed for crates. */
    void duelReward(Player w, Player l, boolean ranked) {
        if (farmed(w, l)) return;
        addCoins(w, ranked ? 30 : 15);
        addXp(w, ranked ? 40 : 20);
        w.sendActionBar(EvadeHCF.c("&e+" + (ranked ? 30 : 15) + " coins &8• &b+" + (ranked ? 40 : 20) + " xp"));
        save();
    }

    private int held(UUID u) {
        int n = 0;
        for (Outpost o : outposts) if (u.equals(o.owner)) n++;
        return n;
    }

    String outpostText(Outpost o) {
        Player own = o.owner == null ? null : Bukkit.getPlayer(o.owner);
        return o.name + "\n" + (own == null ? "&7Unclaimed" : "&7Held by &c" + own.getName())
                + "\n&7Stand on it alone for &f" + OUTPOST_CAP + "s &7to take it\n&7Holder gets " + o.perk + " &8• &7max " + OUTPOST_MAX + " per player";
    }

    boolean built(Outpost o) {
        return !FAR.contains(o.id) || data.contains("outposts." + o.id);
    }

    /** Removes the far outposts and puts back every block they replaced. */
    String removeFarOutposts() {
        int n = 0;
        for (String id : FAR) {
            List<String> l = new ArrayList<>(data.getStringList("outpost-undo." + id));
            for (String s : l) {
                int i = s.indexOf('|');
                String[] q = s.substring(0, i).split(" ");
                try {
                    world.getBlockAt(Integer.parseInt(q[0]), Integer.parseInt(q[1]), Integer.parseInt(q[2])).setBlockData(Bukkit.createBlockData(s.substring(i + 1)), false);
                    n++;
                } catch (Exception ignored) {
                }
            }
            data.set("outpost-undo." + id, null);
            data.set("outposts." + id, null);
            data.set("outposts-off." + id, true);
        }
        save();
        return "Far outposts removed (" + n + " blocks put back). They stay off until /kpevent outposts far.";
    }

    /** Effects from every outpost a player holds: two of the same effect stack one level higher. */
    private final Map<UUID, Map<PotionEffectType, int[]>> stack = new HashMap<>();

    private void outpostTick() {
        stack.clear();
        for (Outpost o : outposts) {
            if (!built(o)) continue;
            Location l = o.at();
            List<Player> on = new ArrayList<>();
            for (Player p : world.getPlayers())
                if (fighting(p) && Math.abs(p.getX() - l.getX()) <= 3.3 && Math.abs(p.getZ() - l.getZ()) <= 3.3 && Math.abs(p.getY() - l.getY()) <= 3) on.add(p);
            if (on.size() == 1 && !on.get(0).getUniqueId().equals(o.owner)) {
                Player p = on.get(0);
                if (held(p.getUniqueId()) >= OUTPOST_MAX) {
                    p.sendActionBar(EvadeHCF.c(o.name + " &8» &cYou already hold " + OUTPOST_MAX + " outposts."));
                    o.capper = null;
                    o.progress = 0;
                } else {
                    if (!p.getUniqueId().equals(o.capper)) {
                        o.capper = p.getUniqueId();
                        o.progress = 0;
                    }
                    o.progress++;
                    p.sendActionBar(EvadeHCF.c(o.name + " &8» &7Capturing &f" + o.progress + "/" + OUTPOST_CAP + "s"));
                    if (o.progress >= OUTPOST_CAP) {
                        o.owner = p.getUniqueId();
                        o.capper = null;
                        o.progress = 0;
                        addCoins(p, 25);
                        addXp(p, 25);
                        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
                        for (Player w : world.getPlayers())
                            w.sendMessage(EvadeHCF.c(o.name + " &8» &c" + p.getName() + " &7took it! &8(" + o.perk + "&8)"));
                    }
                }
            } else {
                if (on.size() > 1) for (Player p : on) p.sendActionBar(EvadeHCF.c(o.name + " &8» &cContested!"));
                o.capper = null;
                o.progress = 0;
            }
            Player own = o.owner == null ? null : Bukkit.getPlayer(o.owner);
            if (o.owner != null && (own == null || !kp.in(own) || kp.busy(own))) {
                if (own != null) own.sendMessage(EvadeHCF.c("&7You left the arena, so you lost " + o.name + "&7."));
                o.owner = null;
            }
            else if (own != null && o.fx != null && kp.in(own) && fighting(own)) {
                int[] s = stack.computeIfAbsent(own.getUniqueId(), k -> new HashMap<>()).computeIfAbsent(o.fx, k -> new int[]{-1, 0});
                s[0] = Math.max(s[0], o.amp);
                s[1]++;
            }
            world.spawnParticle(Particle.DUST, l.clone().add(0, 0.15, 0), 14, 2.6, 0.05, 2.6,
                    new Particle.DustOptions(o.owner == null ? Color.fromRGB(150, 150, 150) : o.color, 1.3f));
        }
        for (var e : stack.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null) continue;
            for (var f : e.getValue().entrySet())
                p.addPotionEffect(new PotionEffect(f.getKey(), 50, CAP_ONE.contains(f.getKey()) ? 0 : f.getValue()[0] + f.getValue()[1] - 1, true, false, true));
        }
    }

    boolean holdsOutpost(Player p) {
        return p.getUniqueId().equals(outposts.get(0).owner);
    }
    private final class Koth extends Ev {
        UUID capper;
        int held;
        static final int CAP = 60;

        Koth() {
            super("koth", "&c&lTemple KOTH", "Hold the centre of the temple alone for 60 seconds. Get knocked off and the timer resets.", 10 * 60);
        }

        @Override
        void tick() {
            Location t = temple();
            List<Player> on = new ArrayList<>();
            for (Player p : world.getPlayers())
                if (fighting(p) && Math.abs(p.getX() - t.getX()) <= 3.5 && Math.abs(p.getZ() - t.getZ()) <= 3.5 && p.getY() >= t.getY() - 1.5 && p.getY() <= t.getY() + 4) on.add(p);
            world.spawnParticle(Particle.DUST, t.clone().add(0, 0.2, 0), 16, 3, 0.1, 3, new Particle.DustOptions(Color.fromRGB(220, 30, 30), 1.4f));
            if (on.size() == 1) {
                Player k = on.get(0);
                if (!k.getUniqueId().equals(capper)) {
                    capper = k.getUniqueId();
                    held = 0;
                    for (Player o : world.getPlayers()) o.sendMessage(EvadeHCF.c("&c&lKOTH &8» &f" + k.getName() + " &7is capping the temple!"));
                }
                held++;
                show("&c&lTEMPLE KOTH &8» &f" + k.getName() + " &7capping &e" + (CAP - held) + "s", held / (float) CAP);
                if (held >= CAP) {
                    evWin(k.getUniqueId());
                    giveKey(k.getUniqueId(), Key.EPIC, 1);
                    addCoins(k, 150);
                    addXp(k, 200);
                    kpCast(EvadeHCF.c("&c&lTEMPLE KOTH &8» &f" + k.getName() + " &7captured the temple! &8(&5Epic Key&8, &e150 coins&8)"));
                    world.playSound(t, Sound.UI_TOAST_CHALLENGE_COMPLETE, 2f, 1f);
                    finish();
                }
                return;
            }
            if (capper != null) {
                Player was = Bukkit.getPlayer(capper);
                if (was != null) for (Player o : world.getPlayers()) o.sendMessage(EvadeHCF.c("&c&lKOTH &8» &f" + was.getName() + " &7was knocked off the temple."));
            }
            capper = null;
            held = 0;
            show(on.size() > 1 ? "&c&lTEMPLE KOTH &8» &cContested! &7(" + on.size() + " on the point)" : "&c&lTEMPLE KOTH &8» &7Nobody is capping &8• &f" + EvadeHCF.time(left), left / 600f);
        }

        @Override
        void end(boolean timeUp) {
            if (timeUp) kpCast(EvadeHCF.c("&c&lTEMPLE KOTH &8» &7Time's up. Nobody held the temple."));
        }
    }

    /** A random open spot on the ground 'min' to 'max' blocks from the temple, not on a roof. */
    private Location chestSpot(int min, int max) {
        Location c = temple();
        for (int tries = 0; tries < 160; tries++) {
            // sqrt spreads picks evenly over the area, so far corners of the map get events as often as the middle
            double a = rnd.nextDouble() * Math.PI * 2, r = Math.sqrt(min * min + rnd.nextDouble() * (max * max - min * min));
            int x = (int) Math.round(c.getX() + Math.cos(a) * r), z = (int) Math.round(c.getZ() + Math.sin(a) * r);
            if (!inMap(x, z)) continue;
            for (int y = 90; y >= 20; y--) {
                Block b = world.getBlockAt(x, y, z);
                if (!b.getType().isSolid() || b.getType().name().contains("LEAVES")) continue;
                Block up = b.getRelative(BlockFace.UP);
                if (y <= 56 && b.getType() != Material.WATER && up.getType().isAir() && up.getRelative(BlockFace.UP).getType().isAir() && up.getRelative(BlockFace.UP, 2).getType().isAir())
                    return up.getLocation();
                break;
            }
        }
        return null;
    }

    /** Hardpoint: a capture zone that hops round the map every minute. Stand in it alone to score a point a second. */
    private static final int[][] HARDPOINTS = {{-2, 26}, {102, 28}, {110, 130}, {80, -110}, {-60, -110}, {-102, 28},
            {215, 30}, {-190, 20}, {10, 235}, {10, -190}, {185, -165}, {-175, 190}, {185, 200}, {-180, -160}};

    /** On the Agora map with a few blocks to spare. */
    private static boolean inMap(int x, int z) {
        return x >= -205 && x <= 232 && z >= -205 && z <= 254; // the Agora map itself (measured Dec 14), not the wider border
    }

    /** Open, fairly flat ground near (x, z): solid footing at arena height, two blocks of air, no water. Null if none within r. */
    private int[] openNear(int x, int z, int r, int pad) {
        int ty = temple().getBlockY();
        for (int d = 0; d <= r; d += 2)
            for (int i = 0; i < Math.max(1, d * 2); i++) {
                double a = i * Math.PI * 2 / Math.max(1, d * 2);
                int cx = x + (int) Math.round(Math.cos(a) * d), cz = z + (int) Math.round(Math.sin(a) * d);
                if (!inMap(cx, cz)) continue;
                int hi = Integer.MIN_VALUE, lo = Integer.MAX_VALUE;
                boolean ok = true;
                for (int dx = -pad; dx <= pad && ok; dx += Math.max(1, pad))
                    for (int dz = -pad; dz <= pad && ok; dz += Math.max(1, pad)) {
                        int g = floorAt(cx + dx, cz + dz, ty);
                        if (g == Integer.MIN_VALUE) ok = false;
                        else {
                            hi = Math.max(hi, g);
                            lo = Math.min(lo, g);
                        }
                    }
                if (ok && hi - lo <= 3 && !kp.safe(new Location(world, cx, lo + 1, cz))) return new int[]{cx, floorAt(cx, cz, ty), cz};
            }
        return null;
    }

    /** The arena floor at (x, z) near height ty (the floating island above is ignored), or MIN if water, void or a roof. */
    private int floorAt(int x, int z, int ty) {
        for (int y = ty + 14; y >= ty - 16; y--) {
            Block b = world.getBlockAt(x, y, z);
            Material m = b.getType();
            String n = m.name();
            if (b.isLiquid()) return Integer.MIN_VALUE;
            if (m.isSolid() && !n.contains("LEAVES") && !n.contains("LOG") && !n.endsWith("_WOOD") && !n.contains("FENCE"))
                return b.getRelative(BlockFace.UP).getType().isSolid() ? Integer.MIN_VALUE : y;
        }
        return Integer.MIN_VALUE;
    }

    private final class Hardpoint extends Ev {
        final Map<UUID, Integer> pts = new HashMap<>();
        int idx = -1, moveIn;
        Location at;

        Hardpoint() {
            super("hardpoint", "&3&lHardpoint", "A capture zone moves round the map every minute. Stand in it alone to score. Most points after 6 minutes wins.", 6 * 60);
        }

        @Override
        void tick() {
            if (--moveIn <= 0 || at == null) {
                idx = idx < 0 ? rnd.nextInt(HARDPOINTS.length) : (idx + 1 + rnd.nextInt(HARDPOINTS.length - 1)) % HARDPOINTS.length;
                int x = HARDPOINTS[idx][0], z = HARDPOINTS[idx][1];
                int[] f = idx == 0 ? null : openNear(x, z, 24, 3);
                at = idx == 0 ? temple() : f != null ? new Location(world, f[0] + 0.5, f[1] + 1, f[2] + 0.5) : new Location(world, x + 0.5, groundY(x, z) + 1, z + 0.5);
                moveIn = 60;
                for (Player o : world.getPlayers()) {
                    o.sendMessage(EvadeHCF.c("&3&lHARDPOINT &8» &7The zone moved to &f" + at.getBlockX() + ", " + at.getBlockZ() + "&7. Follow the arrow!"));
                    o.playSound(o.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 1.4f);
                }
            }
            List<Player> on = new ArrayList<>();
            for (Player p : world.getPlayers())
                if (fighting(p) && Math.hypot(p.getX() - at.getX(), p.getZ() - at.getZ()) <= 4 && Math.abs(p.getY() - at.getY()) <= 4) on.add(p);
            for (int i = 0; i < 24; i++) {
                double a = i * Math.PI / 12;
                world.spawnParticle(Particle.DUST, at.clone().add(Math.cos(a) * 4, 0.3, Math.sin(a) * 4), 1, 0, 0, 0, new Particle.DustOptions(Color.fromRGB(40, 200, 220), 1.5f));
            }
            for (int y = 1; y <= 20; y += 2) world.spawnParticle(Particle.END_ROD, at.clone().add(0, y, 0), 1, 0.05, 0.3, 0.05, 0);
            String state;
            if (on.size() == 1) {
                Player k = on.get(0);
                int n = pts.merge(k.getUniqueId(), 1, Integer::sum);
                k.sendActionBar(EvadeHCF.c("&3&lHARDPOINT &8» &f" + n + " &7points"));
                state = "&f" + k.getName() + " &7scoring";
            } else state = on.size() > 1 ? "&cContested" : "&7Empty";
            Map.Entry<UUID, Integer> lead = pts.entrySet().stream().max(Map.Entry.comparingByValue()).orElse(null);
            show("&3&lHARDPOINT &8» " + state + " &8• &7lead: " + (lead == null ? "&7none" : "&f" + Bukkit.getOfflinePlayer(lead.getKey()).getName() + " " + lead.getValue())
                    + " &8• &7moves in &f" + moveIn + "s", left / 360f);
        }

        @Override
        void end(boolean timeUp) {
            List<Map.Entry<UUID, Integer>> top = new ArrayList<>(pts.entrySet());
            top.sort((a, b) -> b.getValue() - a.getValue());
            Key[] prize = {Key.EPIC, Key.RARE, Key.COMMON};
            StringBuilder sb = new StringBuilder("&3&lHARDPOINT &8» &7Over!");
            for (int i = 0; i < Math.min(3, top.size()); i++) {
                UUID u = top.get(i).getKey();
                if (i == 0) evWin(u);
                giveKey(u, prize[i], 1);
                Player p = Bukkit.getPlayer(u);
                if (p != null) addCoins(p, 120 - 35 * i);
                sb.append("\n &8#").append(i + 1).append(" &f").append(Bukkit.getOfflinePlayer(u).getName()).append(" &3").append(top.get(i).getValue())
                        .append(" pts &8» ").append(prize[i].color).append(prize[i].title).append(" Key");
            }
            if (top.isEmpty()) sb.append(" &7Nobody scored.");
            kpCast(EvadeHCF.c(sb.toString()));
        }
    }

    /** Treasure Hunt: three chests hidden round the map. Each one found pays a Rare Key. */
    private final class Treasure extends Ev {
        final List<Location> chests = new ArrayList<>();
        boolean placed;

        Treasure() {
            super("treasure", "&e&lTreasure Hunt", "Three treasure chests are hidden round the map. Find one for a Rare Key. Follow the arrow to the nearest.", 5 * 60);
        }

        @Override
        void tick() {
            if (!placed) {
                placed = true;
                for (int i = 0; i < 3; i++) {
                    Location l = chestSpot(60, 270);
                    if (l == null) continue;
                    l.getBlock().setType(Material.CHEST, false);
                    chests.add(l);
                }
                if (chests.isEmpty()) {
                    finish();
                    return;
                }
            }
            for (Location l : chests) world.spawnParticle(Particle.HAPPY_VILLAGER, l.clone().add(0.5, 1.2, 0.5), 3, 0.3, 0.3, 0.3);
            show("&e&lTREASURE HUNT &8» &f" + chests.size() + " &7chest" + (chests.size() == 1 ? "" : "s") + " left &8• &f" + EvadeHCF.time(left), left / 300f);
        }

        Location nearest(Player p) {
            Location best = null;
            double bd = 1e9;
            for (Location l : chests) {
                double d = l.distanceSquared(p.getLocation());
                if (d < bd) {
                    bd = d;
                    best = l;
                }
            }
            return best;
        }

        boolean claim(Player p, Location l) {
            if (!chests.remove(l)) return false;
            l.getBlock().setType(Material.AIR, false);
            evWin(p.getUniqueId());
            giveKey(p.getUniqueId(), Key.RARE, 1);
            addCoins(p, 60);
            addXp(p, 60);
            world.spawnParticle(Particle.FIREWORK, l.clone().add(0.5, 1, 0.5), 30, 0.4, 0.6, 0.4, 0.1);
            kpCast(EvadeHCF.c("&e&lTREASURE HUNT &8» &f" + p.getName() + " &7found a treasure chest! &8(&9Rare Key&8) &7" + chests.size() + " left."));
            if (chests.isEmpty()) finish();
            return true;
        }

        @Override
        void clear() {
            for (Location l : chests) if (l.getBlock().getType() == Material.CHEST) l.getBlock().setType(Material.AIR, false);
            chests.clear();
        }

        @Override
        void end(boolean timeUp) {
            for (Location l : chests) if (l.getBlock().getType() == Material.CHEST) l.getBlock().setType(Material.AIR, false);
            if (timeUp && !chests.isEmpty()) kpCast(EvadeHCF.c("&e&lTREASURE HUNT &8» &7Time's up. " + chests.size() + " chest" + (chests.size() == 1 ? " was" : "s were") + " never found."));
        }
    }

    /** Gold Rush: ten gold blocks spread round the whole map. Right-click one to mine it. Most mined after 5 minutes wins. */
    private final class GoldRush extends Ev {
        final List<Location> gold = new ArrayList<>();
        final Map<UUID, Integer> got = new HashMap<>();
        boolean placed;

        GoldRush() {
            super("goldrush", "&6&lGold Rush", "Ten gold blocks are spread round the whole map. Right-click one to mine it (+40 coins). Most mined wins an Epic Key.", 5 * 60);
        }

        @Override
        void tick() {
            if (!placed) {
                placed = true;
                for (int i = 0; i < 40 && gold.size() < 10; i++) {
                    Location l = chestSpot(40, 270);
                    if (l == null) continue;
                    boolean near = false;
                    for (Location o : gold) if (o.distanceSquared(l) < 35 * 35) near = true; // spread them out
                    if (near) continue;
                    l.getBlock().setType(Material.GOLD_BLOCK, false);
                    gold.add(l);
                }
                remember();
                if (gold.isEmpty()) {
                    finish();
                    return;
                }
            }
            for (Location l : gold) world.spawnParticle(Particle.WAX_ON, l.clone().add(0.5, 1.2, 0.5), 4, 0.3, 0.3, 0.3);
            show("&6&lGOLD RUSH &8» &f" + gold.size() + " &7gold left &8• &f" + EvadeHCF.time(left), left / 300f);
        }

        /** Kept on disk, so gold left by a crash or restart is cleaned up on the next boot. */
        void remember() {
            List<String> s = new ArrayList<>();
            for (Location l : gold) s.add(l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ());
            data.set("goldrush-left", s.isEmpty() ? null : s);
            save();
        }

        Location nearest(Player p) {
            Location best = null;
            double bd = 1e9;
            for (Location l : gold) {
                double d = l.distanceSquared(p.getLocation());
                if (d < bd) {
                    bd = d;
                    best = l;
                }
            }
            return best;
        }

        boolean claim(Player p, Location l) {
            if (!gold.remove(l)) return false;
            l.getBlock().setType(Material.AIR, false);
            remember();
            int n = got.merge(p.getUniqueId(), 1, Integer::sum);
            addCoins(p, 40);
            addXp(p, 30);
            world.playSound(l, Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1f, 0.8f);
            world.spawnParticle(Particle.FIREWORK, l.clone().add(0.5, 1, 0.5), 20, 0.4, 0.6, 0.4, 0.08);
            p.sendActionBar(EvadeHCF.c("&6&lGOLD RUSH &8» &e+40 coins &7(" + n + " mined)"));
            if (gold.isEmpty()) finish();
            return true;
        }

        @Override
        void clear() {
            for (Location l : gold) if (l.getBlock().getType() == Material.GOLD_BLOCK) l.getBlock().setType(Material.AIR, false);
            gold.clear();
            remember();
        }

        @Override
        void end(boolean timeUp) {
            for (Location l : gold) if (l.getBlock().getType() == Material.GOLD_BLOCK) l.getBlock().setType(Material.AIR, false);
            gold.clear();
            remember();
            UUID best = null;
            for (var e : got.entrySet()) if (best == null || e.getValue() > got.get(best)) best = e.getKey();
            if (best == null) {
                kpCast(EvadeHCF.c("&6&lGOLD RUSH &8» &7Over. Nobody mined any gold."));
                return;
            }
            evWin(best);
            giveKey(best, Key.EPIC, 1);
            for (UUID u : got.keySet()) if (!u.equals(best)) giveKey(u, Key.COMMON, 1);
            OfflinePlayer w = Bukkit.getOfflinePlayer(best);
            kpCast(EvadeHCF.c("&6&lGOLD RUSH &8» &f" + w.getName() + " &7mined the most gold (" + got.get(best) + ")! &8(&5Epic Key&8) &7Everyone else who mined gets a &aCommon Key&7."));
        }
    }

    /** Headhunter: every fighter carries heads. A kill takes all of the victim's heads plus one. Most heads at the end wins. */
    private final class Headhunter extends Ev {
        final Map<UUID, Integer> heads = new HashMap<>();

        Headhunter() {
            super("headhunter", "&4&lHeadhunter", "Each kill takes the victim's heads plus one. Die and you drop them all. Most heads after 6 minutes wins an Epic Key.", 6 * 60);
        }

        @Override
        void tick() {
            UUID best = null;
            for (var e : heads.entrySet()) if (best == null || e.getValue() > heads.get(best)) best = e.getKey();
            String lead = best == null ? "&7Nobody yet" : "&f" + Bukkit.getOfflinePlayer(best).getName() + " &7(" + heads.get(best) + ")";
            show("&4&lHEADHUNTER &8» &7Leader: " + lead + " &8• &f" + EvadeHCF.time(left), left / 360f);
        }

        @Override
        void kill(Player k, Player v) {
            int taken = heads.getOrDefault(v.getUniqueId(), 0) + 1;
            heads.remove(v.getUniqueId());
            int n = heads.merge(k.getUniqueId(), taken, Integer::sum);
            k.sendActionBar(EvadeHCF.c("&4&lHEADHUNTER &8» &f+" + taken + " &7heads (&f" + n + "&7)"));
            if (taken >= 4) kpCast(EvadeHCF.c("&4&lHEADHUNTER &8» &f" + k.getName() + " &7took &f" + taken + " &7heads from &f" + v.getName() + "&7!"));
        }

        @Override
        void died(Player v) {
            heads.remove(v.getUniqueId());
        }

        @Override
        void end(boolean timeUp) {
            UUID best = null;
            for (var e : heads.entrySet()) if (best == null || e.getValue() > heads.get(best)) best = e.getKey();
            if (best == null) {
                kpCast(EvadeHCF.c("&4&lHEADHUNTER &8» &7Over. Nobody is holding any heads."));
                return;
            }
            evWin(best);
            giveKey(best, Key.EPIC, 1);
            OfflinePlayer w = Bukkit.getOfflinePlayer(best);
            if (w.getPlayer() != null) {
                addCoins(w.getPlayer(), 150);
                addXp(w.getPlayer(), 150);
            }
            kpCast(EvadeHCF.c("&4&lHEADHUNTER &8» &f" + w.getName() + " &7wins with &f" + heads.get(best) + " &7heads! &8(&5Epic Key&8, &e150 coins&8)"));
        }
    }

    /** Streak Race: first fighter to get 4 kills without dying wins. */
    private final class Streak extends Ev {
        final Map<UUID, Integer> run = new HashMap<>();
        static final int GOAL = 4;

        Streak() {
            super("streak", "&c&lStreak Race", "First to get 4 kills in a row without dying wins an Epic Key.", 6 * 60);
        }

        @Override
        void kill(Player k, Player v) {
            run.remove(v.getUniqueId());
            int n = run.merge(k.getUniqueId(), 1, Integer::sum);
            k.sendActionBar(EvadeHCF.c("&c&lSTREAK RACE &8» &f" + n + "/" + GOAL));
            if (n >= GOAL) {
                evWin(k.getUniqueId());
                giveKey(k.getUniqueId(), Key.EPIC, 1);
                addCoins(k, 150);
                addXp(k, 150);
                kpCast(EvadeHCF.c("&c&lSTREAK RACE &8» &f" + k.getName() + " &7won with " + GOAL + " kills in a row! &8(&5Epic Key&8, &e150 coins&8)"));
                finish();
            }
        }

        @Override
        void died(Player v) {
            run.remove(v.getUniqueId());
        }

        @Override
        void tick() {
            Map.Entry<UUID, Integer> lead = run.entrySet().stream().max(Map.Entry.comparingByValue()).orElse(null);
            show("&c&lSTREAK RACE &8» &7Best run: " + (lead == null ? "&7none" : "&f" + Bukkit.getOfflinePlayer(lead.getKey()).getName() + " &c" + lead.getValue() + "/" + GOAL)
                    + " &8• &f" + EvadeHCF.time(left), left / 360f);
        }

        @Override
        void end(boolean timeUp) {
            if (timeUp) kpCast(EvadeHCF.c("&c&lSTREAK RACE &8» &7Time's up. Nobody reached " + GOAL + " in a row."));
        }
    }

    private final class Drop extends Ev {
        Location at;

        Drop() {
            super("drop", "&e&lSupply Drop", "A supply crate lands somewhere in the arena. First fighter to open it takes the loot.", 4 * 60);
        }

        void place() {
            at = chestSpot(50, 260);
            if (at != null) at.getBlock().setType(Material.CHEST, false);
            if (at != null) for (Player o : world.getPlayers())
                o.sendMessage(EvadeHCF.c("&e&lSUPPLY DROP &8» &7A crate landed at &f" + at.getBlockX() + ", " + at.getBlockY() + ", " + at.getBlockZ() + "&7. Follow the arrow!"));
        }

        @Override
        void tick() {
            if (at == null) place();
            if (at == null) {
                show("&e&lSUPPLY DROP &8» &7Looking for a landing spot...", 1f);
                return;
            }
            for (int y = 1; y <= 24; y += 2) world.spawnParticle(Particle.END_ROD, at.clone().add(0.5, y, 0.5), 1, 0.05, 0.3, 0.05, 0);
            show("&e&lSUPPLY DROP &8» &7Crate at &f" + at.getBlockX() + ", " + at.getBlockZ() + " &8• &f" + EvadeHCF.time(left), left / 240f);
        }

        void claim(Player p) {
            at.getBlock().setType(Material.AIR, false);
            evWin(p.getUniqueId());
            giveKey(p.getUniqueId(), Key.RARE, 1);
            if (rnd.nextInt(4) == 0) giveKey(p.getUniqueId(), Key.EPIC, 1);
            addCoins(p, 100);
            addXp(p, 100);
            world.spawnParticle(Particle.FIREWORK, at.clone().add(0.5, 1, 0.5), 40, 0.4, 0.6, 0.4, 0.1);
            kpCast(EvadeHCF.c("&e&lSUPPLY DROP &8» &f" + p.getName() + " &7grabbed the supply crate! &8(&9Rare Key&8, &e100 coins&8)"));
            at = null;
            finish();
        }

        @Override
        void clear() {
            if (at != null && at.getBlock().getType() == Material.CHEST) at.getBlock().setType(Material.AIR, false);
            at = null;
        }

        @Override
        void end(boolean timeUp) {
            if (at != null) {
                at.getBlock().setType(Material.AIR, false);
                at = null;
                if (timeUp) kpCast(EvadeHCF.c("&e&lSUPPLY DROP &8» &7Nobody reached the crate in time."));
            }
        }
    }

    /** Juggernaut: one fighter is made tough and glows. Whoever brings them down wins big; the juggernaut earns coins for every kill. */
    private final class Jugg extends Ev {
        UUID jugg;
        int kills;

        Jugg() {
            super("jugg", "&5&lJuggernaut", "One fighter becomes the glowing Juggernaut with Resistance I and Regeneration I. Take them down for an Epic Key.", 4 * 60);
        }

        @Override
        void tick() {
            Player j = jugg == null ? null : Bukkit.getPlayer(jugg);
            if (j == null || !kp.in(j) || kp.safe(j.getLocation()) || j.isDead()) {
                List<Player> c = new ArrayList<>();
                for (Player p : world.getPlayers()) if (fighting(p)) c.add(p);
                if (c.isEmpty()) {
                    show("&5&lJUGGERNAUT &8» &7Waiting for someone in the arena... &8• &f" + EvadeHCF.time(left), left / 240f);
                    return;
                }
                j = c.get(rnd.nextInt(c.size()));
                jugg = j.getUniqueId();
                kills = 0;
                for (Player o : world.getPlayers()) o.sendMessage(EvadeHCF.c("&5&lJUGGERNAUT &8» &f" + j.getName() + " &7is the Juggernaut! Take them down for an &5Epic Key&7."));
                j.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&5&lYOU'RE THE JUGGERNAUT"), EvadeHCF.c("&7Every kill pays &e25 coins&7. Survive for a &6Legendary Key&7.")));
            }
            j.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 40, 0, false, false));
            j.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 40, 0, false, false));
            j.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 40, 0, false, false));
            show("&5&lJUGGERNAUT &8» &f" + j.getName() + " &7(" + kills + " kills) &8• &f" + EvadeHCF.time(left), left / 240f);
        }

        @Override
        void kill(Player k, Player v) {
            if (k.getUniqueId().equals(jugg)) {
                kills++;
                addCoins(k, 25);
                return;
            }
            if (!v.getUniqueId().equals(jugg)) return;
            evWin(k.getUniqueId());
            giveKey(k.getUniqueId(), Key.EPIC, 1);
            addCoins(k, 125);
            kpCast(EvadeHCF.c("&5&lJUGGERNAUT &8» &f" + k.getName() + " &7took down the Juggernaut &f" + v.getName() + "&7! &8(&5Epic Key&8, &e125 coins&8)"));
            jugg = null;
            finish();
        }

        @Override
        void end(boolean timeUp) {
            Player j = jugg == null ? null : Bukkit.getPlayer(jugg);
            if (j == null) return;
            j.removePotionEffect(PotionEffectType.GLOWING);
            if (timeUp) {
                evWin(jugg);
                giveKey(jugg, Key.LEGENDARY, 1);
                kpCast(EvadeHCF.c("&5&lJUGGERNAUT &8» &f" + j.getName() + " &7survived as the Juggernaut with " + kills + " kills! &8(&6Legendary Key&8)"));
            }
        }
    }

    /** Golden Hour: ten minutes of double coins and XP for every kill in the arena. */
    /** O95: NoDebuff / Sumo FFA as a 10-minute KitPvP arena event: the Practice FFA opens for everyone, most kills wins. */
    final class FfaEvent extends Ev {
        final String kit;
        final Map<UUID, Integer> kills = new HashMap<>();

        FfaEvent(String kit) {
            super("ffa_" + kit, kit.equals("sumo") ? "&b&lSumo FFA" : "&d&lNoDebuff FFA", (kit.equals("sumo") ? "Knock everyone off the platform." : "Pots and pearls, everyone vs everyone.")
                    + " Most kills in 10 minutes wins 150 coins. &f/practice ffa " + kit, 10 * 60);
            this.kit = kit;
        }

        /** The join line goes out when the event really starts (not each time the events board or the vote names it). */
        @Override
        void begin() {
            var line = EvadeHCF.c("&c&lARENA EVENT &8» " + name + " &7is open: ").append(EvadeHCF.c("&a&l[JOIN]").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/practice ffa " + kit)));
            for (Player p : world.getPlayers()) p.sendMessage(line);
        }

        void ffaKill(Player k) {
            kills.merge(k.getUniqueId(), 1, Integer::sum);
            addCoins(k, 10);
        }

        @Override
        void tick() {
            var top = kills.entrySet().stream().max(Map.Entry.comparingByValue()).orElse(null);
            show(name + " &8» &7" + (top == null ? "no kills yet" : "&f" + Bukkit.getOfflinePlayer(top.getKey()).getName() + " &7leads with &f" + top.getValue()) + " &8• &f" + EvadeHCF.time(left), left / 600f);
        }

        @Override
        void end(boolean timeUp) {
            var top = kills.entrySet().stream().max(Map.Entry.comparingByValue()).orElse(null);
            if (top == null) {
                kpCast(EvadeHCF.c(name + " &8» &7Over: nobody scored."));
                return;
            }
            Player w = Bukkit.getPlayer(top.getKey());
            kpCast(EvadeHCF.c(name + " &8» &f" + (w == null ? Bukkit.getOfflinePlayer(top.getKey()).getName() : w.getName()) + " &7wins with &f" + top.getValue() + " &7kills! &e+150 coins"));
            evWin(top.getKey());
            addCoins(top.getKey(), 150);
            save();
        }
    }

    /** The FFA event for this Practice FFA kit, if one is running. */
    FfaEvent ffaEvent(String kit) {
        return ev instanceof FfaEvent f && f.kit.equals(kit) ? f : null;
    }

    private final class Golden extends Ev {
        Golden() {
            super("golden", "&6&lGolden Hour", "Ten minutes of double coins and XP on every kill. Get in there!", 10 * 60);
        }

        @Override
        void tick() {
            show("&6&lGOLDEN HOUR &8» &e2x coins and XP on kills &8• &f" + EvadeHCF.time(left), left / 600f);
        }

        @Override
        void end(boolean timeUp) {
            kpCast(EvadeHCF.c("&6&lGOLDEN HOUR &8» &7Over. Back to normal rates."));
        }
    }

    // ---------------------------------------------------------------- kill effects (cosmetic only, unlocked by KitPvP level)

    record Fx(String id, String name, Material icon, int level) {}

    private static final List<Fx> FX = List.of(
            new Fx("none", "&7None", Material.BARRIER, 0),
            new Fx("blood", "&cBlood Burst", Material.REDSTONE, 3),
            new Fx("hearts", "&dHearts", Material.PINK_DYE, 6),
            new Fx("notes", "&aNote Block", Material.NOTE_BLOCK, 10),
            new Fx("flame", "&6Flame Ring", Material.BLAZE_POWDER, 15),
            new Fx("soul", "&bSoul Fire", Material.SOUL_LANTERN, 20),
            new Fx("smoke", "&8Shadow Smoke", Material.BLACK_DYE, 30),
            new Fx("totem", "&eTotem Pop", Material.TOTEM_OF_UNDYING, 40),
            new Fx("dragon", "&5Dragon's Breath", Material.DRAGON_BREATH, 60),
            new Fx("firework", "&f&lVictory Firework", Material.FIREWORK_ROCKET, 80));

    void openCosmetics(Player p) {
        UUID u = p.getUniqueId();
        int lvl = level(u);
        String cur = data.getString(k(u, "killfx"), "none");
        Menu m = new Menu(36, "&8Kill effects");
        frame(m);
        m.set(4, named(Material.NETHER_STAR, 1, "&c&lKill effects", "&7Plays where your victim falls.", "&7Unlock more by levelling up in KitPvP.", "&7Your level: &c" + lvl), null);
        int s = 10;
        for (Fx f : FX) {
            boolean open = lvl >= f.level(), on = f.id().equals(cur);
            m.set(s, named(open ? f.icon() : Material.GRAY_DYE, 1, f.name() + (on ? " &a&l(ON)" : ""),
                    open ? (on ? "&aSelected" : "&eClick to use") : "&cUnlocks at level " + f.level()), open ? () -> {
                data.set(k(u, "killfx"), f.id());
                save();
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                openCosmetics(p);
            } : null);
            s += s % 9 == 7 ? 3 : 1;
        }
        p.openInventory(m.inv);
    }

    private void killFx(Player k, Location at) {
        String id = data.getString(k(k.getUniqueId(), "killfx"), "none");
        Location l = at.clone().add(0, 1, 0);
        switch (id) {
            case "blood" -> world.spawnParticle(Particle.BLOCK, l, 40, 0.3, 0.5, 0.3, Material.REDSTONE_BLOCK.createBlockData());
            case "hearts" -> world.spawnParticle(Particle.HEART, l, 8, 0.5, 0.5, 0.5);
            case "notes" -> {
                world.spawnParticle(Particle.NOTE, l, 10, 0.6, 0.6, 0.6, 1);
                world.playSound(l, Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.6f);
            }
            case "flame" -> {
                for (int i = 0; i < 24; i++) {
                    double a = i * Math.PI / 12;
                    world.spawnParticle(Particle.FLAME, l.clone().add(Math.cos(a) * 1.2, -0.6, Math.sin(a) * 1.2), 1, 0, 0, 0, 0);
                }
            }
            case "soul" -> world.spawnParticle(Particle.SOUL_FIRE_FLAME, l, 30, 0.3, 0.7, 0.3, 0.03);
            case "smoke" -> world.spawnParticle(Particle.LARGE_SMOKE, l, 25, 0.4, 0.6, 0.4, 0.02);
            case "totem" -> world.spawnParticle(Particle.TOTEM_OF_UNDYING, l, 40, 0.4, 0.6, 0.4, 0.3);
            case "dragon" -> world.spawnParticle(Particle.DRAGON_BREATH, l, 40, 0.4, 0.5, 0.4, 0.02, 1f);
            case "firework" -> {
                world.spawnParticle(Particle.FIREWORK, l, 50, 0.3, 0.3, 0.3, 0.2);
                world.playSound(l, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.8f, 1f);
            }
            default -> {
            }
        }
    }

    private static final String[] ARROWS = {"\u2191", "\u2197", "\u2192", "\u2198", "\u2193", "\u2199", "\u2190", "\u2196"};

    private String arrow(Player p, Location t) {
        double dx = t.getX() - p.getX(), dz = t.getZ() - p.getZ();
        double yaw = Math.toDegrees(Math.atan2(-dx, dz));
        double rel = ((yaw - p.getLocation().getYaw()) % 360 + 360) % 360;
        return ARROWS[(int) Math.round(rel / 45) % 8];
    }

    /** While an event with a spot is running, everyone in KitPvP gets an arrow and the distance to it. */
    private void pointers() {
        if (ev == null) return;
        Location t;
        String label;
        if (ev instanceof Kots) {
            t = top();
            label = "&6King of the Stairs";
        } else if (ev instanceof Koth) {
            t = temple();
            label = "&cTemple KOTH";
        } else if (ev instanceof Drop d && d.at != null) {
            t = d.at.clone().add(0.5, 0, 0.5);
            label = "&eSupply crate";
        } else if (ev instanceof Hardpoint h && h.at != null) {
            t = h.at;
            label = "&3Hardpoint";
        } else if (ev instanceof GoldRush gr) {
            for (Player p : world.getPlayers()) {
                Location n = gr.nearest(p);
                if (n == null) continue;
                double dist = Math.hypot(n.getX() + 0.5 - p.getX(), n.getZ() + 0.5 - p.getZ());
                if (dist < 5) continue;
                p.sendActionBar(EvadeHCF.c("&6Nearest gold &8» &f" + (int) dist + "m &e&l" + arrow(p, n.clone().add(0.5, 0, 0.5)) + (kp.safe(p.getLocation()) ? " &7(drop in first)" : "")));
            }
            return;
        } else if (ev instanceof Treasure tr) {
            for (Player p : world.getPlayers()) {
                Location n = tr.nearest(p);
                if (n == null) continue;
                double dist = Math.hypot(n.getX() + 0.5 - p.getX(), n.getZ() + 0.5 - p.getZ());
                if (dist < 5) continue;
                p.sendActionBar(EvadeHCF.c("&eNearest treasure &8» &f" + (int) dist + "m &e&l" + arrow(p, n.clone().add(0.5, 0, 0.5)) + (kp.safe(p.getLocation()) ? " &7(drop in first)" : "")));
            }
            return;
        } else return;
        for (Player p : world.getPlayers()) {
            double dist = Math.hypot(t.getX() - p.getX(), t.getZ() - p.getZ());
            if (dist < 5) continue;
            p.sendActionBar(EvadeHCF.c(label + " &8» &f" + (int) dist + "m &e&l" + arrow(p, t) + (kp.safe(p.getLocation()) ? " &7(drop in first)" : "")));
        }
    }

    /** Damage between two players in the arena, for events that count it. */
    void onDamage(Player a, Player v, double dmg) {
        if (ev != null) ev.hit(a, v, dmg);
    }

    /** Bloodlust: most damage dealt to other players in 8 minutes wins. */
    private final class Bloodlust extends Ev {
        final Map<UUID, Double> dealt = new HashMap<>();

        Bloodlust() {
            super("bloodlust", "&4&lBloodlust", "Most damage dealt to other players in 8 minutes wins.", 8 * 60);
        }

        @Override
        void hit(Player a, Player v, double dmg) {
            if (farmed(a, v)) return;
            double n = dealt.merge(a.getUniqueId(), dmg, Double::sum);
            a.sendActionBar(EvadeHCF.c("&4&lBLOODLUST &8» &c" + Math.round(n / 2) + "❤ &7dealt"));
        }

        List<Map.Entry<UUID, Double>> top() {
            List<Map.Entry<UUID, Double>> l = new ArrayList<>(dealt.entrySet());
            l.sort((x, y) -> Double.compare(y.getValue(), x.getValue()));
            return l;
        }

        @Override
        void tick() {
            List<Map.Entry<UUID, Double>> t = top();
            StringBuilder sb = new StringBuilder("&4&lBLOODLUST &8» ");
            if (t.isEmpty()) sb.append("&7Hit someone!");
            for (int i = 0; i < Math.min(3, t.size()); i++)
                sb.append(i == 0 ? "&6" : "&7").append(i + 1).append(". &f").append(Bukkit.getOfflinePlayer(t.get(i).getKey()).getName()).append(" &c").append(Math.round(t.get(i).getValue() / 2)).append("❤ ");
            show(sb + "&8• &f" + EvadeHCF.time(left), left / 480f);
        }

        @Override
        void end(boolean timeUp) {
            if (!timeUp) return;
            List<Map.Entry<UUID, Double>> t = top();
            if (t.isEmpty()) {
                kpCast(EvadeHCF.c("&4&lBLOODLUST &8» &7Nobody drew blood. No winner."));
                return;
            }
            int[] coins = {500, 250, 100};
            for (int i = 0; i < Math.min(3, t.size()); i++) {
                UUID u = t.get(i).getKey();
                Player p = Bukkit.getPlayer(u);
                if (i == 0) evWin(u);
                if (i == 0) giveKey(u, Key.RARE, 1);
                if (p != null) addCoins(p, coins[i]);
                kpCast(EvadeHCF.c("&4&lBLOODLUST &8» &f" + (i + 1) + ". " + Bukkit.getOfflinePlayer(u).getName() + " &c" + Math.round(t.get(i).getValue() / 2) + "❤ &8(&e" + coins[i] + " coins" + (i == 0 ? "&8, &9Rare Key" : "") + "&8)"));
            }
        }
    }

    private org.bukkit.entity.Entity pinataMob;

    /** Punch the Piñata: a party llama hides in the arena; hints narrow it down; the first hit wins. */
    private final class Pinata extends Ev {
        Location at;

        Pinata() {
            super("pinata", "&d&lPunch the Piñata", "A piñata hides somewhere in the arena. Hints every 2 minutes. First hit wins.", 10 * 60);
        }

        @Override
        void tick() {
            if (at == null) {
                at = chestSpot(50, 260);
                if (at == null) return;
                pinataMob = world.spawn(at.clone().add(0.5, 0, 0.5), org.bukkit.entity.Llama.class, l -> {
                    l.setAI(false);
                    l.setSilent(true);
                    l.setColor(org.bukkit.entity.Llama.Color.CREAMY);
                    l.getInventory().setDecor(new ItemStack(Material.MAGENTA_CARPET));
                    l.customName(EvadeHCF.c("&d&lPiñata"));
                    l.setCustomNameVisible(false);
                    l.setPersistent(false);
                    l.addScoreboardTag("kp_pinata");
                });
                kpCast(EvadeHCF.c("&d&lPIÑATA &8» &7A piñata is hiding in the arena. First to hit it wins &e250 coins &7and a &aCommon Key&7!"));
            }
            int el = 600 - left;
            if (el > 0 && el % 120 == 0) {
                int r = Math.max(15, 80 - el / 120 * 15);
                int hx = at.getBlockX() + rnd.nextInt(r) - r / 2, hz = at.getBlockZ() + rnd.nextInt(r) - r / 2;
                kpCast(EvadeHCF.c("&d&lPIÑATA &8» &7Hint: within &f" + r + " &7blocks of &f" + hx + ", " + hz + "&7."));
            }
            show("&d&lPUNCH THE PIÑATA &8» &7Find it and hit it! &8• &f" + EvadeHCF.time(left), left / 600f);
        }

        void win(Player p) {
            evWin(p.getUniqueId());
            addCoins(p, 250);
            giveKey(p.getUniqueId(), Key.COMMON, 1);
            world.spawnParticle(Particle.FIREWORK, pinataMob.getLocation().add(0, 1, 0), 60, 0.5, 0.6, 0.5, 0.15);
            world.playSound(pinataMob.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 1.5f, 1f);
            kpCast(EvadeHCF.c("&d&lPIÑATA &8» &f" + p.getName() + " &7smashed the piñata! &8(&e250 coins&8, &aCommon Key&8)"));
            clear();
            finish();
        }

        @Override
        void clear() {
            if (pinataMob != null) pinataMob.remove();
            pinataMob = null;
        }

        @Override
        void end(boolean timeUp) {
            clear();
            if (timeUp) kpCast(EvadeHCF.c("&d&lPIÑATA &8» &7Nobody found it. It floated away."));
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPinata(org.bukkit.event.entity.EntityDamageByEntityEvent e) {
        if (!e.getEntity().getScoreboardTags().contains("kp_pinata")) return;
        e.setCancelled(true);
        if (ev instanceof Pinata pn && EvadeHCF.attacker(e.getDamager()) instanceof Player p && !p.isDead()) pn.win(p);
    }

    private Ev make(String id) {
        return switch (id) {
            case "bloodlust", "blood" -> new Bloodlust();
            case "pinata", "piñata" -> new Pinata();
            case "koth", "temple" -> new Koth();
            case "jugg", "juggernaut" -> new Jugg();
            case "golden", "goldenhour", "double" -> new Golden();
            case "drop", "supply", "supplydrop" -> new Drop();
            case "kots", "stairs" -> new Kots();
            case "rush", "killrush" -> new Rush();
            case "bounty", "bountyhunt" -> new Bounty();
            case "hardpoint", "hp" -> new Hardpoint();
            case "treasure", "hunt", "treasurehunt" -> new Treasure();
            case "streak", "streakrace" -> new Streak();
            case "goldrush", "gold" -> new GoldRush();
            case "headhunter", "heads" -> new Headhunter();
            case "ffa_nodebuff", "nodebuffffa", "potffa" -> new FfaEvent("nodebuff");
            case "ffa_sumo", "sumoffa" -> new FfaEvent("sumo");
            default -> null;
        };
    }

    private static final String[] ROTATION = {"kots", "hardpoint", "goldrush", "koth", "rush", "treasure", "headhunter", "drop", "streak", "bounty", "jugg", "ffa_nodebuff", "pinata", "bloodlust", "ffa_sumo"};
    /** O93: kill-count events need a crowd; under 4 fighters the rotation skips to the next objective event. */
    private static final Set<String> KILL_EVENTS = Set.of("rush", "headhunter", "streak", "jugg", "bounty", "ffa_nodebuff", "ffa_sumo");

    /** O94: Golden Hour is fixed daily (default 8:00 PM ET, 10 minutes), not in the rotation. */
    private java.time.ZonedDateTime goldenAt() {
        java.time.ZoneId z;
        try {
            z = java.time.ZoneId.of(hcf.getConfig().getString("kitpvp-golden-hour.timezone", "America/New_York"));
        } catch (Exception ex) {
            z = java.time.ZoneId.of("America/New_York");
        }
        java.time.LocalTime t = java.time.LocalTime.parse(hcf.getConfig().getString("kitpvp-golden-hour.time", "20:00"));
        java.time.ZonedDateTime now = java.time.ZonedDateTime.now(z), at = now.with(t).withSecond(0).withNano(0);
        return at;
    }

    private long goldenIn() {
        long s = java.time.Duration.between(java.time.ZonedDateTime.now(goldenAt().getZone()), goldenAt()).getSeconds();
        return s;
    }

    private String nextId() {
        boolean few = fighters() < 4;
        for (int i = 0; i < ROTATION.length; i++) {
            String id = ROTATION[(rotation + i) % ROTATION.length];
            if (!few || !KILL_EVENTS.contains(id)) {
                rotation += i;
                return id;
            }
        }
        return ROTATION[rotation % ROTATION.length];
    }

    /** The events board, built from the live rotation and outpost list so it never goes stale. */
    private String eventsBoard() {
        StringBuilder sb = new StringBuilder("&c&lARENA EVENTS\n\n" + eventLine() + "\n");
        for (int i = 0; i < ROTATION.length; i++) {
            Ev e = make(ROTATION[i]);
            if (e == null) continue;
            sb.append(i % 2 == 0 ? "\n" : " &8• ").append(e.name);
        }
        sb.append("\n\n&4&lOUTPOSTS &7(hold up to ").append(OUTPOST_MAX).append(", same effects stack)");
        int n = 0;
        for (Outpost o : outposts) {
            if (!built(o)) continue;
            String nm = o.name.replace("&l", "").replace(" Outpost", "");
            String perk = o.perk.replaceAll(" &7\\(.*\\)$", "");
            sb.append(n++ % 2 == 0 ? "\n" : " &8• ").append(nm).append(" ").append(perk);
        }
        return sb.append("\n\n&7Prizes: keys and coins &8• &f/kpevent").toString();
    }

    // ---------------------------------------------------------------- Events 2.0: vote for the next arena event

    private static final int VOTE_AT = 90;
    private List<String> voteOptions;
    private final Map<UUID, String> votes = new HashMap<>();
    private final Deque<String> lastPlayed = new ArrayDeque<>();

    /** 90 s before the next event: three events to pick from (the rotation's next ones, none of the last two played). */
    private void openVote() {
        boolean few = fighters() < 4;
        List<String> opts = new ArrayList<>();
        for (int i = 0; i < ROTATION.length && opts.size() < 3; i++) {
            String id = ROTATION[(rotation + i) % ROTATION.length];
            if (few && KILL_EVENTS.contains(id)) continue;
            if (lastPlayed.contains(id) || make(id) == null) continue;
            opts.add(id);
        }
        if (opts.size() < 2) return;
        voteOptions = opts;
        votes.clear();
        var line = EvadeHCF.c("&e&lVOTE &8» &7Pick the next arena event (starts in " + EvadeHCF.time(VOTE_AT) + "): ");
        for (String id : opts) {
            Ev e = make(id);
            line = line.append(EvadeHCF.c("&8[&r" + e.name + "&8] ")
                    .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(EvadeHCF.c("&7" + e.about + "\n&eClick to vote")))
                    .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/kpevent vote " + id)));
        }
        for (Player p : world.getPlayers()) {
            p.sendMessage(line);
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.6f);
        }
    }

    /** The option with the most votes (ties go to the one listed first), or null if nobody voted. */
    private String voteLeader() {
        if (voteOptions == null || votes.isEmpty()) return null;
        String best = null;
        long bn = 0;
        for (String id : voteOptions) {
            long n = votes.values().stream().filter(id::equals).count();
            if (n > bn) {
                bn = n;
                best = id;
            }
        }
        return best;
    }

    private void vote(Player p, String[] a) {
        if (p.getWorld() != world) {
            EvadeHCF.bad(p, "Vote from KitPvP: &f/kitpvp");
            return;
        }
        if (voteOptions == null) {
            EvadeHCF.bad(p, "No vote is open. Voting opens " + EvadeHCF.time(VOTE_AT) + " before each arena event" + (ev == null ? " (next in " + EvadeHCF.time(Math.max(0, nextIn - VOTE_AT)) + ")." : "."));
            return;
        }
        String pick = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : null;
        if (pick == null || !voteOptions.contains(pick)) {
            StringBuilder sb = new StringBuilder("&7Vote with &f/kpevent vote <");
            sb.append(String.join("|", voteOptions)).append(">");
            EvadeHCF.msg(p, sb.toString());
            return;
        }
        String was = votes.put(p.getUniqueId(), pick);
        long n = votes.values().stream().filter(pick::equals).count();
        EvadeHCF.msg(p, (was == null ? "&aVoted for " : "&aChanged your vote to ") + make(pick).name + " &7(" + n + " vote" + (n == 1 ? "" : "s") + ").");
    }

    String nextEventName() {
        String lead = voteOptions == null ? null : voteLeader();
        if (lead != null && make(lead) != null) return make(lead).name + " &8(leading the vote)";
        boolean few = fighters() < 4;
        String id = ROTATION[rotation % ROTATION.length];
        for (int i = 0; few && KILL_EVENTS.contains(id) && i < ROTATION.length; i++) id = ROTATION[(rotation + i + 1) % ROTATION.length];
        Ev e = make(id);
        return e == null ? "?" : e.name;
    }

    int nextEventIn() {
        return nextIn;
    }

    String eventLine() {
        if (ev != null) return ev.name + " &7live";
        return nextEventName() + " &7in &f" + EvadeHCF.time(nextIn);
    }

    private int fighters() {
        int n = 0;
        for (Player p : world.getPlayers()) if (p.getGameMode() == GameMode.SURVIVAL) n++;
        return n;
    }

    boolean start(String id) {
        if (ev != null) return false;
        Ev e = make(id);
        if (e == null) return false;
        ev = e;
        e.begin();
        for (Player p : world.getPlayers()) {
            p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c(e.name), EvadeHCF.c("&7" + e.about)));
            p.playSound(p.getLocation(), Sound.EVENT_RAID_HORN, 0.6f, 1.2f);
            if (!kp.safe(p.getLocation()) && p.getGameMode() == GameMode.SURVIVAL && e.played.add(p.getUniqueId())) quest(p, "event", 1);
        }
        realmCast(EvadeHCF.c("&c&lARENA EVENT &8» " + e.name + " &7has started in KitPvP! &f" + e.about + " &7Join with &f/kitpvp&7."));
        return true;
    }

    void stop() {
        if (ev == null) return;
        try {
            ev.clear();
        } catch (Throwable ignored) {
        }
        ev.hide();
        ev = null;
        nextIn = GAP;
    }

    private void finish() {
        if (ev == null) return;
        Ev e = ev;
        e.end(false);
        e.hide();
        ev = null;
        nextIn = GAP;
        save();
    }

    private boolean goldSwept;

    /** Any gold left from a Gold Rush cut short by a restart goes on the first tick after boot. Also called on disable. */
    void sweepGold() {
        if (world == null) return;
        if (ev instanceof GoldRush g) g.clear();
        for (String s : data.getStringList("goldrush-left")) {
            String[] q = s.split(" ");
            try {
                Block b = world.getBlockAt(Integer.parseInt(q[0]), Integer.parseInt(q[1]), Integer.parseInt(q[2]));
                if (b.getType() == Material.GOLD_BLOCK) b.setType(Material.AIR, false);
            } catch (Exception ignored) {
            }
        }
        data.set("goldrush-left", null);
        save();
    }

    private void eventTick() {
        if (world == null) return;
        if (!goldSwept) {
            goldSwept = true;
            if (!(ev instanceof GoldRush)) sweepGold();
        }
        pointers();
        try {
            outpostTick();
        } catch (Throwable ex) {
            hcf.getLogger().warning("Outpost tick failed: " + ex);
        }
        if (hcf.getConfig().getBoolean("kitpvp-golden-hour.enabled", true)) {
            long g = goldenIn();
            if (g == 300 || g == 60)
                realmCast(EvadeHCF.c("&6&lGOLDEN HOUR &8» &7Double coins and XP in KitPvP starts in &f" + (g / 60) + " minute" + (g == 60 ? "" : "s") + "&7. &f/kitpvp"));
            if (g == 0 && !(ev instanceof Golden)) {
                if (ev != null) {
                    Ev old = ev;
                    old.end(false);
                    old.hide();
                    ev = null;
                }
                start("golden");
                return;
            }
        }
        if (ev != null) {
            ev.left--;
            ev.tick();
            if (ev != null && ev.left <= 0) {
                Ev e = ev;
                e.end(true);
                e.hide();
                ev = null;
                nextIn = GAP;
                save();
            }
            return;
        }
        if (--nextIn > 0) {
            if (nextIn == VOTE_AT && fighters() >= 2 && hcf.getConfig().getBoolean("events-max.kitpvp-vote", true)) openVote();
            if (nextIn == 60 && fighters() >= 2)
                realmCast(EvadeHCF.c("&c&lARENA EVENT &8» " + nextEventName() + " &7starts in KitPvP in &f1 minute&7. " + (voteOptions != null ? "&eVote now: &f/kpevent vote" : "&f/kitpvp")));
            return;
        }
        if (fighters() < 2) {
            nextIn = 120;
            return;
        }
        long g = goldenIn();
        if (g > 0 && g < 12 * 60) { // don't start an event that would run into Golden Hour
            nextIn = (int) g + 600 + 60;
            voteOptions = null;
            votes.clear();
            return;
        }
        String voted = voteLeader();
        voteOptions = null;
        votes.clear();
        if (voted != null && make(voted) != null) {
            realmCast(EvadeHCF.c("&e&lVOTE &8» &7The players picked " + make(voted).name + "&7."));
            start(voted);
        } else start(nextId());
        if (ev != null) {
            lastPlayed.addFirst(ev.id);
            while (lastPlayed.size() > 2) lastPlayed.removeLast();
        }
        rotation++;
    }

    void openEvents(Player p) {
        Menu m = new Menu(54, "&8Arena events");
        frame(m);
        m.set(4, named(Material.CLOCK, 1, ev != null ? "&a&lLive now: " + ev.name : "&e&lNext: " + nextEventName(),
                ev != null ? "&7" + EvadeHCF.time(ev.left) + " left. Get in there!" : "&7Starts in &f" + EvadeHCF.time(nextIn) + " &7(needs 2+ players)."), null);
        String[][] info = {
                {"kots", "GOLDEN_HELMET", "&6&lKing of the Stairs", "&7Climb the giant staircase on the", "&7north lawn. Jump the gaps, mind the holes.", "&7First to hold the top alone &f10s &7wins.", "&6Prize: Legendary Key &7+ 150 coins"},
                {"hardpoint", "BEACON", "&3&lHardpoint", "&7A zone hops round the map every minute.", "&7Stand in it alone to score.", "&7Most points after 6 minutes wins.", "&5Epic &7/ &9Rare &7/ &aCommon Key"},
                {"treasure", "CHEST_MINECART", "&e&lTreasure Hunt", "&7Three chests hidden round the map.", "&7Follow the arrow to the nearest.", " ", "&9Rare Key &7for each one found"},
                {"streak", "BLAZE_ROD", "&c&lStreak Race", "&7First to &f4 kills in a row", "&7without dying wins.", " ", "&5Prize: Epic Key &7+ 150 coins"},
                {"rush", "IRON_SWORD", "&c&lKill Rush", "&7Five minutes, most kills wins.", "&7Top three all get a key.", " ", "&5Epic &7/ &9Rare &7/ &aCommon Key"},
                {"koth", "END_CRYSTAL", "&c&lTemple KOTH", "&7Hold the centre of the temple", "&7under the drop hole alone for &f60s&7.", "&7Knocked off? The timer resets.", "&6Prize: Epic Key &7+ 150 coins"},
                {"drop", "CHEST", "&e&lSupply Drop", "&7A crate lands somewhere in the arena.", "&7Follow the arrow. First to open it", "&7takes the loot.", "&9Prize: Rare Key &7+ 100 coins"},
                {"jugg", "NETHERITE_CHESTPLATE", "&5&lJuggernaut", "&7One fighter glows with Resistance", "&7and Regeneration. Take them down", "&7for an &5Epic Key&7. Survive for a &6Legendary&7.", "&7Juggernaut kills pay &e25 coins&7."},
                {"golden", "GOLD_INGOT", "&6&lGolden Hour", "&7Ten minutes of &edouble coins", "&7and XP on every kill.", " ", "&7No winner, everyone earns."},
                {"goldrush", "GOLD_BLOCK", "&6&lGold Rush", "&7Ten gold blocks spread round the map.", "&7Right-click one to mine it: &e+40 coins&7.", "&7Follow the arrow to the nearest.", "&5Most mined: Epic Key &7/ others &aCommon"},
                {"headhunter", "WITHER_SKELETON_SKULL", "&4&lHeadhunter", "&7A kill takes the victim's heads, plus one.", "&7Die and you lose them all.", "&7Most heads after 6 minutes wins.", "&5Prize: Epic Key &7+ 150 coins"},
                {"pinata", "LLAMA_SPAWN_EGG", "&d&lPunch the Piñata", "&7A piñata hides in the arena.", "&7Hints every 2 minutes.", "&7First hit wins.", "&aPrize: Common Key &7+ 250 coins"},
                {"bloodlust", "REDSTONE", "&4&lBloodlust", "&7Most damage dealt to other", "&7players in 8 minutes wins.", " ", "&9Rare Key &7+ 500 / 250 / 100 coins"},
                {"bounty", "TARGET", "&4&lBounty Hunt", "&7One fighter glows with a bounty.", "&7Kill them for a &9Rare Key&7.", "&7Survive 3 minutes as the target", "&7for an &5Epic Key&7."}};
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        int os = 0;
        for (Outpost o : outposts) {
            if (!built(o) || os >= slots.length) continue;
            Player own = o.owner == null ? null : Bukkit.getPlayer(o.owner);
            Location l = o.at();
            m.set(slots[os++], named(o.icon, 1, o.name + " &7(always on)", "&7At &f" + l.getBlockX() + ", " + l.getBlockZ() + "&7. Stand on it alone",
                    "&7for &f" + OUTPOST_CAP + "s &7to take it. Holder gets " + o.perk + "&7.", "&7Hold at most &f" + OUTPOST_MAX + " &7at once.", " ",
                    own == null ? "&7Unclaimed right now." : "&7Held by &c" + own.getName()), null);
        }        int s = 28;
        for (String[] e : info) {
            m.set(s, named(Material.valueOf(e[1]), 1, e[2], Arrays.copyOfRange(e, 3, e.length)), EvadeHCF.staff(p) ? () -> {
                if (start(e[0])) p.closeInventory();
                else EvadeHCF.bad(p, "An event is already running.");
            } : null);
            s += s % 9 == 7 ? 3 : 1;
        }
        if (EvadeHCF.staff(p)) m.set(49, named(Material.REDSTONE, 1, "&8Staff: click an event to start it now", "&7or &f/kpevent stop"), null);
        p.openInventory(m.inv);
    }

    // ================================================================ stats and leaderboards

    private List<Map.Entry<String, Long>> top(String what) {
        List<Map.Entry<String, Long>> out = new ArrayList<>();
        if (what.equals("level")) {
            var sec = data.getConfigurationSection("players");
            if (sec != null) for (String u : sec.getKeys(false)) {
                long x = sec.getLong(u + ".xp", 0);
                if (x <= 0) continue;
                String n = Bukkit.getOfflinePlayer(UUID.fromString(u)).getName();
                out.add(Map.entry(n == null ? "?" : n, x));
            }
        } else {
            var sec = kp.statsFile().getConfigurationSection("players");
            if (sec != null) for (String u : sec.getKeys(false)) {
                long x = sec.getLong(u + "." + what, 0);
                if (x <= 0) continue;
                out.add(Map.entry(sec.getString(u + ".name", "?"), x));
            }
        }
        out.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        return out.subList(0, Math.min(10, out.size()));
    }

    void openStats(Player p) {
        UUID u = p.getUniqueId();
        Menu m = new Menu(45, "&8Your KitPvP stats");
        frame(m);
        var st = kp.statsFile();
        String b = "players." + u + ".";
        int kills = st.getInt(b + "kills"), deaths = st.getInt(b + "deaths");
        m.set(13, named(Material.PLAYER_HEAD, 1, "&c&l" + p.getName(),
                "&7Level: &c" + level(u), "&7Kills: &f" + kills + " &8• &7Deaths: &f" + deaths,
                "&7KDR: &f" + String.format(Locale.ROOT, "%.2f", deaths == 0 ? kills : kills / (double) deaths),
                "&7Assists: &f" + st.getInt(b + "assists"), "&7Best streak: &f" + st.getInt(b + "best"), "&7Coins: &e" + coins(u), "&7Keys: &f" + allKeys(u)), null);
        m.set(29, board("kills", "&c&lTop kills", Material.DIAMOND_SWORD), null);
        m.set(31, board("level", "&b&lTop levels", Material.EXPERIENCE_BOTTLE), null);
        m.set(33, board("best", "&6&lBest streaks", Material.BLAZE_POWDER), null);
        m.set(40, named(Material.BARRIER, 1, "&cClose"), p::closeInventory);
        p.openInventory(m.inv);
    }

    private ItemStack board(String what, String title, Material icon) {
        List<String> lines = new ArrayList<>();
        int i = 1;
        for (var e : top(what)) lines.add("&8#" + i++ + " &f" + e.getKey() + " &7" + (what.equals("level") ? "Lvl " + levelFor(e.getValue()) : e.getValue()));
        if (lines.isEmpty()) lines.add("&7Nobody yet. Be the first!");
        return named(icon, 1, title, lines.toArray(new String[0]));
    }

    private String boardText(String what, String title) {
        StringBuilder sb = new StringBuilder(title + "\n");
        int i = 1;
        for (var e : top(what)) sb.append("\n&8#").append(i++).append(" &f").append(e.getKey()).append(" &7")
                .append(what.equals("level") ? "Lvl " + levelFor(e.getValue()) : e.getValue());
        if (i == 1) sb.append("\n&7Nobody yet. Be the first!");
        return sb.toString();
    }

    // ================================================================ NPCs, crates and showcases on the island

    private final Map<String, TextDisplay> holos = new HashMap<>();
    private final Map<String, Supplier<String>> holoText = new HashMap<>();

    /** Island spots, from the map's own gold markers (schematic origin at island paste: world = rel + (-144, 92, -121)). */
    private void spawnAll() {
        if (world == null) return;
        for (Entity e : world.getEntities()) if (e.getScoreboardTags().contains(TAG)) e.remove();
        holos.clear();
        holoText.clear();
        crateAt.clear();
        spinning.clear();
        // kits: the round pad with the gold markers
        String[] kitIds = new ArrayList<>(KitPvp.KITS.keySet()).toArray(new String[0]);
        int[][] pad = {{30, 19}, {19, 30}, {41, 30}, {37, 37}, {30, 41}, {23, 37}, {30, 30}};
        Material[][] gear = {
                {Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS, Material.IRON_SWORD},
                {Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS, Material.IRON_SWORD},
                {Material.LEATHER_HELMET, Material.CHAINMAIL_CHESTPLATE, Material.CHAINMAIL_LEGGINGS, Material.LEATHER_BOOTS, Material.BOW},
                {Material.IRON_HELMET, Material.CHAINMAIL_CHESTPLATE, Material.IRON_LEGGINGS, Material.CHAINMAIL_BOOTS, Material.ENDER_PEARL},
                {Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS, Material.SPLASH_POTION},
                {Material.GOLDEN_HELMET, Material.GOLDEN_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS, Material.IRON_AXE},
                {Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS, Material.FISHING_ROD}};        for (int i = 0; i < Math.min(kitIds.length, pad.length); i++) {
            String id = kitIds[i];
            KitPvp.Kit kit = KitPvp.KITS.get(id);
            Location at = ground(pad[i][0], pad[i][1]);
            face(at, 30.5, 30.5, true);
            if (i == 6) face(at, 0.5, -20.5, false);
            npc("kit_" + id, at, gear[Math.min(i, gear.length - 1)], () -> kit.name() + "\n&7" + wrap(kit.about()) + "\n&e&lCLICK TO EQUIP");
        }
        // helpers round the outer paving ring (spots checked on a colormap: open paving, clear of trees, pads and signposts)
        Object[][] helpers = {
                {"shop", -30, 0, new Material[]{Material.GOLDEN_HELMET, Material.LEATHER_CHESTPLATE, Material.LEATHER_LEGGINGS, Material.LEATHER_BOOTS, Material.EMERALD}, "&a&lSHOP\n&7Potions and extras for coins\n&e&lCLICK"},
                {"quests", 30, 0, new Material[]{Material.LEATHER_HELMET, Material.CHAINMAIL_CHESTPLATE, Material.LEATHER_LEGGINGS, Material.LEATHER_BOOTS, Material.WRITABLE_BOOK}, "&b&lDAILY QUESTS\n&7Three quests a day for keys\n&e&lCLICK"},
                {"events", -18, 31, new Material[]{Material.CHAINMAIL_HELMET, Material.IRON_CHESTPLATE, Material.CHAINMAIL_LEGGINGS, Material.CHAINMAIL_BOOTS, Material.CLOCK}, "&c&lARENA EVENTS\n&7What's on and what's next\n&e&lCLICK"},
                {"stats", 6, 35, new Material[]{Material.DIAMOND_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.DIAMOND_BOOTS, Material.PAPER}, "&6&lSTATS\n&7Your stats and the top 10\n&e&lCLICK"},
                {"keys", -6, -35, new Material[]{Material.IRON_HELMET, Material.GOLDEN_CHESTPLATE, Material.IRON_LEGGINGS, Material.GOLDEN_BOOTS, Material.TRIPWIRE_HOOK}, "&e&lYOUR KEYS\n&7Keys you have and where to open them\n&e&lCLICK"}};
        for (Object[] h : helpers) {
            Location at = ground((int) h[1], (int) h[2]);
            face(at, 0.5, 0.5, false);
            String label = (String) h[4];
            npc((String) h[0], at, (Material[]) h[3], () -> label);
        }
        // crates: vaults sitting on the four gold blocks on the north terraces, with the key's crate spinning above
        int[][] cr = {{-31, -40}, {-39, -31}, {31, -40}, {39, -31}};
        Key[] order = {Key.COMMON, Key.RARE, Key.EPIC, Key.LEGENDARY};
        for (int i = 0; i < 4; i++) {
            Key key = order[i];
            int gx = cr[i][0], gz = cr[i][1], gy = 151;
            // take away the plain crate blocks the last version put down near here
            for (int x = gx - 4; x <= gx + 4; x++)
                for (int z = gz - 4; z <= gz + 4; z++)
                    for (int y = 148; y <= 158; y++) {
                        Material m = world.getBlockAt(x, y, z).getType();
                        if (m == Material.CHEST || m == Material.ENDER_CHEST || m == Material.PURPLE_SHULKER_BOX || m == Material.RED_SHULKER_BOX)
                            world.getBlockAt(x, y, z).setType(Material.AIR, false);
                    }
            for (int y = 145; y <= 160; y++) if (world.getBlockAt(gx, y, gz).getType() == Material.GOLD_BLOCK) gy = y;
            Block b = world.getBlockAt(gx, gy + 1, gz);
            String facing = Math.abs(gx) == 31 ? "south" : gx < 0 ? "east" : "west";
            boolean ominous = key == Key.EPIC || key == Key.LEGENDARY;
            try {
                b.setBlockData(Bukkit.createBlockData("minecraft:vault[facing=" + facing + ",ominous=" + ominous + "]"), false);
            } catch (Throwable ex) {
                b.setType(key.block, false);
            }
            crateAt.put(b.getLocation(), key);
            display("crate_item_" + key.name(), b.getLocation().add(0.5, 1.45, 0.5), new ItemStack(key.block));
            holo("crate_" + key.name(), b.getLocation().add(0.5, 2.55, 0.5), () -> key.color + "&l" + key.title.toUpperCase() + " CRATE\n&7Right-click with a key to open it.\n&7Left-click to see the rewards.");
        }
        // signposts: big boards with an icon, standing clear in front of the way to each area
        Location sp = kp.spawn();
        holo("sign_welcome", floor(0, -26).add(0, 3.3, 0), () -> "&c&lKITPVP\n&7Pick a kit on the &fkit pad &7or from the star in your hotbar,\n&7then drop through the hole to fight.\n&6King of the Stairs&7: The giant staircase &fnorth &7of the temple.\n&c&l1v1 DUELS &8» &7Type &f/queue &7or &f/duel <name>&7. &8(Ranked ELO, free for all.)\n&8/kpshop  /quests  /keys  /kpevent  /kpstats  /echest");
        grow("sign_welcome", 1.2f);
        bigSign("sign_nw", -8, -35, Material.CHEST, () -> "&a&lCOMMON &f&l& &9&lRARE\n&f&lCRATES\n&c&lTop Kills &7champion.\n&e&l\u25C0 \u25C0 \u25C0");
        bigSign("sign_ne", 8, -35, Material.RED_SHULKER_BOX, () -> "&5&lEPIC &f&l& &6&lLEGENDARY\n&f&lCRATES\n&b&lTop Level &7champion.\n&e&l\u25B6 \u25B6 \u25B6");
        bigSign("sign_ring_nw", -12, -13, Material.CHEST, () -> "&a&lCOMMON &f&l& &9&lRARE\n&f&lCRATES\n&e&l\u25B2 This way \u25B2");
        bigSign("sign_ring_ne", 12, -13, Material.RED_SHULKER_BOX, () -> "&5&lEPIC &f&l& &6&lLEGENDARY\n&f&lCRATES\n&e&l\u25B2 This way \u25B2");
        bigSign("sign_ring_se", 12, 13, Material.DIAMOND_SWORD, () -> "&e&lKIT PAD\n&7Click a fighter to get their kit.\n&e&l\u25B2 This way \u25B2");
        bigSign("sign_ring_sw", -12, 13, Material.GOLDEN_HELMET, () -> "&6&lHALL OF FAME\n&7And the &cevents &7board.\n&e&l\u25B2 This way \u25B2");
        // corner showcases: a champion statue on a red rug, with a live board above
        int[][] pads = {{-40, -40}, {40, -40}};
        for (int[] c : pads) {
            for (int x = c[0] - 2; x <= c[0] + 2; x++)
                for (int z = c[1] - 2; z <= c[1] + 2; z++)
                    for (int y = 149; y <= 153; y++) {
                        Block r = world.getBlockAt(x, y, z);
                        if (r.getType() == Material.CYAN_CARPET)
                            r.setType(Math.abs(x - c[0]) == 2 || Math.abs(z - c[1]) == 2 ? Material.BLACK_CARPET : Material.RED_CARPET, false);
                    }
        }
        Location kl = floor(-40, -40);
        face(kl, sp.getX(), sp.getZ(), false);
        statue("champ_kills", kl, new Material[]{Material.NETHERITE_HELMET, Material.NETHERITE_CHESTPLATE, Material.NETHERITE_LEGGINGS, Material.NETHERITE_BOOTS, Material.NETHERITE_SWORD});
        holo("board_kills", kl.clone().add(0, 3.4, 0), () -> boardText("kills", "&c&lTOP KILLS"));
        Location ll = floor(40, -40);
        face(ll, sp.getX(), sp.getZ(), false);
        statue("champ_level", ll, new Material[]{Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS, Material.EXPERIENCE_BOTTLE});
        holo("board_level", ll.clone().add(0, 3.4, 0), () -> boardText("level", "&b&lTOP LEVELS"));
        // Hall of Fame: the raised wooden platform in the south-west garden, a statue of each #1 under their board
        hallStatue.clear();
        hallWho.clear();
        Location hc = new Location(world, HX, HY, HZ);
        holo("hall_title", hc.clone().add(0, 5.1, 0), () -> "&6&l\u2605 HALL OF FAME \u2605\n&7The best fighters on Evade KitPvP.");
        grow("hall_title", 1.6f);
        String[][] hall = {
                {"kills", "&c&l\u2694 MOST KILLS", "0", "0", "NETHERITE", "5"},
                {"best", "&6&l\u2739 BEST STREAK", "-4.5", "0.5", "DIAMOND", "3"},
                {"kdr", "&b&l\u2620 BEST KDR", "-3", "4", "IRON", "3"},
                {"level", "&a&l\u2726 TOP LEVEL", "1", "4.5", "GOLDEN", "3"}};
        for (String[] h : hall) {
            Location l = hc.clone().add(Double.parseDouble(h[2]), 0, Double.parseDouble(h[3]));
            face(l, HX + 5, HZ - 5, false);
            String g = h[4];
            Mannequin m = statue("hall_" + h[0], l, new Material[]{Material.valueOf(g + "_HELMET"), Material.valueOf(g + "_CHESTPLATE"),
                    Material.valueOf(g + "_LEGGINGS"), Material.valueOf(g + "_BOOTS"), Material.valueOf((g.equals("GOLDEN") ? "GOLDEN" : g) + "_SWORD")});
            if (m != null) hallStatue.put(h[0], m);
            int n = Integer.parseInt(h[5]);
            holo("board_hall_" + h[0], l.clone().add(0, h[0].equals("kills") ? 2.45 : 2.3, 0), () -> hallText(h[0], h[1], n));
            if (h[0].equals("kills")) grow("board_hall_kills", 1.15f);
        }
        // the round inlay beside it: the events board
        Location evb = floor(-23, 43);
        holo("board_events", evb.clone().add(0, 2.6, 0), this::eventsBoard);
        // arena markers, big and high so they can be seen from across the map
        Location tw = top();
        holo("arena_tower", tw.clone().add(0, 4.5, 0), () -> "&6&lKING OF THE STAIRS\n" + (ev instanceof Kots ? "&a&lLIVE NOW&7: Hold the top alone for 10 seconds!" : "&7Climb it when the event is live.\n&7Next: &f" + eventLine() + "&7."));
        grow("arena_tower", 2.2f);
        Location tp = temple();
        holo("arena_temple", tp.clone().add(0, 3.2, 0), () -> "&c&lTEMPLE KOTH\n" + (ev instanceof Koth ? "&a&lLIVE NOW&7: Hold the centre alone!" : "&7The KOTH event spot. Type &f/kpevent&7."));
        grow("arena_temple", 1.8f);
        for (Outpost o : outposts) {
            if (!built(o)) continue;
            holo(o.holo(), o.at().clone().add(0, 3.4, 0), () -> outpostText(o));
            grow(o.holo(), 1.8f);
        }        refresh();
    }

    private static final double HX = -35.5, HY = 157, HZ = 36.5;
    private final Map<String, Mannequin> hallStatue = new HashMap<>();
    private final Map<String, UUID> hallWho = new HashMap<>();

    record Rank(UUID id, String name, double value) {}

    private List<Rank> rank(String what) {
        List<Rank> out = new ArrayList<>();
        boolean mine = what.equals("level") || what.equals("coins");
        var sec = mine ? data.getConfigurationSection("players") : kp.statsFile().getConfigurationSection("players");
        if (sec != null) for (String u : sec.getKeys(false)) {
            UUID id;
            try {
                id = UUID.fromString(u);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            double x;
            if (what.equals("kdr")) {
                int k = sec.getInt(u + ".kills"), d = sec.getInt(u + ".deaths");
                if (k < 15) continue;
                x = d == 0 ? k : k / (double) d;
            } else x = sec.getLong(u + "." + (what.equals("level") ? "xp" : what), 0);
            if (x <= 0) continue;
            String n = mine ? Bukkit.getOfflinePlayer(id).getName() : sec.getString(u + ".name", null);
            out.add(new Rank(id, n == null ? "?" : n, x));
        }
        out.sort((a, b) -> Double.compare(b.value(), a.value()));
        return out.subList(0, Math.min(10, out.size()));
    }

    private String fmt(String what, double v) {
        return switch (what) {
            case "level" -> "Lvl " + levelFor((long) v);
            case "kdr" -> String.format(Locale.ROOT, "%.2f", v);
            default -> String.valueOf((long) v);
        };
    }

    private String hallText(String what, String title, int n) {
        List<Rank> r = rank(what);
        StringBuilder sb = new StringBuilder(title);
        String[] col = {"&6&l", "&f&l", "&c&l"};
        for (int i = 0; i < Math.min(n, r.size()); i++)
            sb.append("\n").append(i < 3 ? col[i] : "&8").append("#").append(i + 1).append(" &f").append(r.get(i).name()).append(" &7").append(fmt(what, r.get(i).value()));
        if (r.isEmpty()) sb.append("\n&7Nobody yet. Be the first!");
        if (what.equals("kdr")) sb.append("\n&8(15+ kills to qualify)");
        return sb.toString();
    }

    private void grow(String id, float s) {
        TextDisplay t = holos.get(id);
        if (t == null) return;
        t.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(), new org.joml.Quaternionf(), new org.joml.Vector3f(s, s, s), new org.joml.Quaternionf()));
    }

    /** A big signpost: framed text with the area's item spinning on top, on a clear spot near (x, z). */
    private void bigSign(String id, int x, int z, Material icon, Supplier<String> text) {
        Location at = clearSpot(x, z);
        holo(id, at.clone().add(0, 1.5, 0), text);
        grow(id, 1.4f);
        TextDisplay t = holos.get(id);
        if (t != null) {
            t.setBackgroundColor(Color.fromARGB(185, 25, 0, 0));
            t.setLineWidth(240);
        }
        int lines = text.get().split("\n").length;
        display(id + "_icon", at.clone().add(0, 1.5 + lines * 0.36 + 0.6, 0), new ItemStack(icon));
    }

    /** The nearest spot to (x, z) on the plaza floor with open air above and beside it, so a sign never hugs a post or a tree. */
    private Location clearSpot(int x, int z) {
        for (int r = 0; r <= 3; r++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    Location l = floor(x + dx, z + dz);
                    if (l.getY() > 154) continue;
                    boolean ok = true;
                    for (int y = 0; y < 4 && ok; y++) {
                        Block b = world.getBlockAt(l.getBlockX(), l.getBlockY() + y, l.getBlockZ());
                        if (!b.isPassable() || b.getType().name().contains("LANTERN")) ok = false;
                        for (BlockFace f : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST})
                            if (ok && y >= 1 && !b.getRelative(f).isPassable()) ok = false;
                    }
                    if (ok) return l;
                }
        return floor(x, z);
    }

    private void sign(String id, int tx, int tz, Location from, double dist, Supplier<String> text) {
        double dx = tx - from.getX(), dz = tz - from.getZ(), len = Math.sqrt(dx * dx + dz * dz);
        int x = (int) Math.round(from.getX() + dx / len * dist), z = (int) Math.round(from.getZ() + dz / len * dist);
        holo(id, floor(x, z).add(0, 2.2, 0), text);
    }

    private void display(String id, Location at, ItemStack item) {
        ItemDisplay d = world.spawn(at, ItemDisplay.class, x -> {
            x.addScoreboardTag(TAG);
            x.setPersistent(false);
            x.setItemStack(item);
            x.setBillboard(Display.Billboard.FIXED);
            x.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(), new org.joml.Quaternionf(),
                    new org.joml.Vector3f(0.55f, 0.55f, 0.55f), new org.joml.Quaternionf()));
        });
        spinning.add(d);
    }

    private final List<ItemDisplay> spinning = new ArrayList<>();
    private float spin;

    private Mannequin statue(String id, Location at, Material[] gear) {
        try {
            Mannequin m = world.spawn(at, Mannequin.class, x -> {
                x.addScoreboardTag(TAG);
                x.setImmovable(true);
                x.setInvulnerable(true);
                x.setGravity(false);
                x.setSilent(true);
                x.setPersistent(false);
                x.setRemoveWhenFarAway(false);
                x.setDescription(EvadeHCF.c("&6Champion"));
                var eq = x.getEquipment();
                eq.setHelmet(new ItemStack(gear[0]));
                eq.setChestplate(new ItemStack(gear[1]));
                eq.setLeggings(new ItemStack(gear[2]));
                eq.setBoots(new ItemStack(gear[3]));
                eq.setItemInMainHand(new ItemStack(gear[4]));
            });
            m.setRotation(at.getYaw(), 0);
            return m;
        } catch (Throwable ex) {
            hcf.getLogger().warning("KitPvP statue " + id + " failed: " + ex);
            return null;
        }
    }

    private static String wrap(String s) {
        StringBuilder out = new StringBuilder();
        int col = 0;
        for (String w : s.split(" ")) {
            if (col + w.length() > 28 && col > 0) {
                out.append("\n&7");
                col = 0;
            }
            out.append(col == 0 ? "" : " ").append(w);
            col += w.length() + 1;
        }
        return out.toString();
    }

    /** The first walkable spot at (x, z) on the island floor. */
    private Location ground(int x, int z) {
        Location best = floor(x, z);
        // NPCs and crates stand on the floor, not on a lamp post or a tree: look nearby for a lower spot
        for (int r = 1; r <= 3 && best.getY() > 153; r++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    Location l = floor(x + dx, z + dz);
                    if (l.getY() < best.getY()) best = l;
                }
        return best;
    }

    private Location floor(int x, int z) {
        for (int y = 165; y >= 140; y--) {
            Block b = world.getBlockAt(x, y, z);
            Material m = b.getType();
            if (m.isAir() || !m.isSolid() || m.name().contains("LEAVES")) continue;
            return new Location(world, x + 0.5, y + 1, z + 0.5);
        }
        return new Location(world, x + 0.5, 152, z + 0.5);
    }

    private static void face(Location at, double tx, double tz, boolean away) {
        double dx = tx - at.getX(), dz = tz - at.getZ();
        if (away) {
            dx = -dx;
            dz = -dz;
        }
        at.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));
    }

    private void npc(String id, Location at, Material[] gear, Supplier<String> text) {
        try {
            Mannequin m = world.spawn(at, Mannequin.class, x -> {
                x.addScoreboardTag(TAG);
                x.addScoreboardTag(TAG + "_" + id);
                x.setImmovable(true);
                x.setInvulnerable(true);
                x.setGravity(false);
                x.setSilent(true);
                x.setPersistent(false);
                x.setRemoveWhenFarAway(false);
                x.setDescription(EvadeHCF.c("&7Click"));
                var eq = x.getEquipment();
                if (gear[0] != null) eq.setHelmet(new ItemStack(gear[0]));
                if (gear[1] != null) eq.setChestplate(new ItemStack(gear[1]));
                if (gear[2] != null) eq.setLeggings(new ItemStack(gear[2]));
                if (gear[3] != null) eq.setBoots(new ItemStack(gear[3]));
                if (gear[4] != null) eq.setItemInMainHand(new ItemStack(gear[4]));
            });
            m.setRotation(at.getYaw(), 0);
        } catch (Throwable ex) {
            hcf.getLogger().warning("KitPvP NPC " + id + " failed: " + ex);
        }
        holo(id, at.clone().add(0, 2.35, 0), text);
    }

    private void holo(String id, Location at, Supplier<String> text) {
        at.getChunk().addPluginChunkTicket(hcf); // keeps far-off signs (outposts, the staircase) from vanishing with their chunk
        TextDisplay t = world.spawn(at, TextDisplay.class, x -> {
            x.addScoreboardTag(TAG);
            x.setPersistent(false);
            x.setBillboard(Display.Billboard.CENTER);
            x.setShadowed(true);
            x.setBackgroundColor(Color.fromARGB(110, 0, 0, 0));
            x.setAlignment(TextDisplay.TextAlignment.CENTER);
        });
        holos.put(id, t);
        holoText.put(id, text);
    }

    private int ticks;
    private long lastRespawn;

    private void refresh() {
        if (world == null) return;
        if (!holos.isEmpty() && System.currentTimeMillis() - lastRespawn > 30_000
                && holos.values().stream().anyMatch(t -> t == null || !t.isValid()) && world.isChunkLoaded(0, 0)) {
            lastRespawn = System.currentTimeMillis();
            spawnAll();
            return;
        }
        boolean boards = ticks++ % 15 == 0;
        spin += 0.35f;
        for (ItemDisplay d : spinning)
            if (d.isValid()) {
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(40);
                d.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(), new org.joml.Quaternionf().rotateY(spin),
                        new org.joml.Vector3f(0.55f, 0.55f, 0.55f), new org.joml.Quaternionf()));
            }
        if (boards) for (var e : hallStatue.entrySet()) {
            Mannequin m = e.getValue();
            if (m == null || !m.isValid()) continue;
            List<Rank> r = rank(e.getKey());
            UUID who = r.isEmpty() ? null : r.get(0).id();
            if (Objects.equals(who, hallWho.get(e.getKey())) && hallWho.containsKey(e.getKey())) continue;
            hallWho.put(e.getKey(), who);
            try {
                m.setProfile(who == null ? Mannequin.defaultProfile()
                        : io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile(Bukkit.createProfile(who, r.get(0).name())));
                m.setDescription(EvadeHCF.c(who == null ? "&7This spot is open" : "&6#1 &f" + r.get(0).name()));
            } catch (Throwable ex) {
                hcf.getLogger().warning("Hall of Fame skin failed: " + ex);
            }
        }
        for (var e : holos.entrySet()) {
            if (e.getValue() == null || !e.getValue().isValid()) continue;
            if (e.getKey().startsWith("board_") && !boards) continue;
            e.getValue().text(EvadeHCF.c(holoText.get(e.getKey()).get()));
        }
        for (var c : crateAt.entrySet())
            world.spawnParticle(c.getValue() == Key.LEGENDARY ? Particle.FLAME : Particle.ENCHANT, c.getKey().clone().add(0.5, 1.1, 0.5), 6, 0.35, 0.3, 0.35, 0.02);
    }

    private void use(Player p, Entity e) {
        for (String t : e.getScoreboardTags()) {
            if (!t.startsWith(TAG + "_")) continue;
            String id = t.substring(TAG.length() + 1);
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1f);
            if (id.startsWith("kit_")) kp.giveKit(p, id.substring(4), true);
            else switch (id) {
                case "shop" -> openShop(p);
                case "quests" -> openQuests(p);
                case "events" -> openEvents(p);
                case "stats" -> openStats(p);
                case "keys" -> openKeys(p);
                default -> {}
            }
            return;
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onNpcClick(PlayerInteractEntityEvent e) {
        if (!e.getRightClicked().getScoreboardTags().contains(TAG)) return;
        e.setCancelled(true);
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        use(e.getPlayer(), e.getRightClicked());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onNpcHit(EntityDamageByEntityEvent e) {
        if (!e.getEntity().getScoreboardTags().contains(TAG)) return;
        e.setCancelled(true);
        if (e.getDamager() instanceof Player p) use(p, e.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCrate(PlayerInteractEvent e) {
        if (e.getClickedBlock() == null || e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        if (ev instanceof Treasure tr && tr.chests.contains(e.getClickedBlock().getLocation())) {
            e.setCancelled(true);
            if (fighting(e.getPlayer())) tr.claim(e.getPlayer(), e.getClickedBlock().getLocation());
            return;
        }
        if (ev instanceof GoldRush gr && gr.gold.contains(e.getClickedBlock().getLocation())) {
            e.setCancelled(true);
            if (fighting(e.getPlayer())) gr.claim(e.getPlayer(), e.getClickedBlock().getLocation());
            return;
        }
        if (ev instanceof Drop d && d.at != null && d.at.equals(e.getClickedBlock().getLocation())) {
            e.setCancelled(true);
            if (fighting(e.getPlayer())) d.claim(e.getPlayer());
            return;
        }
        Key key = crateAt.get(e.getClickedBlock().getLocation());
        if (key == null) return;
        e.setCancelled(true);
        if (e.getAction() == Action.LEFT_CLICK_BLOCK) preview(e.getPlayer(), key);
        else if (e.getAction() == Action.RIGHT_CLICK_BLOCK) openCrate(e.getPlayer(), key);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        if (ev instanceof Bounty b && e.getPlayer().getUniqueId().equals(b.target)) e.getPlayer().removePotionEffect(PotionEffectType.GLOWING);
        opening.remove(e.getPlayer().getUniqueId());
    }

    // Server-list votes (NuVotifier) are paid by Votes since 1.58.0.

    // ================================================================ the KitPvP ender chest (its own, never shared with HCF)

    private static final class Echest implements InventoryHolder {
        final UUID owner;
        Inventory inv;

        Echest(UUID owner) {
            this.owner = owner;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    void openEchest(Player p) {
        Echest h = new Echest(p.getUniqueId());
        h.inv = Bukkit.createInventory(h, 27, EvadeHCF.c("&8KitPvP Ender Chest"));
        for (int i = 0; i < 27; i++) {
            ItemStack it = data.getItemStack(k(p.getUniqueId(), "echest." + i));
            if (it != null) h.inv.setItem(i, it);
        }
        p.openInventory(h.inv);
        p.playSound(p.getLocation(), Sound.BLOCK_ENDER_CHEST_OPEN, 0.7f, 1f);
    }

    @EventHandler
    public void onEchestClose(org.bukkit.event.inventory.InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Echest h)) return;
        data.set(k(h.owner, "echest"), null);
        ItemStack[] c = h.inv.getContents();
        for (int i = 0; i < c.length; i++) if (c[i] != null && !c[i].getType().isAir()) data.set(k(h.owner, "echest." + i), c[i]);
        save();
        if (e.getPlayer() instanceof Player p) p.playSound(p.getLocation(), Sound.BLOCK_ENDER_CHEST_CLOSE, 0.7f, 1f);
    }

    // ================================================================ menus

    private static final class Menu implements InventoryHolder {
        final Inventory inv;
        final Map<Integer, Runnable> actions = new HashMap<>();

        Menu(int size, String title) {
            inv = Bukkit.createInventory(this, size, EvadeHCF.c(title));
        }

        void set(int slot, ItemStack it, Runnable r) {
            inv.setItem(slot, it);
            if (r != null) actions.put(slot, r);
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private void frame(Menu m) {
        int size = m.inv.getSize();
        for (int i = 0; i < size; i++) {
            int row = i / 9, col = i % 9;
            if (row == 0 || row == size / 9 - 1 || col == 0 || col == 8)
                m.inv.setItem(i, named((row + col) % 2 == 0 ? Material.RED_STAINED_GLASS_PANE : Material.BLACK_STAINED_GLASS_PANE, 1, " "));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        Runnable r = m.actions.get(e.getRawSlot());
        if (r != null) r.run();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    // ================================================================ commands and placeholders

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        String l = cmd.getName().toLowerCase(Locale.ROOT);
        if (l.equals("kpevent")) {
            String sub0 = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
            if (sub0.equals("vote") && s instanceof Player vp) {
                vote(vp, a);
                return true;
            }
            if (Set.of("top", "week", "recent", "me").contains(sub0) && hcf.eventsMax != null) {
                hcf.eventsMax.kpCommand(s, sub0);
                return true;
            }
            if (s instanceof Player p && !EvadeHCF.staff(p)) {
                if (p.getWorld() == world) openEvents(p);
                return true;
            }
            if (a.length == 0) {
                s.sendMessage(EvadeHCF.c("&7Usage: /kpevent start <kots|koth|hardpoint|rush|treasure|goldrush|headhunter|drop|streak|bounty|jugg|golden> | stop | pads [remove] &8• &7" + eventLine()));
                return true;
            }
            if (a[0].equalsIgnoreCase("outposts")) {
                if (world == null) return true;
                String r;
                if (a.length > 1 && a[1].equalsIgnoreCase("remove")) r = removeFarOutposts();
                else {
                    StringBuilder sb = new StringBuilder("Far outposts:");
                    for (Outpost o : outposts) {
                        if (!FAR.contains(o.id)) continue;
                        data.set("outposts-off." + o.id, null);
                        if (!data.contains("outposts." + o.id)) buildOutpost(o);
                        sb.append(" ").append(o.id).append(built(o) ? " " + o.at().getBlockX() + "," + o.at().getBlockZ() : " (no room)");
                    }
                    save();
                    r = sb.toString();
                }
                hcf.getLogger().info(r);
                s.sendMessage(EvadeHCF.c("&7" + r));
                return true;
            }
            if (a[0].equalsIgnoreCase("pads")) {
                if (world == null) return true;
                String r = a.length > 1 && a[1].equalsIgnoreCase("remove") ? removePads() : buildPads();
                hcf.getLogger().info(r);
                s.sendMessage(EvadeHCF.c("&7" + r));
                return true;
            }
            if (a[0].equalsIgnoreCase("stop")) {
                stop();
                s.sendMessage(EvadeHCF.c("&7Event stopped."));
            } else if (a[0].equalsIgnoreCase("start") && a.length > 1) {
                s.sendMessage(EvadeHCF.c(start(a[1].toLowerCase(Locale.ROOT)) ? "&aStarted." : "&cUnknown event, or one is already running."));
            }
            return true;
        }
        if (l.equals("kpkeys")) {
            if (s instanceof Player p && !p.isOp()) {
                openKeys(p);
                return true;
            }
            if (a.length < 4 || !a[0].equalsIgnoreCase("give")) {
                s.sendMessage(EvadeHCF.c("&7Usage: /kpkeys give <player> <common|rare|epic|legendary> <amount>"));
                return true;
            }
            Key key = Key.of(a[2]);
            @SuppressWarnings("deprecation") OfflinePlayer op = Bukkit.getOfflinePlayer(a[1]);
            if (key == null) {
                EvadeHCF.bad(s, "Unknown key.");
                return true;
            }
            int n;
            try {
                n = Integer.parseInt(a[3]);
            } catch (NumberFormatException ex) {
                n = 0;
            }
            if (n < 1 || n > 1000) {
                EvadeHCF.bad(s, "Amount must be a whole number from 1 to 1000.");
                return true;
            }
            giveKey(op.getUniqueId(), key, n);
            save();
            s.sendMessage(EvadeHCF.c("&aGave " + a[3] + " " + key.title + " key(s) to " + a[1] + "."));
            return true;
        }
        if (!(s instanceof Player p)) return true;
        if (p.getWorld() != world) {
            EvadeHCF.bad(p, "That only works in KitPvP (&f/kitpvp&c).");
            return true;
        }
        switch (l) {
            case "keys" -> openKeys(p);
            case "quests" -> openQuests(p);
            case "kpshop" -> {
                if (!kp.safe(p.getLocation()) && !EvadeHCF.staff(p)) EvadeHCF.bad(p, "The shop is on the spawn island.");
                else openShop(p);
            }
            default -> openStats(p);
        }
        return true;
    }

    String placeholder(Player p, String id) {
        UUID u = p.getUniqueId();
        return switch (id) {
            case "kp_level" -> String.valueOf(level(u));
            case "kp_coins" -> String.valueOf(coins(u));
            case "kp_keys" -> String.valueOf(allKeys(u));
            case "kp_event" -> eventLine();
            default -> null;
        };
    }
}
