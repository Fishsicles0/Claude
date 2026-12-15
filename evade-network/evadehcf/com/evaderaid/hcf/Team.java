package com.evaderaid.hcf;

import org.bukkit.Location;

import java.util.*;

/** One HCF team: roster, claims, home and DTR. */
final class Team {
    enum Role {MEMBER, CAPTAIN, LEADER}

    final String id;
    String name;
    UUID leader;
    final Map<UUID, Role> members = new LinkedHashMap<>();
    final Set<UUID> invites = new HashSet<>();
    final List<Claim> claims = new ArrayList<>();
    Location home;
    double dtr;
    long regenAt; // ms; DTR stays frozen until this time
    int kills;
    long created = System.currentTimeMillis();

    Team(String id, String name, UUID leader) {
        this.id = id;
        this.name = name;
        this.leader = leader;
        members.put(leader, Role.LEADER);
    }

    double maxDtr(double cap) {
        return Math.min(cap, members.size() + 0.01);
    }

    /** The end-of-map Purge hour (John, Dec 15): every team is raidable while it runs, DTR itself is untouched. */
    static volatile boolean purge;

    boolean raidable() {
        return dtr <= 0 || purge;
    }

    Role role(UUID u) {
        return members.get(u);
    }

    boolean isOfficer(UUID u) {
        Role r = members.get(u);
        return r == Role.CAPTAIN || r == Role.LEADER;
    }

    long claimedBlocks() {
        long n = 0;
        for (Claim c : claims) n += c.area();
        return n;
    }

    /** A rectangle of columns in the HCF world, inclusive on both ends. */
    record Claim(int x1, int z1, int x2, int z2) {
        static Claim of(int ax, int az, int bx, int bz) {
            return new Claim(Math.min(ax, bx), Math.min(az, bz), Math.max(ax, bx), Math.max(az, bz));
        }

        boolean contains(int x, int z) {
            return x >= x1 && x <= x2 && z >= z1 && z <= z2;
        }

        long area() {
            return (long) (x2 - x1 + 1) * (z2 - z1 + 1);
        }

        boolean near(Claim o, int buffer) {
            return x1 - buffer <= o.x2 && x2 + buffer >= o.x1 && z1 - buffer <= o.z2 && z2 + buffer >= o.z1;
        }

        @Override
        public String toString() {
            return x1 + "," + z1 + "," + x2 + "," + z2;
        }

        static Claim parse(String s) {
            String[] p = s.split(",");
            return new Claim(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
        }
    }
}
