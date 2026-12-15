package com.evaderaid.hcf;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

import java.time.DayOfWeek;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.*;

/**
 * Daily Practice 1v1 tournament (O87-O90): sign-ups open 10 minutes before (clickable line in every realm),
 * 4+ entrants, single elimination, the kit rotates by weekday, rounds are best of 1 and the final best of 3.
 * Byes go to the highest Elo, matches run side by side in free arenas, the bracket goes in chat after each round,
 * and anyone can spectate the final. Winner: 7-day Champion tag, 100 coins and a Common key; finalist: 50 coins.
 */
final class PracticeTournament implements Listener {
    static final Map<DayOfWeek, String> KIT_BY_DAY = Map.of(DayOfWeek.MONDAY, "nodebuff", DayOfWeek.TUESDAY, "builduhc", DayOfWeek.WEDNESDAY, "sumo",
            DayOfWeek.THURSDAY, "classic", DayOfWeek.FRIDAY, "boxing", DayOfWeek.SATURDAY, "finaluhc", DayOfWeek.SUNDAY, "combo");

    enum State {IDLE, SIGNUP, RUNNING}

    private final EvadeHCF hcf;
    private final KpDuels duels;
    State state = State.IDLE;
    private final LinkedHashSet<UUID> entrants = new LinkedHashSet<>();
    private List<UUID> alive = new ArrayList<>();
    /** pairs still to be played this round (a, b); b null = bye */
    private final List<UUID[]> pending = new ArrayList<>();
    private final List<UUID[]> playing = new ArrayList<>();
    private final List<UUID> advanced = new ArrayList<>();
    private final List<String> roundLog = new ArrayList<>();
    private String kit;
    private int round;
    private boolean finalRound;
    private String lastSlot = "";
    private UUID finalist;
    /** When the open cup starts (epoch ms), set by open(); warnings fire once each. */
    private long startAt;
    private boolean warned5, warned1;
    /** cup players who were busy elsewhere when their match was due: since when */
    private final Map<UUID, Long> unavailable = new HashMap<>();

    PracticeTournament(EvadeHCF hcf, KpDuels duels) {
        this.hcf = hcf;
        this.duels = duels;
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 40L, 20L);
        String t = hcf.getConfig().getString("practice-tournament.time", "21:00");
        hcf.getLogger().info("Tournaments: Practice Cup daily " + t + " ET (sign-ups 10 min before, 4+ players, today " + KIT_BY_DAY.get(ZonedDateTime.now(zone()).getDayOfWeek())
                + ", next in " + EvadeHCF.time(secsUntil()).replaceAll("&.", "") + "); Faction tournament " + hcf.getConfig().getString("team-tournament.day", "FRIDAY")
                + " " + hcf.getConfig().getString("team-tournament.time", "21:00") + " ET (4+ teams, next in " + EvadeHCF.time(hcf.tournament.secsUntil()).replaceAll("&.", "") + ").");
    }

    /** Seconds until the next cup start (today or tomorrow). */
    long secsUntil() {
        ZonedDateTime now = ZonedDateTime.now(zone());
        String[] hm = hcf.getConfig().getString("practice-tournament.time", "21:00").split(":");
        ZonedDateTime at = now.withHour(Integer.parseInt(hm[0].trim())).withMinute(Integer.parseInt(hm[1].trim())).withSecond(0).withNano(0);
        if (!at.isAfter(now)) at = at.plusDays(1);
        return java.time.Duration.between(now, at).getSeconds();
    }

    String nextKitName() {
        ZonedDateTime now = ZonedDateTime.now(zone());
        return KpDuels.KITS.get(KIT_BY_DAY.get(now.plusSeconds(secsUntil()).getDayOfWeek())).name();
    }

    /** A cup player still in the running (they're kept out of queues, FFA and spectating). */
    boolean inCup(UUID u) {
        return state == State.RUNNING && alive != null && alive.contains(u);
    }

    boolean live() {
        return state != State.IDLE;
    }

    private ZoneId zone() {
        try {
            return ZoneId.of(hcf.getConfig().getString("practice-tournament.timezone", "America/New_York"));
        } catch (Exception e) {
            return ZoneId.of("America/New_York");
        }
    }

    private String name(UUID u) {
        Player p = Bukkit.getPlayer(u);
        if (p != null) return p.getName();
        String n = Bukkit.getOfflinePlayer(u).getName();
        return n == null ? "?" : n;
    }

    private void all(Component c) {
        for (Player p : Bukkit.getOnlinePlayers()) p.sendMessage(c);
        Bukkit.getConsoleSender().sendMessage(c);
    }

    private Component head() {
        return EvadeHCF.c("&b&lPRACTICE CUP &8» ");
    }

    private void tell(String s) {
        all(head().append(EvadeHCF.c("&7" + s)));
    }

    // ---------------------------------------------------------------- schedule

    private void tick() {
        if (!hcf.getConfig().getBoolean("practice-tournament.enabled", true)) return;
        ZonedDateTime now = ZonedDateTime.now(zone());
        String[] hm = hcf.getConfig().getString("practice-tournament.time", "21:00").split(":");
        ZonedDateTime at = now.withHour(Integer.parseInt(hm[0].trim())).withMinute(Integer.parseInt(hm[1].trim())).withSecond(0).withNano(0);
        long secs = java.time.Duration.between(now, at).getSeconds();
        String slot = now.toLocalDate().toString();
        if (state == State.IDLE && secs <= 600 && secs > 540 && !slot.equals(lastSlot)) {
            lastSlot = slot;
            open(KIT_BY_DAY.get(now.getDayOfWeek()), at.toInstant().toEpochMilli(), false); // not held back by the HCF event gate; only its 4+ player minimum
        }
        if (state == State.SIGNUP) {
            long left = (startAt - System.currentTimeMillis()) / 1000;
            if (!warned5 && left <= 300 && left > 120) {
                warned5 = true;
                signupLine("5 minutes");
            }
            if (!warned1 && left <= 60) {
                warned1 = true;
                signupLine("1 minute");
                for (UUID u : entrants) {
                Player p = Bukkit.getPlayer(u);
                if (p != null && !duels.kp.in(p)) {
                    EvadeHCF.msg(p, "The Practice Cup starts in 1 minute: taking you to KitPvP.");
                    duels.kp.go(p);
                }
                }
            }
            if (left <= 0) begin();
        }
        if (state == State.RUNNING) pump();
    }

    /** Opens sign-ups; the cup starts at startMs. gated: the scheduled run respects the event gate, a staff /ptourney open doesn't. */
    boolean open(String kitId, long startMs, boolean gated) {
        if (state != State.IDLE || kitId == null || !KpDuels.KITS.containsKey(kitId)) return false;
        if (gated && !hcf.autoEventOk()) {
            hcf.getLogger().info("Practice Cup skipped: the event gate is closed (too soon after another event, too few online, or a big event is running).");
            return false;
        }
        kit = kitId;
        entrants.clear();
        unavailable.clear();
        startAt = startMs;
        long mins = Math.max(1, Math.round((startMs - System.currentTimeMillis()) / 60000.0));
        warned5 = mins <= 5;
        warned1 = mins <= 1;
        state = State.SIGNUP;
        all(EvadeHCF.c("&b&m            &r &b&lPRACTICE CUP &b&m            "));
        signupLine(mins + " minute" + (mins == 1 ? "" : "s"));
        return true;
    }

    private void signupLine(String in) {
        all(head().append(EvadeHCF.c("&7Today's 1v1 tournament: " + KpDuels.KITS.get(kit).name() + " &7starts in &f" + in + "&7. Prize: &6Champion tag&7, &e100 coins&7 and a &aCommon key&7. "))
                .append(EvadeHCF.c("&a&l[JOIN]").clickEvent(ClickEvent.runCommand("/ptourney join"))
                        .hoverEvent(HoverEvent.showText(EvadeHCF.c("&7Sign up for the Practice Cup")))));
    }

    private void begin() {
        List<UUID> in = new ArrayList<>();
        for (UUID u : entrants) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && duels.kp.in(p) && !duels.busy(p)) in.add(u);
            else if (p != null) EvadeHCF.bad(p, "You were dropped from the Practice Cup: you weren't free on the KitPvP island when it started" + (duels.busy(p) ? " (in a match, FFA or spectating)" : "") + ".");
        }
        int min = hcf.getConfig().getInt("practice-tournament.min-players", 4);
        if (in.size() < min) {
            tell("Cancelled, not enough players: it needs &f" + min + " &7ready on the KitPvP island (" + in.size() + " were).");
            state = State.IDLE;
            return;
        }
        hcf.autoEventStarted();
        state = State.RUNNING;
        round = 0;
        alive = in;
        finalist = null;
        tell("Starting with &f" + in.size() + " &7players. Kit: " + KpDuels.KITS.get(kit).name() + "&7.");
        nextRound();
    }

    private void nextRound() {
        round++;
        pending.clear();
        playing.clear();
        advanced.clear();
        roundLog.clear();
        if (alive.size() == 1) {
            crown(alive.get(0));
            return;
        }
        finalRound = alive.size() == 2;
        // seed by Elo; byes to the top seeds
        List<UUID> seeds = new ArrayList<>(alive);
        seeds.sort((x, y) -> duels.elo(y, kit) - duels.elo(x, kit));
        int size = 1;
        while (size < seeds.size()) size *= 2;
        int byes = size - seeds.size();
        for (int i = 0; i < byes; i++) {
            advanced.add(seeds.get(i));
            roundLog.add("&f" + name(seeds.get(i)) + " &8(bye)");
        }
        List<UUID> rest = new ArrayList<>(seeds.subList(byes, seeds.size()));
        Collections.shuffle(rest);
        for (int i = 0; i + 1 < rest.size(); i += 2) pending.add(new UUID[]{rest.get(i), rest.get(i + 1)});
        StringBuilder sb = new StringBuilder(finalRound ? "&6&lFINAL &7(best of 3): " : "&7Round &f" + round + "&7: ");
        List<String> ms = new ArrayList<>();
        for (UUID[] p : pending) ms.add("&f" + name(p[0]) + " &8vs &f" + name(p[1]));
        sb.append(String.join("&8, ", ms));
        if (byes > 0) sb.append(" &8• &7byes: ").append(String.join("&8, ", roundLog));
        tell(sb.toString());
        if (finalRound && !pending.isEmpty()) {
            UUID[] f = pending.get(0);
            all(head().append(EvadeHCF.c("&7Watch the final: ")).append(EvadeHCF.c("&e&l[SPECTATE]")
                    .clickEvent(ClickEvent.runCommand("/spectate " + name(f[0]))).hoverEvent(HoverEvent.showText(EvadeHCF.c("&7Watch " + name(f[0]) + " vs " + name(f[1]))))));
        }
    }

    /** Starts any pending matches that can start; walkovers for players who left. */
    private void pump() {
        for (Iterator<UUID[]> it = pending.iterator(); it.hasNext(); ) {
            UUID[] m = it.next();
            Player a = Bukkit.getPlayer(m[0]), b = Bukkit.getPlayer(m[1]);
            boolean aOk = a != null && duels.kp.in(a), bOk = b != null && duels.kp.in(b);
            if (!aOk || !bOk) {
                it.remove();
                if (aOk || bOk) won(aOk ? m[0] : m[1], aOk ? m[1] : m[0], "walkover");
                else won(duels.elo(m[0], kit) >= duels.elo(m[1], kit) ? m[0] : m[1], null, "both left");
                continue;
            }
            if (duels.busy(a) || duels.busy(b)) {
                long now = System.currentTimeMillis();
                UUID late = null;
                for (Player x : List.of(a, b)) {
                    if (!duels.busy(x)) {
                        unavailable.remove(x.getUniqueId());
                        continue;
                    }
                    Long since = unavailable.putIfAbsent(x.getUniqueId(), now);
                    if (since == null) EvadeHCF.bad(x, "Your Practice Cup match is ready! Leave what you're doing (&f/leave&c) within 60 seconds or it's a walkover.");
                    else if (now - since > 60_000) late = x.getUniqueId();
                }
                if (late != null) {
                    it.remove();
                    UUID other = late.equals(m[0]) ? m[1] : m[0];
                    unavailable.remove(late);
                    if (unavailable.remove(other) != null && duels.busy(Bukkit.getPlayer(other))) won(duels.elo(m[0], kit) >= duels.elo(m[1], kit) ? m[0] : m[1], null, "both unavailable");
                    else won(other, late, "walkover");
                }
                continue;
            }
            unavailable.remove(m[0]);
            unavailable.remove(m[1]);
            if (duels.freeArena(kit) == null) continue;
            it.remove();
            playing.add(m);
            for (Player p : List.of(a, b)) p.playSound(p.getLocation(), Sound.EVENT_RAID_HORN, 0.5f, 1.4f);
            duels.start(KpDuels.KITS.get(kit), false, a, b, finalRound ? 3 : 1);
            if (!duels.busy(a)) { // couldn't start after all (arena taken): try again next second
                playing.remove(m);
                pending.add(0, m);
                return;
            }
        }
        if (pending.isEmpty() && playing.isEmpty()) {
            alive = new ArrayList<>(advanced);
            tell("Round " + round + " results: " + String.join("&8, ", roundLog));
            Bukkit.getScheduler().runTaskLater(hcf, () -> {
                if (state == State.RUNNING) nextRound();
            }, 60L);
            playing.add(new UUID[0]); // placeholder so this block runs once; cleared by nextRound
        }
    }

    private void won(UUID w, UUID l, String how) {
        advanced.add(w);
        roundLog.add("&a" + name(w) + (l == null ? "" : " &7beat &c" + name(l)) + (how == null ? "" : " &8(" + how + ")"));
        if (finalRound) finalist = l;
    }

    /** Called by KpDuels when any match ends. */
    void result(Player a, Player b, Player winner) {
        if (state != State.RUNNING) return;
        for (Iterator<UUID[]> it = playing.iterator(); it.hasNext(); ) {
            UUID[] m = it.next();
            if (m.length < 2) continue;
            boolean same = m[0].equals(a.getUniqueId()) && m[1].equals(b.getUniqueId()) || m[0].equals(b.getUniqueId()) && m[1].equals(a.getUniqueId());
            if (!same) continue;
            it.remove();
            if (winner == null) {
                UUID w = duels.elo(m[0], kit) >= duels.elo(m[1], kit) ? m[0] : m[1];
                won(w, w == m[0] ? m[1] : m[0], "draw, higher Elo goes on");
            } else won(winner.getUniqueId(), winner == a ? b.getUniqueId() : a.getUniqueId(), null);
            return;
        }
    }

    private void crown(UUID w) {
        state = State.IDLE;
        all(EvadeHCF.c("&b&m            &r &6&lPRACTICE CUP CHAMPION &b&m            "));
        tell("&6" + name(w) + " &7won today's " + KpDuels.KITS.get(kit).name() + " &7cup!" + (finalist != null ? " Runner-up: &f" + name(finalist) + "&7." : ""));
        Player wp = Bukkit.getPlayer(w), fp = finalist == null ? null : Bukkit.getPlayer(finalist);
        KpExtras x = duels.kp.extras;
        boolean farmed = x != null && wp != null && fp != null && x.farmed(wp, fp);
        if (farmed) {
            tell("&cNo prizes: the final was between the same network.");
            return;
        }
        duels.kp.statsFile().set("players." + w + ".cup-champion-until", System.currentTimeMillis() + 7L * 24 * 3600_000L);
        duels.kp.statsFile().set("players." + w + ".cup-wins", duels.kp.statsFile().getInt("players." + w + ".cup-wins", 0) + 1);
        if (hcf.eventsMax != null) hcf.eventsMax.kpWin(w, "cup", "Practice Cup");
        if (x != null) {
            x.addCoins(w, 100);
            x.giveKey(w, KpExtras.Key.COMMON, 1);
            if (wp != null) EvadeHCF.msg(wp, "&6Champion tag for 7 days&7, &e+100 coins &7and a &aCommon key&7.");
            if (finalist != null) {
                x.addCoins(finalist, 50);
                if (fp != null) EvadeHCF.msg(fp, "Runner-up prize: &e+50 coins&7.");
            }
            x.save();
        }
        duels.kp.save();
        hcf.getLogger().info("Practice Cup won by " + name(w) + (finalist != null ? " over " + name(finalist) : "") + " (" + kit + ").");
    }

    boolean champion(UUID u) {
        return duels.kp.statsFile().getLong("players." + u + ".cup-champion-until", 0) > System.currentTimeMillis();
    }

    // ---------------------------------------------------------------- command

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        String[] a = e.getMessage().substring(1).trim().split("\\s+");
        String label = a[0].toLowerCase(Locale.ROOT);
        if (label.contains(":")) label = label.substring(label.indexOf(':') + 1);
        if (!label.equals("ptourney") && !label.equals("cup") && !label.equals("practicecup")) return;
        e.setCancelled(true);
        handle(e.getPlayer(), a);
    }

    /** Console (and command blocks): /ptourney open|start|stop|info work with no staff online. Other Practice commands say they're for players. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onConsole(org.bukkit.event.server.ServerCommandEvent e) {
        String[] a = e.getCommand().trim().replaceFirst("^/", "").split("\\s+");
        String label = a[0].toLowerCase(Locale.ROOT);
        if (label.contains(":")) label = label.substring(label.indexOf(':') + 1);
        if (label.equals("ptourney") || label.equals("cup") || label.equals("practicecup")) {
            e.setCancelled(true);
            handle(e.getSender(), a);
        } else if (KpDuels.LABELS.contains(label)) {
            e.setCancelled(true);
            EvadeHCF.bad(e.getSender(), "/" + label + " is a player command (Practice/KitPvP).");
        }
    }

    private void handle(org.bukkit.command.CommandSender s, String[] a) {
        String sub = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "info";
        boolean staff = EvadeHCF.staff(s);
        if ((sub.equals("join") || sub.equals("leave")) && !(s instanceof Player)) {
            EvadeHCF.bad(s, "Only players can join or leave the cup.");
            return;
        }
        if ((sub.equals("open") || sub.equals("start") || sub.equals("stop")) && !staff) {
            EvadeHCF.bad(s, "Only staff can " + sub + " the cup. &f/ptourney join &cto sign up.");
            return;
        }
        Player p = s instanceof Player pl ? pl : null;
        switch (sub) {
            case "join" -> {
                if (state != State.SIGNUP) EvadeHCF.bad(p, "Practice Cup sign-ups aren't open. They open 10 minutes before " + hcf.getConfig().getString("practice-tournament.time", "21:00") + " ET.");
                else if (!entrants.add(p.getUniqueId())) EvadeHCF.msg(p, "You're already in.");
                else {
                    EvadeHCF.msg(p, "You're in the Practice Cup (" + KpDuels.KITS.get(kit).name() + "&7). Be on the KitPvP island when it starts; we'll take you there 1 minute before.");
                    tell("&f" + p.getName() + " &7joined &8(" + entrants.size() + ")");
                }
            }
            case "leave" -> {
                if (state == State.SIGNUP && entrants.remove(p.getUniqueId())) EvadeHCF.msg(p, "You left the Practice Cup.");
                else EvadeHCF.bad(p, "Nothing to leave.");
            }
            case "open" -> {
                // /ptourney open [kit] [minutes] (either order); default today's kit, 5 minutes
                String k = KIT_BY_DAY.get(ZonedDateTime.now(zone()).getDayOfWeek());
                int mins = 5;
                for (int i = 2; i < a.length; i++) {
                    String v = a[i].toLowerCase(Locale.ROOT);
                    if (v.matches("\\d{1,3}")) mins = Math.max(1, Math.min(120, Integer.parseInt(v)));
                    else k = v;
                }
                if (state != State.IDLE) EvadeHCF.bad(s, "A cup is already on (" + state.name().toLowerCase(Locale.ROOT) + ").");
                else if (!KpDuels.KITS.containsKey(k)) EvadeHCF.bad(s, "No kit called &f" + k + "&c. Kits: &f" + String.join(", ", KpDuels.KITS.keySet()));
                else if (open(k, System.currentTimeMillis() + mins * 60_000L, false)) EvadeHCF.msg(s, "Practice Cup opened: " + KpDuels.KITS.get(k).name() + "&7, starts in &f" + mins + " min&7.");
            }
            case "start" -> {
                if (state != State.SIGNUP) EvadeHCF.bad(s, "No cup is taking sign-ups (" + state.name().toLowerCase(Locale.ROOT) + "). &f/ptourney open [kit] [minutes]");
                else {
                    EvadeHCF.msg(s, "Starting the cup now with " + entrants.size() + " signed up.");
                    begin();
                }
            }
            case "stop" -> {
                if (state == State.IDLE) {
                    EvadeHCF.bad(s, "No cup is running.");
                    return;
                }
                state = State.IDLE;
                pending.clear();
                playing.clear();
                tell("The cup was stopped by staff.");
            }
            default -> {
                String k = KpDuels.KITS.get(KIT_BY_DAY.get(ZonedDateTime.now(zone()).getDayOfWeek())).name();
                if (state == State.IDLE) EvadeHCF.msg(s, "Practice Cup: daily at &f" + hcf.getConfig().getString("practice-tournament.time", "21:00") + " ET&7, today " + k + "&7. Kits: Mon NoDebuff, Tue Build UHC, Wed Sumo, Thu Classic, Fri Boxing, Sat Final UHC, Sun Combo.");
                else if (state == State.SIGNUP) EvadeHCF.msg(s, "Sign-ups open (" + entrants.size() + " in). &f/ptourney join");
                else EvadeHCF.msg(s, "Round " + round + (finalRound ? " (final)" : "") + ": " + alive.size() + " players left.");
            }
        }
    }
}
