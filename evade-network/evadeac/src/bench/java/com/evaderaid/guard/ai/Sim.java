package com.evaderaid.guard.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Synthetic 1v1 fights for training and benchmarking the combat models offline (EvadeAC 1.7.0).
 * <p>
 * A fair player is a hand on a mouse: a reaction delay, partial corrections, tremor that grows with speed, ballistic
 * flicks, a sensitivity grid, spam clicking (swings at the air count) and the network in between (ping, jitter,
 * entity interpolation). Cheats are the same fight with the aim and/or the clicking replaced by a program. Kinds
 * marked "test only" are never trained on, like the unseen client families on mlsac.net/benchmark.
 */
public final class Sim {
    public enum Kind {
        LEGIT_CASUAL, LEGIT_SKILLED, LEGIT_TRYHARD, LEGIT_CAREFUL, LEGIT_LAGGY, LEGIT_JITTER,
        AURA_LOCK, AURA_SMOOTH, AURA_BEZIER /*test only*/, AURA_LAZY /*test only*/,
        TRIGGER_FAST, TRIGGER_HUMANISED /*test only*/,
        ASSIST_STRONG, ASSIST_LIGHT /*test only*/;

        public boolean legit() {
            return name().startsWith("LEGIT");
        }

        public String family() {
            if (legit()) return "legit";
            if (name().startsWith("AURA")) return "killaura";
            if (name().startsWith("TRIGGER")) return "triggerbot";
            return "aimassist";
        }

        public boolean testOnly() {
            return this == AURA_BEZIER || this == AURA_LAZY || this == TRIGGER_HUMANISED || this == ASSIST_LIGHT;
        }
    }

    final Random r;
    final Kind kind;
    // the hand
    double react, predict, gainY, gainP, momentum, tremor, flickAt, sens, step, aimY, clickCps, clickCv, clickOnTarget, careful;
    int pingMs, interpMs;
    // the program
    double cheatGain, cheatNoise, cheatMax, cheatFov, cheatCps, triggerDelay, triggerMiss, assist;

    public Sim(Kind kind, long seed) {
        this.kind = kind;
        r = new Random(seed);
        boolean skilled = kind == Kind.LEGIT_SKILLED || kind == Kind.LEGIT_TRYHARD;
        react = skilled ? u(2.2, 3.6) : u(2.8, 5.0);               // ticks of reaction delay (110-250 ms)
        predict = u(0.2, skilled ? 0.9 : 0.6);                     // how much of the target's motion they lead
        gainY = skilled ? u(0.35, 0.6) : u(0.18, 0.45);           // share of the seen error corrected per tick
        gainP = gainY * u(0.4, 0.9);
        momentum = u(0.15, 0.45);
        tremor = skilled ? u(0.25, 0.7) : u(0.4, 1.3);            // degrees
        flickAt = u(18, 35);
        sens = u(0.15, 1.0);
        double f = sens * 0.6 + 0.2;
        step = f * f * f * 8 * 0.15;
        aimY = u(-0.35, 0.45);
        clickCps = switch (kind) {
            case LEGIT_JITTER -> u(13, 19);
            case LEGIT_TRYHARD -> u(10, 16);
            case LEGIT_CAREFUL -> u(4, 8);
            default -> u(6, 13);
        };
        clickCv = kind == Kind.LEGIT_JITTER ? u(0.15, 0.35) : u(0.2, 0.5);
        clickOnTarget = kind == Kind.LEGIT_CAREFUL ? u(0.6, 0.9) : u(0.0, 0.35); // clicks only when they see it under the crosshair
        careful = kind == Kind.LEGIT_CAREFUL ? 1 : 0;
        pingMs = kind == Kind.LEGIT_LAGGY ? (int) u(150, 320) : (int) u(15, 140);
        interpMs = (int) u(50, 110);
        switch (kind) {
            case AURA_LOCK -> { cheatGain = 1; cheatNoise = u(0, 1.2); cheatMax = 180; cheatFov = 360; cheatCps = u(8, 14); }
            case AURA_SMOOTH -> { cheatGain = u(0.45, 0.9); cheatNoise = u(0.5, 2.0); cheatMax = u(20, 60); cheatFov = u(90, 360); cheatCps = u(7, 13); }
            case AURA_BEZIER -> { cheatGain = u(0.3, 0.6); cheatNoise = u(1.0, 2.5); cheatMax = u(15, 40); cheatFov = u(120, 360); cheatCps = u(8, 12); }
            case AURA_LAZY -> { cheatGain = u(0.6, 1.0); cheatNoise = u(0.5, 1.5); cheatMax = 90; cheatFov = 360; cheatCps = u(9, 13); }
            case TRIGGER_FAST -> { triggerDelay = u(0, 1.2); triggerMiss = 0; cheatCps = u(8, 14); }
            case TRIGGER_HUMANISED -> { triggerDelay = u(1, 3); triggerMiss = u(0.05, 0.2); cheatCps = u(7, 12); }
            case ASSIST_STRONG -> { assist = u(0.18, 0.45); cheatFov = u(30, 70); }
            case ASSIST_LIGHT -> { assist = u(0.08, 0.2); cheatFov = u(25, 50); }
            default -> {}
        }
    }

    double u(double a, double b) {
        return a + r.nextDouble() * (b - a);
    }

    /** One fight of the given length; returns the server's windows (40 ticks, 20 apart) as recordings. */
    public List<Recording> fight(int ticks, String session, String label) {
        // server truth for both players, per tick
        double[][] me = new double[ticks][3], tg = new double[ticks][3];
        double ang = u(0, 360), dist = u(2.4, 3.6), angV = 0, distV = 0, jump = 0, jy = 0;
        double mx = 0, mz = 0, mvx = 0, mvz = 0;
        int strafeLeft = 0;
        double strafeDir = 1;
        for (int t = 0; t < ticks; t++) {
            if (strafeLeft-- <= 0) {
                strafeLeft = (int) u(5, 30);
                strafeDir = r.nextBoolean() ? 1 : -1;
                if (r.nextDouble() < 0.2) strafeDir = 0;
            }
            angV += (strafeDir * u(3, 9) / Math.max(1.5, dist) * 3 - angV) * 0.35;
            ang += angV;
            distV += ((u(2.2, 3.8) - dist) * 0.1 - distV) * 0.3 + r.nextGaussian() * 0.03;
            dist = Math.max(1.6, Math.min(5.5, dist + distV));
            if (jump <= 0 && r.nextDouble() < 0.04) jump = 12;
            if (jump > 0) {
                double k = 12 - jump;
                jy = Math.max(0, 0.42 * k - 0.04 * k * k); // rough jump arc
                jump--;
            } else jy = 0;
            mvx += (r.nextGaussian() * 0.08 - mvx) * 0.2;
            mvz += (r.nextGaussian() * 0.08 - mvz) * 0.2;
            mx += mvx;
            mz += mvz;
            me[t] = new double[]{mx, 64, mz};
            double a = Math.toRadians(ang);
            tg[t] = new double[]{mx + Math.sin(a) * dist, 64 + jy, mz + Math.cos(a) * dist};
        }
        double hw = 0.3, hh = 0.9;
        List<double[]> history = new ArrayList<>();
        for (int t = 0; t < ticks; t++) history.add(new double[]{t * 50L, tg[t][0], tg[t][1] + hh, tg[t][2], hw, hh});
        WindowBuilder.Track server = WindowBuilder.of(history);

        // the attacker's client: sees the target (ping/2 + interpolation) late
        List<FightTick> raw = new ArrayList<>();
        double yaw = Geo.yawTo(tg[0][0] - me[0][0], tg[0][2] - me[0][2]) + u(-20, 20), pitch = u(5, 20);
        double wy = 0, wp = 0, carryY = 0, carryP = 0;
        double[] seenYaw = new double[ticks], seenPitch = new double[ticks];
        double nextClick = 0, nextCheatAtk = 0, aimOff = 0;
        int flick = 0;
        double flickPerTick = 0, flickPitch = 0;
        int lastTriggerEnter = -100, distract = 0;
        boolean prevBox = false;
        for (int t = 0; t < ticks; t++) {
            long clientMs = t * 50L;
            double[] seen = server.at(clientMs - pingMs / 2 - interpMs);
            if (seen == null) seen = new double[]{tg[0][0], tg[0][1] + hh, tg[0][2], hw, hh};
            double ex = me[t][0], ey = me[t][1] + 1.62, ez = me[t][2];
            aimOff += (r.nextGaussian() * 0.08 - aimOff * 0.05);
            aimOff = Math.max(-0.5, Math.min(0.6, aimOff));
            double tyAim = seen[1] + aimY * hh + aimOff * hh;
            seenYaw[t] = Geo.yawTo(seen[0] - ex, seen[2] - ez);
            seenPitch[t] = Geo.pitchTo(seen[0] - ex, tyAim - ey, seen[2] - ez);

            // ---- the hand
            double dY, dP;
            int rt = (int) Math.floor(react), rt2 = rt + 1;
            double fr = react - rt;
            double py = lerpAngle(seenYaw[Math.max(0, t - rt)], seenYaw[Math.max(0, t - rt2)], fr);
            double pp = seenPitch[Math.max(0, t - rt)] * (1 - fr) + seenPitch[Math.max(0, t - rt2)] * fr;
            double vy = t - rt - 1 >= 0 ? Geo.wrap(seenYaw[Math.max(0, t - rt)] - seenYaw[Math.max(0, t - rt - 1)]) : 0;
            py += vy * react * predict;
            double errY = Geo.wrap(py - yaw), errP = pp - pitch;
            if (distract > 0) {
                distract--;
                errY *= 0.1;
                errP *= 0.1;
            } else if (r.nextDouble() < 0.006) distract = (int) u(4, 14);
            if (flick > 0) {
                dY = flickPerTick * (0.6 + 0.8 * Math.sin(Math.PI * (flick - 0.5) / 4.0));
                dP = flickPitch;
                flick--;
            } else if (Math.abs(errY) > flickAt && r.nextDouble() < 0.7) {
                flick = (int) u(3, 6);
                flickPerTick = errY * u(0.85, 1.08) / flick;
                flickPitch = errP * u(0.5, 1.0) / flick;
                dY = flickPerTick * 0.5;
                dP = flickPitch;
            } else {
                dY = gainY * errY + momentum * wy;
                dP = gainP * errP + momentum * 0.5 * wp;
            }
            double sp = Math.hypot(dY, dP);
            dY += r.nextGaussian() * tremor * (1 + sp * 0.06);
            dP += r.nextGaussian() * tremor * 0.6 * (1 + sp * 0.04);

            // ---- the program
            double needY = Geo.wrap(Geo.yawTo(seen[0] - ex, seen[2] - ez) - yaw);
            double needP = Geo.pitchTo(seen[0] - ex, tyAim - ey, seen[2] - ez) - pitch;
            switch (kind) {
                case AURA_LOCK, AURA_SMOOTH -> {
                    if (Math.abs(needY) <= cheatFov / 2) {
                        dY = clamp(needY * cheatGain, cheatMax) + r.nextGaussian() * cheatNoise;
                        dP = clamp(needP * cheatGain, cheatMax) + r.nextGaussian() * cheatNoise * 0.5;
                    }
                }
                case AURA_BEZIER -> {
                    double g = cheatGain * (0.7 + 0.6 * Math.abs(Math.sin(t * 0.37)));
                    dY = clamp(needY * g, cheatMax) + r.nextGaussian() * cheatNoise + 0.4 * wy;
                    dP = clamp(needP * g * 0.7, cheatMax) + r.nextGaussian() * cheatNoise * 0.4;
                }
                case AURA_LAZY -> {
                    if (Math.abs(needY) > 12) dY = clamp(needY * cheatGain, cheatMax) + r.nextGaussian() * cheatNoise;
                    if (Math.abs(needP) > 8) dP = needP * cheatGain;
                }
                case ASSIST_STRONG, ASSIST_LIGHT -> {
                    if (Math.abs(needY) < cheatFov / 2) {
                        dY += assist * needY;
                        if (kind == Kind.ASSIST_STRONG) dP += assist * 0.6 * needP;
                    }
                }
                default -> {}
            }
            // the sensitivity grid (cheats with "GCD fix" round too; it hides nothing from these features)
            carryY += dY;
            carryP += dP;
            double qY = Math.round(carryY / step) * step, qP = Math.round(carryP / step) * step;
            carryY -= qY;
            carryP -= qP;
            wy = qY;
            wp = qP;
            yaw = yaw + qY;
            pitch = Math.max(-90, Math.min(90, pitch + qP));

            // ---- clicks (the client decides a hit with ITS view of the target)
            FightTick k = new FightTick();
            k.yaw = (float) yaw;
            k.pitch = (float) pitch;
            k.ex = ex; k.ey = ey; k.ez = ez;
            k.cx = seen[0]; k.cy = seen[1]; k.cz = seen[2]; k.hw = hw; k.hh = hh;
            boolean onTarget = Geo.inBox(k, 0.1, 3.0);
            boolean entered = onTarget && !prevBox;
            prevBox = onTarget;
            if (entered) lastTriggerEnter = t;
            boolean click = false;
            boolean aura = kind.family().equals("killaura");
            boolean trigger = kind.family().equals("triggerbot");
            if (aura) {
                if (t >= nextCheatAtk && Geo.distance(k) <= 3.6) {
                    click = true;
                    nextCheatAtk = t + 20.0 / cheatCps * u(0.6, 1.4);
                }
            } else if (trigger) {
                if (onTarget && t - lastTriggerEnter >= Math.round(triggerDelay) && t >= nextCheatAtk) {
                    click = true;
                    nextCheatAtk = t + 20.0 / cheatCps * u(0.7, 1.3);
                }
                if (!onTarget && triggerMiss > 0 && r.nextDouble() < triggerMiss * 0.3) click = true;
            } else {
                boolean engaged = Math.abs(Geo.yawError(k)) < 40 && Geo.distance(k) < 4.5;
                if (engaged && t >= nextClick) {
                    if (r.nextDouble() < clickOnTarget) {
                        // waits until they see it under the crosshair, after a human reaction
                        if (onTarget && t - lastTriggerEnter >= u(2.5, 6)) click = true;
                    } else click = true;
                    if (click) {
                        double mean = 20.0 / clickCps;
                        double sg = Math.sqrt(Math.log(1 + clickCv * clickCv));
                        nextClick = t + Math.max(0.4, mean * Math.exp(r.nextGaussian() * sg - sg * sg / 2));
                    }
                }
            }
            if (click) {
                k.swings = 1;
                if (aura) k.attack = Geo.distance(k) <= 3.6 && (kind != Kind.AURA_LAZY ? true : Geo.inBox(k, 0.4, 4)) && (Geo.inBox(k, 0.6, 4) || cheatFov >= 180);
                else k.attack = onTarget;
            }
            // server receipt
            k.t = clientMs + pingMs / 2 + (long) (r.nextGaussian() * 6);
            k.cx = k.cy = k.cz = Double.NaN;
            raw.add(k);
        }
        // the server cuts windows and puts the target where it thinks they saw it
        List<Recording> out = new ArrayList<>();
        int measuredPing = (int) Math.max(1, pingMs * u(0.85, 1.15));
        for (int s = 0; s + 40 <= ticks; s += 20) {
            List<FightTick> win = WindowBuilder.build(raw.subList(s, s + 40), server, measuredPing);
            Recording rec = new Recording();
            rec.label = label;
            rec.player = session;
            rec.session = session;
            rec.client = "sim";
            rec.ping = measuredPing;
            rec.start = win.get(0).t;
            rec.ticks = win;
            out.add(rec);
        }
        return out;
    }

    static double clamp(double v, double m) {
        return Math.max(-m, Math.min(m, v));
    }

    static double lerpAngle(double a, double b, double f) {
        return a + Geo.wrap(b - a) * f;
    }
}
