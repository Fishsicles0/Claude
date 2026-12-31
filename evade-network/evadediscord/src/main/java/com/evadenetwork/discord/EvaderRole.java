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
 * 1.8.4: linked players who own HCF's top store rank have the "Evader" role. EvadeHCF 2.5.0+ says who owns what
 * (storeRanks(): 1 Outlaw, 2 Warlord, 3 Evader); with an older one nothing happens. The role is made when the first
 * player needs it: no permissions, nobody can ping it, right above Member. Only taken from people who got it here,
 * so a role given by hand stays.
 */
final class EvaderRole {
    private static final int EVADER = 3;
    private static final Color COLOR = new Color(0xC2255C);

    private final EvadeDiscord pl;
    private final File file;
    private final YamlConfiguration data;
    /** Discord ids that got the role from here. */
    private final Set<String> given = ConcurrentHashMap.newKeySet();
    private volatile boolean making;

    EvaderRole(EvadeDiscord pl) {
        this.pl = pl;
        file = new File(pl.getDataFolder(), "evader-role.yml");
        data = YamlConfiguration.loadConfiguration(file);
        given.addAll(data.getStringList("given"));
        Bukkit.getScheduler().runTaskTimerAsynchronously(pl, this::check, 20L * 60, 20L * 300);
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

    /** Discord ids of the linked players who own Evader. */
    static Set<String> wanted(Map<UUID, Integer> ranks, Map<String, UUID> linked) {
        return linked.entrySet().stream().filter(e -> ranks.getOrDefault(e.getValue(), 0) >= EVADER)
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
        if (g == null || name().isEmpty()) return;
        Map<UUID, Integer> ranks = ranks(Bukkit.getPluginManager().getPlugin("EvadeHCF"));
        if (ranks == null) return;
        Set<String> wanted = wanted(ranks, DiscordSRV.getPlugin().getAccountLinkManager().getLinkedAccounts());
        if (wanted.isEmpty() && given.isEmpty()) return;
        g.loadMembers().onSuccess(all -> role(g, r -> apply(g, r, all, wanted)))
                .onError(err -> warn("Couldn't check who needs the Evader role", err));
    }

    private void apply(Guild g, Role r, List<Member> all, Set<String> wanted) {
        Map<String, Member> here = all.stream().collect(Collectors.toMap(ISnowflake::getId, m -> m, (a, b) -> a));
        Set<String> have = all.stream().filter(m -> m.getRoles().contains(r)).map(ISnowflake::getId).collect(Collectors.toSet());
        for (String id : give(wanted, here.keySet(), have))
            g.addRoleToMember(here.get(id), r).reason("EvadeDiscord: owns the Evader rank").queue(ok -> {
                given.add(id);
                save();
            }, err -> warn("Couldn't give the Evader role", err));
        for (String id : take(given, wanted)) {
            if (!have.contains(id)) { // left the Discord, or lost it by hand
                given.remove(id);
                save();
            } else g.removeRoleFromMember(here.get(id), r).reason("EvadeDiscord: no Evader rank any more").queue(ok -> {
                given.remove(id);
                save();
            }, err -> warn("Couldn't take the Evader role", err));
        }
    }

    private String name() {
        return pl.getConfig().getString("hcf-roles.evader-name", "Evader").trim();
    }

    /** The role by its saved id, else one with that name and no permissions, else a new one. */
    private void role(Guild g, Consumer<Role> then) {
        String id = data.getString("role", "");
        Role r = id.isEmpty() ? null : g.getRoleById(id);
        if (r == null) r = g.getRolesByName(name(), true).stream().filter(x -> x.getPermissionsRaw() == 0 && !x.isManaged()).findFirst().orElse(null);
        if (r != null) {
            remember(r);
            then.accept(r);
            return;
        }
        if (making) return;
        making = true;
        g.createRole().setName(name()).setColor(COLOR).setPermissions(0L).setHoisted(false).setMentionable(false)
                .reason("EvadeDiscord: HCF's top store rank").queue(made -> {
                    making = false;
                    remember(made);
                    place(g, made);
                    then.accept(made);
                }, err -> {
                    making = false;
                    warn("Couldn't make the Evader role", err);
                });
    }

    /** New roles start at the bottom, where Member's color would win: move it right above Member. */
    private void place(Guild g, Role made) {
        String id = pl.getConfig().getString("roles.member", "");
        Role member = id.isEmpty() ? null : g.getRoleById(id);
        if (member == null) return;
        g.modifyRolePositions().selectPosition(made).moveTo(member.getPosition())
                .queue(null, err -> warn("Couldn't move the Evader role above Member", err));
    }

    private void remember(Role r) {
        if (r.getId().equals(data.getString("role"))) return;
        synchronized (data) {
            data.set("role", r.getId());
        }
        save();
    }

    private void save() {
        synchronized (data) {
            data.set("given", new ArrayList<>(new TreeSet<>(given)));
            try {
                data.save(file);
            } catch (IOException e) {
                pl.getLogger().warning("evader-role.yml: " + e.getMessage());
            }
        }
    }

    private void warn(String what, Throwable err) {
        pl.getLogger().warning(what + ": " + err.getMessage());
    }
}
