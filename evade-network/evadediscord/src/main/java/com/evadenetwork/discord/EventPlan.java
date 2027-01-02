package com.evadenetwork.discord;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decides what #events should say, from EvadeHCF's discord-feed.json and what was posted before. No Discord in here, so every
 * rule can be tested:
 * <ul>
 * <li>Only big events get a post, and each gets exactly one: "starts in 15 minutes", which turns into "live now", which turns
 *     into the result. A scheduled one is only announced when enough people are on for it to have a real chance.</li>
 * <li>The opt-in role is only pinged once an event can really start: enough players are on, or it's live. If the post is already
 *     up by then, the ping is a short reply to it. At most once per event, never at night and never twice within a few hours.</li>
 * <li>Since EvadeHCF 2.9.6 an HCF event waits up to 12 minutes for players, so its post says that it waits before it says
 *     "didn't start". A KOTH needs two teams on the map, which a number of players online can't show: it's pinged once it's live.</li>
 * <li>Nothing that happened before the bot was first set up is posted.</li>
 * </ul>
 */
final class EventPlan {
    private static final long MIN = 60_000L;
    /** How long EvadeHCF holds an event for players (koth.wait-minutes, events.wait-minutes). */
    static final long WAIT = 12 * MIN;

    record Rules(Set<String> big, int noticeMinutes, long pingGapMs, int quietFrom, int quietTo, ZoneId zone) {
        boolean quiet(long now) {
            int h = Instant.ofEpochMilli(now).atZone(zone).getHour();
            return quietFrom <= quietTo ? h >= quietFrom && h < quietTo : h >= quietFrom || h < quietTo;
        }
    }

    record Event(String id, String realm, String name, boolean live, long at, int need, String where, String how, String prize) {
        boolean teams() {
            return twoTeams(id, need);
        }
    }

    /** A KOTH that starts when two teams are out on the map. Before EvadeHCF 2.9.6 it needed 6 players online. */
    private static boolean twoTeams(String id, int need) {
        return id.equals("koth") && need == 2;
    }

    record Result(long at, String id, String realm, String title, String team, String player, String fight) {
        String winner() {
            return team.isEmpty() ? player : player.isEmpty() ? team : team + " (" + player + ")";
        }
    }

    record Feed(long updated, int online, List<Event> events, List<Result> results) {
    }

    enum Stage {SOON, LIVE, WON, OVER, SKIPPED}

    /** One event's post: where it is in its life. message is filled in once Discord has taken it. */
    static final class Post {
        String id, realm = "", name = "", where = "", how = "", prize = "", message = "";
        Stage stage;
        long at, liveAt, goneAt;
        int need, online;
        boolean pingDone; // the moment to ping has come, whether or not the role could be pinged then
        boolean waiting;  // its time has come and it waits for players
        Result result;

        boolean teams() {
            return twoTeams(id, need);
        }

        private boolean waits() {
            return realm.equals("HCF") && !id.equals("sotw") && !id.equals("eotw");
        }
    }

    /** What has to be shown again. ping: in the post itself when it's new, otherwise as a reply to it. */
    record Step(Post post, boolean isNew, boolean ping) {
    }

    /** Everything that must survive a restart. */
    static final class State {
        final Map<String, Post> open = new LinkedHashMap<>();
        long seen = -1;       // newest result handled; -1 = never ran
        long lastPing;
    }

    record Out(List<Step> steps, List<Result> wins) {
    }

    private EventPlan() {
    }

    static Out next(long now, Feed f, State s, Rules r) {
        List<Step> steps = new ArrayList<>();
        List<Result> wins = new ArrayList<>();
        List<Result> fresh = new ArrayList<>();
        for (Result x : f.results()) if (s.seen >= 0 && x.at() > s.seen) fresh.add(x);
        fresh.sort(Comparator.comparingLong(Result::at));
        long newest = f.results().stream().mapToLong(Result::at).max().orElse(0);
        s.seen = Math.max(Math.max(s.seen, 0), newest);

        for (Result x : fresh) {
            if (!r.big().contains(x.id())) continue;
            wins.add(x);
            Post p = s.open.remove(x.id());
            if (p == null) continue;
            p.stage = Stage.WON;
            p.result = x;
            steps.add(new Step(p, false, false));
        }

        for (Event e : f.events()) {
            if (!r.big().contains(e.id())) continue;
            Post p = s.open.get(e.id());
            if (e.live()) {
                if (p == null) {
                    // it was won a moment ago and is still winding down in the feed: don't open it again
                    if (f.results().stream().anyMatch(x -> x.id().equals(e.id()) && now - x.at() < 3 * MIN)) continue;
                    p = post(e, Stage.LIVE, now, f.online());
                    p.liveAt = now;
                    s.open.put(e.id(), p);
                    steps.add(new Step(p, true, ping(p, now, s, r)));
                } else {
                    p.goneAt = 0;
                    if (p.stage == Stage.SOON) {
                        copy(e, p);
                        p.stage = Stage.LIVE;
                        p.liveAt = now;
                        steps.add(new Step(p, false, ping(p, now, s, r)));
                    }
                }
            } else if (p == null) {
                long left = e.at() - now;
                int enough = e.teams() ? 2 : e.need() > 0 ? (e.need() + 1) / 2 : 2;
                if (left <= MIN || left > r.noticeMinutes() * MIN || f.online() < enough) continue;
                p = post(e, Stage.SOON, now, f.online());
                s.open.put(e.id(), p);
                steps.add(new Step(p, true, !e.teams() && f.online() >= e.need() && ping(p, now, s, r)));
            } else if (p.stage == Stage.SOON && !p.teams() && !p.pingDone && now < p.at && f.online() >= p.need) {
                p.online = f.online(); // the post no longer has to ask for players
                steps.add(new Step(p, false, ping(p, now, s, r)));
            }
        }

        for (Post p : new ArrayList<>(s.open.values())) {
            boolean live = f.events().stream().anyMatch(e -> e.live() && e.id().equals(p.id));
            if (live) continue;
            if (p.stage == Stage.SOON) {
                if (p.waits() && !p.waiting && now >= p.at + MIN && now < p.at + WAIT) {
                    p.waiting = true;
                    steps.add(new Step(p, false, false));
                    continue;
                }
                if (now < p.at + (p.waits() ? WAIT + MIN : 3 * MIN)) continue;
                p.stage = Stage.SKIPPED;
                p.online = f.online();
            } else {
                // a win can reach the feed a little after the event leaves it
                if (p.goneAt == 0) p.goneAt = now;
                if (now - p.goneAt < 45_000) continue;
                p.stage = Stage.OVER;
            }
            s.open.remove(p.id);
            steps.add(new Step(p, false, false));
        }
        return new Out(steps, wins);
    }

    private static boolean ping(Post p, long now, State s, Rules r) {
        if (p.pingDone) return false;
        p.pingDone = true;
        if (r.quiet(now) || now - s.lastPing < r.pingGapMs()) return false;
        s.lastPing = now;
        return true;
    }

    private static Post post(Event e, Stage stage, long now, int online) {
        Post p = new Post();
        copy(e, p);
        p.stage = stage;
        p.at = e.at() > 0 ? e.at() : now;
        p.online = online;
        return p;
    }

    private static void copy(Event e, Post p) {
        p.id = e.id();
        p.realm = e.realm();
        p.name = e.name();
        p.where = e.where();
        p.how = e.how();
        p.prize = e.prize();
        p.need = e.need();
    }

    // ---------------------------------------------------------------- reading the file

    static Feed read(JsonObject j) {
        List<Event> ev = new ArrayList<>();
        for (JsonElement x : list(j, "events")) {
            JsonObject o = x.getAsJsonObject();
            ev.add(new Event(str(o, "id"), str(o, "realm"), str(o, "name"), o.has("live") && o.get("live").getAsBoolean(), num(o, "at"), (int) num(o, "need"),
                    str(o, "where"), str(o, "how"), str(o, "prize")));
        }
        List<Result> res = new ArrayList<>();
        for (JsonElement x : list(j, "results")) {
            JsonObject o = x.getAsJsonObject();
            res.add(new Result(num(o, "at"), str(o, "id"), str(o, "realm"), str(o, "title"), str(o, "team"), str(o, "player"), str(o, "fight")));
        }
        return new Feed(num(j, "updated"), (int) num(j, "online"), ev, res);
    }

    static JsonArray list(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonArray() ? o.getAsJsonArray(k) : new JsonArray();
    }

    static String str(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
    }

    static long num(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsLong() : 0;
    }
}
