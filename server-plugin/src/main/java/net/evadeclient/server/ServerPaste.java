package net.evadeclient.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Schematic paste from Evade's Schematics mod ({@code evade:paste}). Only players with {@code evade.paste} (ops by
 * default) and only while {@code paste.enabled} is on. The client sends a begin message (origin, size, palette as
 * block data strings), the block stream in parts ({@link PasteCodec}), then end; the server checks it all, then sets
 * the blocks on the main thread a slice per tick without physics, like {@code //paste}. Each player's last paste
 * can be undone. One paste runs at a time on the whole server; others wait their turn.
 */
final class ServerPaste {
    static final String CHANNEL = "evade:paste";
    /** Most bytes of compressed stream one paste may send. */
    static final int MAX_BYTES = 64 * 1024 * 1024;

    private final EvadePlugin plugin;
    private final Map<UUID, Upload> uploads = new ConcurrentHashMap<>();
    private final ArrayDeque<Job> queue = new ArrayDeque<>();
    private final Map<UUID, Job> lastPaste = new HashMap<>();
    private Job running;

    private static final class Upload {
        int id, sx, sy, sz, x, y, z, nextPart;
        long blocks;
        String name;
        UUID world; // where it was sent from: that's where it goes
        List<String> palette;
        int expectBytes;
        ByteArrayOutputStream data;
    }

    private static final class Job {
        UUID player;
        String playerName;
        UUID world;
        int x, y, z, sx, sy, sz;
        short[] idx;
        BlockData[] palette;
        boolean undo;
        int cursor;
        long changed, unknown;
        long lastNote;
        // What the paste replaced: index in the box, and the old block (an id into olds).
        int[] undoIdx = new int[0], undoOld = new int[0];
        int undoCount;
        List<BlockData> olds = new ArrayList<>();
        Map<BlockData, Integer> oldIds = new HashMap<>();
    }

    ServerPaste(EvadePlugin plugin) {
        this.plugin = plugin;
    }

    boolean allowed(Player p) {
        return plugin.config().pasteEnabled && p.hasPermission("evade.paste");
    }

    /** Tells an Evade player (whose client understands pastes) whether they may paste here. */
    void announce(Player p, EvadeClientInfo info) {
        if (info == null || !info.hasFeature("paste")) return;
        JsonObject m = Json.message("paste.allowed");
        m.addProperty("allowed", allowed(p));
        m.addProperty("max", plugin.config().pasteMaxBlocks);
        plugin.send(p, m);
    }

    void quit(UUID id) {
        uploads.remove(id);
    }

    private void say(Player p, String text, double progress, boolean done, boolean ok) {
        if (p == null || !p.isOnline()) return;
        JsonObject m = Json.message("paste.status");
        m.addProperty("text", text.length() > 160 ? text.substring(0, 160) : text);
        m.addProperty("progress", progress);
        m.addProperty("done", done);
        m.addProperty("ok", ok);
        plugin.send(p, m);
    }

    void onMessage(Player p, byte[] msg) {
        if (msg.length == 0) return;
        if (!plugin.isEvade(p)) return;
        if (!allowed(p)) {
            if (msg[0] == 0 || msg[0] == 3) say(p, "You can't paste on this server.", 0, true, false);
            uploads.remove(p.getUniqueId());
            return;
        }
        try {
            switch (msg[0]) {
                case 0 -> begin(p, msg);
                case 1 -> part(p, msg);
                case 2 -> end(p, msg);
                case 3 -> undo(p);
                case 4 -> cancel(p);
                default -> { }
            }
        } catch (RuntimeException e) {
            uploads.remove(p.getUniqueId());
            say(p, "The server couldn't read the paste: " + e.getMessage(), 0, true, false);
        }
    }

    private void begin(Player p, byte[] msg) {
        if (msg.length > 32767) throw new IllegalArgumentException("header too big");
        JsonElement root = JsonParser.parseString(new String(msg, 1, msg.length - 1, StandardCharsets.UTF_8));
        JsonObject o = root.getAsJsonObject();
        Upload u = new Upload();
        u.id = o.get("id").getAsInt();
        u.x = o.get("x").getAsInt(); u.y = o.get("y").getAsInt(); u.z = o.get("z").getAsInt();
        u.sx = o.get("sx").getAsInt(); u.sy = o.get("sy").getAsInt(); u.sz = o.get("sz").getAsInt();
        u.blocks = o.get("blocks").getAsLong();
        u.expectBytes = o.get("bytes").getAsInt();
        u.name = o.has("name") ? o.get("name").getAsString() : "schematic";
        if (u.sx <= 0 || u.sy <= 0 || u.sz <= 0 || u.sx > 4096 || u.sy > 4096 || u.sz > 4096)
            throw new IllegalArgumentException("bad size");
        long volume = (long) u.sx * u.sy * u.sz;
        if (volume > 64L * 1024 * 1024) throw new IllegalArgumentException("box too big");
        if (u.blocks > plugin.config().pasteMaxBlocks) {
            say(p, String.format("That's too many blocks for this server (%,d; it allows %,d).", u.blocks, plugin.config().pasteMaxBlocks), 0, true, false);
            return;
        }
        if (u.expectBytes <= 0 || u.expectBytes > MAX_BYTES) throw new IllegalArgumentException("stream too big");
        JsonArray pal = o.getAsJsonArray("palette");
        if (pal.size() < 2 || pal.size() > 32767) throw new IllegalArgumentException("bad palette");
        u.world = p.getWorld().getUID();
        u.palette = new ArrayList<>(pal.size());
        for (JsonElement e : pal) u.palette.add(e.getAsString());
        u.data = new ByteArrayOutputStream(Math.min(u.expectBytes, 1 << 20));
        uploads.put(p.getUniqueId(), u);
        say(p, String.format("Receiving %,d blocks...", u.blocks), 0, false, true);
    }

    private void part(Player p, byte[] msg) {
        Upload u = uploads.get(p.getUniqueId());
        if (u == null) return;
        ByteBuffer b = ByteBuffer.wrap(msg, 1, msg.length - 1);
        int id = b.getInt(), seq = b.getInt();
        if (id != u.id || seq != u.nextPart) { uploads.remove(p.getUniqueId()); throw new IllegalArgumentException("parts out of order"); }
        int len = b.remaining();
        if (u.data.size() + len > u.expectBytes) { uploads.remove(p.getUniqueId()); throw new IllegalArgumentException("more data than announced"); }
        u.data.write(msg, b.position(), len);
        u.nextPart++;
    }

    private void end(Player p, byte[] msg) {
        Upload u = uploads.remove(p.getUniqueId());
        if (u == null) return;
        int id = ByteBuffer.wrap(msg, 1, msg.length - 1).getInt();
        if (id != u.id || u.data.size() != u.expectBytes) throw new IllegalArgumentException("the upload was incomplete");
        int volume = u.sx * u.sy * u.sz;
        if (!p.getWorld().getUID().equals(u.world)) {
            say(p, "You changed worlds while it was uploading. Paste again here if you want it in this one.", 0, true, false);
            return;
        }
        short[] idx = PasteCodec.decode(u.data.toByteArray(), volume, u.palette.size());
        // The count in the header is only what the client says; the limit applies to what's really in it.
        u.blocks = countBlocks(idx);
        if (u.blocks > plugin.config().pasteMaxBlocks) {
            say(p, String.format("That's too many blocks for this server (%,d; it allows %,d).", u.blocks, plugin.config().pasteMaxBlocks), 0, true, false);
            return;
        }
        Job j = new Job();
        j.player = p.getUniqueId();
        j.playerName = p.getName();
        j.world = p.getWorld().getUID();
        j.x = u.x; j.y = u.y; j.z = u.z; j.sx = u.sx; j.sy = u.sy; j.sz = u.sz;
        j.idx = idx;
        j.palette = new BlockData[u.palette.size()];
        Map<String, BlockData> seen = new HashMap<>();
        for (int i = 1; i < u.palette.size(); i++) {
            String s = u.palette.get(i);
            BlockData d = seen.get(s);
            if (d == null && !seen.containsKey(s)) {
                try { d = Bukkit.createBlockData(s); } catch (IllegalArgumentException e) { d = null; }
                seen.put(s, d);
            }
            j.palette[i] = d;
        }
        if (plugin.config().pasteLog)
            plugin.getLogger().info(p.getName() + " is pasting \"" + u.name + "\" (" + u.blocks + " blocks, " + u.sx + "x" + u.sy + "x" + u.sz
                    + ") at " + u.x + " " + u.y + " " + u.z + " in " + p.getWorld().getName());
        queue.add(j);
        say(p, queue.size() > 1 || running != null ? "Waiting for another paste to finish..." : "Pasting...", 0.5, false, true);
    }

    static long countBlocks(short[] idx) {
        long n = 0;
        for (short v : idx) if (v != 0) n++;
        return n;
    }

    private void undo(Player p) {
        Job last = lastPaste.remove(p.getUniqueId());
        if (last == null || last.undoCount == 0) { say(p, "There's no paste of yours to undo.", 0, true, false); return; }
        Job u = new Job();
        u.player = last.player; u.playerName = last.playerName; u.world = last.world;
        u.x = last.x; u.y = last.y; u.z = last.z; u.sx = last.sx; u.sy = last.sy; u.sz = last.sz;
        u.undo = true;
        u.undoIdx = last.undoIdx; u.undoOld = last.undoOld; u.undoCount = last.undoCount; u.olds = last.olds;
        queue.add(u);
        say(p, "Undoing your last paste...", 0, false, true);
    }

    private void cancel(Player p) {
        uploads.remove(p.getUniqueId());
        queue.removeIf(j -> j.player.equals(p.getUniqueId()));
        if (running != null && running.player.equals(p.getUniqueId()) && !running.undo) {
            Job j = running;
            running = null;
            if (j.undoCount > 0) lastPaste.put(j.player, j);
            say(p, String.format("Paste stopped: %,d blocks changed. Use .schem undo to put them back.", j.changed), 0, true, true);
        }
    }

    /** Main thread, every tick. */
    void tick() {
        if (running == null) {
            running = queue.poll();
            if (running == null) return;
        }
        Job j = running;
        World w = Bukkit.getWorld(j.world);
        Player p = Bukkit.getPlayer(j.player);
        if (w == null) { running = null; say(p, "That world isn't loaded any more.", 0, true, false); return; }
        long budget = plugin.config().pasteTickMs * 1_000_000L, t0 = System.nanoTime();
        boolean finished;
        try {
            finished = j.undo ? stepUndo(j, w, t0, budget) : stepPaste(j, w, t0, budget);
        } catch (RuntimeException e) {
            // One bad paste mustn't hold up everyone else's: stop it, and keep what it changed undoable.
            running = null;
            if (!j.undo && j.undoCount > 0) lastPaste.put(j.player, j);
            plugin.getLogger().log(java.util.logging.Level.WARNING, j.playerName + "'s paste stopped on an error", e);
            say(p, String.format("The paste stopped on an error. %,d blocks changed; use .schem undo to put them back.", j.changed), 0, true, false);
            return;
        }
        long now = System.currentTimeMillis();
        if (!finished) {
            if (now - j.lastNote > 1000) {
                j.lastNote = now;
                double f = j.undo ? (double) j.cursor / Math.max(1, j.undoCount) : (double) j.cursor / Math.max(1, j.idx.length);
                say(p, (j.undo ? "Undoing... " : "Pasting... ") + (int) (f * 100) + "%", j.undo ? f : 0.5 + f / 2, false, true);
            }
            return;
        }
        running = null;
        if (j.undo) {
            say(p, String.format("Undone: %,d blocks put back.", j.undoCount), 1, true, true);
        } else {
            j.idx = null;
            if (j.undoCount > 0) {
                j.undoIdx = Arrays.copyOf(j.undoIdx, j.undoCount);
                j.undoOld = Arrays.copyOf(j.undoOld, j.undoCount);
                j.oldIds = null;
                lastPaste.put(j.player, j);
            }
            String extra = j.unknown > 0 ? String.format(" (%,d blocks this server doesn't know were left out)", j.unknown) : "";
            say(p, String.format("Pasted: %,d blocks changed%s. Use .schem undo to put them back.", j.changed, extra), 1, true, true);
            if (plugin.config().pasteLog) plugin.getLogger().info(j.playerName + "'s paste finished: " + j.changed + " blocks changed");
        }
    }

    private boolean stepPaste(Job j, World w, long t0, long budget) {
        int n = j.idx.length, minY = w.getMinHeight(), maxY = w.getMaxHeight();
        int i = j.cursor, done = 0;
        while (i < n) {
            int v = j.idx[i];
            if (v != 0) {
                BlockData want = j.palette[v];
                if (want == null) j.unknown++;
                else {
                    int lx = i % j.sx, rest = i / j.sx, lz = rest % j.sz, ly = rest / j.sz;
                    int y = j.y + ly;
                    if (y >= minY && y < maxY) {
                        Block b = w.getBlockAt(j.x + lx, y, j.z + lz);
                        BlockData before = b.getBlockData();
                        if (!before.equals(want)) {
                            if (j.undoCount == j.undoIdx.length) {
                                int cap = Math.max(1024, j.undoIdx.length + (j.undoIdx.length >> 1));
                                j.undoIdx = Arrays.copyOf(j.undoIdx, cap);
                                j.undoOld = Arrays.copyOf(j.undoOld, cap);
                            }
                            Integer oid = j.oldIds.get(before);
                            if (oid == null) { oid = j.olds.size(); j.olds.add(before); j.oldIds.put(before, oid); }
                            j.undoIdx[j.undoCount] = i;
                            j.undoOld[j.undoCount++] = oid;
                            b.setBlockData(want, false);
                            j.changed++;
                        }
                    }
                }
                if (++done % 1024 == 0 && System.nanoTime() - t0 > budget) { i++; break; }
            }
            i++;
        }
        j.cursor = i;
        return i >= n;
    }

    private boolean stepUndo(Job j, World w, long t0, long budget) {
        int k = j.cursor;
        while (k < j.undoCount) {
            int at = j.undoCount - 1 - k;
            int i = j.undoIdx[at];
            int lx = i % j.sx, rest = i / j.sx, lz = rest % j.sz, ly = rest / j.sz;
            w.getBlockAt(j.x + lx, j.y + ly, j.z + lz).setBlockData(j.olds.get(j.undoOld[at]), false);
            k++;
            if (k % 1024 == 0 && System.nanoTime() - t0 > budget) break;
        }
        j.cursor = k;
        return k >= j.undoCount;
    }
}
