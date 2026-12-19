package com.evaderaid.guard.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One saved fight window, one line of text (EvadeAC 1.7.0 fight recorder). Staff label recordings ("legit",
 * "killaura", "triggerbot", "aimassist") so the benchmark can be run on real Evade Network fights and the models
 * can be retrained on them.
 * <pre>W|label|player|client|ping|startMs|t,yaw,pitch,ex,ey,ez,cx,cy,cz,hw,hh,attack,swings[,bx,by,bz];...</pre>
 * Times inside a window are stored relative to its start.
 */
public final class Recording {
    public String label, player, client;
    public int ping;
    public long start;
    public List<FightTick> ticks = new ArrayList<>();
    /** Groups windows from the same fight session (for per-recording coverage). Not saved; set from player+date. */
    public String session = "";

    public String encode() {
        StringBuilder s = new StringBuilder(64 + ticks.size() * 64);
        s.append("W|").append(clean(label)).append('|').append(clean(player)).append('|').append(clean(client)).append('|')
                .append(ping).append('|').append(start).append('|');
        boolean first = true;
        for (FightTick k : ticks) {
            if (!first) s.append(';');
            first = false;
            s.append(k.t - start).append(',').append(f(k.yaw)).append(',').append(f(k.pitch)).append(',')
                    .append(f(k.ex)).append(',').append(f(k.ey)).append(',').append(f(k.ez)).append(',');
            if (k.hasTarget()) s.append(f(k.cx)).append(',').append(f(k.cy)).append(',').append(f(k.cz)).append(',').append(f(k.hw)).append(',').append(f(k.hh));
            else s.append("n,n,n,n,n");
            s.append(',').append(k.attack ? 1 : 0).append(',').append(k.swings);
            if (k.hasTruth()) s.append(',').append(f(k.bx)).append(',').append(f(k.by)).append(',').append(f(k.bz));
        }
        return s.toString();
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('|', '/').replace('\n', ' ');
    }

    private static String f(double v) {
        return String.format(Locale.ROOT, "%.3f", v);
    }

    public static Recording decode(String line) {
        String[] p = line.split("\\|", 7);
        if (p.length < 7 || !p[0].equals("W")) return null;
        Recording r = new Recording();
        r.label = p[1];
        r.player = p[2];
        r.client = p[3];
        r.ping = Integer.parseInt(p[4]);
        r.start = Long.parseLong(p[5]);
        for (String t : p[6].split(";")) {
            String[] v = t.split(",");
            if (v.length < 13) continue;
            FightTick k = new FightTick();
            k.t = r.start + Long.parseLong(v[0]);
            k.yaw = Float.parseFloat(v[1]);
            k.pitch = Float.parseFloat(v[2]);
            k.ex = Double.parseDouble(v[3]);
            k.ey = Double.parseDouble(v[4]);
            k.ez = Double.parseDouble(v[5]);
            if (v[6].equals("n")) k.cx = k.cy = k.cz = Double.NaN;
            else {
                k.cx = Double.parseDouble(v[6]);
                k.cy = Double.parseDouble(v[7]);
                k.cz = Double.parseDouble(v[8]);
                k.hw = Double.parseDouble(v[9]);
                k.hh = Double.parseDouble(v[10]);
            }
            k.attack = v[11].equals("1");
            k.swings = Integer.parseInt(v[12]);
            if (v.length >= 16) {
                k.bx = Double.parseDouble(v[13]);
                k.by = Double.parseDouble(v[14]);
                k.bz = Double.parseDouble(v[15]);
            } else k.bx = k.by = k.bz = Double.NaN;
            r.ticks.add(k);
        }
        return r;
    }
}
