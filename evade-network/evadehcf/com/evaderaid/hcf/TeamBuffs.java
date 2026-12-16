package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Registry;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.util.*;

/**
 * 1.60.0: timed effects for a whole team, e.g. the End KOTH's Speed III for 20 minutes (John, Dec 16).
 * "Perm" while it lasts: it is put back every 2 seconds, so milk, death or logging out don't end it early.
 * Only on the HCF map (overworld, Nether, End), never in KitPvP or the hub. Survives restarts (teambuffs.yml).
 * A player with no team gets it for themself.
 */
final class TeamBuffs {
    record Buff(PotionEffectType type, int level, long until, String source) {
    }

    private final EvadeHCF hcf;
    private final File file;
    /** key = team id, or "p:" + player uuid for someone with no team */
    final Map<String, List<Buff>> buffs = new LinkedHashMap<>();

    TeamBuffs(EvadeHCF hcf) {
        this.hcf = hcf;
        this.file = new File(hcf.getDataFolder(), "teambuffs.yml");
        load();
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 40L, 40L);
    }

    static PotionEffectType effect(String name) {
        if (name == null) return null;
        PotionEffectType t = Registry.EFFECT.get(NamespacedKey.minecraft(name.toLowerCase(Locale.ROOT).replace(' ', '_')));
        return t != null ? t : PotionEffectType.getByName(name.toUpperCase(Locale.ROOT));
    }

    static String roman(int n) {
        return switch (n) {
            case 1 -> "I"; case 2 -> "II"; case 3 -> "III"; case 4 -> "IV"; case 5 -> "V";
            default -> String.valueOf(n);
        };
    }

    static String nice(PotionEffectType t) {
        String k = t.getKey().getKey().replace('_', ' ');
        return Character.toUpperCase(k.charAt(0)) + k.substring(1);
    }

    /** Give the winner's whole team (or the winner alone) the effect for some minutes. Level 3 = Speed III. */
    void give(Player winner, PotionEffectType type, int level, int minutes, String source) {
        Team t = hcf.team(winner);
        String key = t != null ? t.id : "p:" + winner.getUniqueId();
        List<Buff> l = buffs.computeIfAbsent(key, k -> new ArrayList<>());
        l.removeIf(b -> b.type().equals(type)); // a second win restarts the clock, it doesn't stack
        l.add(new Buff(type, level, System.currentTimeMillis() + minutes * 60_000L, source));
        save();
        String what = "&b" + nice(type) + " " + roman(level) + " &afor &f" + minutes + " minutes";
        if (t != null) hcf.teamMsg(t, source + " win! Your whole team has " + what + "&a. It comes back after milk, death or logging out until the time is up.");
        else EvadeHCF.msg(winner, "&a" + source + " win! You have " + what + "&a.");
        tick();
    }

    private List<Buff> of(Player p) {
        List<Buff> out = new ArrayList<>();
        Team t = hcf.team(p);
        if (t != null) out.addAll(buffs.getOrDefault(t.id, List.of()));
        out.addAll(buffs.getOrDefault("p:" + p.getUniqueId(), List.of()));
        return out;
    }

    void tick() {
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (Iterator<Map.Entry<String, List<Buff>>> it = buffs.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, List<Buff>> e = it.next();
            for (Iterator<Buff> bi = e.getValue().iterator(); bi.hasNext(); ) {
                Buff b = bi.next();
                if (b.until() > now) continue;
                bi.remove();
                changed = true;
                String msg = "&7Your " + b.source() + " &b" + nice(b.type()) + " " + roman(b.level()) + " &7has worn off.";
                Team t = e.getKey().startsWith("p:") ? null : hcf.teams.get(e.getKey());
                if (t != null) hcf.teamMsg(t, msg);
                else if (e.getKey().startsWith("p:")) {
                    Player p = Bukkit.getPlayer(UUID.fromString(e.getKey().substring(2)));
                    if (p != null) EvadeHCF.msg(p, msg);
                }
            }
            if (e.getValue().isEmpty() || !e.getKey().startsWith("p:") && !hcf.teams.containsKey(e.getKey())) {
                it.remove();
                changed = true;
            }
        }
        if (changed) save();
        if (buffs.isEmpty()) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.isDead() || !hcf.inMap(p.getLocation())) continue;
            for (Buff b : of(p)) {
                int ticks = (int) Math.min(Integer.MAX_VALUE, (b.until() - now) / 50L);
                if (ticks <= 0) continue;
                PotionEffect cur = p.getPotionEffect(b.type());
                // never lower a stronger effect (a class or a potion), only top up ours
                if (cur != null && (cur.getAmplifier() > b.level() - 1 || cur.getAmplifier() == b.level() - 1 && cur.getDuration() >= ticks - 60)) continue;
                p.addPotionEffect(new PotionEffect(b.type(), ticks, b.level() - 1, true, false, true));
            }
        }
    }

    /** Sidebar line, e.g. "Speed III 19:42". */
    String hud(Player p) {
        long now = System.currentTimeMillis();
        for (Buff b : of(p))
            if (b.until() > now) return "&b&l" + nice(b.type()) + " " + roman(b.level()) + " &f" + EvadeHCF.time((b.until() - now) / 1000);
        return null;
    }

    private void load() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String k : y.getKeys(false))
            for (Map<?, ?> m : y.getMapList(k)) {
                PotionEffectType t = effect(String.valueOf(m.get("effect")));
                if (t == null) continue;
                buffs.computeIfAbsent(k, x -> new ArrayList<>()).add(new Buff(t, ((Number) m.get("level")).intValue(),
                        ((Number) m.get("until")).longValue(), String.valueOf(m.get("source"))));
            }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<String, List<Buff>> e : buffs.entrySet()) {
            List<Map<String, Object>> l = new ArrayList<>();
            for (Buff b : e.getValue())
                l.add(Map.of("effect", b.type().getKey().getKey(), "level", b.level(), "until", b.until(), "source", b.source()));
            y.set(e.getKey(), l);
        }
        try {
            y.save(file);
        } catch (Exception ignored) {
        }
    }
}
