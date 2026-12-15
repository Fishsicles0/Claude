package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Husk;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;

/**
 * O43: an unranked practice bot. /bot [easy|normal|hard] puts you in a free arena against an armoured fighter,
 * with the Diamond kit. No Elo, no rewards, nothing lost: a warm-up when nobody else is queuing.
 */
final class BotDuels implements Listener {
    record Fight(UUID player, UUID bot, KpDuels.Arena arena, String level, long started) {}

    private final EvadeHCF hcf;
    private final KpDuels duels;
    private final Map<UUID, Fight> byPlayer = new HashMap<>();
    private final Map<UUID, Fight> byBot = new HashMap<>();
    static final List<String> LEVELS = List.of("easy", "normal", "hard");

    BotDuels(EvadeHCF hcf, KpDuels duels) {
        this.hcf = hcf;
        this.duels = duels;
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L, 20L);
    }

    boolean fighting(Player p) {
        return byPlayer.containsKey(p.getUniqueId());
    }

    void command(Player p, String[] a) {
        String lvl = a.length > 0 ? a[0].toLowerCase(Locale.ROOT) : "normal";
        if (!LEVELS.contains(lvl)) {
            EvadeHCF.bad(p, "Use &f/bot easy&c, &f/bot normal &cor &f/bot hard&c.");
            return;
        }
        if (!duels.ready(p, true)) return;
        KpDuels.DKit kit = KpDuels.KITS.get("diamond");
        if (kit == null) kit = KpDuels.KITS.get("classic");
        KpDuels.Arena ar = duels.freeArena(kit.id());
        if (ar == null) {
            EvadeHCF.bad(p, "All the arenas are busy. Try again in a moment.");
            return;
        }
        duels.busy.add(ar.id());
        duels.clean(ar);
        duels.prep(p, kit, true);
        p.teleport(ar.spawnA(duels.world));
        Location bl = ar.spawnB(duels.world);
        Husk h = duels.world.spawn(bl, Husk.class, z -> {
            z.setAdult();
            z.setPersistent(true);
            z.setRemoveWhenFarAway(false);
            z.setCanPickupItems(false);
            z.customName(EvadeHCF.c("&c&lPractice Bot &8(" + lvl + ")"));
            z.setCustomNameVisible(true);
            z.addScoreboardTag("evade_bot");
            EntityEquipment eq = z.getEquipment();
            boolean easy = lvl.equals("easy"), hard = lvl.equals("hard");
            Material[] armor = easy ? new Material[]{Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS}
                    : new Material[]{Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS};
            ItemStack[] set = new ItemStack[4];
            for (int i = 0; i < 4; i++) {
                set[i] = new ItemStack(armor[i]);
                if (hard) set[i].addEnchantment(Enchantment.PROTECTION, 1);
            }
            eq.setHelmet(set[0]);
            eq.setChestplate(set[1]);
            eq.setLeggings(set[2]);
            eq.setBoots(set[3]);
            ItemStack sword = new ItemStack(easy ? Material.STONE_SWORD : hard ? Material.DIAMOND_SWORD : Material.IRON_SWORD);
            if (hard) sword.addEnchantment(Enchantment.SHARPNESS, 1);
            eq.setItemInMainHand(sword);
            for (var s : org.bukkit.inventory.EquipmentSlot.values()) eq.setDropChance(s, 0f);
            var hp = z.getAttribute(Attribute.MAX_HEALTH);
            if (hp != null) hp.setBaseValue(hard ? 30 : 20);
            z.setHealth(hard ? 30 : 20);
            var sp = z.getAttribute(Attribute.MOVEMENT_SPEED);
            if (sp != null) sp.setBaseValue(easy ? 0.22 : hard ? 0.3 : 0.26);
            var fr = z.getAttribute(Attribute.FOLLOW_RANGE);
            if (fr != null) fr.setBaseValue(48);
            if (hard) z.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 20 * 600, 0, false, false));
            z.setTarget(p);
        });
        Fight f = new Fight(p.getUniqueId(), h.getUniqueId(), ar, lvl, System.currentTimeMillis());
        byPlayer.put(p.getUniqueId(), f);
        byBot.put(h.getUniqueId(), f);
        EvadeHCF.msg(p, "&c&lBOT DUEL &8» &7" + kit.name() + " &7vs a &f" + lvl + " &7bot on &f" + ar.pretty() + "&7. Unranked, nothing lost. &f/leave &7to quit.");
        p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&c&lFIGHT!"), EvadeHCF.c("&7Practice bot: " + lvl)));
    }

    private void tick() {
        for (Fight f : new ArrayList<>(byPlayer.values())) {
            Player p = Bukkit.getPlayer(f.player());
            Entity b = Bukkit.getEntity(f.bot());
            if (p == null || !duels.kp.in(p)) {
                end(f, null, "left");
                continue;
            }
            if (b == null || b.isDead()) {
                end(f, true, "the bot went down");
                continue;
            }
            if (System.currentTimeMillis() - f.started() > 180_000) {
                end(f, null, "time ran out");
                continue;
            }
            if (b instanceof Husk h && h.getTarget() != p) h.setTarget(p);
            if (b.getLocation().getY() < f.arena().cy() + f.arena().lose()) {
                end(f, true, "the bot fell");
                continue;
            }
            p.sendActionBar(EvadeHCF.c("&c&lBOT &8» &7bot &c" + (b instanceof Husk h ? Math.round(h.getHealth()) : 0) + "❤ &8• &7you &a" + Math.round(p.getHealth()) + "❤ &8• &7"
                    + EvadeHCF.time(180 - (System.currentTimeMillis() - f.started()) / 1000)));
        }
    }

    /** won: true = player won, false = bot won, null = no result. */
    private void end(Fight f, Boolean won, String why) {
        if (byPlayer.remove(f.player()) == null) return;
        byBot.remove(f.bot());
        Entity b = Bukkit.getEntity(f.bot());
        if (b != null) b.remove();
        Player p = Bukkit.getPlayer(f.player());
        if (p != null) {
            p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c(won == null ? "&e&lNO RESULT" : won ? "&a&lVICTORY" : "&c&lDEFEAT"), EvadeHCF.c("&7" + why)));
            EvadeHCF.msg(p, "&c&lBOT DUEL &8» " + (won == null ? "&eNo result" : won ? "&aYou beat the " + f.level() + " bot" : "&cThe " + f.level() + " bot won") + " &8(" + why + ")&7."
                    + (won != null && won && !f.level().equals("hard") ? " Try &f/bot " + LEVELS.get(LEVELS.indexOf(f.level()) + 1) + "&7." : ""));
            p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 60, 10, false, false));
        }
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (p != null && p.isOnline() && duels.kp.in(p)) duels.home(p);
            duels.clean(f.arena());
            duels.busy.remove(f.arena().id());
        }, 40L);
    }

    boolean leave(Player p) {
        Fight f = byPlayer.get(p.getUniqueId());
        if (f == null) return false;
        end(f, null, "left the duel");
        return true;
    }

    // ---------------------------------------------------------------- events

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p) {
            Fight f = byPlayer.get(p.getUniqueId());
            if (f == null) return;
            Entity src = e instanceof EntityDamageByEntityEvent be ? be.getDamager() : null;
            if (src != null && !src.getUniqueId().equals(f.bot())) {
                e.setCancelled(true); // only the bot can hurt you
                return;
            }
            e.setCancelled(false);
            if (e.getFinalDamage() >= p.getHealth()) {
                e.setCancelled(true);
                end(f, false, "you went down");
            }
            return;
        }
        Fight f = byBot.get(e.getEntity().getUniqueId());
        if (f == null) return;
        if (e instanceof EntityDamageByEntityEvent be) {
            Player a = EvadeHCF.attacker(be.getDamager());
            if (a == null || !a.getUniqueId().equals(f.player())) {
                e.setCancelled(true);
                return;
            }
        } else if (e.getCause() == EntityDamageEvent.DamageCause.FIRE_TICK || e.getCause() == EntityDamageEvent.DamageCause.SUFFOCATION) {
            e.setCancelled(true);
            return;
        }
        e.setCancelled(false);
    }

    @EventHandler
    public void onBotDeath(EntityDeathEvent e) {
        Fight f = byBot.get(e.getEntity().getUniqueId());
        if (f == null) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        end(f, true, "the bot went down");
    }

    @EventHandler(ignoreCancelled = true)
    public void onHunger(EntityPotionEffectEvent e) {
        if (e.getEntity() instanceof Player p && byPlayer.containsKey(p.getUniqueId()) && e.getCause() == EntityPotionEffectEvent.Cause.ATTACK) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetEvent e) {
        Fight f = byBot.get(e.getEntity().getUniqueId());
        if (f != null && (e.getTarget() == null || !e.getTarget().getUniqueId().equals(f.player()))) e.setCancelled(true);
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Fight f = byPlayer.get(e.getPlayer().getUniqueId());
        if (f != null && e.getTo().getY() < f.arena().cy() + f.arena().lose()) end(f, false, "you fell");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        leave(e.getPlayer());
    }

    /** Bots left over from a crash or restart. */
    void sweep() {
        for (Husk h : duels.world.getEntitiesByClass(Husk.class)) if (h.getScoreboardTags().contains("evade_bot")) h.remove();
    }
}
