package com.evadenetwork.discord;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import github.scarsz.discordsrv.dependencies.jda.api.EmbedBuilder;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The words and looks of the event posts, the #events board and the leaderboards. Evade red, no green. */
final class EventText {
    private static final int GREY = 0x99AAB5;
    private static final String[] MEDAL = {"🥇", "🥈", "🥉"};

    private EventText() {
    }

    // ---------------------------------------------------------------- one event's post

    static EmbedBuilder post(EventPlan.Post p, String ip) {
        String name = esc(p.name), go = p.where.isEmpty() ? "" : "\n**Where:** " + p.where;
        EmbedBuilder e = new EmbedBuilder().setTimestamp(Instant.now());
        switch (p.stage) {
            case SOON -> {
                e.setColor(EvadeDiscord.GOLD).setTitle("⏰ " + name + " is coming up");
                String need = p.teams() ? "\nIt starts when **two teams** are out on the map." : p.need == 0 ? "" : p.online >= p.need ? "" : "\nIt needs **" + p.need + "** players online to start, and **" + p.online + "** were on when this went up. Bring someone.";
                if (p.waiting) e.setDescription("Waiting for " + (p.teams() ? "**two teams** to be out on the map" : "enough players") + ", until <t:" + (p.at + EventPlan.WAIT) / 1000 + ":t>." + go);
                else e.setDescription("Starts <t:" + p.at / 1000 + ":R>, at <t:" + p.at / 1000 + ":t>." + go + need);
                howPrize(e, p);
                e.setFooter(p.realm + " · join at " + ip);
            }
            case LIVE -> {
                e.setColor(EvadeDiscord.RED).setTitle("🔴 " + name + " is live");
                e.setDescription("Started <t:" + p.liveAt / 1000 + ":R>." + go);
                howPrize(e, p);
                e.setFooter(p.realm + " · join at " + ip);
            }
            case WON -> {
                e.setColor(EvadeDiscord.GOLD).setTitle("🏆 " + esc(p.result.winner()) + " won " + esc(p.result.title()));
                if (!p.result.fight().isEmpty()) e.setDescription(p.result.fight());
                e.setFooter(p.realm + " · Evade Network");
            }
            case OVER -> e.setColor(GREY).setTitle(name + " is over").setDescription(p.id.equals("sotw") ? "PvP is on." : p.id.equals("eotw") ? "Thanks for playing this map." : "Nobody won this one.").setFooter(p.realm + " · Evade Network");
            case SKIPPED -> e.setColor(GREY).setTitle(name + " didn't start")
                    .setDescription(p.teams() ? "It needs two teams out on the map." : p.need > p.online ? "It needs " + p.need + " players online, and " + p.online + (p.online == 1 ? " was" : " were") + " on." : "It was called off this time.")
                    .setFooter(p.realm + " · Evade Network");
        }
        return e;
    }

    /** What the ping says when the post was already up. */
    static String ping(EventPlan.Post p) {
        return "**" + esc(p.name) + "** " + (p.stage == EventPlan.Stage.LIVE ? "is live now." : "has enough players and starts <t:" + p.at / 1000 + ":R>.");
    }

    private static void howPrize(EmbedBuilder e, EventPlan.Post p) {
        if (!p.how.isEmpty()) e.addField(p.id.equals("sotw") || p.id.equals("eotw") ? "What happens" : "How it works", cut(p.how, 1000), false);
        if (!p.prize.isEmpty()) e.addField("Prize", cut(p.prize, 1000), false);
    }

    static EmbedBuilder win(EventPlan.Result r) {
        EmbedBuilder e = new EmbedBuilder().setColor(EvadeDiscord.GOLD).setTitle("🏆 " + esc(r.winner()) + " won " + esc(r.title()))
                .setFooter(r.realm() + " · Evade Network").setTimestamp(Instant.ofEpochMilli(r.at()));
        if (!r.fight().isEmpty()) e.setDescription(r.fight());
        return e;
    }

    // ---------------------------------------------------------------- the board

    static EmbedBuilder board(EventPlan.Feed f, long now, String ip) {
        StringBuilder live = new StringBuilder(), next = new StringBuilder(), won = new StringBuilder();
        for (EventPlan.Event e : f.events()) if (e.live()) live.append("🔴 **").append(esc(e.name())).append("** · ").append(e.realm())
                .append(e.where().isEmpty() ? "" : " · at " + e.where()).append('\n');
        List<EventPlan.Event> soon = new ArrayList<>(f.events().stream().filter(e -> !e.live() && e.at() > now).toList());
        soon.sort(Comparator.comparingLong(EventPlan.Event::at));
        for (EventPlan.Event e : soon.subList(0, Math.min(8, soon.size()))) {
            next.append("<t:").append(e.at() / 1000).append(e.at() - now < 20 * 3_600_000L ? ":t>" : ":f>").append(" (<t:").append(e.at() / 1000).append(":R>) **")
                    .append(esc(e.name())).append("** · ").append(e.realm())
                    .append(e.teams() ? " · needs two teams on the map" : e.need() > 0 ? " · needs " + e.need() + " online" : "").append('\n');
        }
        List<EventPlan.Result> last = new ArrayList<>(f.results());
        last.sort(Comparator.comparingLong(EventPlan.Result::at).reversed());
        for (EventPlan.Result r : last.subList(0, Math.min(5, last.size())))
            won.append("🏆 ").append(esc(r.title())).append(": **").append(esc(r.winner())).append("** <t:").append(r.at() / 1000).append(":R>\n");
        return new EmbedBuilder().setColor(EvadeDiscord.RED).setTitle("🎉 Events on Evade Network")
                .setDescription("Times are in your own time zone. In game, `/events` leads you to each one.")
                .addField("On now", live.length() == 0 ? "Nothing right now." : cut(live.toString(), 1000), false)
                .addField("Coming up", next.length() == 0 ? "No set times." : cut(next.toString(), 1000), false)
                .addField("Last winners", won.length() == 0 ? "Nobody yet. Be the first." : cut(won.toString(), 1000), false)
                .setFooter("Keeps itself up to date · join at " + ip);
    }

    // ---------------------------------------------------------------- leaderboards

    /** which: hcf, kitpvp or duels. */
    static EmbedBuilder boards(String which, JsonObject b) {
        EmbedBuilder e = new EmbedBuilder().setColor(EvadeDiscord.GOLD);
        switch (which) {
            case "hcf" -> e.setTitle("🏆 HCF this map").addField("Event wins, teams", rows(b, "hcf-event-teams", 10, "win"), true)
                    .addField("Event wins, players", rows(b, "hcf-event-players", 10, "win"), true)
                    .addField("Kills", rows(b, "hcf-kills", 10, "kill"), true).setFooter("In game: /f top and /events top");
            case "duels" -> e.setTitle("🏆 Duels").addField("Rating", rows(b, "duel-rating", 10, ""), true)
                    .addField("Duels won", rows(b, "kitpvp-duels-wins", 10, "win"), true).setFooter("Play 10 ranked games in a kit to get on the rating list");
            default -> e.setTitle("🏆 Kit PvP").addField("Kills", rows(b, "kitpvp-kills", 10, "kill"), true)
                    .addField("Best streak", rows(b, "kitpvp-best", 10, "in a row"), true)
                    .addField("Arena event wins", rows(b, "kitpvp-event-players", 10, "win"), true).setFooter("In game: /lb");
        }
        return e;
    }

    /** The live board kept in #kitpvp-info. */
    static EmbedBuilder kitTop(JsonObject b) {
        return new EmbedBuilder().setColor(EvadeDiscord.RED).setTitle("🏆 Kit PvP top 5").addField("Kills", rows(b, "kitpvp-kills", 5, "kill"), true)
                .addField("Best streak", rows(b, "kitpvp-best", 5, "in a row"), true).addField("Duel rating", rows(b, "duel-rating", 5, ""), true)
                .setFooter("Keeps itself up to date · /leaderboard for the top 10");
    }

    static String rows(JsonObject b, String key, int n, String unit) {
        StringBuilder s = new StringBuilder();
        int i = 0;
        for (JsonElement x : EventPlan.list(b, key)) {
            if (i == n) break;
            JsonObject o = x.getAsJsonObject();
            long v = EventPlan.num(o, "n");
            s.append(i < 3 ? MEDAL[i] : "`" + (i + 1) + ".`").append(' ').append(esc(EventPlan.str(o, "name"))).append(" · ").append(v)
                    .append(unit.isEmpty() ? "" : " " + unit + (v == 1 || unit.contains(" ") ? "" : "s")).append('\n');
            i++;
        }
        return s.length() == 0 ? "*Nobody yet*" : cut(s.toString(), 1000);
    }

    /** Player and team names as plain text: no bold, no code, no quotes, no links. */
    static String esc(String s) {
        return s == null ? "" : s.replaceAll("([\\\\*_~`|>\\[\\]])", "\\\\$1");
    }

    /** Cuts at a line or word end, so Discord never refuses a field for being too long. */
    static String cut(String s, int max) {
        if (s.length() <= max) return s;
        int at = Math.max(s.lastIndexOf('\n', max - 1), s.lastIndexOf(' ', max - 1));
        return s.substring(0, at < max / 2 ? max - 1 : at) + "…";
    }
}
