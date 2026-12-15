package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;

/**
 * The four HCF classes, chosen by wearing a full set of armour on the HCF map:
 * Archer (leather), Bard (gold), Rogue (chain) and Miner (iron).
 */
final class Classes implements Listener {
    enum Kit {ARCHER, BARD, ROGUE, MINER, MAGE}

    private final EvadeHCF hcf;
    private final Map<UUID, Kit> kit = new HashMap<>();
    private final Map<UUID, Double> energy = new HashMap<>();
    private final Map<UUID, Long> archerTag = new HashMap<>(), backstab = new HashMap<>(), bardCd = new HashMap<>();
    private int tick;
    private final Map<UUID, Map.Entry<Kit, Long>> warm = new HashMap<>();
    private final Map<String, Long> fxCd = new HashMap<>();

    Classes(EvadeHCF hcf) {
        this.hcf = hcf;
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L, 20L);
    }

    private static Kit detect(Player p) {
        return detect(p.getInventory().getArmorContents());
    }

    /** Armour is boots, leggings, chestplate, helmet. */
    static Kit detect(ItemStack[] a) {
        // Mage: gold helmet and boots, chainmail chestplate and leggings
        if (a[0] != null && a[1] != null && a[2] != null && a[3] != null
                && a[0].getType() == Material.GOLDEN_BOOTS && a[1].getType() == Material.CHAINMAIL_LEGGINGS
                && a[2].getType() == Material.CHAINMAIL_CHESTPLATE && a[3].getType() == Material.GOLDEN_HELMET) return Kit.MAGE;
        String set = null;
        for (ItemStack it : a) {
            if (it == null) return null;
            String n = it.getType().name();
            if (n.indexOf('_') < 0) return null; // elytra, a block on the head with /hat...
            String m = n.substring(0, n.indexOf('_'));
            if (set == null) set = m;
            else if (!set.equals(m)) return null;
        }
        return switch (set == null ? "" : set) {
            case "LEATHER" -> Kit.ARCHER;
            case "GOLDEN" -> Kit.BARD;
            case "CHAINMAIL" -> Kit.ROGUE;
            case "IRON" -> Kit.MINER;
            default -> null;
        };
    }

    String hud(Player p) {
        Kit k = kit.get(p.getUniqueId());
        if (k == null) return null;
        if (k == Kit.MAGE) return "&5&lMage &f" + (int) (double) energy.getOrDefault(p.getUniqueId(), 0d) + " energy";
        if (k == Kit.BARD) {
            // X22: how many teammates your holds and bursts reach right now
            String reach = heldEffect(p.getInventory().getItemInMainHand().getType()) != null ? " &8| &e" + teammates(p, 20).size() + " &7in range" : "";
            return "&6&lBard &f" + (int) (double) energy.getOrDefault(p.getUniqueId(), 0d) + " energy" + reach;
        }
        return "&6&l" + k.name().charAt(0) + k.name().substring(1).toLowerCase(Locale.ROOT);
    }

    private static void give(Player p, PotionEffectType t, int amp) {
        PotionEffect cur = p.getPotionEffect(t);
        if (cur != null && (cur.getAmplifier() > amp || cur.getDuration() > 200 && cur.getDuration() != PotionEffect.INFINITE_DURATION)) return;
        p.addPotionEffect(new PotionEffect(t, 60, amp, true, false, true));
    }

    private void tick() {
        tick++;
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID u = p.getUniqueId();
            // X21: in KitPvP only the HCF duel kit is a class fight; iron and gold KitPvP kits (Tank, ...) get no class effects
            Kit k = hcf.inMap(p.getLocation()) || KitPvp.arena(p.getWorld()) && hcf.kitpvp != null && hcf.kitpvp.duels != null && hcf.kitpvp.duels.classFight(p) ? detect(p) : null;
            Kit old = kit.get(u);
            if (k != null && k != old) {
                int lim = limit(k), have = 0;
                Team t = hcf.team(p);
                if (t != null)
                    for (UUID m : t.members.keySet()) if (!m.equals(u) && kit.get(m) == k && Bukkit.getPlayer(m) != null) have++;
                if (lim >= 0 && have >= lim) {
                    if (tick % 10 == 0) EvadeHCF.bad(p, "Your team already has " + have + " " + k.name().toLowerCase(Locale.ROOT) + (have == 1 ? "" : "s")
                            + " (limit " + lim + "). Your armour gives no class.");
                    k = null;
                }
            }
            // O49: a new class takes class-balance.warmup-seconds (10) to switch on after the armour goes on
            if (k == null || k == old) warm.remove(u);
            else {
                long need = hcf.getConfig().getInt("class-balance.warmup-seconds", 10) * 1000L;
                Map.Entry<Kit, Long> w = warm.get(u);
                if (need > 0 && (w == null || w.getKey() != k)) {
                    warm.put(u, Map.entry(k, System.currentTimeMillis() + need));
                    EvadeHCF.msg(p, "&6" + k.name().charAt(0) + k.name().substring(1).toLowerCase(Locale.ROOT) + " &7class warming up: &f" + need / 1000 + "s&7.");
                    k = null;
                } else if (need > 0 && System.currentTimeMillis() < w.getValue()) k = null;
                else warm.remove(u);
            }
            if (k != old) {
                if (k == null) kit.remove(u);
                else {
                    kit.put(u, k);
                    energy.put(u, 0d);
                    EvadeHCF.msg(p, "Class: &6" + k.name().charAt(0) + k.name().substring(1).toLowerCase(Locale.ROOT) + "&7.");
                    p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_NETHERITE, 0.6f, 1.2f);
                }
            }
            if (k == null) continue;
            switch (k) {
                case ARCHER -> {
                    give(p, PotionEffectType.SPEED, 2);
                    give(p, PotionEffectType.RESISTANCE, 1);
                }
                case ROGUE -> {
                    give(p, PotionEffectType.SPEED, 2);
                    give(p, PotionEffectType.JUMP_BOOST, 1);
                    give(p, PotionEffectType.RESISTANCE, hcf.getConfig().getInt("class-balance.rogue-resistance-level", 2) - 1);
                }
                case MINER -> {
                    give(p, PotionEffectType.HASTE, 1);
                    give(p, PotionEffectType.FIRE_RESISTANCE, 0);
                    give(p, PotionEffectType.NIGHT_VISION, 0);
                    if (p.getLocation().getY() < 20 && System.currentTimeMillis() > noInvis.getOrDefault(u, 0L)) give(p, PotionEffectType.INVISIBILITY, 0);
                    // O56: rewards for diamonds mined this map (250 Speed I, 500 Haste III, 1000 Resistance I, 1500 Regen I, 2000 Saturation)
                    int dia = hcf.plus == null ? 0 : hcf.plus.mapDiamonds(u);
                    if (dia >= 250) give(p, PotionEffectType.SPEED, 0);
                    if (dia >= 500) give(p, PotionEffectType.HASTE, 2);
                    if (dia >= 1000) give(p, PotionEffectType.RESISTANCE, 0);
                    if (dia >= 1500) give(p, PotionEffectType.REGENERATION, 0);
                    if (dia >= 2000) give(p, PotionEffectType.SATURATION, 0);
                }
                case MAGE -> {
                    give(p, PotionEffectType.SPEED, 1);
                    give(p, PotionEffectType.REGENERATION, 0);
                    give(p, PotionEffectType.RESISTANCE, 1);
                    energy.merge(u, 1d, (x, y) -> Math.min(100, x + y));
                }
                case BARD -> {
                    give(p, PotionEffectType.SPEED, 1);
                    give(p, PotionEffectType.REGENERATION, 0);
                    give(p, PotionEffectType.RESISTANCE, 1);
                    energy.merge(u, 1d, (x, y) -> Math.min(100, x + y));
                    // X22: while holding an effect item, the Bard alone sees a faint ring at the 20-block share radius
                    if (hcf.getConfig().getBoolean("class-balance.bard-range-ring", true) && heldEffect(p.getInventory().getItemInMainHand().getType()) != null) bardRing(p);
                    // holding an item shares a weak effect with nearby teammates every few seconds
                    // no holds in spawn, during SOTW or with a PvP timer (same rules as the bursts), and never onto a teammate who is in one
                    if (tick % 3 == 0 && !hcf.sotw() && !hcf.inSafezone(p.getLocation()) && !hcf.hasPvpTimer(p)) {
                        PotionEffectType held = heldEffect(p.getInventory().getItemInMainHand().getType());
                        if (held == PotionEffectType.STRENGTH && !hcf.getConfig().getBoolean("class-balance.bard-strength-hold", false)) held = null; // O50 (John: only remove the hold)
                        if (held != null) {
                            if (hcf.getConfig().getBoolean("class-balance.bard-hold-self", false)) give(p, held, held == PotionEffectType.SPEED ? 1 : 0);
                            for (Player m : teammates(p, 20))
                                if (!hcf.inSafezone(m.getLocation()) && !hcf.hasPvpTimer(m)) give(m, held, held == PotionEffectType.SPEED ? 1 : 0);
                        }
                    }
                }
            }
        }
    }

    /** X22: 40 dust points round the Bard at 20 blocks, drawn at ground level for the Bard only (other players see nothing). */
    private void bardRing(Player p) {
        org.bukkit.Location c = p.getLocation();
        Particle.DustOptions gold = new Particle.DustOptions(org.bukkit.Color.fromRGB(255, 200, 40), 1.4f);
        for (int i = 0; i < 40; i++) {
            double a = Math.PI * 2 * i / 40 + (tick % 2) * Math.PI / 40;
            double x = c.getX() + Math.cos(a) * 20, z = c.getZ() + Math.sin(a) * 20;
            org.bukkit.block.Block top = p.getWorld().getHighestBlockAt((int) Math.floor(x), (int) Math.floor(z));
            // under a roof or in a cave, stay at the Bard's height instead of jumping to the surface
            double y = Math.abs(top.getY() + 1 - c.getY()) <= 6 ? top.getY() + 1.15 : c.getY() + 0.2;
            p.spawnParticle(Particle.DUST, x, y, z, 1, 0, 0, 0, 0, gold);
        }
    }

    private static PotionEffectType heldEffect(Material m) {
        return switch (m) {
            case SUGAR -> PotionEffectType.SPEED;
            case IRON_INGOT -> PotionEffectType.RESISTANCE;
            case BLAZE_POWDER -> PotionEffectType.STRENGTH;
            case GHAST_TEAR -> PotionEffectType.REGENERATION;
            case FEATHER -> PotionEffectType.JUMP_BOOST;
            case MAGMA_CREAM -> PotionEffectType.FIRE_RESISTANCE;
            default -> null;
        };
    }

    private List<Player> teammates(Player p, double r) {
        List<Player> out = new ArrayList<>();
        Team t = hcf.team(p);
        if (t == null) return out;
        for (Player o : p.getWorld().getPlayers())
            if (o != p && hcf.team(o) == t && o.getLocation().distanceSquared(p.getLocation()) <= r * r) out.add(o);
        return out;
    }

    /** How many of a class one team can run at once (config class-limits.<class>, -1 for no limit). */
    int limit(Kit k) {
        return hcf.getConfig().getInt("class-limits." + k.name().toLowerCase(Locale.ROOT), switch (k) {
            case ROGUE -> 2;
            case BARD, ARCHER, MAGE -> 1;
            default -> -1;
        });
    }

    private final Map<UUID, Long> noInvis = new HashMap<>();

    /** A Miner who hits or gets hit loses invisibility for 10 seconds. */
    private void reveal(Player p) {
        if (kit.get(p.getUniqueId()) != Kit.MINER) return;
        noInvis.put(p.getUniqueId(), System.currentTimeMillis() + 10_000);
        PotionEffect fx = p.getPotionEffect(PotionEffectType.INVISIBILITY);
        if (fx != null && fx.isAmbient()) p.removePotionEffect(PotionEffectType.INVISIBILITY);
    }

    Kit kitOf(Player p) {
        return kit.get(p.getUniqueId());
    }

    private final Map<UUID, Long> boostCd = new HashMap<>();

    /** Archer and Rogue: right-click sugar for Speed IV or a feather for Jump Boost V, 8 seconds, 30 second cooldown. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onBoost(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        Kit k = kit.get(p.getUniqueId());
        if ((k != Kit.ARCHER && k != Kit.ROGUE) || e.getItem() == null) return;
        Material m = e.getItem().getType();
        PotionEffectType t = m == Material.SUGAR ? PotionEffectType.SPEED : m == Material.FEATHER ? PotionEffectType.JUMP_BOOST : null;
        if (t == null) return;
        e.setCancelled(true);
        if (hcf.sotw() || hcf.inSafezone(p.getLocation()) || hcf.hasPvpTimer(p)) {
            EvadeHCF.bad(p, "No boosts in spawn, during SOTW or with a PvP timer.");
            return;
        }
        // O54: each boost (speed, jump) has its own cooldown; Archers 60 s, Rogues 30 s (config class-balance.*-boost-cooldown)
        String ck = p.getUniqueId() + ":" + t.getKey().getKey();
        long cd = fxCd.getOrDefault(ck, 0L);
        if (System.currentTimeMillis() < cd) {
            EvadeHCF.bad(p, "Boost cooldown: " + ((cd - System.currentTimeMillis()) / 1000 + 1) + "s");
            return;
        }
        long len = (k == Kit.ARCHER ? hcf.getConfig().getInt("class-balance.archer-boost-cooldown", 60) : hcf.getConfig().getInt("class-balance.rogue-boost-cooldown", 30)) * 1000L;
        fxCd.put(ck, System.currentTimeMillis() + len);
        hcf.lunarCooldown(p, "Boost", len, m.name());
        p.addPotionEffect(new PotionEffect(t, 160, t == PotionEffectType.SPEED ? 3 : 4, true, true, true));
        e.getItem().setAmount(e.getItem().getAmount() - 1);
        p.playSound(p.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.7f, 1.4f);
        EvadeHCF.msg(p, (t == PotionEffectType.SPEED ? "&bSpeed IV" : "&aJump Boost V") + " &7for 8s.");
    }

    /** Mage items: right click to spend energy on a debuff for enemies within 15 blocks. */    private static Object[] mageSpell(Material m) {
        return switch (m) {
            case COAL -> new Object[]{PotionEffectType.WEAKNESS, 1, 100, 30};
            case SPIDER_EYE -> new Object[]{PotionEffectType.WITHER, 1, 100, 40};
            case SLIME_BALL -> new Object[]{PotionEffectType.SLOWNESS, 1, 100, 35};
            case ROTTEN_FLESH -> new Object[]{PotionEffectType.HUNGER, 2, 160, 25};
            case GOLD_NUGGET -> new Object[]{PotionEffectType.POISON, 0, 100, 35};
            case INK_SAC -> new Object[]{PotionEffectType.NAUSEA, 0, 100, 40}; // O57: Nausea instead of Blindness
            default -> null;
        };
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onMageUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (kit.get(p.getUniqueId()) != Kit.MAGE || e.getItem() == null) return;
        Object[] sp = mageSpell(e.getItem().getType());
        if (sp == null) return;
        e.setCancelled(true);
        if (hcf.sotw() || hcf.inSafezone(p.getLocation()) || hcf.hasPvpTimer(p)) {
            EvadeHCF.bad(p, "You can't cast here or with a PvP timer.");
            return;
        }
        int cost = (int) sp[3];
        double en = energy.getOrDefault(p.getUniqueId(), 0d);
        long cd = bardCd.getOrDefault(p.getUniqueId(), 0L);
        if (System.currentTimeMillis() < cd) {
            EvadeHCF.bad(p, "Mage cooldown: " + ((cd - System.currentTimeMillis()) / 1000 + 1) + "s");
            return;
        }
        if (en < cost) {
            EvadeHCF.bad(p, "Needs " + cost + " energy (you have " + (int) en + ").");
            return;
        }
        PotionEffectType t = (PotionEffectType) sp[0];
        int hit = 0;
        Team mine = hcf.team(p);
        for (Player o : p.getWorld().getPlayers()) {
            if (o == p || o.getLocation().distanceSquared(p.getLocation()) > 15 * 15 || mine != null && hcf.team(o) == mine) continue;
            if (hcf.inSafezone(o.getLocation()) || hcf.hasPvpTimer(o) || o.getGameMode() != GameMode.SURVIVAL) continue;
            o.addPotionEffect(new PotionEffect(t, (int) sp[2], (int) sp[1], false, true, true));
            hcf.tag(o);
            EvadeHCF.bad(o, p.getName() + " (Mage) hit you with " + t.getKey().getKey().replace('_', ' ') + ".");
            hit++;
        }
        if (hit == 0) {
            EvadeHCF.bad(p, "No enemies within 15 blocks.");
            return;
        }
        energy.put(p.getUniqueId(), en - cost);
        bardCd.put(p.getUniqueId(), System.currentTimeMillis() + 10_000);
        hcf.lunarCooldown(p, "Mage spell", 10_000, e.getItem().getType().name());
        hcf.tag(p);
        e.getItem().setAmount(e.getItem().getAmount() - 1);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_EVOKER_CAST_SPELL, 0.8f, 1f);
        p.getWorld().spawnParticle(Particle.WITCH, p.getLocation().add(0, 1, 0), 40, 2, 1, 2, 0);
        EvadeHCF.msg(p, "Cast &5" + t.getKey().getKey().replace('_', ' ') + " &7on " + hit + " enem" + (hit == 1 ? "y" : "ies") + ".");
    }

    /** Bard: right click a held item to spend energy on a strong burst for the team. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onBardUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (kit.get(p.getUniqueId()) != Kit.BARD || e.getItem() == null) return;
        PotionEffectType t = heldEffect(e.getItem().getType());
        if (t == null) return;
        int cost = t == PotionEffectType.STRENGTH ? 45 : t == PotionEffectType.REGENERATION ? 40 : 30;
        double en = energy.getOrDefault(p.getUniqueId(), 0d);
        // O52: each Bard effect has its own cooldown (class-balance.bard-effect-cooldown, 15 s)
        String ck = p.getUniqueId() + ":bard:" + t.getKey().getKey();
        long cd = fxCd.getOrDefault(ck, 0L);
        e.setCancelled(true);
        if (hcf.sotw() || hcf.inSafezone(p.getLocation()) || hcf.hasPvpTimer(p)) {
            EvadeHCF.bad(p, "No Bard bursts in spawn, during SOTW or with a PvP timer.");
            return;
        }
        if (System.currentTimeMillis() < cd) {
            EvadeHCF.bad(p, "Bard effect cooldown: " + ((cd - System.currentTimeMillis()) / 1000 + 1) + "s");
            return;
        }
        if (en < cost) {
            EvadeHCF.bad(p, "Needs " + cost + " energy (you have " + (int) en + ").");
            return;
        }
        energy.put(p.getUniqueId(), en - cost);
        long bcd = hcf.getConfig().getInt("class-balance.bard-effect-cooldown", 15) * 1000L;
        fxCd.put(ck, System.currentTimeMillis() + bcd);
        hcf.lunarCooldown(p, "Bard " + t.getKey().getKey().replace('_', ' '), bcd, e.getItem().getType().name());
        // Strength II potions are banned on the map and 1.8 Strength is +130% a level, so the burst stops at Strength I
        int amp = t == PotionEffectType.STRENGTH ? 0 : t == PotionEffectType.REGENERATION || t == PotionEffectType.RESISTANCE ? 1 : 2;
        List<Player> who = teammates(p, 20);
        who.add(p);
        for (Player m : who) m.addPotionEffect(new PotionEffect(t, t == PotionEffectType.STRENGTH ? 100 : 160, amp, true, true, true));
        e.getItem().setAmount(e.getItem().getAmount() - 1);
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.6f, 1.5f);
        EvadeHCF.msg(p, "Gave &6" + t.getKey().getKey().replace('_', ' ') + " " + (amp + 1) + " &7to " + who.size() + " player(s).");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        reveal(victim);
        Player hitter = EvadeHCF.attacker(e.getDamager());
        if (hitter != null) reveal(hitter);
        // archer tag: a full-draw arrow marks the target, marked players take 25% more damage
        Long tagged = archerTag.get(victim.getUniqueId());
        if (tagged != null && tagged > System.currentTimeMillis()) e.setDamage(e.getDamage() * 1.25);
        if (e.getDamager() instanceof Arrow ar && ar.getShooter() instanceof Player a && kit.get(a.getUniqueId()) == Kit.ARCHER
                && ar.isCritical() && a != victim && (hcf.team(a) == null || hcf.team(a) != hcf.team(victim))
                && kit.get(victim.getUniqueId()) != Kit.ARCHER) { // O54: Archers can't tag Archers
            archerTag.put(victim.getUniqueId(), System.currentTimeMillis() + 10_000);
            EvadeHCF.msg(a, "Archer tagged &c" + victim.getName() + " &7for 10s.");
            EvadeHCF.bad(victim, "You were archer tagged by " + a.getName() + "! +25% damage for 10s.");
            victim.setGlowing(true);
            Bukkit.getScheduler().runTaskLater(hcf, () -> {
                if (archerTag.getOrDefault(victim.getUniqueId(), 0L) <= System.currentTimeMillis() + 50) victim.setGlowing(false);
            }, 201L);
        }
        // rogue backstab: a golden sword hit from behind for big damage, then the sword breaks
        if (e.getDamager() instanceof Player a && kit.get(a.getUniqueId()) == Kit.ROGUE
                && a.getInventory().getItemInMainHand().getType() == Material.GOLDEN_SWORD) {
            long cd = backstab.getOrDefault(a.getUniqueId(), 0L);
            double facing = a.getLocation().getDirection().setY(0).normalize().dot(victim.getLocation().getDirection().setY(0).normalize());
            if (System.currentTimeMillis() >= cd && facing > 0.6) {
                backstab.put(a.getUniqueId(), System.currentTimeMillis() + 10_000);
                if (victim.getHealth() <= 6) {
                    // a backstab can finish someone off, and the kill goes to the Rogue
                    victim.setHealth(0.5);
                    e.setDamage(1000);
                } else {
                    e.setDamage(0);
                    victim.setHealth(victim.getHealth() - 6);
                }
                a.getInventory().setItemInMainHand(null);
                int slow = hcf.getConfig().getInt("class-balance.backstab-slowness-seconds", 2);
                if (slow > 0) victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slow * 20, 1, false, true, true)); // O55
                a.playSound(a.getLocation(), Sound.ENTITY_ITEM_BREAK, 1f, 1f);
                victim.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, victim.getLocation().add(0, 1, 0), 8, 0.3, 0.4, 0.3, 0);
                EvadeHCF.msg(a, "Backstab!");
                EvadeHCF.bad(victim, "You were backstabbed by " + a.getName() + "!");
            }
        }
    }

    /** O56: count diamonds mined on the HCF map for Miner rewards. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDiamond(org.bukkit.event.block.BlockBreakEvent e) {
        Material m = e.getBlock().getType();
        if ((m != Material.DIAMOND_ORE && m != Material.DEEPSLATE_DIAMOND_ORE) || hcf.plus == null || !hcf.inMap(e.getBlock().getLocation())) return;
        int n = hcf.plus.addDiamond(e.getPlayer().getUniqueId());
        if (n == 250 || n == 500 || n == 1000 || n == 1500 || n == 2000)
            EvadeHCF.msg(e.getPlayer(), "&b" + n + " diamonds &7mined this map. New Miner reward: &f"
                    + (n == 250 ? "Speed I" : n == 500 ? "Haste III" : n == 1000 ? "Resistance I" : n == 1500 ? "Regeneration I" : "Saturation") + " &7while in Miner armour.");
    }

    /** An archer tag's glow saved on a player who logged out mid-tag would otherwise stay forever. */
    @org.bukkit.event.EventHandler
    public void onJoinGlow(org.bukkit.event.player.PlayerJoinEvent e) {
        if (archerTag.getOrDefault(e.getPlayer().getUniqueId(), 0L) <= System.currentTimeMillis()) e.getPlayer().setGlowing(false);
    }
}
