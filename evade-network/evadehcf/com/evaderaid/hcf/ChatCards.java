package com.evaderaid.hcf;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * X48: hover a name in chat to see that player's card: playtime rank, team and DTR, HCF kills and KDR, KitPvP level.
 * Clicking the name opens /f who (on the HCF map) or /kitpvp stats (everywhere else). The cards are built on the main
 * thread every 5 seconds, because chat runs async and must not read game data itself.
 */
final class ChatCards implements Listener {
    private final EvadeHCF hcf;
    private final Map<UUID, Component> cards = new ConcurrentHashMap<>();
    private final Map<UUID, String> clicks = new ConcurrentHashMap<>();

    ChatCards(EvadeHCF hcf) {
        this.hcf = hcf;
        Bukkit.getScheduler().runTaskTimer(hcf, this::refresh, 40L, 100L);
    }

    private boolean on() {
        return hcf.getConfig().getBoolean("chat-cards.enabled", true);
    }

    void refresh() {
        if (!on()) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            try {
                cards.put(p.getUniqueId(), card(p));
                Team t = hcf.team(p);
                clicks.put(p.getUniqueId(), hcf.inMap(p.getLocation()) && t != null ? "/f who " + t.name : "/kitpvp stats " + p.getName());
            } catch (Throwable ex) {
                cards.remove(p.getUniqueId()); // never let a card break chat
            }
        }
    }

    Component card(Player p) {
        StringBuilder sb = new StringBuilder();
        sb.append("&c&l").append(p.getName());
        Ranks.Tier tier = Ranks.tier(p);
        sb.append("\n&7Rank: ").append(tier == null ? "&8none yet" : tier.tag()).append(" &8(").append(Ranks.hours(p)).append("h played)");
        Team t = hcf.team(p);
        if (t != null) sb.append("\n&7Team: &f").append(t.name).append(" &8| &7DTR &f").append(EvadeHCF.dtr(t.dtr)).append(" &8| &f").append(t.members.size()).append(" &7members");
        else sb.append("\n&7Team: &8none");
        int[] v = hcf.progress == null ? null : hcf.progress.stats.get(p.getUniqueId());
        if (v != null && (v[0] > 0 || v[1] > 0))
            sb.append("\n&7HCF: &a").append(v[0]).append(" &7kills, &c").append(v[1]).append(" &7deaths, KDR &f")
                    .append(String.format(Locale.ROOT, "%.2f", v[1] == 0 ? v[0] : v[0] / (double) v[1]));
        if (hcf.kitpvp != null && hcf.kitpvp.extras != null) sb.append("\n&7KitPvP level: &f").append(hcf.kitpvp.extras.level(p.getUniqueId()));
        String best = hcf.recap == null ? null : hcf.recap.statsLine(p.getUniqueId());
        if (best != null) sb.append("\n").append(best);
        sb.append("\n&8Click: ").append(hcf.inMap(p.getLocation()) && t != null ? "team info" : "KitPvP stats");
        return EvadeHCF.c(sb.toString());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        cards.remove(e.getPlayer().getUniqueId());
        clicks.remove(e.getPlayer().getUniqueId());
    }

    /** HIGH, so the rank tag (HIGHEST) and KitPvP tags still wrap round this; the name keeps their bold/italic too. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        if (!on()) return;
        Component card = cards.get(e.getPlayer().getUniqueId());
        if (card == null) return;
        String click = clicks.getOrDefault(e.getPlayer().getUniqueId(), "/kitpvp stats " + e.getPlayer().getName());
        ChatRenderer old = e.renderer();
        e.renderer((source, name, message, viewer) -> old.render(source,
                name.hoverEvent(HoverEvent.showText(card)).clickEvent(ClickEvent.runCommand(click)), message, viewer));
    }
}
