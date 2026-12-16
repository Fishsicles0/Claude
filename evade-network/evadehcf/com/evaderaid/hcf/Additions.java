package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.LingeringPotionSplashEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.inventory.BrewEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

import java.util.*;

/**
 * Things other HCF servers all have that we were missing: /f rally, potion limits, staff chat, diamond alerts for
 * staff and /coords.
 */
final class Additions implements Listener {
    private final EvadeHCF hcf;

    Additions(EvadeHCF hcf) {
        this.hcf = hcf;
        Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            for (UUID u : new ArrayList<>(walls.keySet())) {
                Player p = Bukkit.getPlayer(u);
                if (p == null) walls.remove(u);
                else updateWalls(p);
            }
        }, 20L, 20L);
    }

    // ================================================================ combat walls

    private final Map<UUID, Set<Location>> walls = new HashMap<>();
    private static final org.bukkit.block.data.BlockData WALL = Material.RED_STAINED_GLASS.createBlockData();

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMoveWall(org.bukkit.event.player.PlayerMoveEvent e) {
        if (e.getTo().getBlockX() == e.getFrom().getBlockX() && e.getTo().getBlockZ() == e.getFrom().getBlockZ()
                && e.getTo().getBlockY() == e.getFrom().getBlockY()) return;
        updateWalls(e.getPlayer());
    }

    @EventHandler
    public void onQuitWall(org.bukkit.event.player.PlayerQuitEvent e) {
        walls.remove(e.getPlayer().getUniqueId());
    }

    /** Red glass only the player sees: the spawn edge while combat tagged, enemy claim edges while on a PvP timer. */
    void updateWalls(Player p) {
        Set<Location> want = new HashSet<>();
        Location at = p.getLocation();
        boolean tag = hcf.tagged(p), timer = hcf.hasPvpTimer(p);
        if ((tag || timer) && hcf.inMap(at) && !hcf.inSafezone(at)) {
            World w = at.getWorld();
            int px = at.getBlockX(), py = at.getBlockY(), pz = at.getBlockZ(), R = 7, sr = hcf.spawnRadius;
            Team mine = hcf.team(p);
            Team here = hcf.claimAt(at);
            boolean inEnemy = here != null && here != mine;
            for (int x = px - R; x <= px + R; x++)
                for (int z = pz - R; z <= pz + R; z++) {
                    if ((x - px) * (x - px) + (z - pz) * (z - pz) > R * R) continue;
                    boolean edge = false;
                    // John (16 Dec): the wall follows the real safezone edge in every world (overworld spawn, Nether hall, End platform)
                    if (tag && !hcf.eotw && hcf.inSafezone(new Location(w, x, py, z))) {
                        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
                            if (!hcf.inSafezone(new Location(w, x + d[0], py, z + d[1]))) { edge = true; break; }
                    }
                    if (!edge && timer && !inEnemy) {
                        Team o = hcf.claimAt(new Location(w, x, py, z));
                        if (o != null && o != mine)
                            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
                                if (hcf.claimAt(new Location(w, x + d[0], py, z + d[1])) != o) {
                                    edge = true;
                                    break;
                                }
                    }
                    if (!edge) continue;
                    for (int y = py - 1; y <= py + 4; y++) {
                        Block b = w.getBlockAt(x, y, z);
                        if (b.getType().isAir() || b.getType() == Material.SHORT_GRASS || b.getType() == Material.TALL_GRASS) want.add(b.getLocation());
                    }
                }
        }
        Set<Location> had = walls.getOrDefault(p.getUniqueId(), Set.of());
        if (want.isEmpty() && had.isEmpty()) return;
        Map<Location, org.bukkit.block.data.BlockData> send = new HashMap<>();
        for (Location l : had) if (!want.contains(l)) send.put(l, l.getBlock().getBlockData());
        for (Location l : want) if (!had.contains(l)) send.put(l, WALL);
        if (!send.isEmpty()) p.sendMultiBlockChange(send);
        if (want.isEmpty()) walls.remove(p.getUniqueId());
        else walls.put(p.getUniqueId(), want);
    }

    // ================================================================ /f rally

    record Rally(Location at, long until, String by) {
    }

    final Map<String, Rally> rallies = new HashMap<>();
    static final long RALLY_MS = 5 * 60_000L;

    Rally rally(Team t) {
        if (t == null) return null;
        Rally r = rallies.get(t.id);
        if (r != null && r.until() < System.currentTimeMillis()) {
            rallies.remove(t.id);
            return null;
        }
        return r;
    }

    void rallyCommand(Player p, String[] a) {
        Team t = hcf.team(p);
        if (t == null) {
            EvadeHCF.bad(p, "You're not on a team.");
            return;
        }
        if (a.length > 1 && (a[1].equalsIgnoreCase("clear") || a[1].equalsIgnoreCase("off"))) {
            rallies.remove(t.id);
            teamSay(t, "&e" + p.getName() + " &7cleared the rally point.");
            return;
        }
        if (!hcf.inMap(p.getLocation())) {
            EvadeHCF.bad(p, "Go to the HCF map first.");
            return;
        }
        Location l = p.getLocation().getBlock().getLocation();
        rallies.put(t.id, new Rally(l, System.currentTimeMillis() + RALLY_MS, p.getName()));
        teamSay(t, "&6&lRALLY &e" + p.getName() + " &7set a rally at &f" + l.getBlockX() + ", " + l.getBlockY() + ", " + l.getBlockZ()
                + " &7(5 min). Lunar shows it as a waypoint.");
        for (UUID u : t.members.keySet()) {
            Player m = Bukkit.getPlayer(u);
            if (m != null) m.playSound(m.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.4f);
        }
    }

    private void teamSay(Team t, String text) {
        for (UUID u : t.members.keySet()) {
            Player m = Bukkit.getPlayer(u);
            if (m != null) m.sendMessage(EvadeHCF.c("&8[&c" + t.name + "&8] " + text));
        }
    }

    // ================================================================ potion limits

    /** Strength II and Invisibility are off, like on most HCF servers: Strength I, everything else as normal. */
    static boolean bannedPotion(ItemStack it) {
        if (it == null || !(it.getItemMeta() instanceof PotionMeta pm)) return false;
        PotionType t = pm.getBasePotionType();
        if (t == PotionType.STRONG_STRENGTH || t == PotionType.INVISIBILITY || t == PotionType.LONG_INVISIBILITY) return true;
        // 1.61.0 (guide): Turtle Master (Resistance III-IV tank) and Slow Falling (fall damage + knockback dodge) are off too
        if (t == PotionType.TURTLE_MASTER || t == PotionType.LONG_TURTLE_MASTER || t == PotionType.STRONG_TURTLE_MASTER
                || t == PotionType.SLOW_FALLING || t == PotionType.LONG_SLOW_FALLING) return true;
        for (org.bukkit.potion.PotionEffect e : pm.getCustomEffects()) {
            String k = e.getType().getKey().getKey();
            if (k.equals("invisibility") || k.equals("slow_falling") || (k.equals("strength") && e.getAmplifier() > 0)
                    || (k.equals("resistance") && e.getAmplifier() >= 2)) return true;
        }
        return false;
    }

    /** A banned brew comes out as a mundane potion (cancelling would leave the stand burning fuel forever). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBrew(BrewEvent e) {
        List<ItemStack> res = e.getResults();
        for (int i = 0; i < res.size(); i++)
            if (bannedPotion(res.get(i)) || Guide51Plus.strongDebuff(res.get(i))) {
                ItemStack m = new ItemStack(res.get(i).getType());
                if (m.getItemMeta() instanceof PotionMeta pm) {
                    pm.setBasePotionType(PotionType.MUNDANE);
                    m.setItemMeta(pm);
                }
                res.set(i, m);
            }
    }

    /** Invisibility from anything (tipped arrows, loot) is off on the map. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEffect(org.bukkit.event.entity.EntityPotionEffectEvent e) {
        if (!(e.getEntity() instanceof Player p) || e.getNewEffect() == null || !hcf.inMap(p.getLocation())) return;
        if (e.getCause() == org.bukkit.event.entity.EntityPotionEffectEvent.Cause.PLUGIN || e.getCause() == org.bukkit.event.entity.EntityPotionEffectEvent.Cause.COMMAND) return;
        String k = e.getNewEffect().getType().getKey().getKey();
        if (k.equals("invisibility") || k.equals("slow_falling")) e.setCancelled(true);
    }

    /** Ender chests would be death-proof storage, so they stay shut on the map like on other HCF servers. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEnderChest(org.bukkit.event.player.PlayerInteractEvent e) {
        if (e.getClickedBlock() == null || e.getClickedBlock().getType() != Material.ENDER_CHEST || e.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) return;
        if (!hcf.inMap(e.getClickedBlock().getLocation()) || EvadeHCF.staff(e.getPlayer())) return;
        e.setCancelled(true);
        EvadeHCF.bad(e.getPlayer(), "Ender chests are disabled on HCF.");
    }

    /** Only someone who could build there can rewrite a sign (spawn signs, enemy signs, your team's [Subclaim] signs). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSignEdit(io.papermc.paper.event.player.PlayerOpenSignEvent e) {
        if (e.getCause() == io.papermc.paper.event.player.PlayerOpenSignEvent.Cause.PLACE) return;
        Player p = e.getPlayer();
        if (!hcf.inMap(e.getSign().getLocation()) || EvadeHCF.staff(p)) return;
        if (!hcf.canBuild(p, e.getSign().getLocation()) || subclaimSign(e.getSign(), p)) {
            e.setCancelled(true);
            EvadeHCF.bad(p, "You can't edit that sign.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSignChange(org.bukkit.event.block.SignChangeEvent e) {
        Player p = e.getPlayer();
        if (!hcf.inMap(e.getBlock().getLocation()) || EvadeHCF.staff(p)) return;
        if (!hcf.canBuild(p, e.getBlock().getLocation())) e.setCancelled(true);
    }

    /** A [Subclaim] sign can be rewritten only by a captain or the leader. */
    private boolean subclaimSign(org.bukkit.block.Sign s, Player p) {
        String first = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(s.getSide(org.bukkit.block.sign.Side.FRONT).line(0));
        if (!first.equalsIgnoreCase("[subclaim]")) return false;
        Team t = hcf.team(p);
        if (t == null) return true;
        Team.Role r = t.members.get(p.getUniqueId());
        return r != Team.Role.LEADER && r != Team.Role.CAPTAIN;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrink(PlayerItemConsumeEvent e) {
        if (bannedPotion(e.getItem()) && hcf.inMap(e.getPlayer().getLocation())) {
            e.setCancelled(true);
            EvadeHCF.bad(e.getPlayer(), "Strength II, Invisibility, Turtle Master and Slow Falling potions are disabled on HCF.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSplash(PotionSplashEvent e) {
        if (bannedPotion(e.getPotion().getItem()) && hcf.inMap(e.getPotion().getLocation())) {
            e.setCancelled(true);
            if (e.getPotion().getShooter() instanceof Player p) EvadeHCF.bad(p, "Strength II, Invisibility, Turtle Master and Slow Falling potions are disabled on HCF.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLinger(LingeringPotionSplashEvent e) {
        if (bannedPotion(e.getEntity().getItem()) && hcf.inMap(e.getEntity().getLocation())) e.setCancelled(true);
    }

    // ================================================================ diamond alerts for staff

    private final Set<Long> placedOre = new HashSet<>(), alerted = new HashSet<>();

    private static long key(Block b) {
        return ((long) b.getX() & 0x3FFFFFF) << 38 | ((long) b.getZ() & 0x3FFFFFF) << 12 | (b.getY() & 0xFFF);
    }

    private static boolean diamond(Material m) {
        return m == Material.DIAMOND_ORE || m == Material.DEEPSLATE_DIAMOND_ORE;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlaceOre(BlockPlaceEvent e) {
        if (diamond(e.getBlock().getType())) placedOre.add(key(e.getBlock()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMine(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (!diamond(b.getType()) || !hcf.inMap(b.getLocation())) return;
        long k = key(b);
        if (placedOre.remove(k) || alerted.remove(k)) return;
        // the whole vein, so staff get one line per vein instead of one per block
        int n = 0;
        Deque<Block> q = new ArrayDeque<>(List.of(b));
        Set<Long> seen = new HashSet<>(Set.of(k));
        while (!q.isEmpty() && n < 32) {
            Block c = q.poll();
            n++;
            for (int dx = -1; dx <= 1; dx++)
                for (int dy = -1; dy <= 1; dy++)
                    for (int dz = -1; dz <= 1; dz++) {
                        Block o = c.getRelative(dx, dy, dz);
                        if (diamond(o.getType()) && seen.add(key(o))) {
                            alerted.add(key(o));
                            q.add(o);
                        }
                    }
        }
        if (alerted.size() > 5000) alerted.clear();
        Player p = e.getPlayer();
        int light = b.getRelative(0, 1, 0).getLightLevel();
        String line = "&8[&cOres&8] &f" + p.getName() + " &7found &b" + n + " diamond" + (n == 1 ? "" : "s") + " &7at " + b.getX() + ", " + b.getY() + ", " + b.getZ() + " &8(light " + light + ")";
        for (Player o : Bukkit.getOnlinePlayers()) if (EvadeHCF.staff(o)) o.sendMessage(EvadeHCF.c(line));
        // and the classic public [FD] line (no coordinates)
        String pub = "&8[&bFD&8] &f" + p.getName() + " &7found &b" + n + " diamond" + (n == 1 ? "" : "s") + "&7.";
        for (Player o : Bukkit.getOnlinePlayers()) if (!EvadeHCF.staff(o) && hcf.inMap(o.getLocation())) o.sendMessage(EvadeHCF.c(pub));
        hcf.getLogger().info("ORES" + p.getName() + " " + n + " diamonds at " + b.getX() + " " + b.getY() + " " + b.getZ() + " light " + light);
    }

    // ================================================================ holes the audit found

    /** The Nether and End sit outside every HCF rule (no deathban, DTR, loggers or claims), so they stay shut. */
    /** Pearls through a portal move the player too on 1.21, so any trip from the map to another world by portal or pearl is stopped. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onWorldHop(org.bukkit.event.player.PlayerTeleportEvent e) {
        if (e.getTo() == null || e.getTo().getWorld() == e.getFrom().getWorld() || !hcf.inMap(e.getFrom())) return;
        var c = e.getCause();
        if (c != org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.ENDER_PEARL && c != org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.NETHER_PORTAL
                && c != org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.END_PORTAL && c != org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.END_GATEWAY) return;
        if (hcf.getConfig().getBoolean("allow-dimensions", true)) return;
        e.setCancelled(true);
        EvadeHCF.bad(e.getPlayer(), "The Nether and the End are closed on this map.");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityPortal(org.bukkit.event.entity.EntityPortalEvent e) {
        if (!hcf.inMap(e.getFrom()) || hcf.getConfig().getBoolean("allow-dimensions", true)) return;
        if (e.getTo() != null && e.getTo().getWorld() == e.getFrom().getWorld()) return;
        e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortal(org.bukkit.event.player.PlayerPortalEvent e) {
        if (!hcf.inMap(e.getFrom()) || hcf.getConfig().getBoolean("allow-dimensions", true)) return;
        e.setCancelled(true);
        EvadeHCF.bad(e.getPlayer(), "The Nether and the End are closed on this map.");
    }

    /** Riding a horse, pig or boat doesn't fire the walking checks, so do them here. */
    @EventHandler(ignoreCancelled = true)
    public void onRide(org.bukkit.event.vehicle.VehicleMoveEvent e) {
        Location to = e.getTo(), from = e.getFrom();
        if (to.getBlockX() == from.getBlockX() && to.getBlockZ() == from.getBlockZ()) return;
        for (org.bukkit.entity.Entity en : e.getVehicle().getPassengers()) {
            if (!(en instanceof Player p) || !hcf.inMap(to) || EvadeHCF.staff(p)) continue;
            String why = null;
            if (hcf.tagged(p) && hcf.inSafezone(to) && !hcf.inSafezone(from)) why = "You can't ride into spawn while combat tagged.";
            Team owner = hcf.claimAt(to);
            if (why == null && owner != null && hcf.hasPvpTimer(p) && owner != hcf.team(p) && hcf.claimAt(from) != owner)
                why = "You can't ride into other teams' claims with a PvP timer.";
            if (why == null) continue;
            e.getVehicle().eject();
            p.teleport(from.clone().add(0, 0.2, 0).setDirection(p.getLocation().getDirection()));
            EvadeHCF.bad(p, why);
        }
    }

    /** Lingering potion clouds follow the same rules as splash potions. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCloud(org.bukkit.event.entity.AreaEffectCloudApplyEvent e) {
        if (!(e.getEntity().getSource() instanceof Player a) || !hcf.inMap(e.getEntity().getLocation())) return;
        boolean harmful = false;
        for (org.bukkit.potion.PotionEffect pe : e.getEntity().getCustomEffects()) harmful |= bad(pe.getType());
        if (e.getEntity().getBasePotionType() != null)
            for (org.bukkit.potion.PotionEffect pe : e.getEntity().getBasePotionType().getPotionEffects()) harmful |= bad(pe.getType());
        if (!harmful) return;
        e.getAffectedEntities().removeIf(le -> le instanceof Player v && v != a && (hcf.sotw() || hcf.inSafezone(v.getLocation())
                || hcf.hasPvpTimer(a) || hcf.hasPvpTimer(v) || (hcf.team(a) != null && hcf.team(a) == hcf.team(v))));
    }

    private static boolean bad(org.bukkit.potion.PotionEffectType t) {
        String k = t.getKey().getKey();
        return k.equals("poison") || k.equals("slowness") || k.equals("weakness") || k.equals("instant_damage") || k.equals("wither") || k.equals("blindness");
    }

    /** Enchant caps everywhere, not just at the table and anvil: chest loot, fishing and villager trades. */
    @EventHandler(ignoreCancelled = true)
    public void onLoot(org.bukkit.event.world.LootGenerateEvent e) {
        if (e.getLootContext().getLocation() == null || !hcf.inMap(e.getLootContext().getLocation())) return;
        for (ItemStack it : e.getLoot()) hcf.clampEnchants(it);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFish(org.bukkit.event.player.PlayerFishEvent e) {
        if (e.getCaught() instanceof org.bukkit.entity.Item i && hcf.inMap(i.getLocation())) {
            ItemStack it = i.getItemStack();
            if (hcf.clampEnchants(it)) i.setItemStack(it);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onNewTrade(org.bukkit.event.entity.VillagerAcquireTradeEvent e) {
        if (!hcf.inMap(e.getEntity().getLocation())) return;
        org.bukkit.inventory.MerchantRecipe n = clampTrade(e.getRecipe());
        if (n != null) e.setRecipe(n);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onOpenTrades(org.bukkit.event.player.PlayerInteractEntityEvent e) {
        if (!(e.getRightClicked() instanceof org.bukkit.entity.AbstractVillager v) || !hcf.inMap(v.getLocation())) return;
        for (int i = 0; i < v.getRecipeCount(); i++) {
            org.bukkit.inventory.MerchantRecipe n = clampTrade(v.getRecipe(i));
            if (n != null) v.setRecipe(i, n);
        }
    }

    private org.bukkit.inventory.MerchantRecipe clampTrade(org.bukkit.inventory.MerchantRecipe r) {
        ItemStack res = r.getResult().clone();
        if (!hcf.clampEnchants(res)) return null;
        org.bukkit.inventory.MerchantRecipe n = new org.bukkit.inventory.MerchantRecipe(res, r.getUses(), r.getMaxUses(), r.hasExperienceReward(),
                r.getVillagerExperience(), r.getPriceMultiplier(), r.getDemand(), r.getSpecialPrice());
        n.setIngredients(r.getIngredients());
        return n;
    }

    // ================================================================ /sc and /coords

    @EventHandler(priority = EventPriority.LOW)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        String[] w = e.getMessage().substring(1).trim().split("\\s+", 2);
        String l = w[0].toLowerCase(Locale.ROOT);
        if (l.contains(":")) l = l.substring(l.indexOf(':') + 1);
        Player p = e.getPlayer();
        switch (l) {
            case "sc", "staffchat" -> {
                if (!EvadeHCF.staff(p)) return;
                e.setCancelled(true);
                if (w.length < 2) { // guide EvadeStaff: /staffchat on its own is a toggle
                    if (hcf.guideUpgrades != null) hcf.guideUpgrades.toggleStaffChat(p);
                    else EvadeHCF.bad(p, "/sc <message> talks to online staff only.");
                    return;
                }
                String line = "&8[&4Staff&8] &c" + p.getName() + "&7: &f" + w[1];
                for (Player o : Bukkit.getOnlinePlayers()) if (EvadeHCF.staff(o)) o.sendMessage(EvadeHCF.c(line));
                hcf.getLogger().info("STAFFCHAT " + p.getName() + ": " + w[1]);
            }
            case "coords" -> {
                e.setCancelled(true);
                coords(p);
            }
            default -> {
            }
        }
    }

    void coords(Player p) {
        World w = hcf.world();
        p.sendMessage(EvadeHCF.c("&4&m        &r &c&lᴇᴠᴇɴᴛ ʟᴏᴄᴀᴛɪᴏɴꜱ &4&m        "));
        if (w == null) return;
        Location s = hcf.hcfSpawn();
        if (s != null) line(p, "&aSpawn", s.getBlockX(), s.getBlockZ());
        for (Koth.Zone z : hcf.koth.zoneList())
            if (z.world().equals(w.getName())) line(p, "&9KOTH " + z.name(), (z.x1() + z.x2()) / 2, (z.z1() + z.z2()) / 2);
        Koth.Zone c = hcf.community.citadel;
        if (c != null) line(p, "&4Citadel", (c.x1() + c.x2()) / 2, (c.z1() + c.z2()) / 2);
        if (!hcf.conquest.points().isEmpty()) line(p, "&6Conquest", hcf.getConfig().getInt("conquest.x", 0), hcf.getConfig().getInt("conquest.z", 232));
        Koth.Zone st = hcf.eventsPlus.summit;
        if (st != null) line(p, "&bStairway", (st.x1() + st.x2()) / 2, (st.z1() + st.z2()) / 2);
        List<Integer> core = hcf.getConfig().getIntegerList("dtc.site");
        if (core.size() == 3) line(p, "&5Core Sanctum", core.get(0), core.get(2));
        Team t = hcf.team(p);
        Rally r = rally(t);
        if (r != null) line(p, "&6Rally &7(" + r.by() + ")", r.at().getBlockX(), r.at().getBlockZ());
        p.sendMessage(EvadeHCF.c(" &8Border " + hcf.borderRadius + ", warzone " + hcf.warzoneRadius + ". Roads run N, E, S and W from spawn."));
    }

    private static void line(Player p, String name, int x, int z) {
        p.sendMessage(EvadeHCF.c(" " + name + " &8» &f" + x + ", " + z));
    }
}
