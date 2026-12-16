package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.*;

/**
 * More at spawn: a class hall where each class NPC hands out its own kit, and three crates opened with keys that are
 * only ever earned in game (playtime, KOTH, Conquest, tournaments, or shards).
 */
final class SpawnExtras implements Listener {
    static final String KIT = "hcf_kit_", CRATE = "hcf_crate_";
    static final String[] TIERS = {"common", "rare", "legendary"};
    static final String[] TIER_NAME = {"&f&lCommon", "&b&lRare", "&c&lLegendary"};

    private final EvadeHCF hcf;
    final Map<UUID, int[]> keys = new HashMap<>();
    private final Map<String, Long> kitUsed = new HashMap<>(); // uuid:class -> ms
    private final Map<UUID, Integer> activeSecs = new HashMap<>();
    private final Set<UUID> spinning = new HashSet<>();
    private final long kitCooldownMs;
    /** Off since Dec 14 (John): class and Diamond kits are crate prizes, only the Miner and Builder tool kits stay free. class-kits.free: true brings them back. */
    final boolean freeKits;
    static boolean toolKit(String id) {
        return id.equals("miner") || id.equals("builder") || id.equals("fishing");
    }
    private final int keyEveryMin;

    // class id, title, armour material set, hand item
    private static final String[][] CLASSES = {
            {"archer", "&a&lArcher", "BOW"},
            {"bard", "&6&lBard", "BLAZE_POWDER"},
            {"rogue", "&7&lRogue", "GOLDEN_SWORD"},
            {"miner", "&f&lMiner", "IRON_PICKAXE"},
            {"mage", "&5&lMage", "SPIDER_EYE"},
    };

    SpawnExtras(EvadeHCF hcf) {
        this.hcf = hcf;
        kitCooldownMs = hcf.getConfig().getLong("class-kits.shared-cooldown-minutes", 240) * 60_000L;
        freeKits = hcf.getConfig().getBoolean("class-kits.free", false);
        keyEveryMin = hcf.getConfig().getInt("crates.common-key-every-active-minutes", 60);
        YamlConfiguration y = hcf.pendingKoth;
        if (y != null) {
            ConfigurationSection s = y.getConfigurationSection("keys");
            if (s != null) for (String k : s.getKeys(false)) {
                List<Integer> l = s.getIntegerList(k);
                int[] v = new int[3];
                for (int i = 0; i < 3 && i < l.size(); i++) v[i] = l.get(i);
                keys.put(UUID.fromString(k), v);
            }
            s = y.getConfigurationSection("kitused");
            if (s != null) for (String k : s.getKeys(false)) kitUsed.put(k, s.getLong(k));
        }
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L, 20L);
    }

    void save(YamlConfiguration y) {
        keys.forEach((u, v) -> {
            if (v[0] + v[1] + v[2] > 0) y.set("keys." + u, List.of(v[0], v[1], v[2]));
        });
        long now = System.currentTimeMillis();
        kitUsed.forEach((k, t) -> {
            if (now - t < kitCooldownMs) y.set("kitused." + k, t);
        });
    }

    // ================================================================ keys

    void giveKey(Player p, int tier, int n, String why) {
        keys.computeIfAbsent(p.getUniqueId(), k -> new int[3])[tier] += n;
        EvadeHCF.msg(p, "+" + n + " " + TIER_NAME[tier] + " &acrate key" + (n == 1 ? "" : "s") + " &7(" + why + ")&a. Open it at spawn.");
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 0.8f);
    }

    int keys(Player p, int tier) {
        int[] v = keys.get(p.getUniqueId());
        return v == null ? 0 : v[tier];
    }

    private void tick() {
        if (keyEveryMin <= 0) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (hcf.shop.afk(p) || !hcf.inMap(p.getLocation())) continue;
            int s = activeSecs.merge(p.getUniqueId(), 1, Integer::sum);
            if (s >= keyEveryMin * 60) {
                activeSecs.put(p.getUniqueId(), 0);
                giveKey(p, 0, 1, keyEveryMin + " active minutes");
            }
        }
    }

    void command(CommandSender s, String[] a) {
        if (a.length >= 4 && a[0].equalsIgnoreCase("give") && EvadeHCF.staff(s)) {
            Player t = Bukkit.getPlayerExact(a[1]);
            int tier = Arrays.asList(TIERS).indexOf(a[2].toLowerCase(Locale.ROOT));
            if (t == null || tier < 0) {
                EvadeHCF.bad(s, "Usage: /keys give <player> <common|rare|legendary> <amount>");
                return;
            }
            giveKey(t, tier, Integer.parseInt(a[3]), "staff");
            EvadeHCF.msg(s, "Done.");
            hcf.save();
            return;
        }
        if (!(s instanceof Player p)) return;
        EvadeHCF.msg(p, "Your crate keys: " + TIER_NAME[0] + " &f" + keys(p, 0) + "  " + TIER_NAME[1] + " &f" + keys(p, 1) + "  " + TIER_NAME[2] + " &f" + keys(p, 2));
        EvadeHCF.msg(p, "&7Earn them by playing: 1 Common every " + keyEveryMin + " active min, Rare for a KOTH or tournament win, Legendary for Conquest, or buy with shards at the Merchant.");
    }

    // ================================================================ loot

    private static ItemStack ench(Material m, int n, Object... e) {
        ItemStack it = new ItemStack(m, n);
        for (int i = 0; i < e.length; i += 2) it.addUnsafeEnchantment((Enchantment) e[i], (int) e[i + 1]);
        return it;
    }

    List<ItemStack> table(int tier) {
        List<ItemStack> l = new ArrayList<>();
        switch (tier) {
            case 0 -> {
                l.add(new ItemStack(Material.ENDER_PEARL, 16));
                l.add(new ItemStack(Material.GOLDEN_APPLE, 8));
                l.add(new ItemStack(Material.IRON_INGOT, 32));
                l.add(new ItemStack(Material.GOLD_INGOT, 32));
                l.add(new ItemStack(Material.DIAMOND, 8));
                l.add(new ItemStack(Material.EXPERIENCE_BOTTLE, 64));
                l.add(new ItemStack(Material.OBSIDIAN, 32));
                l.add(new ItemStack(Material.ARROW, 64));
                l.add(new ItemStack(Material.COOKED_BEEF, 64));
                l.add(new ItemStack(Material.SUGAR, 64));
                l.add(new ItemStack(Material.BLAZE_POWDER, 16));
                l.add(ench(Material.DIAMOND_HELMET, 1, Enchantment.PROTECTION, 1, Enchantment.UNBREAKING, 3));
                l.add(kitBox("archer"));
                l.add(kitBox("rogue"));
                l.add(kitBox("mage"));
            }
            case 1 -> {
                l.add(ench(Material.DIAMOND_HELMET, 1, Enchantment.PROTECTION, 2, Enchantment.UNBREAKING, 3));
                l.add(ench(Material.DIAMOND_BOOTS, 1, Enchantment.PROTECTION, 2, Enchantment.FEATHER_FALLING, 4, Enchantment.UNBREAKING, 3));
                l.add(ench(Material.DIAMOND_SWORD, 1, Enchantment.SHARPNESS, 2, Enchantment.UNBREAKING, 3));
                l.add(ench(Material.BOW, 1, Enchantment.POWER, 3, Enchantment.UNBREAKING, 3, Enchantment.INFINITY, 1));
                l.add(ench(Material.DIAMOND_PICKAXE, 1, Enchantment.EFFICIENCY, 5, Enchantment.UNBREAKING, 3, Enchantment.FORTUNE, 3));
                l.add(new ItemStack(Material.DIAMOND, 32));
                l.add(new ItemStack(Material.ENDER_PEARL, 16));
                l.add(new ItemStack(Material.GOLDEN_APPLE, 16));
                l.add(new ItemStack(Material.EXPERIENCE_BOTTLE, 64));
                l.add(new ItemStack(Material.DIAMOND_BLOCK, 2));
                l.add(kitBox("bard"));
                l.add(kitBox("mage"));
                l.add(kitBox("archer"));
                l.add(kitBox("rogue"));
            }
            default -> {
                l.add(ench(Material.DIAMOND_HELMET, 1, Enchantment.PROTECTION, 2, Enchantment.UNBREAKING, 3));
                l.add(ench(Material.DIAMOND_CHESTPLATE, 1, Enchantment.PROTECTION, 2, Enchantment.UNBREAKING, 3));
                l.add(ench(Material.DIAMOND_LEGGINGS, 1, Enchantment.PROTECTION, 2, Enchantment.UNBREAKING, 3));
                l.add(ench(Material.DIAMOND_BOOTS, 1, Enchantment.PROTECTION, 2, Enchantment.FEATHER_FALLING, 4, Enchantment.UNBREAKING, 3));
                l.add(ench(Material.DIAMOND_SWORD, 1, Enchantment.SHARPNESS, 2, Enchantment.UNBREAKING, 3, Enchantment.LOOTING, 3));
                l.add(new ItemStack(Material.ENCHANTED_GOLDEN_APPLE, 2));
                l.add(new ItemStack(Material.GOLDEN_APPLE, 32));
                l.add(new ItemStack(Material.DIAMOND_BLOCK, 16));
                l.add(new ItemStack(Material.ENDER_PEARL, 32));
                l.add(new ItemStack(Material.BEACON, 1));
                l.add(kitBox("diamond"));
                l.add(kitBox("bard"));
            }
        }
        return l;
    }

    /** Items won per key: Common 3, Rare 3, Legendary 4. */
    private int rolls(int tier) {
        return tier >= 2 ? 4 : 3;
    }
    // ================================================================ placing the hall and the crates

    /** Called after the main NPCs are placed (those are removed and replaced together, by tag). */
    void place() {
        Location c = hcf.hcfSpawn();
        World w = c.getWorld();
        if (w == null) return;
        Set<Long> used = hcf.districts.taken;
        // the Class Hall: the four class NPCs stand in one even row across the middle of the platform, facing spawn
        Location hc = hcf.districts.center("classes");
        int fy = hc.getBlockY(), x0 = hc.getBlockX(), z0 = hc.getBlockZ();
        int minX = x0, maxX = x0, minZ = z0, maxZ = z0;
        Deque<int[]> q = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        q.add(new int[]{x0, z0});
        seen.add(SpawnDistricts.key(x0, z0));
        while (!q.isEmpty() && seen.size() < 900) {
            int[] p = q.poll();
            minX = Math.min(minX, p[0]); maxX = Math.max(maxX, p[0]);
            minZ = Math.min(minZ, p[1]); maxZ = Math.max(maxZ, p[1]);
            for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = p[0] + o[0], nz = p[1] + o[1];
                if (Math.abs(nx - x0) > 16 || Math.abs(nz - z0) > 16 || !seen.add(SpawnDistricts.key(nx, nz))) continue;
                if (hcf.standY(w, nx, nz, fy - 1) == fy) q.add(new int[]{nx, nz});
            }
        }
        double mx = (minX + maxX + 1) / 2.0, mz = (minZ + maxZ + 1) / 2.0;
        // the row runs across the line to spawn, so all four face the way people walk in from
        double tx = c.getX() - mx, tz = c.getZ() - mz;
        boolean rowAlongX = Math.abs(tz) >= Math.abs(tx);
        int len = rowAlongX ? maxX - minX + 1 : maxZ - minZ + 1;
        double sp = Math.max(2.0, Math.min(3.0, (len - 3) / 3.0));
        double fx = rowAlongX ? 0 : Math.signum(tx), fz = rowAlongX ? Math.signum(tz) : 0;
        if (fx == 0 && fz == 0) fz = 1;
        hcf.getLogger().info("CLASSHALL platform " + minX + ".." + maxX + " x " + minZ + ".." + maxZ + " at y" + fy + ", row centre " + mx + " " + mz);
        for (int i = 0; i < CLASSES.length; i++) {
            double off = (i - (CLASSES.length - 1) / 2.0) * sp;
            Location at = new Location(w, mx + (rowAlongX ? off : 0), fy, mz + (rowAlongX ? 0 : off));
            used.add(SpawnDistricts.key(at.getBlockX(), at.getBlockZ()));
            classNpc(w, at, at.clone().add(fx * 4, 0, fz * 4), CLASSES[i]);
        }
        // the Crate Yard: a dressed floor and the three crates in a row on gold pads, facing the middle of the yard
        Location yc = hcf.districts.center("crates");
        // the crates stand on the plaza now, at ground level by the fountain; the old yard is only the fallback
        List<Location> row = crateYard(w, yc, used);
        for (int i = 0; i < 3; i++) {
            Location at = i < row.size() ? row.get(i) : hcf.districts.slot("crates", 5.0, used);
            if (at == null) {
                hcf.getLogger().warning("No room for the " + TIERS[i] + " crate.");
                continue;
            }
            crate(w, at, i);
        }
        if (hcf.spawnShops != null) hcf.spawnShops.place(w, c, used, this);
        if (hcf.spawnShow != null) hcf.spawnShow.place(w, c, used, this);
        hcf.districts.place(w, used);
        hcf.getLogger().info("Placed the class hall, crates, Black Market, Blacksmith and Key Master.");
    }

    /**
     * Lays a red and black floor over the plain cobblestone round the Crate Yard's middle, and returns three spots in a
     * row 4 blocks north of the middle, 3 apart, each on a gold pad with a lantern post between them.
     */
    private List<Location> crateYard(World w, Location c, Set<Long> used) {
        List<Location> out = new ArrayList<>();
        if (c == null || w == null) return out;
        int cx = c.getBlockX(), cz = c.getBlockZ(), fy = c.getBlockY() - 1;
        // the floor: only cobblestone at floor height is touched, so walls and steps stay as they are
        for (int dx = -7; dx <= 7; dx++)
            for (int dz = -7; dz <= 5; dz++) {
                org.bukkit.block.Block b = w.getBlockAt(cx + dx, fy, cz + dz);
                Material m = b.getType();
                if (!YARD_FLOOR.contains(m)) continue;
                if (!w.getBlockAt(cx + dx, fy + 1, cz + dz).getType().isAir() && !w.getBlockAt(cx + dx, fy + 1, cz + dz).isPassable()) continue;
                boolean edge = false;
                for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    Material n = w.getBlockAt(cx + dx + o[0], fy, cz + dz + o[1]).getType();
                    Material up = w.getBlockAt(cx + dx + o[0], fy + 1, cz + dz + o[1]).getType();
                    if (!up.isAir() || n.isAir()) edge = true;
                }
                Material f = edge ? Material.STONE_BRICKS
                        : dx == 0 ? Material.SMOOTH_STONE
                        : dz == 0 && Math.abs(dx) <= 4 ? Material.SMOOTH_STONE
                        : ((dx + dz) & 1) == 0 ? Material.POLISHED_ANDESITE : Material.STONE_BRICKS;
                b.setType(f, false);
            }
        int rz = cz - 4;
        for (int i = -1; i <= 1; i++) {
            int x = cx + i * 3;
            int y = hcf.standY(w, x, rz, fy + 1);
            if (y != fy + 1) continue;
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    org.bukkit.block.Block b = w.getBlockAt(x + dx, fy, rz + dz);
                    if (b.getType() == Material.STONE_BRICKS && edgeAt(w, x + dx, fy, rz + dz) && (dx != 0 || dz != 0)) continue; // keep the border
                    b.setType(dx == 0 && dz == 0 ? Material.CHISELED_STONE_BRICKS : Material.POLISHED_ANDESITE, false);
                    used.add(SpawnDistricts.key(x + dx, rz + dz));
                }
            Location l = new Location(w, x + 0.5, y, rz + 0.5);
            l.setYaw(0); // facing south, into the yard
            out.add(l);
        }
        // lantern posts between and either side of the crates
        if (out.size() == 3)
            for (int dx : new int[]{-5, -2, 2, 5}) {
                int x = cx + dx, z = rz - 1;
                Material post = w.getBlockAt(x, fy + 1, z).getType();
                if (post != Material.POLISHED_BLACKSTONE_BRICK_WALL && post != Material.STONE_BRICK_WALL
                        && (!post.isAir() || !w.getBlockAt(x, fy + 2, z).getType().isAir())) continue;
                w.getBlockAt(x, fy + 1, z).setType(Material.STONE_BRICK_WALL, false);
                w.getBlockAt(x, fy + 2, z).setType(Material.LANTERN, false);
                used.add(SpawnDistricts.key(x, z));
            }
        return out;
    }

    /** Plain floor the Crate Yard pattern may lay over, including its own older dark pattern. */
    private static final Set<Material> YARD_FLOOR = EnumSet.of(Material.COBBLESTONE, Material.MOSSY_COBBLESTONE, Material.STONE,
            Material.POLISHED_BLACKSTONE_BRICKS, Material.RED_NETHER_BRICKS, Material.POLISHED_BLACKSTONE, Material.BLACKSTONE,
            Material.CHISELED_POLISHED_BLACKSTONE, Material.GOLD_BLOCK);

    private static boolean edgeAt(World w, int x, int y, int z) {
        for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
            if (!w.getBlockAt(x + o[0], y + 1, z + o[1]).getType().isAir() || w.getBlockAt(x + o[0], y, z + o[1]).getType().isAir()) return true;
        return false;
    }

    Location spot(World w, Location c, double a, int rMin, int rMax, Set<Long> used) {
        int cx = c.getBlockX(), cz = c.getBlockZ(), fy = c.getBlockY();
        for (int r = rMin; r <= rMax; r++)
            for (int k = 0; k <= 8; k++)
                for (int sgn = -1; sgn <= 1; sgn += 2) {
                    double aa = a + sgn * k * 0.06;
                    int x = cx + (int) Math.round(-Math.sin(aa) * r), z = cz + (int) Math.round(Math.cos(aa) * r);
                    long key = ((long) x << 32) ^ (z & 0xffffffffL);
                    if (used.contains(key)) continue;
                    int y = hcf.standY(w, x, z, fy - 1);
                    if (y == Integer.MIN_VALUE || Math.abs(y - fy) > 4) continue;
                    // keep a block of room around each one
                    for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) used.add(((long) (x + dx) << 32) ^ ((z + dz) & 0xffffffffL));
                    return new Location(w, x + 0.5, y, z + 0.5);
                }
        return null;
    }

    private static ItemStack dyed(Material m, Color col) {
        ItemStack it = new ItemStack(m);
        if (it.getItemMeta() instanceof LeatherArmorMeta meta) {
            meta.setColor(col);
            it.setItemMeta(meta);
        }
        return it;
    }

    static Material[] armour(String id) {
        return switch (id) {
            case "archer" -> new Material[]{Material.LEATHER_HELMET, Material.LEATHER_CHESTPLATE, Material.LEATHER_LEGGINGS, Material.LEATHER_BOOTS};
            case "bard" -> new Material[]{Material.GOLDEN_HELMET, Material.GOLDEN_CHESTPLATE, Material.GOLDEN_LEGGINGS, Material.GOLDEN_BOOTS};
            case "rogue" -> new Material[]{Material.CHAINMAIL_HELMET, Material.CHAINMAIL_CHESTPLATE, Material.CHAINMAIL_LEGGINGS, Material.CHAINMAIL_BOOTS};
            case "miner" -> new Material[]{Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS};
            case "diamond" -> new Material[]{Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS};
            default -> new Material[]{Material.GOLDEN_HELMET, Material.CHAINMAIL_CHESTPLATE, Material.CHAINMAIL_LEGGINGS, Material.GOLDEN_BOOTS};
        };
    }

    private void classNpc(World w, Location at, Location c, String[] d) {
        double dx = c.getX() - at.getX(), dz = c.getZ() - at.getZ();
        at.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));
        Material[] arm = armour(d[0]);
        try {
            w.spawn(at, Mannequin.class, m -> {
                m.addScoreboardTag(Guide.TAG);
                m.addScoreboardTag(KIT + d[0]);
                m.setPersistent(true);
                m.setInvulnerable(true);
                m.setGravity(false);
                m.setImmovable(true);
                m.setSilent(true);
                m.setCollidable(false);
                m.setProfile(io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile()
                        .name("EvadeKit" + d[0].substring(0, 1).toUpperCase(Locale.ROOT) + d[0].substring(1))
                        .skinPatch(sp -> sp.body(net.kyori.adventure.key.Key.key("minecraft", "entity/player/wide/" + switch (d[0]) {
                            case "archer" -> "kai";
                            case "bard" -> "sunny";
                            case "rogue" -> "noor";
                            case "miner" -> "steve";
                            default -> "zuri";
                        }))).build());
                m.setDescription(net.kyori.adventure.text.Component.empty());
                EntityEquipment eq = m.getEquipment();
                eq.setHelmet(new ItemStack(arm[0]));
                eq.setChestplate(arm[1] == Material.LEATHER_CHESTPLATE ? dyed(arm[1], Color.fromRGB(0x8B0000)) : new ItemStack(arm[1]));
                eq.setLeggings(new ItemStack(arm[2]));
                eq.setBoots(new ItemStack(arm[3]));
                eq.setItemInMainHand(new ItemStack(Material.valueOf(d[2])));
                for (EquipmentSlot s : EquipmentSlot.values()) {
                    try {
                        eq.setDropChance(s, 0f);
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable t) {
            hcf.getLogger().warning("Couldn't spawn the " + d[0] + " class NPC: " + t);
            return;
        }
        label(w, at.clone().add(0, 2.35, 0), d[1] + " Kit\n" + (freeKits || toolKit(d[0]) ? "&7Free, one kit every " + every() : "&6Won from crates &7(KOTH and event keys)") + "\n&e&lʀɪɢʜᴛ-ᴄʟɪᴄᴋ");
    }

    private void label(World w, Location at, String text) {
        w.spawn(at, TextDisplay.class, t -> {
            t.addScoreboardTag(Guide.TAG);
            t.text(EvadeHCF.c(text));
            t.setBillboard(Display.Billboard.VERTICAL);
            t.setAlignment(TextDisplay.TextAlignment.CENTER);
            t.setShadowed(true);
            t.setBackgroundColor(Color.fromARGB(110, 10, 0, 0));
            t.setViewRange(0.4f);
            t.setPersistent(true);
            t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.9f, 0.9f, 0.9f), new AxisAngle4f()));
        });
    }

    private void crate(World w, Location at, int tier) {
        Material look = tier == 0 ? Material.CHEST : tier == 1 ? Material.ENDER_CHEST : Material.RED_SHULKER_BOX;
        // a block item's model shows its front to the north at yaw 0, so turn it round to face the way the crate faces
        Location shown = at.clone().add(0, 0.55, 0);
        shown.setYaw(at.getYaw() + 180f);
        w.spawn(shown, ItemDisplay.class, d -> {
            d.addScoreboardTag(Guide.TAG);
            d.setItemStack(new ItemStack(look));
            d.setPersistent(true);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(1.6f, 1.6f, 1.6f), new AxisAngle4f()));
        });
        w.spawn(at, Interaction.class, i -> {
            i.addScoreboardTag(Guide.TAG);
            i.addScoreboardTag(CRATE + TIERS[tier]);
            i.setInteractionWidth(1.3f);
            i.setInteractionHeight(1.3f);
            i.setResponsive(true);
            i.setPersistent(true);
        });
        label(w, at.clone().add(0, 1.9, 0), TIER_NAME[tier] + " Crate\n&7Right-click to open or preview\n&8Keys are earned, never sold");
    }

    // ================================================================ clicks

    @EventHandler(priority = EventPriority.LOW)
    public void onClick(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Entity en = e.getRightClicked();
        for (String t : en.getScoreboardTags()) {
            if (t.startsWith(KIT)) {
                e.setCancelled(true);
                kit(e.getPlayer(), t.substring(KIT.length()));
                return;
            }
            if (t.startsWith(CRATE)) {
                e.setCancelled(true);
                crateMenu(e.getPlayer(), Arrays.asList(TIERS).indexOf(t.substring(CRATE.length())));
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onHitCrate(EntityDamageByEntityEvent e) {
        if (e.getEntity() instanceof Interaction && e.getEntity().getScoreboardTags().contains(Guide.TAG)) {
            e.setCancelled(true);
            if (e.getDamager() instanceof Player p)
                for (String t : e.getEntity().getScoreboardTags())
                    if (t.startsWith(CRATE)) crateMenu(p, Arrays.asList(TIERS).indexOf(t.substring(CRATE.length())));
        }
    }

    /** /kit and /kits are the HCF kits: the class kits and the starter kit (Essentials' sample kits are gone). */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onKitCommand(org.bukkit.event.player.PlayerCommandPreprocessEvent e) {
        String[] w = e.getMessage().substring(1).trim().split("\\s+");
        String l = w[0].toLowerCase(Locale.ROOT);
        if (l.contains(":")) l = l.substring(l.indexOf(':') + 1);
        if (!l.equals("kit") && !l.equals("kits")) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (w.length < 2) {
            classMenu(p);
            return;
        }
        String k = w[1].toLowerCase(Locale.ROOT);
        if (k.equals("layout") || k.equals("layouts") || k.equals("editor")) {
            if (hcf.hcfLayouts != null) hcf.hcfLayouts.openPicker(p);
            return;
        }
        if (k.equals("diamond") || k.equals("builder") || k.equals("fishing") || k.equals("food")) {
            if (k.equals("food")) k = "fishing";
            kit(p, k);
            return;
        }
        if (k.equals("starter")) {
            hcf.guide.starterKit(p);
            return;
        }
        for (String[] d : INFO)
            if (d[0].equals(k)) {
                kit(p, k);
                return;
            }
        EvadeHCF.bad(p, (freeKits ? "Kits: &fstarter, diamond, archer, bard, rogue, miner, mage, builder, fishing&c." : "Free kits: &fstarter, miner, builder, fishing&c. Class kits come from crates.") + " Or just &f/kit&c for the menu, &f/kit layout&c to arrange them.");
    }

    // what each class is, for /class and the class hall
    static final String[][] INFO = {
            {"archer", "&a&lArcher", "BOW", "Full leather armour",
                    "&7Passive: &fSpeed III, Resistance II", "&7Full-draw arrows &ftag &7enemies: +25% damage for 10s",
                    "&7Right-click &fsugar &7for Speed IV, &ffeather &7for Jump V"},
            {"bard", "&6&lBard", "BLAZE_POWDER", "Full gold armour",
                    "&7Passive: &fSpeed II, Regen I, Resistance II", "&7Hold items to buff you and teammates within 20 blocks",
                    "&7Right-click them (energy) for a strong team burst:", "&fsugar &7speed, &firon &7resistance, &fblaze &7strength,",
                    "&fghast tear &7regen, &ffeather &7jump, &fmagma &7fire res."},
            {"rogue", "&7&lRogue", "GOLDEN_SWORD", "Full chainmail armour",
                    "&7Passive: &fSpeed III, Jump II, Resistance I", "&7Hit from behind with a &fgold sword &7to backstab (3 hearts)",
                    "&7Right-click &fsugar &7for Speed IV, &ffeather &7for Jump V"},
            {"miner", "&f&lMiner", "DIAMOND_PICKAXE", "Full iron armour",
                    "&7Passive: &fHaste II, Fire Res, Night Vision", "&7Invisible below y 20"},
            {"mage", "&5&lMage", "SPIDER_EYE", "Gold helmet + boots, chainmail chest + legs",
                    "&7Passive: &fSpeed II, Regen I, Resistance II", "&7Right-click (energy) to debuff enemies in 15 blocks:",
                    "&fcoal &7weakness, &fspider eye &7wither, &fslime &7slowness,", "&frotten flesh &7hunger, &fgold nugget &7poison, &fink &7blind"},
    };

    /** /class: what every class does, which one you are, and a button to take its kit. */
    void classMenu(Player p) {
        Guide.Menu m = new Guide.Menu("class");
        m.inv = Bukkit.createInventory(m, 27, EvadeHCF.c("&4&lᴄʟᴀꜱꜱᴇꜱ &8» &0Pick your class"));
        ItemStack black = Guide.item(Material.BLACK_STAINED_GLASS_PANE, " "), red = Guide.item(Material.RED_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 27; i++) if (i < 9 || i >= 18 || i % 9 == 0 || i % 9 == 8) m.inv.setItem(i, i % 2 == 0 ? red : black);
        Classes.Kit cur = hcf.classes.kitOf(p);
        for (int i = 0; i < INFO.length; i++) {
            String[] d = INFO[i];
            long left = kitUsed.getOrDefault(p.getUniqueId() + ":kit", 0L) + kitCooldownMs - System.currentTimeMillis();
            List<String> lore = new ArrayList<>();
            lore.add("&8" + d[3]);
            lore.add("");
            for (int j = 4; j < d.length; j++) lore.add(d[j]);
            lore.add("");
            if (cur != null && cur.name().equalsIgnoreCase(d[0])) lore.add("&a&lYou are this class now");
            if (!freeKits && !toolKit(d[0])) lore.add("&6Kit won from crates &7(KOTH and event keys)");
            else lore.add(left > 0 && !EvadeHCF.staff(p) ? "&cNext free kit in " + EvadeHCF.time(left / 1000 + 1) : "&e» Click for the free " + d[0] + " kit");
            m.inv.setItem(11 + i, Guide.item(Material.valueOf(d[2]), d[1], lore));
            m.actions.put(11 + i, (pl, c) -> {
                kit(pl, d[0]);
                pl.closeInventory();
            });
        }
        // the Diamond kit: a plain PvP kit, not a class, on its own timer
        long dl = kitUsed.getOrDefault(p.getUniqueId() + ":diamond", 0L) + kitCooldownMs - System.currentTimeMillis();
        m.inv.setItem(22, Guide.item(Material.DIAMOND_CHESTPLATE, "&b&lDiamond Kit", "&8Not a class: plain diamond PvP gear", "",
                "&7Diamond armour &fProtection I, Unbreaking I", "&7Diamond sword &fSharpness I", "",
                !freeKits ? "&6Won from Legendary crates" : dl > 0 && !EvadeHCF.staff(p) ? "&cNext Diamond kit in " + EvadeHCF.time(dl / 1000 + 1) : "&e» Click for the free Diamond kit"));
        m.actions.put(22, (pl, c) -> {
            kit(pl, "diamond");
            pl.closeInventory();
        });
        long fl = kitUsed.getOrDefault(p.getUniqueId() + ":fishing", 0L) + hcf.getConfig().getLong("class-kits.fishing-cooldown-minutes", 120) * 60_000L - System.currentTimeMillis();
        m.inv.setItem(20, Guide.item(Material.FISHING_ROD, "&3&lFishing Kit", "&8Free for everyone", "", "&7Fishing rod, 32 bread,", "&716 cooked cod and 16 steak", "",
                fl > 0 && !EvadeHCF.staff(p) ? "&cNext Fishing kit in " + EvadeHCF.time(fl / 1000 + 1) : "&e» Click for the free Fishing kit"));
        m.actions.put(20, (pl, c) -> {
            kit(pl, "fishing");
            pl.closeInventory();
        });
        m.inv.setItem(24, Guide.item(Material.CHEST, "&e&lKit Layouts", "&7Pick where each item of a kit lands,", "&7once. Used every time you take it.", "", "&e» Click to arrange"));
        m.actions.put(24, (pl, c) -> hcf.hcfLayouts.openPicker(pl));
        m.inv.setItem(4, Guide.item(Material.BOOK, "&c&lHow classes work", "&7Wear the class's full armour on the map", "&7and you become it. Switch class any time:",
                freeKits ? "&7you can take one free class kit every" : "&7class kits are won from crates with",
                freeKits ? "&7" + every() + ", here or at the Class Hall." : "&7KOTH and event keys. Miner and Builder are free."));
        p.openInventory(m.inv);
    }

    private String every() {
        long m = kitCooldownMs / 60000;
        return m >= 60 && m % 60 == 0 ? (m / 60) + (m == 60 ? " hour" : " hours") : m + " min";
    }

    /** A class kit's armour (helmet first), or null for the Builder kit, which has none. */
    static ItemStack[] kitArmour(String id) {
        if (id.equals("builder") || id.equals("fishing")) return null;
        boolean dia = id.equals("diamond");
        Material[] arm = armour(id);
        ItemStack[] armour = new ItemStack[4];
        for (int i = 0; i < 4; i++) armour[i] = ench(arm[i], 1, Enchantment.PROTECTION, 1, Enchantment.UNBREAKING, dia ? 1 : 3);
        return armour;
    }

    /** A kit's tools and supplies, without the armour. */
    static List<ItemStack> kitItems(String id) {
        List<ItemStack> items = new ArrayList<>();
        switch (id) {
            case "archer" -> {
                items.add(ench(Material.BOW, 1, Enchantment.POWER, 2, Enchantment.UNBREAKING, 3));
                items.add(ench(Material.IRON_SWORD, 1, Enchantment.SHARPNESS, 1));
                items.add(new ItemStack(Material.ARROW, 64));
                items.add(new ItemStack(Material.SUGAR, 16));
                items.add(new ItemStack(Material.FEATHER, 8));
            }
            case "bard" -> {
                items.add(ench(Material.IRON_SWORD, 1, Enchantment.SHARPNESS, 1));
                items.add(new ItemStack(Material.SUGAR, 16));
                items.add(new ItemStack(Material.IRON_INGOT, 16));
                items.add(new ItemStack(Material.BLAZE_POWDER, 8));
                items.add(new ItemStack(Material.FEATHER, 8));
                items.add(new ItemStack(Material.GHAST_TEAR, 4));
                items.add(new ItemStack(Material.MAGMA_CREAM, 8));
            }
            case "rogue" -> {
                items.add(ench(Material.IRON_SWORD, 1, Enchantment.SHARPNESS, 1));
                for (int i = 0; i < 3; i++) items.add(new ItemStack(Material.GOLDEN_SWORD));
                items.add(new ItemStack(Material.SUGAR, 16));
                items.add(new ItemStack(Material.FEATHER, 16));
            }
            case "diamond" -> {
                items.add(ench(Material.DIAMOND_SWORD, 1, Enchantment.SHARPNESS, 1));
            }
            case "builder" -> {
                items.add(ench(Material.IRON_AXE, 1, Enchantment.EFFICIENCY, 2));
                items.add(ench(Material.IRON_PICKAXE, 1, Enchantment.EFFICIENCY, 2));
                items.add(new ItemStack(Material.COBBLESTONE, 64));
                items.add(new ItemStack(Material.COBBLESTONE, 64));
                items.add(new ItemStack(Material.OAK_LOG, 32));
                items.add(new ItemStack(Material.GLASS, 32));
                items.add(new ItemStack(Material.LADDER, 32));
                items.add(new ItemStack(Material.OAK_FENCE_GATE, 8));
                items.add(new ItemStack(Material.SAND, 32));
                items.add(new ItemStack(Material.WATER_BUCKET));
            }
            case "fishing" -> { // 1.62.0 (guide ch. 10 Fishing / Food kit): a rod and food, nothing for fights
                items.add(new ItemStack(Material.FISHING_ROD));
                items.add(new ItemStack(Material.BREAD, 32));
                items.add(new ItemStack(Material.COOKED_COD, 16));
            }
            case "miner" -> {
                items.add(ench(Material.DIAMOND_PICKAXE, 1, Enchantment.EFFICIENCY, 3, Enchantment.UNBREAKING, 3));
                items.add(new ItemStack(Material.IRON_SHOVEL));
                items.add(new ItemStack(Material.WATER_BUCKET));
                items.add(new ItemStack(Material.TORCH, 64));
            }
            default -> {
                items.add(ench(Material.IRON_SWORD, 1, Enchantment.SHARPNESS, 1));
                items.add(new ItemStack(Material.COAL, 8));
                items.add(new ItemStack(Material.SPIDER_EYE, 8));
                items.add(new ItemStack(Material.SLIME_BALL, 8));
                items.add(new ItemStack(Material.ROTTEN_FLESH, 8));
                items.add(new ItemStack(Material.GOLD_NUGGET, 8));
                items.add(new ItemStack(Material.INK_SAC, 4));
            }
        }
        items.add(new ItemStack(Material.COOKED_BEEF, 16));
        return items;
    }

    /** A kit packed in a red shulker box: a crate prize. Place it and open it to take the gear. */
    static ItemStack kitBox(String id) {
        ItemStack box = new ItemStack(Material.RED_SHULKER_BOX);
        org.bukkit.inventory.meta.BlockStateMeta m = (org.bukkit.inventory.meta.BlockStateMeta) box.getItemMeta();
        org.bukkit.block.ShulkerBox sb = (org.bukkit.block.ShulkerBox) m.getBlockState();
        ItemStack[] arm = kitArmour(id);
        if (arm != null) for (ItemStack a : arm) sb.getInventory().addItem(a);
        for (ItemStack it : kitItems(id)) sb.getInventory().addItem(it);
        m.setBlockState(sb);
        String nm = Character.toUpperCase(id.charAt(0)) + id.substring(1);
        m.displayName(EvadeHCF.c("&c&l" + nm + " Kit &7(place to open)").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        box.setItemMeta(m);
        return box;
    }

    void kit(Player p, String id) {
        if (!hcf.inMap(p.getLocation())) {
            EvadeHCF.bad(p, "Go to the HCF map first.");
            return;
        }
        if (!EvadeHCF.staff(p) && (hcf.tagged(p) || (hcf.tournament != null && hcf.tournament.inArena(p.getLocation()))
                || (hcf.districts != null && hcf.districts.inArena(p.getLocation())))) {
            EvadeHCF.bad(p, "Kits can't be taken mid-fight. Get out of combat first.");
            return;
        }
        if (!freeKits && !toolKit(id) && !EvadeHCF.staff(p)) {
            EvadeHCF.bad(p, "Class kits come from crates now: win keys at KOTH and events, then open a crate at spawn. Free kits: &f/kit miner&c, &f/kit builder&c.");
            return;
        }
        boolean dia = id.equals("diamond");
        // one shared cooldown for all class kits, the Diamond kit has its own; 1.62.0: the Fishing kit has its own (guide: 1-3 hours)
        boolean fish = id.equals("fishing");
        String key = p.getUniqueId() + (dia ? ":diamond" : fish ? ":fishing" : toolKit(id) ? ":tools" : ":kit");
        long cd = fish ? hcf.getConfig().getLong("class-kits.fishing-cooldown-minutes", 120) * 60_000L : kitCooldownMs;
        long left = kitUsed.getOrDefault(key, 0L) + cd - System.currentTimeMillis();
        if (left > 0 && !EvadeHCF.staff(p)) {
            EvadeHCF.bad(p, "You can take the " + id + " kit again in " + EvadeHCF.time(left / 1000 + 1) + ".");
            return;
        }
        ItemStack[] armour = kitArmour(id);
        List<ItemStack> items = kitItems(id);
        if (armour == null) armour = new ItemStack[0];
        // wear the armour straight away if those slots are empty, otherwise it goes in the bag
        org.bukkit.inventory.PlayerInventory inv = p.getInventory();
        ItemStack[] worn = inv.getArmorContents(); // boots, legs, chest, helmet
        boolean bare = true;
        for (ItemStack w : worn) if (w != null && !w.getType().isAir()) bare = false;
        if (!bare) for (int i = armour.length - 1; i >= 0; i--) items.add(0, armour[i]);
        int free = 0;
        for (ItemStack it : inv.getStorageContents()) if (it == null || it.getType().isAir()) free++;
        if (free < items.size()) {
            EvadeHCF.bad(p, "Make room for " + items.size() + " items first.");
            return;
        }
        if (bare && armour.length == 4) inv.setArmorContents(new ItemStack[]{armour[3], armour[2], armour[1], armour[0]});
        if (hcf.hcfLayouts != null) hcf.hcfLayouts.give(p, id, items);
        else inv.addItem(items.toArray(new ItemStack[0]));
        kitUsed.put(key, System.currentTimeMillis());
        p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_NETHERITE, 0.7f, 1.1f);
        String nm = Character.toUpperCase(id.charAt(0)) + id.substring(1);
        if (dia) EvadeHCF.msg(p, "Here's your &bDiamond kit&a. Good luck out there.");
        else if (fish) EvadeHCF.msg(p, "Here's your &3Fishing kit&a: a rod and food. Next one in " + EvadeHCF.time(cd / 1000) + ".");
        else EvadeHCF.msg(p, "Here's your &f" + nm + " kit&a." + (bare ? " You're wearing it, so you're a " + nm + " now." : " Put the full set on to become the class.") + " &7/class shows what it does.");
        hcf.save();
    }
    void crateMenu(Player p, int tier) {
        if (tier < 0) return;
        List<ItemStack> loot = table(tier);
        int rows = 2 + (loot.size() + 6) / 7;
        Guide.Menu m = new Guide.Menu("crate");
        m.inv = Bukkit.createInventory(m, rows * 9, EvadeHCF.c(TIER_NAME[tier] + " Crate &8» &0" + keys(p, tier) + " key(s)"));
        ItemStack black = Guide.item(Material.BLACK_STAINED_GLASS_PANE, " "), red = Guide.item(Material.RED_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < rows * 9; i++) {
            int r = i / 9, col = i % 9;
            if (r == 0 || r == rows - 1 || col == 0 || col == 8) m.inv.setItem(i, (r + col) % 2 == 0 ? red : black);
        }
        int slot = 10;
        // X37: every item is equally likely, so the odds are the number of rolls over the table size
        double pct = loot.isEmpty() ? 0 : Math.min(100.0, 100.0 * rolls(tier) / loot.size());
        String odds = "&7Chance: &f" + (pct >= 10 ? String.valueOf(Math.round(pct)) : String.format(Locale.ROOT, "%.1f", pct)) + "% &8per key";
        for (ItemStack it : loot) {
            if (slot % 9 == 8) slot += 2;
            ItemStack show = it.clone();
            var meta = show.getItemMeta();
            if (meta != null) {
                List<net.kyori.adventure.text.Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
                lore.add(EvadeHCF.c(odds).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
                meta.lore(lore);
                show.setItemMeta(meta);
            }
            m.inv.setItem(slot++, show);
        }
        int have = keys(p, tier);
        m.inv.setItem(rows * 9 - 5, Guide.item(Material.TRIPWIRE_HOOK, have > 0 ? "&a&lOpen &7(uses 1 key)" : "&c&lNo key",
                "&7You win &f" + rolls(tier) + " &7of the items above.", "",
                "&7Earn keys by playing:",
                "&f Common &7every " + keyEveryMin + " active minutes",
                "&f Rare &7for a KOTH or tournament win",
                "&f Legendary &7for winning Conquest",
                "&7or trade shards at the &cMerchant&7."));
        m.actions.put(rows * 9 - 5, (pl, c) -> open(pl, tier));
        p.openInventory(m.inv);
    }

    private void open(Player p, int tier) {
        if (spinning.contains(p.getUniqueId())) return;
        if (keys(p, tier) <= 0) {
            EvadeHCF.bad(p, "You need a " + TIERS[tier] + " key. /keys shows how to earn one.");
            return;
        }
        int free = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) if (it == null || it.getType().isAir()) free++;
        if (free < rolls(tier)) {
            EvadeHCF.bad(p, "Make room for " + rolls(tier) + " items first.");
            return;
        }
        keys.get(p.getUniqueId())[tier]--;
        List<ItemStack> loot = table(tier);
        Random r = new Random();
        List<ItemStack> won = new ArrayList<>();
        List<ItemStack> pool = new ArrayList<>(loot);
        Collections.shuffle(pool, r);
        for (int i = 0; i < rolls(tier) && i < pool.size(); i++) won.add(pool.get(i));
        hcf.save();
        // a short spin, then the prize; the prize is decided already, so closing early still pays out
        spinning.add(p.getUniqueId());
        Guide.Menu m = new Guide.Menu("spin");
        m.inv = Bukkit.createInventory(m, 27, EvadeHCF.c(TIER_NAME[tier] + " Crate &8» &0Opening..."));
        ItemStack pane = Guide.item(Material.RED_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 27; i++) m.inv.setItem(i, pane);
        p.openInventory(m.inv);
        final int[] n = {0};
        final int[] task = {0};
        task[0] = Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            n[0]++;
            for (int s = 10; s <= 16; s++) m.inv.setItem(s, loot.get(r.nextInt(loot.size())).clone());
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.6f, 0.8f + n[0] * 0.04f);
            if (n[0] >= 16) {
                Bukkit.getScheduler().cancelTask(task[0]);
                for (int s = 10; s <= 16; s++) m.inv.setItem(s, pane);
                for (int i = 0; i < won.size(); i++) m.inv.setItem(12 + i * 2, won.get(i).clone());
                payout(p, tier, won);
            }
        }, 0L, 3L).getTaskId();
    }

    private void payout(Player p, int tier, List<ItemStack> won) {
        if (!spinning.remove(p.getUniqueId())) return;
        Player now = Bukkit.getPlayer(p.getUniqueId());
        if (now != null) p = now;
        if (!p.isOnline()) {
            // they left mid-spin: the prize waits for them instead of vanishing
            pendingPrizes.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>()).addAll(won);
            return;
        }
        for (ItemStack it : won) HcfPlus.markCrateGear(hcf, it);
        hcf.plus.give(p, won);
        p.playSound(p.getLocation(), tier == 2 ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.1f);
        List<String> names = new ArrayList<>();
        for (ItemStack it : won) names.add(it.getAmount() + "x " + it.getType().name().toLowerCase(Locale.ROOT).replace('_', ' '));
        EvadeHCF.msg(p, "You won: &f" + String.join("&7, &f", names) + "&a.");
        if (tier == 2) EvadeHCF.hcfCast(EvadeHCF.c("&c&lLegendary Crate &f" + p.getName() + " &7opened a Legendary crate!"));
    }

    final Map<UUID, List<ItemStack>> pendingPrizes = new HashMap<>();

    @EventHandler
    public void onJoinPrize(org.bukkit.event.player.PlayerJoinEvent e) {
        List<ItemStack> l = pendingPrizes.remove(e.getPlayer().getUniqueId());
        if (l == null) return;
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            hcf.plus.give(p, l);
            EvadeHCF.msg(p, "Here's the crate prize you left before it finished spinning.");
        }, 40L);
    }

    @EventHandler
    public void onCloseSpin(InventoryCloseEvent e) {
        // closing the spin early is fine: the prize is paid by the timer either way
    }
}
