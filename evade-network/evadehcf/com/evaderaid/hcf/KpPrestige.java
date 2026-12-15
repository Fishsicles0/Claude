package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * K56: KitPvP prestige, without a reset. Level 100 is the first prestige star; every further full 1-to-100 climb
 * of XP adds a star, up to five. Nothing is taken away: coins, keys, cosmetics, level and stats all stay. Each star
 * is a coloured chat badge and a stronger kill effect. Cosmetic only.
 */
final class KpPrestige implements Listener {
    static final int MAX = 5;
    /** XP from level 1 to level 100 (the level curve in KpExtras). */
    static final long CLIMB;

    static {
        long t = 0;
        for (int l = 1; l < 100; l++) t += KpExtras.need(l);
        CLIMB = t;
    }

    private static final String[] COLOR = {"", "&e", "&6", "&c", "&d", "&b"};
    private final EvadeHCF hcf;
    private final KitPvp kp;
    private final KpExtras ex;
    /** read on the chat thread */
    private final Map<UUID, Integer> stars = new ConcurrentHashMap<>();

    KpPrestige(EvadeHCF hcf, KitPvp kp, KpExtras ex) {
        this.hcf = hcf;
        this.kp = kp;
        this.ex = ex;
        for (Player p : Bukkit.getOnlinePlayers()) refresh(p);
    }

    static int starsFor(long xp) {
        if (xp < CLIMB) return 0;
        return (int) Math.min(MAX, (xp - CLIMB) / CLIMB + 1);
    }

    int stars(UUID u) {
        return starsFor(ex.xp(u));
    }

    static String badge(int n) {
        return n <= 0 ? "" : COLOR[Math.min(MAX, n)] + "★".repeat(n);
    }

    void refresh(Player p) {
        int n = stars(p.getUniqueId());
        if (n > 0) stars.put(p.getUniqueId(), n);
        else stars.remove(p.getUniqueId());
    }

    /** Called by KpExtras.addXp with the XP before and after. */
    void xpChanged(Player p, long before, long after) {
        int a = starsFor(before), b = starsFor(after);
        refresh(p);
        if (b <= a) return;
        int coins = 500 * b;
        ex.addCoins(p, coins);
        p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c(COLOR[b] + "&lPRESTIGE " + roman(b)), EvadeHCF.c(badge(b) + " &7+" + coins + " coins")));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        Bukkit.broadcast(EvadeHCF.c("&c&lKITPVP &8» &f" + p.getName() + " &7reached " + COLOR[b] + "&lPrestige " + roman(b) + " " + badge(b) + "&7!"));
    }

    /** A kill effect that grows with the killer's stars (cosmetic particles at the victim). */
    void killEffect(Player killer, Location at) {
        Integer n = stars.get(killer.getUniqueId());
        if (n == null || n <= 0 || at.getWorld() == null) return;
        Location c = at.clone().add(0, 1, 0);
        switch (n) {
            case 1 -> at.getWorld().spawnParticle(Particle.FLAME, c, 25, 0.3, 0.5, 0.3, 0.04);
            case 2 -> at.getWorld().spawnParticle(Particle.HEART, c, 10, 0.4, 0.5, 0.4, 0);
            case 3 -> at.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, c, 35, 0.3, 0.6, 0.3, 0.05);
            case 4 -> at.getWorld().spawnParticle(Particle.DRAGON_BREATH, c, 40, 0.35, 0.6, 0.35, 0.03, 1f);
            default -> {
                at.getWorld().spawnParticle(Particle.END_ROD, c, 40, 0.3, 0.7, 0.3, 0.08);
                at.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, c, 30, 0.3, 0.6, 0.3, 0.3);
            }
        }
    }

    String progress(UUID u) {
        long xp = ex.xp(u);
        int n = starsFor(xp);
        if (n >= MAX) return "&b&lPrestige V " + badge(MAX) + " &7(the top).";
        long next = CLIMB * (n + 1);
        return (n == 0 ? "&7No prestige yet. " : COLOR[n] + "&lPrestige " + roman(n) + " " + badge(n) + "&7. ") + "&7Next star: &f" + String.format("%,d", next - xp) + " &7more XP.";
    }

    static String roman(int n) {
        return switch (n) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            default -> "V";
        };
    }

    @EventHandler
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent e) {
        refresh(e.getPlayer());
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        stars.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onChat(io.papermc.paper.event.player.AsyncChatEvent e) {
        Integer n = stars.get(e.getPlayer().getUniqueId());
        if (n == null || n <= 0) return;
        var tc = EvadeHCF.c(badge(n) + " ");
        var old = e.renderer();
        e.renderer((src, name, msg, viewer) -> tc.append(old.render(src, name, msg, viewer)));
    }
}
