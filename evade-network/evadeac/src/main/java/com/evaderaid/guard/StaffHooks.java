package com.evaderaid.guard;

import org.bukkit.Bukkit;
import org.bukkit.Location;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Staff HQ (1.7.0) hooks into plugins Evade Network already runs. Each method only touches that plugin's classes,
 * and is only called when the plugin is enabled, so EvadeAC still loads without them.
 */
final class StaffHooks {
    private StaffHooks() {}

    // ---------------------------------------------------------------- LibertyBans: every punishment, from any source
    static Object libertyBans(StaffHQ hq) {
        var bus = space.arim.omnibus.OmnibusProvider.getOmnibus().getEventBus();
        space.arim.omnibus.events.EventConsumer<space.arim.libertybans.api.event.PostPunishEvent> punish = e -> {
            var p = e.getPunishment();
            UUID victim = p.getVictim() instanceof space.arim.libertybans.api.PlayerVictim pv ? pv.getUUID() : null;
            UUID op = p.getOperator() instanceof space.arim.libertybans.api.PlayerOperator po ? po.getUUID() : null;
            String len = p.isPermanent() ? "permanent" : StaffHQ.dur(p.getEndDateSeconds() - p.getStartDateSeconds());
            String target = e.getTarget().orElse(null);
            Bukkit.getScheduler().runTask(hq.g, () -> hq.punishment(victim, target, op, p.getType().name().toLowerCase(java.util.Locale.ROOT), len, p.getReason(), "LibertyBans #" + p.getIdentifier()));
        };
        space.arim.omnibus.events.EventConsumer<space.arim.libertybans.api.event.PostPardonEvent> pardon = e -> {
            var p = e.getPunishment();
            UUID victim = p.getVictim() instanceof space.arim.libertybans.api.PlayerVictim pv ? pv.getUUID() : null;
            UUID op = e.getOperator() instanceof space.arim.libertybans.api.PlayerOperator po ? po.getUUID() : null;
            String target = e.getTarget().orElse(null);
            Bukkit.getScheduler().runTask(hq.g, () -> hq.punishment(victim, target, op, "un" + p.getType().name().toLowerCase(java.util.Locale.ROOT), "", "", "LibertyBans #" + p.getIdentifier()));
        };
        var a = bus.registerListener(space.arim.libertybans.api.event.PostPunishEvent.class, space.arim.omnibus.events.ListenerPriorities.NORMAL, punish);
        var b = bus.registerListener(space.arim.libertybans.api.event.PostPardonEvent.class, space.arim.omnibus.events.ListenerPriorities.NORMAL, pardon);
        return new Object[]{a, b};
    }

    static void unLibertyBans(Object reg) {
        var bus = space.arim.omnibus.OmnibusProvider.getOmnibus().getEventBus();
        for (Object o : (Object[]) reg) bus.unregisterListener((space.arim.omnibus.events.RegisteredListener) o);
    }

    // ---------------------------------------------------------------- LuckPerms: rank (group) changes
    static Object luckPerms(StaffHQ hq) {
        var lp = net.luckperms.api.LuckPermsProvider.get();
        var bus = lp.getEventBus();
        var add = bus.subscribe(hq.g, net.luckperms.api.event.node.NodeAddEvent.class, e -> {
            if (!(e.getNode() instanceof net.luckperms.api.node.types.InheritanceNode n) || !(e.getTarget() instanceof net.luckperms.api.model.user.User u)) return;
            String g = n.getGroupName();
            Bukkit.getScheduler().runTask(hq.g, () -> hq.rank(u.getUniqueId(), hq.nameOf(u.getUniqueId(), u.getUsername()), "+" + g));
        });
        var rem = bus.subscribe(hq.g, net.luckperms.api.event.node.NodeRemoveEvent.class, e -> {
            if (!(e.getNode() instanceof net.luckperms.api.node.types.InheritanceNode n) || !(e.getTarget() instanceof net.luckperms.api.model.user.User u)) return;
            String g = n.getGroupName();
            Bukkit.getScheduler().runTask(hq.g, () -> hq.rank(u.getUniqueId(), hq.nameOf(u.getUniqueId(), u.getUsername()), "-" + g));
        });
        return new Object[]{add, rem};
    }

    static void unLuckPerms(Object reg) {
        for (Object o : (Object[]) reg) ((net.luckperms.api.event.EventSubscription<?>) o).close();
    }

    /** The player's primary LuckPerms group, or "" . */
    static String group(UUID id) {
        try {
            var u = net.luckperms.api.LuckPermsProvider.get().getUserManager().getUser(id);
            return u == null ? "" : u.getPrimaryGroup();
        } catch (Throwable t) {
            return "";
        }
    }

    // ---------------------------------------------------------------- CoreProtect: block history (async only)
    record Block(long at, String action, String type, int x, int y, int z, String world) {}

    static List<Block> blocks(String player, int seconds, int max) {
        List<Block> out = new ArrayList<>();
        var plugin = Bukkit.getPluginManager().getPlugin("CoreProtect");
        if (!(plugin instanceof net.coreprotect.CoreProtect cp)) return out;
        var api = cp.getAPI();
        if (api == null || !api.isEnabled()) return out;
        List<String[]> rows = api.performLookup(seconds, List.of(player), null, null, null, null, 0, (Location) null);
        if (rows == null) return out;
        for (String[] r : rows) {
            if (out.size() >= max) break;
            try {
                var pr = api.parseResult(r);
                if (pr == null) continue;
                String act = switch (pr.getActionId()) {
                    case 0 -> "broke";
                    case 1 -> "placed";
                    case 2 -> "used";
                    default -> "did " + pr.getActionId();
                };
                out.add(new Block(pr.getTime() * 1000L, act, pr.getType() == null ? "?" : pr.getType().name().toLowerCase(java.util.Locale.ROOT),
                        pr.getX(), pr.getY(), pr.getZ(), pr.worldName()));
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- PlaceholderAPI
    static Object placeholders(StaffHQ hq) {
        var x = new me.clip.placeholderapi.expansion.PlaceholderExpansion() {
            @Override
            public String getIdentifier() {
                return "evadeac";
            }

            @Override
            public String getAuthor() {
                return "Evade Network";
            }

            @Override
            public String getVersion() {
                return hq.g.getPluginMeta().getVersion();
            }

            @Override
            public boolean persist() {
                return true;
            }

            @Override
            public String onRequest(org.bukkit.OfflinePlayer p, String id) {
                return hq.placeholder(p, id);
            }
        };
        x.register();
        return x;
    }

    static void unPlaceholders(Object x) {
        ((me.clip.placeholderapi.expansion.PlaceholderExpansion) x).unregister();
    }
}
