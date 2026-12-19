package com.evaderaid.guard.ai;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The three combat models together (EvadeAC 1.7.0): kill aura, trigger bot, aim assist. */
public final class Ensemble {
    public static final String[] KINDS = {"killaura", "triggerbot", "aimassist"};
    public final Map<String, Model> models = new LinkedHashMap<>();

    public static Ensemble of(String text) {
        Ensemble e = new Ensemble();
        for (Model m : Model.parse(text)) e.models.put(m.name, m);
        return e;
    }

    /** The models shipped inside the jar (trained by the offline benchmark, see README). */
    public static Ensemble builtIn() {
        try (InputStream in = Ensemble.class.getResourceAsStream("/ai/models.txt")) {
            if (in == null) return new Ensemble();
            return of(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (Exception e) {
            return new Ensemble();
        }
    }

    public boolean ready() {
        for (String k : KINDS) if (!models.containsKey(k)) return false;
        return true;
    }

    /** Scores in KINDS order, or null if the window can't be judged. */
    public double[] score(List<FightTick> w) {
        if (!ready() || !Features.usable(w)) return null;
        return score(Features.compute(w));
    }

    public double[] score(double[] f) {
        double[] s = new double[KINDS.length];
        for (int i = 0; i < KINDS.length; i++) s[i] = models.get(KINDS[i]).score(f);
        return s;
    }

    public String toText() {
        StringBuilder s = new StringBuilder("# EvadeAC combat models: features " + String.join(",", Features.NAMES) + "\n");
        for (Model m : models.values()) s.append(m.toText());
        return s.toString();
    }
}
