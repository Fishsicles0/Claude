package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.data.Ageable;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 1.60.4 (John, Dec 16): "nether is always about grinding mobs and farming". The Nether KOTH's prize is a farming boost
 * for the capping team: koth.zones.nether.farm-boost {minutes, drops, xp, wart}. While it lasts, spawner mobs a member
 * kills drop more (drops) and give more XP (xp), and grown nether wart a member breaks drops more (wart).
 * Modest by default (John: "don't make it too overpowered"): +25% each, for 60 minutes. Survives restarts (farmboost.yml).
 */
final class FarmBoost implements Listener {
    record Boost(long until, double drops, double xp, double wart) {
    }

    private final EvadeHCF hcf;
    private final File file;
    final Map<String, Boost> boosts = new HashMap<>(); // team id, or "p:" + uuid

    FarmBoost(EvadeHCF hcf) {
        this.hcf = hcf;
        this.file = new File(hcf.getDataFolder(), "farmboost.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String k : y.getKeys(false))
            boosts.put(k, new Boost(y.getLong(k + ".until"), y.getDouble(k + ".drops"), y.getDouble(k + ".xp"), y.getDouble(k + ".wart")));
        Bukkit.getScheduler().runTaskTimer(hcf, this::expire, 200L, 200L);
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<String, Boost> e : boosts.entrySet()) {
            y.set(e.getKey() + ".until", e.getValue().until());
            y.set(e.getKey() + ".drops", e.getValue().drops());
            y.set(e.getKey() + ".xp", e.getValue().xp());
            y.set(e.getKey() + ".wart", e.getValue().wart());
        }
        try {
            y.save(file);
        } catch (Exception ignored) {
        }
    }

    void give(Player winner, int minutes, double drops, double xp, double wart, String source) {
        Team t = hcf.team(winner);
        String key = t != null ? t.id : "p:" + winner.getUniqueId();
        boosts.put(key, new Boost(System.currentTimeMillis() + minutes * 60_000L, drops, xp, wart)); // a new win restarts the clock
        save();
        String what = "&a+" + pct(drops) + " spawner mob drops, +" + pct(xp) + " XP and +" + pct(wart) + " nether wart for &f" + minutes + " minutes";
        if (t != null) hcf.teamMsg(t, source + " win! Farm Boost for the whole team: " + what + "&a.");
        else EvadeHCF.msg(winner, "&a" + source + " win! Farm Boost: " + what + "&a.");
    }

    static String pct(double d) {
        return Math.round(d * 100) + "%";
    }

    Boost of(Player p) {
        long now = System.currentTimeMillis();
        Team t = hcf.team(p);
        Boost b = t == null ? null : boosts.get(t.id);
        if (b == null) b = boosts.get("p:" + p.getUniqueId());
        if (b != null && b.until() > now) return b;
        // 1.60.7: the team holding the Nether Outpost has the boost for as long as it holds it
        HoldOutpost o = hcf.netherOutpost;
        if (t != null && o != null && o.on() && t == o.ownerTeam()) {
            org.bukkit.configuration.file.FileConfiguration c = hcf.getConfig();
            return new Boost(Long.MAX_VALUE, c.getDouble("nether-outpost.farm-boost.drops", 0.25), c.getDouble("nether-outpost.farm-boost.xp", 0.25),
                    c.getDouble("nether-outpost.farm-boost.wart", 0.25));
        }
        return null;
    }

    private void expire() {
        long now = System.currentTimeMillis();
        boolean ch = false;
        for (Iterator<Map.Entry<String, Boost>> it = boosts.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Boost> e = it.next();
            if (e.getValue().until() > now) continue;
            it.remove();
            ch = true;
            Team t = e.getKey().startsWith("p:") ? null : hcf.teams.get(e.getKey());
            if (t != null) hcf.teamMsg(t, "&7Your &aFarm Boost &7has run out.");
        }
        if (ch) save();
    }

    /** n items with a +rate boost: the whole part always, the fraction by chance (so +25% of 1 is a 1-in-4 extra). */
    static int extra(int n, double rate) {
        double v = n * rate;
        int k = (int) Math.floor(v);
        if (ThreadLocalRandom.current().nextDouble() < v - k) k++;
        return k;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMob(EntityDeathEvent e) {
        Player k = e.getEntity().getKiller();
        if (k == null || e.getEntity() instanceof Player || !hcf.inMap(k.getLocation())) return;
        if (e.getEntity().getEntitySpawnReason() != CreatureSpawnEvent.SpawnReason.SPAWNER) return;
        Boost b = of(k);
        if (b == null) return;
        List<ItemStack> add = new ArrayList<>();
        for (ItemStack it : e.getDrops()) {
            if (it == null || it.getType().isAir()) continue;
            int x = extra(it.getAmount(), b.drops());
            if (x > 0) {
                ItemStack c = it.clone();
                c.setAmount(x);
                add.add(c);
            }
        }
        e.getDrops().addAll(add);
        e.setDroppedExp(e.getDroppedExp() + extra(e.getDroppedExp(), b.xp()));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onWart(BlockDropItemEvent e) {
        if (e.getBlockState().getType() != Material.NETHER_WART || !(e.getBlockState().getBlockData() instanceof Ageable a) || a.getAge() < a.getMaximumAge()) return;
        Boost b = of(e.getPlayer());
        if (b == null) return;
        for (Item it : e.getItems()) {
            ItemStack s = it.getItemStack();
            if (s.getType() != Material.NETHER_WART) continue;
            s.setAmount(Math.min(s.getMaxStackSize(), s.getAmount() + extra(s.getAmount(), b.wart())));
            it.setItemStack(s);
        }
    }

    String hud(Player p) {
        Boost b = of(p);
        if (b == null) return null;
        return b.until() == Long.MAX_VALUE ? "&a&lFarm Boost &f(Nether Outpost)" : "&a&lFarm Boost &f" + EvadeHCF.time((b.until() - System.currentTimeMillis()) / 1000);
    }
}
