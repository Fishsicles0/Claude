package com.evadenetwork.discord;

import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Guild;
import github.scarsz.discordsrv.dependencies.jda.api.entities.ISnowflake;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Member;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Role;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;

import java.awt.Color;
import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 1.9.0 (1.8.4 had Evader only): linked players have the Discord role of their HCF store rank, and Evaders also the Game Chat role,
 * which opens the in-game chat channels. EvadeHCF 2.5.0+ says who owns what (storeRanks(): 1 Raider, 2 Warlord, 3 Evader); with an
 * older one nothing happens. Only the highest rank counts, so an upgrade moves to the next role. A rank role that doesn't exist is
 * made when the first player needs it: no permissions, nobody can ping it, above Member and the ranks below it. Roles are only taken
 * from people who got them here, so one given by hand stays.
 */
final class StoreRankRoles {
    private static final String CHAT = "game-chat";

    /** A rank and its role; name and color only count when the role has to be made. */
    private record Rank(String key, int level, String name, Color color) { }

    private static final List<Rank> RANKS = List.of(
            new Rank("raider", 1, "Raider", new Color(0x4D9DFF)),
            new Rank("warlord", 2, "Warlord", new Color(0xFF55FF)),
            new Rank("evader", 3, "Evader", new Color(0xFF4A4A)));

    private final EvadeDiscord pl;
    private final File file;
    private final YamlConfiguration data;
    /** Role key to the Discord ids that got it from here. */
    private final Map<String, Set<String>> given = new ConcurrentHashMap<>();
    private final Set<String> making = ConcurrentHashMap.newKeySet();

    StoreRankRoles(EvadeDiscord pl) {
        this.pl = pl;
        file = new File(pl.getDataFolder(), "store-rank-roles.yml");
        data = YamlConfiguration.loadConfiguration(file);
        for (String key : List.of("raider", "warlord", "evader", CHAT)) {
            Set<String> ids = ConcurrentHashMap.newKeySet();
            ids.addAll(data.getStringList("given." + key));
            given.put(key, ids);
        }
        Bukkit.getScheduler().runTaskTimerAsynchronously(pl, this::check, 20L * 60, 20L * 300);
    }

    /** Somebody just linked: don't make them wait for the next round. */
    void soon() {
        Bukkit.getScheduler().runTaskLaterAsynchronously(pl, this::check, 40L);
    }

    // ------------------------------------------------------------------ who

    /** What everyone owns, or null when that isn't known: no EvadeHCF, one older than 2.5.0, or it failed. */
    @SuppressWarnings("unchecked")
    static Map<UUID, Integer> ranks(Object hcf) {
        if (hcf == null) return null;
        try {
            return (Map<UUID, Integer>) hcf.getClass().getMethod("storeRanks").invoke(hcf);
        } catch (ReflectiveOperationException | ClassCastException e) {
            return null;
        }
    }

    /** Discord ids of the linked players whose highest rank is this one. */
    static Set<String> wanted(Map<UUID, Integer> ranks, Map<String, UUID> linked, int rank) {
        return linked.entrySet().stream().filter(e -> ranks.getOrDefault(e.getValue(), 0) == rank)
                .map(Map.Entry::getKey).collect(Collectors.toSet());
    }

    static Set<String> give(Set<String> wanted, Set<String> here, Set<String> have) {
        return wanted.stream().filter(here::contains).filter(id -> !have.contains(id)).collect(Collectors.toSet());
    }

    static Set<String> take(Set<String> given, Set<String> wanted) {
        return given.stream().filter(id -> !wanted.contains(id)).collect(Collectors.toSet());
    }

    // ------------------------------------------------------------------ doing it

    private void check() {
        Guild g = pl.ready ? pl.guild() : null;
        if (g == null) return;
        Map<UUID, Integer> ranks = ranks(Bukkit.getPluginManager().getPlugin("EvadeHCF"));
        if (ranks == null) return;
        Map<String, UUID> linked = DiscordSRV.getPlugin().getAccountLinkManager().getLinkedAccounts();
        Map<String, Set<String>> wanted = new HashMap<>();
        for (Rank r : RANKS) wanted.put(r.key, wanted(ranks, linked, r.level));
        wanted.put(CHAT, wanted.get("evader"));
        if (wanted.values().stream().allMatch(Set::isEmpty) && given.values().stream().allMatch(Set::isEmpty)) return;
        g.loadMembers().onSuccess(all -> {
            for (Rank r : RANKS)
                if (!name(r).isEmpty() && busy(r.key, wanted)) role(g, r, role -> apply(g, r.key, r.name, role, all, wanted.get(r.key)));
            String id = pl.getConfig().getString("roles.game-chat", "");
            Role chat = id.isEmpty() ? null : g.getRoleById(id);
            if (chat != null && busy(CHAT, wanted)) apply(g, CHAT, "Game Chat", chat, all, wanted.get(CHAT));
        }).onError(err -> warn("Couldn't check who needs a store rank role", err));
    }

    private boolean busy(String key, Map<String, Set<String>> wanted) {
        return !wanted.get(key).isEmpty() || !given.get(key).isEmpty();
    }

    private void apply(Guild g, String key, String name, Role r, List<Member> all, Set<String> wanted) {
        Set<String> got = given.get(key);
        Map<String, Member> here = all.stream().collect(Collectors.toMap(ISnowflake::getId, m -> m, (a, b) -> a));
        Set<String> have = all.stream().filter(m -> m.getRoles().contains(r)).map(ISnowflake::getId).collect(Collectors.toSet());
        for (String id : give(wanted, here.keySet(), have))
            g.addRoleToMember(here.get(id), r).reason("EvadeDiscord: store rank").queue(ok -> {
                got.add(id);
                save();
            }, err -> warn("Couldn't give the " + name + " role", err));
        for (String id : take(got, wanted)) {
            if (!have.contains(id)) { // left the Discord, or lost it by hand
                got.remove(id);
                save();
            } else g.removeRoleFromMember(here.get(id), r).reason("EvadeDiscord: store rank changed").queue(ok -> {
                got.remove(id);
                save();
            }, err -> warn("Couldn't take the " + name + " role", err));
        }
    }

    private String name(Rank r) {
        return pl.getConfig().getString("hcf-roles." + r.key + "-name", r.name).trim();
    }

    /** The role by its saved id, else one with that name and no permissions. */
    private Role find(Guild g, Rank r) {
        String id = data.getString("role." + r.key, "");
        Role role = id.isEmpty() ? null : g.getRoleById(id);
        return role != null ? role : g.getRolesByName(name(r), true).stream()
                .filter(x -> x.getPermissionsRaw() == 0 && !x.isManaged()).findFirst().orElse(null);
    }

    private void role(Guild g, Rank r, Consumer<Role> then) {
        Role role = find(g, r);
        if (role != null) {
            remember(r, role);
            then.accept(role);
            return;
        }
        if (!making.add(r.key)) return;
        g.createRole().setName(name(r)).setColor(r.color).setPermissions(0L).setHoisted(false).setMentionable(false)
                .reason("EvadeDiscord: HCF store rank").queue(made -> {
                    making.remove(r.key);
                    remember(r, made);
                    place(g, r, made);
                    then.accept(made);
                }, err -> {
                    making.remove(r.key);
                    warn("Couldn't make the " + r.name + " role", err);
                });
    }

    /** New roles start at the bottom, where Member's color would win: move it above Member and the ranks below this one. */
    private void place(Guild g, Rank r, Role made) {
        String id = pl.getConfig().getString("roles.member", "");
        Role top = id.isEmpty() ? null : g.getRoleById(id);
        if (top == null) return;
        for (Rank low : RANKS) {
            Role x = low.level < r.level ? find(g, low) : null;
            if (x != null && x.getPosition() > top.getPosition()) top = x;
        }
        g.modifyRolePositions().selectPosition(made).moveTo(top.getPosition())
                .queue(null, err -> warn("Couldn't move the " + r.name + " role", err));
    }

    private void remember(Rank r, Role role) {
        if (role.getId().equals(data.getString("role." + r.key))) return;
        synchronized (data) {
            data.set("role." + r.key, role.getId());
        }
        save();
    }

    private void save() {
        synchronized (data) {
            given.forEach((k, ids) -> data.set("given." + k, new ArrayList<>(new TreeSet<>(ids))));
            try {
                data.save(file);
            } catch (IOException e) {
                pl.getLogger().warning("store-rank-roles.yml: " + e.getMessage());
            }
        }
    }

    private void warn(String what, Throwable err) {
        pl.getLogger().warning(what + ": " + err.getMessage());
    }
}
