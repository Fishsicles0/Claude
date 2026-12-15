package com.evaderaid.guard;

import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Everything EvadeGuard remembers about one online player. Main thread only, except the fields marked volatile. */
final class PData {
    final UUID id;
    final String name;
    final boolean bedrock;

    PData(UUID id, String name) {
        this.id = id;
        this.name = name;
        this.bedrock = id.getMostSignificantBits() == 0; // Floodgate gives Bedrock players 00000000-0000-0000-... ids
    }

    // ---------------------------------------------------------------- position history (for lag-compensated hits)
    record Snap(long at, String world, BoundingBox box) {}

    /** The last ~1.5 s of this player's hitbox, one entry per tick. */
    final ArrayDeque<Snap> history = new ArrayDeque<>();

    // ---------------------------------------------------------------- violation levels
    final Map<String, Double> vl = new HashMap<>();
    final Map<String, Long> lastFlag = new HashMap<>();
    final Map<String, Long> lastAlert = new HashMap<>();
    final Map<String, Integer> buffer = new HashMap<>();
    final Map<String, Long> bufferAt = new HashMap<>();

    /** Adds to a check's buffer (forgotten after 20 s) and returns the new count. */
    int buffer(String check, long now) {
        if (now - bufferAt.getOrDefault(check, 0L) > 20_000) buffer.put(check, 0);
        bufferAt.put(check, now);
        return buffer.merge(check, 1, Integer::sum);
    }

    // ---------------------------------------------------------------- grace periods
    long teleportAt, velocityAt, attackedAt, respawnAt, worldAt, joinAt, damageAt, glideAt, vehicleAt;
    double velocityH; // horizontal size of the last knockback

    // ---------------------------------------------------------------- movement
    int airMoves, hoverMoves, groundSpoofs;
    double lastDy;
    final ArrayDeque<double[]> moves = new ArrayDeque<>(); // {time, horizontal distance}
    long groundAt; // last time we saw real ground under them
    double maxFall; // highest fall distance since last real ground

    // knockback being watched
    Vector kbVel;
    long kbAt;
    double kbMoved;
    int kbMoves;
    double kbStartX, kbStartZ;

    // ---------------------------------------------------------------- combat
    final ArrayDeque<long[]> hits = new ArrayDeque<>(); // {time, target entity id}
    long digAt, placeAt, interactAt;
    volatile boolean digging, inVehicle;
    volatile int ping;
    long lastAirAt;

    long airFreeSince(long now) {
        return now - lastAirAt;
    }

    // clicks counted on the main thread, per second
    int cpsTick;
    long cpsWindow;
    int lastCps;

    // clicks timed on the network thread (packetevents)
    volatile long lastSwingNs;
    final long[] gaps = new long[40];
    volatile int gapCount, gapPos;

    // timer (packetevents, network thread)
    volatile long timerLast;
    volatile double timerBalance;

    // ---------------------------------------------------------------- blocks
    long breakTick;
    int breaksThisTick;
    final ArrayDeque<Long> places = new ArrayDeque<>();
    final Map<Long, Long> digStart = new HashMap<>(); // block key -> time started
    long lastStealAt;
    int stealStreak;

    // ---------------------------------------------------------------- staff
    long exemptUntil;
    boolean debugTo; // set on the staff member watching
    UUID debugTarget;
}
