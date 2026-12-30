package com.evaderaid.guard;

import com.evaderaid.guard.ai.Bench;
import com.evaderaid.guard.ai.Ensemble;
import com.evaderaid.guard.ai.Features;
import com.evaderaid.guard.ai.FightTick;
import com.evaderaid.guard.ai.Model;
import com.evaderaid.guard.ai.Recording;
import com.evaderaid.guard.ai.WindowBuilder;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.util.BoundingBox;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * EvadeAC 1.7.0 Combat AI: our own take on what mlsac.net does, running on the server with no cloud and no fee.
 * <p>
 * Every fight is cut into 2-second windows (40 client ticks, one every second). Each window becomes 21 numbers
 * ({@link Features}) and three small neural networks score it 0..1 for kill aura, trigger bot and aim assist. A
 * window at or above ai.threshold (0.9) is "confident"; an alert needs ai.buffer-windows confident windows (4,
 * at least 2 s apart) inside ai.buffer-seconds (60). Alerts only by default: the three AI checks are in
 * freeze.except and never cancel anything. A confident window also feeds the aim-assist lure, so the invisible
 * lure ghost can confirm it with proof.
 * <p>
 * The fight recorder saves windows to plugins/EvadeAC/ai/recordings so staff can label real fights and run the
 * same benchmark as mlsac.net/benchmark on Evade Network's own players (/guard ai bench), and retrain (/guard ai train).
 */
final class CombatAI implements Listener {
    static final String[] CHECK = {"aiaura", "aitrigger", "aiassist"};
    static final String[] NICE = {"kill aura", "trigger bot", "aim assist"};

    private final EvadeGuard g;
    volatile Ensemble models;
    String modelSource = "built in";
    final File dir, recDir, labelsFile;

    /** Network thread -> main thread events: {type, ms, yaw, pitch, x, y, z, entityId, hasPos, hasRot}. */
    static final int FLY = 0, ATTACK = 1, SWING = 2;

    final class State {
        final ConcurrentLinkedQueue<double[]> in = new ConcurrentLinkedQueue<>();
        final ArrayDeque<FightTick> raw = new ArrayDeque<>();
        final ArrayDeque<Integer> rawTarget = new ArrayDeque<>(); // entity id each raw tick aimed at (-1 none)
        double x, y, z;
        float yaw, pitch;
        boolean hasPos;
        int pendingSwings, pendingTarget = -1;
        boolean pendingAttack;
        int lastTarget = -1;
        long lastTargetAt;
        int sinceWindow;
        long lastRecordAt;
        // results
        volatile double[] last = null; // last window's scores
        volatile long lastAt;
        final ArrayDeque<double[]> windows = new ArrayDeque<>(); // {at, s0, s1, s2}
        final List<ArrayDeque<Long>> confident = List.of(new ArrayDeque<>(), new ArrayDeque<>(), new ArrayDeque<>());
        String lastWhy = "";
        long dampUntil;
        int dampLevel;
        long windowsJudged;
        volatile long turnedAt; // 3.1.0: last time their view turned
    }

    final Map<UUID, State> states = new ConcurrentHashMap<>();
    /** Where every player stood, per server tick, for the last 6 s: {ms, cx, cy, cz, halfW, halfH}. */
    private final Map<Integer, ArrayDeque<double[]>> tracks = new HashMap<>();
    private final ConcurrentLinkedQueue<String> toRecord = new ConcurrentLinkedQueue<>();
    /** Last benchmark text (shown in the menu). */
    volatile String benchText = "", trainText = "";
    volatile Ensemble candidate;
    volatile boolean busy;

    CombatAI(EvadeGuard g) {
        this.g = g;
        dir = new File(g.getDataFolder(), "ai");
        recDir = new File(dir, "recordings");
        recDir.mkdirs();
        labelsFile = new File(dir, "labels.yml");
        loadModels();
        Bukkit.getScheduler().runTaskTimer(g, this::tick, 1L, 1L);
        Bukkit.getScheduler().runTaskTimerAsynchronously(g, this::flushRecordings, 100L, 100L);
        Bukkit.getScheduler().runTaskTimerAsynchronously(g, this::pruneRecordings, 1200L, 72000L);
    }

    void loadModels() {
        File f = new File(dir, "models.txt");
        Ensemble e = null;
        if (f.isFile()) {
            try {
                e = Ensemble.of(Files.readString(f.toPath()));
                if (!e.ready()) e = null;
                else modelSource = "plugins/EvadeAC/ai/models.txt (retrained here)";
            } catch (Exception ex) {
                g.getLogger().warning("ai/models.txt unreadable, using the built-in models: " + ex.getMessage());
            }
        }
        if (e == null) {
            e = Ensemble.builtIn();
            modelSource = "built in";
        }
        models = e;
        if (!e.ready()) g.getLogger().warning("Combat AI: no models found; the AI checks stay off.");
    }

    boolean on() {
        return g.cb("ai.enabled", true) && models != null && models.ready();
    }

    // ================================================================ network thread

    void flying(PData d, boolean pos, boolean rot, double x, double y, double z, float yaw, float pitch) {
        if (!on() || d.bedrock) return;
        State s = states.computeIfAbsent(d.id, k -> new State());
        if (rot) s.turnedAt = System.currentTimeMillis();
        if (s.in.size() > 400) return; // main thread is behind (or not fighting); never grow without bound
        s.in.add(new double[]{FLY, System.currentTimeMillis(), yaw, pitch, x, y, z, -1, pos ? 1 : 0, rot ? 1 : 0});
    }

    void attack(PData d, int entityId) {
        if (!on() || d.bedrock) return;
        State s = states.computeIfAbsent(d.id, k -> new State());
        if (s.in.size() > 400) return;
        s.in.add(new double[]{ATTACK, System.currentTimeMillis(), 0, 0, 0, 0, 0, entityId, 0, 0});
    }

    void swing(PData d) {
        if (!on() || d.bedrock) return;
        State s = states.computeIfAbsent(d.id, k -> new State());
        if (s.in.size() > 400) return;
        s.in.add(new double[]{SWING, System.currentTimeMillis(), 0, 0, 0, 0, 0, -1, 0, 0});
    }

    // ================================================================ main thread

    private int tickNo;

    private void tick() {
        tickNo++;
        if (!on()) {
            states.clear();
            tracks.clear();
            return;
        }
        long now = System.currentTimeMillis();
        // 1.8.1: a packet still in flight when a player quits could re-create their state after onQuit; drop those
        if (tickNo % 200 == 0) states.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
        // 1) every player's hitbox this tick
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            int id = p.getEntityId();
            seen.add(id);
            BoundingBox b = p.getBoundingBox();
            ArrayDeque<double[]> t = tracks.computeIfAbsent(id, k -> new ArrayDeque<>());
            t.addLast(new double[]{now, b.getCenterX(), b.getCenterY(), b.getCenterZ(), b.getWidthX() / 2, b.getHeight() / 2,
                    p.getWorld().getUID().hashCode()});
            while (t.size() > 130) t.pollFirst();
        }
        tracks.keySet().removeIf(k -> !seen.contains(k));
        // 2) turn each fighter's packets into ticks, judge a window every 20 ticks
        for (Player p : Bukkit.getOnlinePlayers()) {
            PData d = g.data(p);
            State s = states.get(p.getUniqueId());
            if (d == null || s == null) continue;
            boolean fighting = now < d.fightUntil;
            double eye = p.getEyeHeight();
            double[] ev;
            int drained = 0;
            while ((ev = s.in.poll()) != null && drained++ < 400) {
                if (!fighting) continue; // drop: only fights are judged
                switch ((int) ev[0]) {
                    case ATTACK -> {
                        s.pendingAttack = true;
                        s.pendingTarget = (int) ev[7];
                        s.lastTarget = (int) ev[7];
                        s.lastTargetAt = (long) ev[1];
                    }
                    case SWING -> s.pendingSwings++;
                    default -> {
                        if (ev[8] == 1) {
                            s.x = ev[4]; s.y = ev[5]; s.z = ev[6];
                            s.hasPos = true;
                        }
                        if (ev[9] == 1) {
                            s.yaw = (float) ev[2];
                            s.pitch = (float) ev[3];
                        }
                        if (!s.hasPos) break;
                        FightTick k = new FightTick();
                        k.t = (long) ev[1];
                        k.yaw = s.yaw;
                        k.pitch = s.pitch;
                        k.ex = s.x; k.ey = s.y + eye; k.ez = s.z;
                        k.attack = s.pendingAttack;
                        k.swings = Math.max(s.pendingSwings, s.pendingAttack ? 1 : 0);
                        k.cx = k.cy = k.cz = Double.NaN;
                        int tgt = s.pendingAttack ? s.pendingTarget : (k.t - s.lastTargetAt < 3000 ? s.lastTarget : -1);
                        s.pendingAttack = false;
                        s.pendingSwings = 0;
                        s.raw.addLast(k);
                        s.rawTarget.addLast(tgt);
                        while (s.raw.size() > 80) {
                            s.raw.pollFirst();
                            s.rawTarget.pollFirst();
                        }
                        s.sinceWindow++;
                    }
                }
            }
            if (!fighting) {
                s.raw.clear();
                s.rawTarget.clear();
                s.sinceWindow = 0;
                continue;
            }
            if (s.sinceWindow >= g.ci("ai.window-step", 20) && s.raw.size() >= 40) {
                s.sinceWindow = 0;
                judge(p, d, s, now);
            }
        }
    }

    private void judge(Player p, PData d, State s, long now) {
        if (g.skip(p, d, "aiaura") && g.skip(p, d, "aitrigger") && g.skip(p, d, "aiassist")) return;
        List<FightTick> all = new ArrayList<>(s.raw);
        List<Integer> tg = new ArrayList<>(s.rawTarget);
        List<FightTick> raw = all.subList(all.size() - 40, all.size());
        List<Integer> rt = tg.subList(tg.size() - 40, tg.size());
        // a stall or a teleport inside the window: not a fair sample
        for (int i = 1; i < raw.size(); i++) if (raw.get(i).t - raw.get(i - 1).t > 180) return;
        if (now - d.lastDisplacement() < 3000) return;
        // the one target of this window: the most attacked
        Map<Integer, Integer> cnt = new HashMap<>();
        for (int i = 0; i < raw.size(); i++) if (raw.get(i).attack) cnt.merge(rt.get(i), 1, Integer::sum);
        int target = -1, best = 0;
        for (var en : cnt.entrySet()) if (en.getValue() > best) { best = en.getValue(); target = en.getKey(); }
        ArrayDeque<double[]> tr = target < 0 ? null : tracks.get(target);
        if (tr == null || tr.size() < 10) return;
        // 3.1.0: somebody who stands there and never looks around only moves when they are hit, so the attacker knows where
        // they go before it happens. That looks like no reaction time at all; such a fight says nothing.
        for (Player o : p.getWorld().getPlayers()) {
            if (o.getEntityId() != target) continue;
            State os = states.get(o.getUniqueId());
            PData od = g.data(o);
            if (od == null || od.bedrock) break; // Bedrock looks are not collected
            if (os == null || now - os.turnedAt > 4000) return;
            break;
        }
        int myWorld = p.getWorld().getUID().hashCode();
        List<double[]> samples = new ArrayList<>();
        for (double[] v : tr) if ((int) v[6] == myWorld) samples.add(v);
        WindowBuilder.Track track = WindowBuilder.of(samples);
        // 3.4.3: neither of them takes a step: a target that stays put needs no tracking, and an even hand looks like a program
        double walked = 0;
        for (int i = 1; i < raw.size(); i++) walked += Math.hypot(raw.get(i).ex - raw.get(i - 1).ex, raw.get(i).ez - raw.get(i - 1).ez);
        for (int i = Math.max(1, samples.size() - 45); i < samples.size(); i++)
            walked += Math.hypot(samples.get(i)[1] - samples.get(i - 1)[1], samples.get(i)[3] - samples.get(i - 1)[3]);
        if (walked < 0.5) return;
        // ticks aimed at another target don't count against them
        List<FightTick> mine = new ArrayList<>(40);
        for (int i = 0; i < raw.size(); i++) {
            FightTick k = raw.get(i).copy();
            if (rt.get(i) != target && rt.get(i) != -1) k.attack = false;
            mine.add(k);
        }
        int ping = Math.max(0, Math.min(1000, d.ping));
        List<FightTick> w = WindowBuilder.build(mine, track, ping);
        if (!Features.usable(w)) return;
        double[] f = Features.compute(w);
        double[] sc = models.score(f);
        s.windowsJudged++;
        s.last = sc;
        s.lastAt = now;
        s.windows.addLast(new double[]{now, sc[0], sc[1], sc[2]});
        while (s.windows.size() > 60) s.windows.pollFirst();
        record(p, d, s, w, now);
        double thr = g.cd("ai.threshold", 0.9);
        for (int i = 0; i < 3; i++) {
            if (sc[i] < thr || g.skip(p, d, CHECK[i])) continue;
            ArrayDeque<Long> q = s.confident.get(i);
            if (!q.isEmpty() && now - q.peekLast() < 2000) continue; // overlapping windows of one moment count once
            q.addLast(now);
            long span = g.cl("ai.buffer-seconds", 60) * 1000L;
            while (!q.isEmpty() && now - q.peekFirst() > span) q.pollFirst();
            if (i != 1) { // aura / assist: let the lure ghost test them (proof-grade, it's what we already have)
                d.aimSus += g.cd("ai.lure-suspicion", 1.0);
                d.aimSusAt = now;
                g.deep.aimSuspect(d, "combat AI " + NICE[i] + " " + String.format(Locale.ROOT, "%.2f", sc[i]));
            }
            int need = g.ci("ai.buffer-windows", 4);
            // 1.8.0: a high or jumpy ping smears the timing the AI reads (reaction delay, hit rhythm). The 1.8.0 soak
            // had 2 fair bots at 160-250 ms ping alerted with 4 windows, so laggy players need more proof first.
            if (d.ping >= g.ci("ai.high-ping-ms", 150)) need = Math.max(need, g.ci("ai.high-ping-buffer-windows", 8));
            if (q.size() >= need) {
                String why = reasons(f, i);
                s.lastWhy = why;
                g.alerts.flag(d, CHECK[i], String.format(Locale.ROOT, "combat AI: %d fight windows in %d s scored %.2f+ for %s (this one %.2f). Signs: %s",
                        q.size(), span / 1000, thr, NICE[i], sc[i], why), 1);
                q.clear();
                if (g.cb("ai.dampen.enabled", false)) {
                    s.dampLevel = Math.min(g.ci("ai.dampen.max-level", 4), s.dampLevel + 1);
                    s.dampUntil = now + g.cl("ai.dampen.seconds", 60) * 1000L;
                }
            }
        }
    }

    /** Plain-English signs, from the features that sit furthest on the program side. */
    static String reasons(double[] f, int kind) {
        List<String> r = new ArrayList<>();
        if (f[8] < 0.03 && f[15] > 2) r.add("never swung at the air (" + Math.round(f[15] * 10) / 10.0 + " hits/s)");
        if (f[5] > 0.95 && f[6] < 0.3) r.add("turned the whole aim error away in one tick, again and again");
        if (f[19] > 0.05) r.add("aim reacted to direction changes with no human delay");
        if (f[18] < 3.0) r.add(String.format(Locale.ROOT, "reaction about %.0f ms after the target moved (hands need 150+)", f[18] * 50));
        if (f[20] > 0.7) r.add("aim pulled toward where the target is now, not where it was a reaction ago");
        if (f[11] < 0.28 && f[15] > 2) r.add(String.format(Locale.ROOT, "hit rhythm too even (spread %.0f%%)", f[11] * 100));
        if (f[2] < 2.5) r.add(String.format(Locale.ROOT, "vertical aim error almost still (%.1f°)", f[2]));
        if (kind == 1 && f[9] > 0.6) r.add("hit on the tick the target slid under the crosshair");
        if (f[12] > 0.2) r.add("hits while not looking at the target");
        if (r.isEmpty()) r.add("the overall pattern (no single sign stands out)");
        return String.join("; ", r.subList(0, Math.min(3, r.size())));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        states.remove(e.getPlayer().getUniqueId());
    }

    /** Optional, off by default (mlsac.net calls it "suppression"): a flagged fighter deals a little less damage. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!g.cb("ai.dampen.enabled", false)) return;
        long now = System.currentTimeMillis();
        if (e.getDamager() instanceof Player a) {
            State s = states.get(a.getUniqueId());
            if (s != null && now < s.dampUntil)
                e.setDamage(e.getDamage() * Math.max(0.5, 1 - g.cd("ai.dampen.per-level", 0.1) * s.dampLevel));
        }
        if (e.getEntity() instanceof Player v) {
            State s = states.get(v.getUniqueId());
            if (s != null && now < s.dampUntil)
                e.setDamage(e.getDamage() * Math.min(1.5, 1 + g.cd("ai.dampen.per-level", 0.1) * s.dampLevel));
        }
    }

    // ================================================================ fight recorder

    private void record(Player p, PData d, State s, List<FightTick> w, long now) {
        if (!g.cb("ai.record.enabled", true)) return;
        if (now - s.lastRecordAt < g.cl("ai.record.every-seconds", 2) * 1000L) return; // half the windows: no overlap
        s.lastRecordAt = now;
        Recording r = new Recording();
        r.label = "unlabeled";
        r.player = p.getName();
        r.client = d.bedrock ? "bedrock" : d.clientVersion;
        r.ping = d.ping;
        r.start = w.get(0).t;
        r.ticks = w;
        toRecord.add(r.encode());
    }

    private void flushRecordings() {
        if (toRecord.isEmpty()) return;
        File f = new File(recDir, LocalDate.now(Alerts.ZONE) + ".txt.gz");
        try (Writer out = new OutputStreamWriter(new GZIPOutputStream(new FileOutputStream(f, true)), StandardCharsets.UTF_8)) {
            String line;
            int n = 0;
            while (n++ < 5000 && (line = toRecord.poll()) != null) out.write(line + "\n"); // count first: never drop a polled line
        } catch (Exception e) {
            g.getLogger().warning("Combat AI recorder: " + e.getMessage());
        }
    }

    private void pruneRecordings() {
        File[] fs = recDir.listFiles((a, b) -> b.endsWith(".txt.gz"));
        if (fs == null) return;
        java.util.Arrays.sort(fs, java.util.Comparator.comparing(File::getName));
        long keepDays = g.cl("ai.record.keep-days", 21), maxMb = g.cl("ai.record.max-mb", 500);
        LocalDate cut = LocalDate.now(Alerts.ZONE).minusDays(keepDays);
        long total = 0;
        for (File f : fs) total += f.length();
        for (File f : fs) {
            boolean old = f.getName().substring(0, 10).compareTo(cut.toString()) < 0;
            if (old || total > maxMb * 1024 * 1024) {
                total -= f.length();
                if (!f.delete()) g.getLogger().warning("Couldn't delete old recording " + f.getName());
            }
        }
    }

    // ================================================================ labels, benchmark, retraining (async)

    /** Labels a player's recorded windows in a time range: legit, killaura, triggerbot or aimassist. */
    synchronized void label(String player, String label, long fromMs, long toMs) throws Exception {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(labelsFile);
        List<String> l = new ArrayList<>(y.getStringList("labels"));
        l.add(player.toLowerCase(Locale.ROOT) + "|" + label + "|" + fromMs + "|" + toMs);
        y.set("labels", l);
        y.save(labelsFile);
    }

    synchronized List<String[]> labels() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(labelsFile);
        List<String[]> out = new ArrayList<>();
        for (String s : y.getStringList("labels")) {
            String[] p = s.split("\\|");
            if (p.length != 4) continue;
            try { // a hand-edited bad line must not break every benchmark and training run
                Long.parseLong(p[2]);
                Long.parseLong(p[3]);
            } catch (NumberFormatException bad) {
                continue;
            }
            out.add(p);
        }
        return out;
    }

    /** Every recorded window that has a label (later labels win). */
    List<Recording> labelled() throws Exception {
        List<String[]> ls = labels();
        List<Recording> out = new ArrayList<>();
        File[] fs = recDir.listFiles((a, b) -> b.endsWith(".txt.gz"));
        if (fs == null) return out;
        for (File f : fs) {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(new GZIPInputStream(new FileInputStream(f)), StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) {
                    Recording r;
                    try {
                        r = Recording.decode(line);
                    } catch (Exception bad) {
                        continue;
                    }
                    if (r == null) continue;
                    String lab = null;
                    for (String[] l : ls)
                        if (l[0].equals(r.player.toLowerCase(Locale.ROOT)) && r.start >= Long.parseLong(l[2]) && r.start <= Long.parseLong(l[3])) lab = l[1];
                    if (lab == null) continue;
                    r.label = lab;
                    r.session = r.player + "@" + f.getName().substring(0, 10);
                    out.add(r);
                }
            } catch (java.io.IOException cut) { // 3.1.0: also a file cut off by a crash; it used to end the whole run
                // the newest gzip member is still being written; what came before it is fine
            }
        }
        return out;
    }

    void bench(java.util.function.Consumer<String> done) {
        if (busy) {
            done.accept("Already busy with a benchmark or training run.");
            return;
        }
        busy = true;
        Bukkit.getScheduler().runTaskAsynchronously(g, () -> {
            String text;
            try {
                List<Recording> l = labelled();
                if (l.isEmpty()) text = "No labelled recordings yet. Label real fights first: /guard ai label <player> <legit|killaura|triggerbot|aimassist> [hours]";
                else {
                    Bench b = new Bench();
                    b.threshold = g.cd("ai.threshold", 0.9);
                    b.bufferWindows = g.ci("ai.buffer-windows", 4);
                    b.bufferSeconds = g.ci("ai.buffer-seconds", 60);
                    b.run(models, l);
                    text = "Benchmark on " + l.size() + " labelled windows from this server (models: " + modelSource + ")\n" + b.table();
                }
                writeReport("bench", text);
            } catch (Exception e) {
                text = "Benchmark failed: " + e;
            }
            benchText = text;
            busy = false;
            String t = text;
            Bukkit.getScheduler().runTask(g, () -> done.accept(t));
        });
    }

    /**
     * Retrains on labelled real fights. 70% of each label's sessions train, 30% test; the new models are only kept
     * as a candidate. Staff apply it with /guard ai train apply, and only if no fair test session would be alerted.
     */
    void train(java.util.function.Consumer<String> done) {
        if (busy) {
            done.accept("Already busy with a benchmark or training run.");
            return;
        }
        busy = true;
        Bukkit.getScheduler().runTaskAsynchronously(g, () -> {
            String text;
            try {
                List<Recording> l = labelled();
                Map<String, List<Recording>> by = new HashMap<>();
                for (Recording r : l) by.computeIfAbsent(Bench.legit(r.label) ? "legit" : r.label, k -> new ArrayList<>()).add(r);
                int fair = by.getOrDefault("legit", List.of()).size();
                if (fair < g.ci("ai.train.min-fair-windows", 300)) {
                    text = "Not enough labelled fair fights to retrain safely: " + fair + " windows, need " + g.ci("ai.train.min-fair-windows", 300) + ".";
                } else {
                    List<Recording> train = new ArrayList<>(), test = new ArrayList<>();
                    for (Recording r : l) (Math.floorMod(r.session.hashCode(), 10) < 7 ? train : test).add(r);
                    Ensemble cand = new Ensemble();
                    StringBuilder sb = new StringBuilder();
                    List<double[]> fairX = new ArrayList<>();
                    for (Recording r : train) if (Bench.legit(r.label) && Features.usable(r.ticks)) fairX.add(Features.compute(r.ticks));
                    for (String kind : Ensemble.KINDS) {
                        List<double[]> x = new ArrayList<>(fairX);
                        List<Integer> y = new ArrayList<>();
                        for (int i = 0; i < fairX.size(); i++) y.add(0);
                        int pos = 0;
                        for (Recording r : train)
                            if (r.label.equals(kind) && Features.usable(r.ticks)) {
                                x.add(Features.compute(r.ticks));
                                y.add(1);
                                pos++;
                            }
                        if (pos < g.ci("ai.train.min-cheat-windows", 40)) {
                            cand.models.put(kind, models.models.get(kind)); // keep the current one
                            sb.append(kind).append(": kept the current model (only ").append(pos).append(" labelled windows)\n");
                            continue;
                        }
                        Model m = Model.train(kind, x, y, 20, 80, 42);
                        m.calibrate(fairX, g.cd("ai.threshold", 0.9), 0.002);
                        m.note = "retrained on this server's fights: " + fairX.size() + " fair, " + pos + " " + kind;
                        cand.models.put(kind, m);
                        sb.append(kind).append(": retrained on ").append(fairX.size()).append(" fair + ").append(pos).append(" cheat windows\n");
                    }
                    Bench now = new Bench(), next = new Bench();
                    now.run(models, test);
                    next.run(cand, test);
                    var fairNext = next.rows.get("legit");
                    boolean safe = fairNext == null || fairNext.sessionsAlerted() == 0;
                    candidate = safe ? cand : null;
                    text = sb + "\nTest fights the models never saw:\nCURRENT\n" + now.table() + "CANDIDATE\n" + next.table()
                            + (safe ? "No fair test player would be alerted. Apply with /guard ai train apply" : "A fair test player would be alerted: candidate thrown away.");
                }
                writeReport("train", text);
            } catch (Exception e) {
                text = "Training failed: " + e;
            }
            trainText = text;
            busy = false;
            String t = text;
            Bukkit.getScheduler().runTask(g, () -> done.accept(t));
        });
    }

    String apply() {
        Ensemble c = candidate;
        if (c == null) return "No candidate. Run /guard ai train first.";
        try {
            File f = new File(dir, "models.txt");
            File old = new File(dir, "models.txt.old");
            if (f.isFile()) Files.copy(f.toPath(), old.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            Files.writeString(f.toPath(), c.toText());
        } catch (Exception e) {
            return "Couldn't save: " + e.getMessage();
        }
        models = c;
        candidate = null;
        modelSource = "plugins/EvadeAC/ai/models.txt (retrained here)";
        return "New models live. The old ones are in ai/models.txt.old; /guard ai reset goes back to the built-in ones.";
    }

    String reset() {
        File f = new File(dir, "models.txt");
        if (f.isFile() && !f.renameTo(new File(dir, "models.txt.reset-" + System.currentTimeMillis())))
            return "Couldn't move ai/models.txt away.";
        loadModels();
        return "Back on the built-in models.";
    }

    private void writeReport(String kind, String text) {
        try {
            Files.writeString(new File(dir, kind + "-" + LocalDate.now(Alerts.ZONE) + ".txt").toPath(), text);
        } catch (Exception ignored) {
        }
    }

    int recordedFiles() {
        File[] fs = recDir.listFiles((a, b) -> b.endsWith(".txt.gz"));
        return fs == null ? 0 : fs.length;
    }

    long recordedBytes() {
        File[] fs = recDir.listFiles((a, b) -> b.endsWith(".txt.gz"));
        long t = 0;
        if (fs != null) for (File f : fs) t += f.length();
        return t;
    }
}
