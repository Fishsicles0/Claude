package com.evaderaid.guard;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.nbt.NBTByte;
import com.github.retrooper.packetevents.protocol.nbt.NBTCompound;
import com.github.retrooper.packetevents.protocol.nbt.NBTList;
import com.github.retrooper.packetevents.protocol.nbt.NBTString;
import com.github.retrooper.packetevents.protocol.nbt.NBTType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.world.blockentity.BlockEntityTypes;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUpdateSign;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockChange;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockEntityData;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBundle;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerCloseWindow;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerOpenSignEditor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 3.0.0 join scan: asks a joining client which mods it has, before it can play.
 * <p>
 * The game turns key names and translation keys inside a sign into text on the CLIENT (MC-265322). So the server shows
 * the client a sign only it can see, whose lines name the key binds and texts that known cheat clients add, opens the
 * sign editor and closes it again in the same frame. The client answers with the finished text: a normal game sends
 * the fallback back, a game with that cheat client installed sends the cheat's own key ("Right Shift") or text.
 * Two names every game knows are asked as well; a client that hides even those is hiding its mods.
 * <p>
 * The trick is public (idea: CheckHacks by Branduzzo, MIT, and DirtyDetect by romix42); this is our own code.
 * It can't see every client: private ones that patch the sign screen (EvadeKit does) or that add no key binds or texts
 * (LiquidBounce, Wurst with its zoom key taken out, Vape, Doomsday...) answer like a normal game. Those are left to
 * the brand rules here and to the checks that watch how somebody plays.
 */
final class Scan {
    /** kind: cheat (a hack client), mod (a mod most servers don't allow, such as freecam). bind: a key bind, otherwise a text. */
    record Probe(String name, String kind, boolean bind, String key) {
    }

    static final class Run {
        Vector3i pos;
        List<List<Probe>> lines;
        long sentAt;
        int tries;
        volatile boolean waiting;
        volatile String result = "not scanned yet";
        final java.util.Set<String> found = ConcurrentHashMap.newKeySet();
        List<Probe> left = List.of(); // names that didn't fit on this sign, asked on the next one
        List<Probe> hits = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        int asked;
    }

    private static final String MISS = "~", SEP = "|";
    private final EvadeGuard g;
    private final Map<UUID, Run> runs = new ConcurrentHashMap<>();

    Scan(EvadeGuard g) {
        this.g = g;
    }

    // ================================================================ when

    void join(Player p) {
        runs.remove(p.getUniqueId());
        if (!g.cb("scan.enabled", true)) return;
        long delay = Math.max(20, g.cl("scan.delay-ticks", 40));
        Bukkit.getScheduler().runTaskLater(g, () -> {
            brand(p);
            start(p, 0);
        }, delay);
    }

    void quit(UUID id) {
        runs.remove(id);
    }

    Run peek(UUID id) {
        return runs.get(id);
    }

    String summary(UUID id) {
        Run r = runs.get(id);
        return r == null ? "not scanned" : r.result;
    }

    private List<Probe> probes() {
        List<Probe> l = new ArrayList<>();
        for (String s : g.getConfig().getStringList("scan.probes")) {
            String[] a = s.split("\\s*;\\s*");
            if (a.length < 4 || a[3].isBlank()) continue;
            l.add(new Probe(a[0], a[1].toLowerCase(Locale.ROOT), a[2].equalsIgnoreCase("bind"), a[3].trim()));
        }
        return l;
    }

    /** Sends the scan. Returns why it can't, or null when it went out. */
    String start(Player p, int tries) {
        if (!p.isOnline()) return "offline";
        PData d = g.data(p);
        if (d == null) return "offline";
        Run r = runs.computeIfAbsent(d.id, k -> new Run());
        r.tries = tries;
        if (d.bypass && !g.cb("scan.include-bypass", false)) return r.result = "skipped (bypass permission)";
        if (d.bedrock) return r.result = "skipped (Bedrock player)";
        User u;
        try {
            u = PacketEvents.getAPI().getPlayerManager().getUser(p);
        } catch (Throwable t) {
            return r.result = "skipped (packetevents is off)";
        }
        if (u == null) return r.result = "skipped (packetevents is off)";
        ClientVersion v = u.getClientVersion();
        // signs that can be edited again and texts with a fallback came with 1.20
        if (v == null || v.isOlderThan(ClientVersion.V_1_20)) return r.result = "skipped (client older than 1.20)";
        if (p.isDead() || p.getOpenInventory().getTopInventory().getHolder(false) != null && p.getOpenInventory().getType() != org.bukkit.event.inventory.InventoryType.CRAFTING) {
            if (tries < 5) Bukkit.getScheduler().runTaskLater(g, () -> start(p, tries + 1), 40L);
            return "busy, trying again in 2 s";
        }
        r.hits = new ArrayList<>();
        r.texts = new ArrayList<>();
        r.asked = 0;
        r.left = probes();
        return sign(p, d, r, u, tries);
    }

    /** A sign line may hold 384 letters, and a name the client doesn't know comes back whole: only as many as surely fit. */
    private static final int LINE = 260;

    private String sign(Player p, PData d, Run r, User u, int tries) {
        Block b = spot(p);
        if (b == null) return r.result = "skipped (no free block near them)";
        List<Probe> all = r.left;
        List<List<Probe>> lines = new ArrayList<>();
        // line 1: two names every game knows, so a client that hides texts gives itself away
        lines.add(List.of(new Probe("control", "control", false, "gui.done"), new Probe("control", "control", true, "key.forward")));
        for (int i = 0; i < 3; i++) lines.add(new ArrayList<>());
        List<Probe> next = new ArrayList<>();
        int[] used = new int[4];
        for (Probe q : all) {
            int best = 1;
            for (int i = 2; i < 4; i++) if (used[i] < used[best]) best = i;
            int len = Math.max(q.key().length(), 24) + 1;
            if (used[best] + len > LINE && used[best] > 0) next.add(q);
            else {
                used[best] += len;
                lines.get(best).add(q);
            }
        }
        r.left = next;
        r.pos = new Vector3i(b.getX(), b.getY(), b.getZ());
        r.lines = lines;
        NBTList<NBTCompound> msgs = new NBTList<>(NBTType.COMPOUND), empty = new NBTList<>(NBTType.COMPOUND);
        for (List<Probe> l : lines) {
            msgs.addTag(line(l));
            empty.addTag(line(List.of()));
        }
        NBTCompound nbt = new NBTCompound();
        nbt.setTag("front_text", side(msgs));
        nbt.setTag("back_text", side(empty));
        nbt.setTag("is_waxed", new NBTByte((byte) 0));
        r.waiting = true;
        long sent = r.sentAt = Math.max(System.currentTimeMillis(), r.sentAt + 1);
        r.result = "waiting for their answer";
        // one bundle: the client handles all of it at once, so the sign screen is never drawn
        u.writePacket(new WrapperPlayServerBundle());
        u.writePacket(new WrapperPlayServerBlockChange(r.pos, WrappedBlockState.getDefaultState(StateTypes.OAK_SIGN).getGlobalId()));
        u.writePacket(new WrapperPlayServerBlockEntityData(r.pos, BlockEntityTypes.SIGN, nbt));
        u.writePacket(new WrapperPlayServerOpenSignEditor(r.pos, true));
        u.writePacket(new WrapperPlayServerCloseWindow(0));
        u.sendPacket(new WrapperPlayServerBundle());
        Location at = b.getLocation();
        p.sendBlockChange(at, b.getBlockData());
        Bukkit.getScheduler().runTaskLater(g, () -> {
            if (!r.waiting || r.sentAt != sent || !p.isOnline()) return; // 3.1.0: a later sign has its own timer
            r.waiting = false;
            if (tries < 2) {
                start(p, tries + 1);
                return;
            }
            r.result = "no answer (asked " + (tries + 1) + " times)";
            g.alerts.debug(d, "&7join scan: no answer");
            if (g.cb("scan.tell-no-answer", true)) hint(d, "never answered the join scan (a normal game always does; a client that blocks sign screens, or very heavy lag)");
        }, 160L);
        return null;
    }

    private static NBTCompound side(NBTList<NBTCompound> msgs) {
        NBTCompound c = new NBTCompound();
        c.setTag("messages", msgs);
        c.setTag("color", new NBTString("black"));
        c.setTag("has_glowing_text", new NBTByte((byte) 0));
        return c;
    }

    private static NBTCompound line(List<Probe> l) {
        NBTCompound c = new NBTCompound();
        c.setTag("text", new NBTString(""));
        if (l.isEmpty()) return c;
        NBTList<NBTCompound> extra = new NBTList<>(NBTType.COMPOUND);
        for (Probe p : l) {
            NBTCompound x = new NBTCompound();
            if (p.bind()) x.setTag("keybind", new NBTString(p.key()));
            else {
                x.setTag("translate", new NBTString(p.key()));
                x.setTag("fallback", new NBTString(MISS));
            }
            extra.addTag(x);
            NBTCompound s = new NBTCompound();
            s.setTag("text", new NBTString(SEP));
            extra.addTag(s);
        }
        c.setTag("extra", extra);
        return c;
    }

    /** A plain block close to them (their chunk is loaded on their side) that holds no data of its own. Best out of sight. */
    private static Block spot(Player p) {
        World w = p.getWorld();
        Location l = p.getLocation();
        for (int dy : new int[]{-4, -5, -3, -6, 5, 6, 4, 7, -2, 3}) {
            int y = l.getBlockY() + dy;
            if (y < w.getMinHeight() || y >= w.getMaxHeight()) continue;
            Block b = w.getBlockAt(l.getBlockX(), y, l.getBlockZ());
            if (!(b.getState(false) instanceof TileState)) return b;
        }
        return null;
    }

    // ================================================================ the answer (network thread)

    /** True when this sign edit was the answer to our scan (the server must not see it). */
    boolean answer(PacketReceiveEvent e, PData d) {
        Run r = runs.get(d.id);
        if (r == null || r.pos == null) return false;
        String[] t;
        try {
            WrapperPlayClientUpdateSign w = new WrapperPlayClientUpdateSign(e);
            if (!r.pos.equals(w.getBlockPosition())) return false;
            t = w.getTextLines().clone();
        } catch (RuntimeException x) {
            t = new String[]{"", "", "", ""}; // lines longer than the game allows: read as "changed the sign"
        }
        e.setCancelled(true);
        if (!r.waiting) return true;
        r.waiting = false;
        String[] lines = t;
        Bukkit.getScheduler().runTask(g, () -> read(d, r, lines));
        return true;
    }

    /** What the client made of one name: null = it doesn't know it. */
    static String resolved(String got, Probe p) {
        if (got == null) return null;
        String x = got.trim();
        return x.isEmpty() || x.equals(MISS) || x.equals(p.key()) ? null : x;
    }

    private void read(PData d, Run r, String[] t) {
        List<Probe> hits = r.hits;
        List<String> texts = r.texts;
        r.asked += r.lines.stream().mapToInt(List::size).sum() - 2;
        int hidden = 0;
        boolean broken = false;
        for (int i = 0; i < 4 && i < r.lines.size(); i++) {
            List<Probe> l = r.lines.get(i);
            String[] parts = (i < t.length && t[i] != null ? t[i] : "").split(Pattern.quote(SEP), -1);
            if (!l.isEmpty() && parts.length != l.size() + 1) broken = true;
            for (int k = 0; k < l.size(); k++) {
                String x = k < parts.length && !broken ? resolved(parts[k], l.get(k)) : null;
                if (l.get(k).kind().equals("control")) {
                    if (x == null) hidden++;
                } else if (x != null) {
                    hits.add(l.get(k));
                    texts.add(l.get(k).name() + " (" + l.get(k).key() + " = \"" + Alerts.clean(x) + "\")");
                }
            }
        }
        if (!broken && hidden == 0 && !r.left.isEmpty()) {
            Player p = Bukkit.getPlayer(d.id);
            User u = p == null ? null : PacketEvents.getAPI().getPlayerManager().getUser(p);
            if (u != null) {
                sign(p, d, r, u, r.tries);
                return;
            }
        }
        if (!hits.isEmpty()) {
            java.util.Set<String> cheats = new java.util.TreeSet<>(), mods = new java.util.TreeSet<>();
            for (Probe p : hits) (p.kind().equals("cheat") ? cheats : mods).add(p.name());
            r.found.addAll(cheats);
            r.found.addAll(mods);
            r.result = "found " + String.join(", ", texts);
            if (!cheats.isEmpty()) act(d, "cheat", cheats, "has a cheat client installed: " + String.join(", ", texts));
            else act(d, "mod", mods, "has a mod this server lists as not allowed: " + String.join(", ", texts));
        } else if (hidden > 0 || broken) {
            r.result = "hides its texts (" + (broken ? "changed the sign" : "even normal game names came back empty") + ")";
            hint(d, "their client hides its texts from the server: even names every game knows came back unanswered (a mod-hiding feature; privacy mods do this too)");
        } else r.result = "clean (" + r.asked + " names asked)";
        g.alerts.debug(d, "&7join scan: &f" + r.result);
    }

    // ================================================================ brand and channel rules

    private void brand(Player p) {
        if (!p.isOnline()) return;
        PData d = g.data(p);
        if (d == null || d.bedrock || d.bypass && !g.cb("scan.include-bypass", false)) return;
        String b = p.getClientBrandName();
        if (b == null) return;
        String low = b.toLowerCase(Locale.ROOT);
        for (String s : g.getConfig().getStringList("scan.brands")) {
            if (s.isBlank() || !low.contains(s.toLowerCase(Locale.ROOT))) continue;
            act(d, "cheat", java.util.Set.of(s), "says it is a cheat client (brand \"" + Alerts.clean(b) + "\")");
            return;
        }
        for (String ch : p.getListeningPluginChannels()) {
            for (String s : g.getConfig().getStringList("scan.channels")) {
                if (s.isBlank() || !ch.toLowerCase(Locale.ROOT).startsWith(s.toLowerCase(Locale.ROOT))) continue;
                act(d, "cheat", java.util.Set.of(s), "opened a cheat client's own channel (" + Alerts.clean(ch) + ")");
                return;
            }
        }
        // LiquidBounce's client spoofer can say "geyser"; real Bedrock players are known through Floodgate or their id
        if (low.equals("geyser") && Compat.floodgateOn())
            hint(d, "says it is a Bedrock player (brand \"geyser\") but it isn't one: a spoofed brand");
        // Lunar has ended its brand with its mod loader (",fabric" / ",forge") for years; LiquidBounce's copy doesn't
        else if (low.startsWith("lunarclient:") && d.versionKnown && !d.legacyClient && !low.contains(",") && g.cb("scan.fake-lunar", false) && d.nativeClient)
            hint(d, "says it is Lunar, but in a form Lunar doesn't use any more (brand \"" + Alerts.clean(b) + "\"): possibly a spoofed brand");
    }

    // ================================================================ what happens

    private void hint(PData d, String text) {
        g.alerts.flag(d, "clientspoof", text, 1);
    }

    /** Alert always; kick only when the owner picked it for this kind. Never bans. */
    private void act(PData d, String kind, java.util.Set<String> names, String text) {
        boolean kick = g.cs("scan.action", "alert").equalsIgnoreCase("kick") && g.getConfig().getStringList("scan.kick").contains(kind);
        g.alerts.flag(d, "clientscan", text + (kick ? ", kicked" : ""), 1);
        if (!kick) return;
        Player p = Bukkit.getPlayer(d.id);
        if (p == null) return;
        String msg = g.cs("scan.kick-message", "&cThis server doesn't allow &f{mods}&c.\n&7Remove it and join again.").replace("{mods}", String.join(", ", names)).replace("\\n", "\n");
        p.kick(LegacyComponentSerializer.legacyAmpersand().deserialize(msg));
    }
}
