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
    /** 1.6.0: no longer final. Set from the Floodgate API when it is installed (Compat.bedrock), else the UUID test. */
    volatile boolean bedrock;

    PData(UUID id, String name) {
        this.id = id;
        this.name = name;
        this.bedrock = id.getMostSignificantBits() == 0; // Floodgate gives Bedrock players 00000000-0000-0000-... ids
    }

    // ---------------------------------------------------------------- 1.6.0 client info, lag, cached Bukkit state
    /** True once the client's protocol version is known (PacketEvents or the ViaVersion API). Until then the
     *  1.8-sensitive checks treat the player as a 1.8 client, so an unknown version can never cause a 1.8 false alarm. */
    volatile boolean versionKnown, peKnown;
    /** Same as legacyClient, but also true while the version is still unknown. Use this for every 1.8 exemption. */
    boolean legacyOrUnknown() {
        return !versionKnown || legacyClient;
    }
    /** Bukkit state cached each tick on the main thread so the network thread can honour bypass/creative. */
    volatile boolean bypass, creativeOrSpectator;
    /** Highest ping seen in the last few seconds (Bukkit's ping is an average; spikes matter for lag compensation). */
    volatile int pingMax;
    final int[] pingHist = new int[100];
    int pingHistPos;
    long riptideAt;
    /** ms gap between the two previous movement packets (to tell a stall from a client that is just standing still). */
    volatile long lagPrevGapMs;
    // 1.6.0 new checks
    int ladderMoves;
    final java.util.ArrayDeque<Long> snapViol = new java.util.ArrayDeque<>(); // network thread, synchronized
    final float[] rotDeltas = new float[4]; // last yaw deltas (network thread)
    int rotDeltaN;
    volatile boolean snapArmed; // an attack arrived; judge the next rotation
    volatile float snapBefore, snapDelta;
    long invClickAt;
    int invClickMoves;

    /** The last time something moved this player that the client did not do itself. */
    long lastDisplacement() {
        return Math.max(Math.max(teleportAt, respawnAt), Math.max(worldAt, joinAt));
    }

    // ---------------------------------------------------------------- position history (for lag-compensated hits)
    record Snap(long at, String world, BoundingBox box) {}

    /** The last ~1.5 s of this player's hitbox, one entry per tick. */
    final ArrayDeque<Snap> history = new ArrayDeque<>();

    // ---------------------------------------------------------------- violation levels
    // 1.6.0: concurrent maps (the network thread and the menus read them while the main thread writes)
    final Map<String, Double> vl = new java.util.concurrent.ConcurrentHashMap<>();
    final Map<String, Long> lastFlag = new java.util.concurrent.ConcurrentHashMap<>();
    final Map<String, Long> lastAlert = new java.util.concurrent.ConcurrentHashMap<>();
    /** 1.6.0: check -> {buffer value, last update ms}. The value leaks away continuously instead of resetting. */
    final Map<String, double[]> buffers = new java.util.concurrent.ConcurrentHashMap<>();

    /** How long one buffer point takes to leak away (config buffers.decay-seconds, default 40 s). */
    static volatile long BUFFER_DECAY_MS = 40_000;
    /** Buffers are forgotten completely after this long without a flag (config buffers.forget-seconds, default 20 s). */
    static volatile long BUFFER_FORGET_MS = 20_000;

    /**
     * Adds one to a check's buffer and returns the new value, rounded down. 1.6.0: the buffer leaks one point every
     * buffers.decay-seconds, and is forgotten after buffers.forget-seconds of quiet (the 1.5.0 behaviour), so two
     * odd hits a while apart no longer add up the same as two hits back to back.
     */
    int buffer(String check, long now) {
        double[] b = buffers.computeIfAbsent(check, k -> new double[]{0, now});
        synchronized (b) {
            long dt = now - (long) b[1];
            if (dt > BUFFER_FORGET_MS) b[0] = 0;
            else if (dt > 0) b[0] = Math.max(0, b[0] - dt / (double) BUFFER_DECAY_MS);
            b[0] += 1;
            b[1] = now;
            return (int) Math.floor(b[0] + 0.5); // N flags inside forget-seconds still reach N; longer chains leak
        }
    }

    void resetBuffer(String check) {
        buffers.remove(check);
    }

    // ---------------------------------------------------------------- grace periods
    volatile long velocityAt; // 3.1.0: also written when an explosion is sent
    long teleportAt, attackedAt, respawnAt, worldAt, joinAt, damageAt, glideAt, vehicleAt;
    volatile double velocityH; // horizontal size of the last knockback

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
    int cpsOverRun; // 1.8.4: seconds in a row above max-cps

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
    // 1.8.3 still-hover (fly): server ticks the player hung motionless in the air
    int stillAir;
    double stillX, stillY, stillZ;

    int lastStealSlot = -100; // 1.8.3: shift-drag across neighbouring slots


    // ---------------------------------------------------------------- 1.1.0 (network thread unless noted)
    // knockback, timed with a ping right after the velocity packet
    final java.util.concurrent.ConcurrentHashMap<Integer, double[]> kbPings = new java.util.concurrent.ConcurrentHashMap<>();
    volatile double[] kbArmed; // velocity the client has now certainly received {vx, vy, vz}
    double lastX, lastY, lastZ;
    boolean hasPos;
    final ArrayDeque<Double> kbRatios = new ArrayDeque<>(); // main thread
    final ArrayDeque<Double> kbSizes = new ArrayDeque<>();
    // rotations
    volatile double attackSpeed = 4; // 3.0.0: cached attribute, for the hit cooldown
    final java.util.ArrayDeque<Object[]> stealTimes = new java.util.ArrayDeque<>(); // 3.0.0: {time, item type}
    org.bukkit.Material lastStealType;
    volatile int ksSince = 99, airSwings; // 3.0.0: ticks from the last cooldown reset to this hit; swings at nothing
    int ksResetTick = -100; // client tick of the last hit, miss or slot change
    volatile long rocketAt; // 3.0.0: last elytra rocket
    float lastYaw, lastPitch;
    volatile double[] mSwingLook, mMissLook; // 2.0.0 miss cooldown: where the swing looked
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
    volatile long exemptUntil; // 1.6.0: volatile (read on the network thread)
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
    volatile int[] kDigPos;               // 1.8.1: the block that START_DIGGING named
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
    final java.util.Map<String, long[]> flagRate = new java.util.HashMap<>(); // 3.1.0, main thread

    /**
     * 3.1.0: clients older than 1.17 have no ping packet. ViaBackwards answers ours itself, at once, unless its option
     * handle-pings-as-inv-acknowledgements is on. Such an answer says nothing about what the player has seen yet.
     */
    volatile boolean pre117;
    volatile boolean itemMove; // 3.4.0: 1.17-1.20.6 send one extra position packet when they use an item
    boolean samePos; // network thread: the last movement packet was such a copy, or looked like one
    volatile int realPongs;

    void pongTook(double ms) {
        realPongs = ms >= 1.5 ? Math.min(40, realPongs + 1) : Math.max(0, realPongs - 2);
    }

    boolean fakePong() {
        return pre117 && realPongs < 5;
    }
    // 1.9.0 client view (Sight): last exact reach, set on the network thread at the attack
    volatile int sightTarget = -1;
    volatile double sightReach, sightLimit;
    volatile boolean sightLoose;
    volatile boolean olderClient, flyEnds; // 3.4.0: 1.9 up to one version below the server; its movement packet ends the tick (before 1.21.2)
    volatile boolean midClient; // 3.2.0: 1.21 up to one version below the server: measured with a real 1.21.1 game
    volatile long sightAt;
    volatile double reachRange = 3.0, aimTrackScore;
    volatile boolean swimLow;
    volatile boolean smaller; // 3.1.0: scaled down
    volatile long crouchAt; // 3.1.0: last time they were not simply standing
    volatile long respawnPacketAt; // 1.9.0: the client itself pressed Respawn (not a plugin)
    volatile String clientVersion = "?";
    // W-Tap (network thread) and Auto Pot (main thread)
    long wTick, wAtkTick, wStopTick;
    int wStopDelay;
    boolean wArm, wStopArm;
    final ArrayDeque<Integer> wSamples = new ArrayDeque<>();
    long potAt, slotAt;
    long potSwapInAt, potSwapBackAt; // 1.8.3: whole swap-in to swap-back time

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

    // ---------------------------------------------------------------- 1.5.0
    /** check -> last time it reached its alert level (counts as evidence for the confidence score) */
    final Map<String, Long> evidence = new java.util.concurrent.ConcurrentHashMap<>();
    /** check -> last time that flag was "blatant" (counts as proof even if the check is normally a pattern check) */
    final Map<String, Long> proofAt = new java.util.concurrent.ConcurrentHashMap<>();
    /** last time the client's tick stream stalled for 140 ms+ (lag spike on their side); network thread writes */
    volatile long lagAt;
    volatile long lagLastNs;
    /** set by Checks.onMove for Extra.onMove so the ground/liquid scans run once per move */
    boolean mvFresh, mvGround, mvFromGround, mvSpecial;
    // Extra (1.5.0) movement + item state
    int xAir, xJesus, xNoSlow, xSprint;
    double xLastDy;
    long xUseSince, useAt;
    int phaseHits;

    boolean unstable(long now, long graceMs) {
        return now - lagAt < graceMs;
    }
}



