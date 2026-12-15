package com.evaderaid.hcf;

import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.*;

/**
 * /lff: a player without a team says they're looking for one. Team leaders and captains online get a line with
 * an [INVITE] button (at most once every 5 minutes per player). /lff list shows everyone looking right now.
 * Joining a team or logging off takes you off the list.
 */
final class LookingForFaction implements Listener {
    private static final long COOLDOWN = 5 * 60_000L;
    private final EvadeHCF hcf;
    private final Map<UUID, String> looking = new LinkedHashMap<>(); // player -> their note
    private final Map<UUID, Long> lastShout = new HashMap<>();

    LookingForFaction(EvadeHCF hcf) {
        this.hcf = hcf;
        Bukkit.getScheduler().runTaskTimer(hcf, () -> looking.keySet().removeIf(u -> {
            Player p = Bukkit.getPlayer(u);
            return p == null || hcf.team(p) != null;
        }), 200L, 200L);
    }

    void command(CommandSender s, String[] a) {
        if (a.length > 0 && a[0].equalsIgnoreCase("list")) {
            if (looking.isEmpty()) {
                EvadeHCF.msg(s, "Nobody is looking for a team right now.");
                return;
            }
            EvadeHCF.msg(s, "&e&lLOOKING FOR A TEAM &8(" + looking.size() + ")");
            for (var en : looking.entrySet()) {
                Player p = Bukkit.getPlayer(en.getKey());
                if (p == null) continue;
                var line = EvadeHCF.c(" &f" + p.getName() + (en.getValue().isEmpty() ? "" : " &8- &7" + en.getValue()) + " ");
                if (s instanceof Player me && hcf.team(me) != null && hcf.team(me).isOfficer(me.getUniqueId()))
                    line = line.append(invite(p));
                s.sendMessage(line);
            }
            return;
        }
        if (!(s instanceof Player p)) {
            EvadeHCF.bad(s, "Players only. Staff can use &f/lff list&c.");
            return;
        }
        if (hcf.team(p) != null) {
            EvadeHCF.bad(p, "You're already in a team. Leaders can see who's looking with &f/lff list&c.");
            return;
        }
        if (looking.containsKey(p.getUniqueId()) && a.length == 0) {
            looking.remove(p.getUniqueId());
            EvadeHCF.msg(p, "You're off the looking-for-team list.");
            return;
        }
        String note = String.join(" ", a).replaceAll("[&§]", "");
        if (note.length() > 60) note = note.substring(0, 60);
        looking.put(p.getUniqueId(), note);
        long left = lastShout.getOrDefault(p.getUniqueId(), 0L) + COOLDOWN - System.currentTimeMillis();
        if (left > 0) {
            EvadeHCF.msg(p, "You're on the list. Team leaders were told recently; they'll see you in &f/lff list&7.");
            return;
        }
        lastShout.put(p.getUniqueId(), System.currentTimeMillis());
        int told = 0;
        for (Player o : Bukkit.getOnlinePlayers()) {
            Team t = hcf.team(o);
            if (t == null || !t.isOfficer(o.getUniqueId())) continue;
            told++;
            o.sendMessage(EvadeHCF.c("&8[&eLFF&8] &f" + p.getName() + " &7is looking for a team" + (note.isEmpty() ? "" : ": &f" + note) + " ").append(invite(p)));
        }
        EvadeHCF.msg(p, "You're on the looking-for-team list" + (told > 0 ? " and &f" + told + "&7 team leader" + (told == 1 ? " was" : "s were") + " told" : "") + ". &f/lff &7again to come off it.");
    }

    private static net.kyori.adventure.text.Component invite(Player p) {
        return EvadeHCF.c("&a[INVITE]").clickEvent(ClickEvent.runCommand("/f invite " + p.getName()))
                .hoverEvent(HoverEvent.showText(EvadeHCF.c("&7Invite " + p.getName() + " to your team")));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        looking.remove(e.getPlayer().getUniqueId());
        lastShout.remove(e.getPlayer().getUniqueId());
    }
}
