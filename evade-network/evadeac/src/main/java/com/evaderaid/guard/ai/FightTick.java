package com.evaderaid.guard.ai;

/**
 * One client tick of a fight, as the server received it (EvadeAC 1.7.0 combat AI).
 * <p>
 * The rotation is the one sent with this tick's movement packet; an attack that arrived before that packet belongs
 * to this tick, because the game aims a hit with the rotation it sends right after it (lesson from the Dec 16 live
 * false alarms). The target box is where the target stood on the attacker's screen: its server position from
 * (receipt time - ping - interpolation), picked by {@link WindowBuilder}.
 */
public final class FightTick {
    public long t;                 // ms the server received the movement packet
    public float yaw, pitch;
    public double ex, ey, ez;      // eye position
    public double cx, cy, cz;      // target box centre (as the attacker saw it), NaN if no target this tick
    public double hw, hh;          // target box half width / half height
    public double bx, by, bz;      // target centre at (receipt - ping) with NO fitted delay: for reaction timing only
    public boolean attack;         // attacked the target in this tick
    public int swings;             // arm swings in this tick (attacks swing too)

    public boolean hasTruth() {
        return !Double.isNaN(bx);
    }

    public boolean hasTarget() {
        return !Double.isNaN(cx);
    }

    public FightTick copy() {
        FightTick c = new FightTick();
        c.t = t; c.yaw = yaw; c.pitch = pitch; c.ex = ex; c.ey = ey; c.ez = ez; c.cx = cx; c.cy = cy; c.cz = cz;
        c.hw = hw; c.hh = hh; c.bx = bx; c.by = by; c.bz = bz; c.attack = attack; c.swings = swings;
        return c;
    }
}
