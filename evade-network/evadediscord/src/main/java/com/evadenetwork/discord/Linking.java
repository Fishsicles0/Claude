package com.evadenetwork.discord;

import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.api.Subscribe;
import github.scarsz.discordsrv.api.events.AccountLinkedEvent;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Guild;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Role;
import github.scarsz.discordsrv.dependencies.jda.api.events.interaction.SlashCommandEvent;
import org.bukkit.Bukkit;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 1.7.0: linking without a DM. "/discord link" in game gives a code, "/link code" here takes it; the old way (sending the code
 * to the bot) still works. Everyone who is linked also gets the Linked role from us, because DiscordSRV wasn't giving it.
 */
final class Linking {
    private static final int TRIES = 5;
    private static final long WINDOW = 10 * 60_000L;

    private final EvadeDiscord pl;
    private final Map<String, long[]> tries = new HashMap<>(); // Discord id -> {first try, count}: codes are 4 digits, so no guessing

    Linking(EvadeDiscord pl) {
        this.pl = pl;
        Bukkit.getScheduler().runTaskTimerAsynchronously(pl, this::roles, 20L * 90, 20L * 1800);
    }

    /** True if this person may try another code now. */
    static boolean mayTry(Map<String, long[]> tries, String who, long now) {
        synchronized (tries) {
            tries.values().removeIf(t -> now - t[0] > WINDOW);
            return ++tries.computeIfAbsent(who, k -> new long[]{now, 0})[1] <= TRIES;
        }
    }

    /** What to type in game for a code: /verify comes from EvadeHCF (2.6.0+). */
    private static String inGame() {
        return Bukkit.getCommandMap().getCommand("verify") != null ? "`/verify`" : "`/discord link`";
    }

    void command(SlashCommandEvent e, String code) {
        String me = e.getUser().getId();
        e.deferReply(true).queue(h -> Bukkit.getScheduler().runTaskAsynchronously(pl, () -> {
            var links = DiscordSRV.getPlugin().getAccountLinkManager();
            UUID mine = links.getUuid(me);
            if (mine != null) {
                String n = Bukkit.getOfflinePlayer(mine).getName();
                role(me);
                h.sendMessage("You're linked to **" + EvadeDiscord.md(n == null ? "your Minecraft account" : n) + "**. To change it, type `/discord unlink` in game first.").queue();
                return;
            }
            String c = code.replaceAll("\\s", "");
            if (c.isEmpty()) {
                h.sendMessage("**Link your Minecraft account**\n1. Join `" + pl.getConfig().getString("status.ip") + "` and type " + inGame() + ". You get a 4-digit code.\n"
                        + "2. Come back here and type `/verify` with that code.\n\nYou get the **Linked** role, and the role of your store rank if you have one. Undo it any time with `/discord unlink` in game.").queue();
                return;
            }
            if (!c.matches("\\d{4}")) {
                h.sendMessage("The code is 4 digits. Get one with " + inGame() + " in game.").queue();
                return;
            }
            if (!mayTry(tries, me, System.currentTimeMillis())) {
                h.sendMessage("That's a lot of codes. Wait 10 minutes, then get a new one with " + inGame() + " in game.").queue();
                return;
            }
            if (!links.getLinkingCodes().containsKey(c)) {
                h.sendMessage("That code isn't right, or it's already used. Get a new one with " + inGame() + " in game.").queue();
                return;
            }
            links.process(c, me);
            UUID now = links.getUuid(me);
            String n = now == null ? null : Bukkit.getOfflinePlayer(now).getName();
            if (now != null) role(me);
            h.sendMessage(now != null ? "Done! You're linked to **" + EvadeDiscord.md(n == null ? "your Minecraft account" : n) + "**."
                    : "That didn't work. That Minecraft account may be linked to someone else already. Open a ticket if it's yours.").queue();
        }));
    }

    @Subscribe
    public void onLinked(AccountLinkedEvent e) {
        if (e.getUser() == null) return;
        role(e.getUser().getId());
        pl.storeRanks.soon();
    }

    /** Gives the Linked role to one linked member who doesn't have it. Never takes it away. */
    private void role(String discordId) {
        Guild g = pl.guild();
        Role r = g == null ? null : g.getRoleById(pl.getConfig().getString("roles.linked", "0"));
        if (r == null) return;
        g.retrieveMemberById(discordId).queue(m -> {
            if (!m.getRoles().contains(r)) g.addRoleToMember(m, r).reason("EvadeDiscord: linked account").queue(null, err -> { });
        }, err -> { });
    }

    private void roles() {
        if (!pl.ready || pl.getConfig().getString("roles.linked", "").isEmpty()) return;
        DiscordSRV.getPlugin().getAccountLinkManager().getLinkedAccounts().keySet().forEach(this::role);
    }
}
