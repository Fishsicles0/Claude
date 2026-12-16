package com.evaderaid.guard;

import org.bukkit.Location;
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

    // ---------------------------------------------------------------- 1.1.0 (network thread unless noted)
    // knockback, timed with a ping right after the velocity packet
    final java.util.concurrent.ConcurrentHashMap<Integer, double[]> kbPings = new java.util.concurrent.ConcurrentHashMap<>();
    volatile double[] kbArmed; // velocity the client has now certainly received {vx, vy, vz}
    double lastX, lastY, lastZ;
    boolean hasPos;
    final ArrayDeque<Double> kbRatios = new ArrayDeque<>(); // main thread
    final ArrayDeque<Double> kbSizes = new ArrayDeque<>();
    // rotations
    float lastYaw, lastPitch;
    boolean hasRot;
    final double[] pitchSteps = new double[40];
    int pitchStepN;
    final double[] turn = new double[8];
    int turnN, turnTicks;
    double turnYaw;
    boolean turnPitchMoved;
    volatile long fightUntil; // main thread sets, network thread reads
    volatile double aimSus; // suspicion from aim stats (never flags by itself)
    volatile String aimWhy = "";
    long aimSusAt;
    final long[] gapHist = new long[120];
    int gapHistPos, gapHistN;
    // main thread
    final ArrayDeque<Double> edge = new ArrayDeque<>();
    int lookTarget = -1;
    long lookEnterTick;
    final ArrayDeque<long[]> attacks = new ArrayDeque<>(); // {time, entered-this-tick 0/1}
    final ArrayDeque<Long> swings = new ArrayDeque<>();
    final ArrayDeque<float[]> pitchTicks = new ArrayDeque<>(); // last ticks' pitch
    final ArrayDeque<long[]> snapPlaces = new ArrayDeque<>(); // {tick placed}
    long containerOpenAt;
    int invMoves;
    org.bukkit.Location invLast;
    long totemPopAt, armorBreakAt;
    long lureAt;
    final ArrayDeque<Long> lurePulls = new ArrayDeque<>();
    int baitMined; // underground blocks mined since the last bait
    final ArrayDeque<Long> baitFound = new ArrayDeque<>();

    // ---------------------------------------------------------------- staff
    long exemptUntil;
    boolean debugTo; // set on the staff member watching
    UUID debugTarget;

    // ---------------------------------------------------------------- 1.2.0 EvadeKit pack (Kit.java). Network-thread fields are volatile.
    volatile boolean kSprint;            // sprinting, as the client last told us (entity action packets)
    volatile double kLastH, kPrevH, kKsArm; // last two horizontal moves, and the move before a sprint hit
    volatile long kVelPkt;                // nanoTime we last sent them their own knockback
    final ArrayDeque<double[]> kSprintHits = new ArrayDeque<>(); // ratios after sprint hits (network thread only)
    volatile int kWinOpen = 0, kWinClosed = -1; // container id the server has open / last closed by the server
    volatile long kWinClosedAt;           // nanoTime
    volatile boolean kDig;                // holding a block break (not insta-break, not finished/aborted)
    volatile long kDigAt;
    long kBurstStart, kBurstLast; int kBurstCount; // fake lag (network thread)
    final ArrayDeque<Long> kBursts = new ArrayDeque<>();
    final ArrayDeque<double[]> kWeb = new ArrayDeque<>(); // horizontal moves while in cobweb (main thread)
    Location kWebLast;
    int kOmni, kOmniTicks;
    boolean kBrandChecked;
    // 1.3.0 miss cooldown (network thread): client ticks counted by CLIENT_TICK_END
    int mTick, mMissTick = -100, mDigTick = -100;
    boolean mSwing, mAttack, mUse, mDigStart;
    final ArrayDeque<Long> mViol = new ArrayDeque<>();
    volatile boolean mSurvival;
    long randomLureAt;
    // 1.3.1 kill aura "post" order (network thread)
    boolean pFlying, pTeleport, pLegacyPending;
    long pLastFly;
    /** 1.4.1: true once we know the client runs the server version (no ViaVersion/ViaRewind translation). */
    volatile boolean nativeClient, legacyClient;
    volatile String clientVersion = "?";
    // W-Tap (network thread) and Auto Pot (main thread)
    long wTick, wAtkTick, wStopTick;
    int wStopDelay;
    boolean wArm, wStopArm;
    final ArrayDeque<Integer> wSamples = new ArrayDeque<>();
    long potAt, slotAt;
    float potPrevPitch;
    boolean potSwapIn, potSwapBack, potSnapDown, potSnapBack;
    volatile long pProvenUntil;
    boolean pSprintPkt;
    final ArrayDeque<Long> sViol = new ArrayDeque<>();
    org.bukkit.util.Vector prevDir; // rotation before the latest move
    double jrVy;
    long jrAt;
    final ArrayDeque<Boolean> jrHits = new ArrayDeque<>();
    org.bukkit.Location safe; // last spot on real ground, for setbacks
    final ArrayDeque<Long> pViol = new ArrayDeque<>();
}
