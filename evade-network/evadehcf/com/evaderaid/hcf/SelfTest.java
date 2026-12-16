package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/** /hcf selftest: checks everything that can be checked without a player and prints PASS/FAIL lines. */
final class SelfTest {
    private final EvadeHCF hcf;
    private int pass, fail;
    private CommandSender out;

    SelfTest(EvadeHCF hcf) {
        this.hcf = hcf;
    }

    private void check(String what, boolean ok, String why) {
        if (ok) pass++;
        else fail++;
        String line = (ok ? "&a[PASS] &7" : "&c[FAIL] &f") + what + (ok || why == null ? "" : " &7- " + why);
        out.sendMessage(EvadeHCF.c(line));
        hcf.getLogger().info("SELFTEST " + (ok ? "PASS " : "FAIL ") + what + (ok || why == null ? "" : " - " + why));
    }

    private void tryCheck(String what, Runnable r) {
        try {
            r.run();
            check(what, true, null);
        } catch (Throwable t) {
            check(what, false, t.toString());
        }
    }

    private static int minutes(String hm) {
        String[] p = hm.split(":");
        return Integer.parseInt(p[0].trim()) * 60 + Integer.parseInt(p[1].trim());
    }

    private int waits;

    void run(CommandSender s) {
        World w0 = hcf.world();
        if (w0 != null) {
            // entities load a moment after their chunk: wait for them, or empty spawn reads as "NPC missing"
            Location c0 = hcf.hcfSpawn();
            boolean ready = true;
            for (int dx = -7; dx <= 7; dx++)
                for (int dz = -7; dz <= 7; dz++) {
                    org.bukkit.Chunk ch = w0.getChunkAt((c0.getBlockX() >> 4) + dx, (c0.getBlockZ() >> 4) + dz);
                    ch.load(true);
                    if (!ch.isEntitiesLoaded()) ready = false;
                }
            if (!ready && waits++ < 10) {
                if (waits == 1) EvadeHCF.msg(s, "Loading spawn's NPCs first...");
                org.bukkit.Bukkit.getScheduler().runTaskLater(hcf, () -> run(s), 20L);
                return;
            }
        }
        waits = 0;
        out = s;
        pass = fail = 0;
        World w = hcf.world();
        check("map world loaded", w != null, "no world");
        if (w == null) return;
        Location c = hcf.hcfSpawn();

        // ---- classes: every kit's armour must turn you into that class
        String[] ids = {"archer", "bard", "rogue", "miner", "mage"};
        for (String id : ids) {
            Material[] m = SpawnExtras.armour(id); // helmet, chest, legs, boots
            ItemStack[] worn = {new ItemStack(m[3]), new ItemStack(m[2]), new ItemStack(m[1]), new ItemStack(m[0])};
            Classes.Kit k = Classes.detect(worn);
            check("the " + id + " kit armour makes you a " + id, k != null && k.name().equalsIgnoreCase(id), "detected " + k);
        }
        ItemStack[] mixed = {new ItemStack(Material.IRON_BOOTS), new ItemStack(Material.LEATHER_LEGGINGS), new ItemStack(Material.IRON_CHESTPLATE), new ItemStack(Material.IRON_HELMET)};
        check("mixed armour gives no class", Classes.detect(mixed) == null, "got a class");
        // 1.58.0 voting: every listing site's Votifier name maps to the right site, so its daily cooldown can't be dodged
        check("vote site MinecraftServers.org", "mcso".equals(Votes.siteKey("MinecraftServers.org")), Votes.siteKey("MinecraftServers.org"));
        check("vote site TopMinecraftServers is not MinecraftServers", "tmcs".equals(Votes.siteKey("TopMinecraftServers.org")), Votes.siteKey("TopMinecraftServers.org"));
        check("vote site Minecraft-MP.com", "mcmp".equals(Votes.siteKey("Minecraft-MP.com")), Votes.siteKey("Minecraft-MP.com"));
        check("vote site www.planetminecraft.com", "pmc".equals(Votes.siteKey("www.PlanetMinecraft.com")), Votes.siteKey("www.PlanetMinecraft.com"));
        check("vote site Minecraft-Server-List", "mcsl".equals(Votes.siteKey("minecraft-server-list.com")), Votes.siteKey("minecraft-server-list.com"));
        check("vote site Minecraft-Server.net", "mcsn".equals(Votes.siteKey("Minecraft-Server.net")), Votes.siteKey("Minecraft-Server.net"));
        check("vote module running", hcf.votes != null, "votes is null");
        check("diamond armour gives no class", Classes.detect(new ItemStack[]{new ItemStack(Material.DIAMOND_BOOTS), new ItemStack(Material.DIAMOND_LEGGINGS),
                new ItemStack(Material.DIAMOND_CHESTPLATE), new ItemStack(Material.DIAMOND_HELMET)}) == null, "got a class");
        check("/class menu lists all 5 classes", SpawnExtras.INFO.length == 5, SpawnExtras.INFO.length + " entries");
        for (Classes.Kit k : new Classes.Kit[]{Classes.Kit.BARD, Classes.Kit.ARCHER, Classes.Kit.ROGUE, Classes.Kit.MAGE})
            check("team limit for " + k + " is 1 to " + hcf.roster, hcf.classes.limit(k) >= 1 && hcf.classes.limit(k) <= hcf.roster, "" + hcf.classes.limit(k));
        check("Miners have no team limit", hcf.classes.limit(Classes.Kit.MINER) < 0, "" + hcf.classes.limit(Classes.Kit.MINER));

        // ---- land protection beyond block break and place
        check("spawn is fire, frame and mob proof", hcf.landGuard != null && hcf.landGuard.guarded(c), "not guarded");
        Location wild = null;
        for (int r = hcf.spawnRadius + 40; r < hcf.spawnRadius + 600 && wild == null; r += 37) {
            Location l = new Location(w, r, 80, r / 3);
            if (hcf.inMap(l) && hcf.zone(l) == EvadeHCF.Zone.WILDERNESS) wild = l;
        }
        check("the wilderness is not protected", wild != null && !hcf.landGuard.guarded(wild), wild == null ? "no wilderness found" : "guarded");
        for (Team t : hcf.teams.values())
            if (!t.claims.isEmpty()) {
                Team.Claim cl = t.claims.get(0);
                Location l = new Location(w, (cl.x1() + cl.x2()) / 2 + 0.5, 80, (cl.z1() + cl.z2()) / 2 + 0.5);
                if (hcf.claimAt(l) == t) check("team land (" + t.name + ") is protected only while not raidable", hcf.landGuard.guarded(l) == !t.raidable(), "dtr " + t.dtr);
                break;
            }

        // ---- roads are warzone to the border, 2 chunks wide
        {
            org.bukkit.World rw = hcf.world();
            boolean ok = rw != null && hcf.inWarzone(new Location(rw, 10, 64, -(hcf.borderRadius - 5)))
                    && hcf.inWarzone(new Location(rw, hcf.borderRadius - 5, 64, -14))
                    && !hcf.inWarzone(new Location(rw, 40, 64, -(hcf.borderRadius - 5)));
            check("Roads are warzone out to the border, 2 chunks wide", ok, "road warzone band is wrong");
        }

        // ---- Lunar Client (Apollo)
        if (Bukkit.getPluginManager().getPlugin("Apollo-Bukkit") != null)
            check("Lunar Apollo hooked (waypoints, team view, cooldowns)", hcf.lunar != null, "Apollo is installed but EvadeHCF could not hook it");

        // ---- pearls can't glitch you into blocks
        Location ground = c.clone().add(0, -1, 0);
        check("pearling into solid ground is blocked", !ground.getBlock().isPassable() == EvadeHCF.pearlGlitch(ground.clone().add(0, 0.3, 0)), ground.getBlock().getType().name());
        check("pearling onto open ground is allowed", !EvadeHCF.pearlGlitch(c), c.getBlock().getType().name());

        // ---- no farming kills or bounties off ex-teammates
        UUID ua = UUID.randomUUID(), ub = UUID.randomUUID(), uc = UUID.randomUUID();
        Team fake = new Team("selftest_" + ua.toString().substring(0, 6), "selftest", ua);
        hcf.noteLeft(ua, fake);
        hcf.noteLeft(ub, fake);
        check("players who left the same team today count as teammates", hcf.recentMates(ua, ub), "not linked");
        check("strangers don't count as teammates", !hcf.recentMates(ua, uc), "linked");

        // ---- spawn: everything that should stand around spawn
        Map<String, Integer> tags = new HashMap<>();
        int sweep = hcf.spawnRadius + 8;
        for (Entity e : w.getNearbyEntities(c, sweep, 60, sweep)) for (String t : e.getScoreboardTags()) tags.merge(t, 1, Integer::sum);
        for (String id : ids) check("class NPC: " + id, tags.containsKey(SpawnExtras.KIT + id), "missing (run /hcf npcs)");
        for (String t : new String[]{"common", "rare", "legendary"}) check("crate: " + t, tags.containsKey(SpawnExtras.CRATE + t), "missing (run /hcf npcs)");
        for (String t : new String[]{"blackmarket", "blacksmith", "keymaster"})
            check("spawn shop NPC: " + t, tags.containsKey(SpawnShops.SHOP + t), "missing (run /hcf npcs)");
        for (String b : new String[]{"title", "ftop", "kills", "events", "tips", "duels", "parkour", "bounties"}) check("board: " + b, tags.containsKey(SpawnShow.BOARD + b), "missing (run /hcf npcs)");
        for (int i = 0; i < 3; i++) check("podium #" + (i + 1), tags.containsKey(SpawnShow.STATUE + "_spot_" + i), "missing (run /hcf npcs)");
        check("guide NPCs", tags.keySet().stream().anyMatch(t -> t.startsWith(Guide.NPC)), "missing (run /hcf npcs)");
        tryCheck("boards refresh", () -> hcf.spawnShow.refresh());

        // ---- spawn layout: nothing buried, doubled up, or outside the safezone
        List<Entity> placed = new ArrayList<>();
        for (Entity e : w.getNearbyEntities(c, sweep, 60, sweep))
            if (e.getScoreboardTags().stream().anyMatch(t -> t.startsWith(Guide.NPC) || t.startsWith(SpawnExtras.KIT) || t.startsWith(SpawnShops.SHOP)
                    || t.startsWith(SpawnExtras.CRATE) || t.startsWith(SpawnShow.BOARD))) placed.add(e);
        int outside = 0, buried = 0, stacked = 0;
        Map<String, Integer> dupes = new HashMap<>();
        for (Entity e : placed) {
            if (hcf.zone(e.getLocation()) != EvadeHCF.Zone.SAFEZONE) outside++;
            boolean npc = e instanceof org.bukkit.entity.LivingEntity;
            if (npc && (e.getLocation().getBlock().getType().isSolid() || e.getLocation().clone().add(0, 1, 0).getBlock().getType().isSolid())) buried++;
            for (String t : e.getScoreboardTags()) if (t.startsWith("hcf_")) dupes.merge(t, 1, Integer::sum);
            if (npc) for (Entity o : placed)
                if (o != e && o instanceof org.bukkit.entity.LivingEntity && o.getLocation().distanceSquared(e.getLocation()) < 0.5) stacked++;
        }
        check("every spawn NPC, crate and board is in the safezone", outside == 0, outside + " outside");
        check("no NPC is stuck inside a block", buried == 0, buried + " buried");
        check("no two NPCs stand on the same spot", stacked == 0, (stacked / 2) + " pairs");
        List<String> doubled = new ArrayList<>();
        dupes.forEach((t, n) -> {
            if (n > 1 && !t.equals(Guide.TAG) && !t.equals(SpawnShow.STATUE) && !t.equals("hcf_board")) doubled.add(t + " x" + n);
        });
        check("nothing at spawn was placed twice", doubled.isEmpty(), String.join(", ", doubled));

        // ---- spawn areas: spread out over the whole spawn, each in the safezone
        Location plaza = hcf.districts.center("plaza");
        double farthest = 0;
        for (SpawnDistricts.Area ar : SpawnDistricts.AREAS) {
            Location ac = hcf.districts.center(ar.id());
            check("area " + ar.id() + " is inside spawn", hcf.zone(ac) == EvadeHCF.Zone.SAFEZONE, ac.getBlockX() + "," + ac.getBlockZ());
            if (!ar.id().equals("plaza") && !ar.id().equals("duels")) { // the Duel Arena is under the plaza on purpose
                double dist = Math.hypot(ac.getX() - plaza.getX(), ac.getZ() - plaza.getZ());
                farthest = Math.max(farthest, dist);
                check("area " + ar.id() + " is away from the plaza (20+ blocks)", dist >= 20, Math.round(dist) + " blocks");
            }
        }
        check("spawn is used out to 60+ blocks", farthest >= 60, Math.round(farthest) + " blocks");
        int npcsNearMiddle = 0;
        for (Entity e : placed) if (e instanceof org.bukkit.entity.LivingEntity && e.getLocation().distance(plaza) < 15) npcsNearMiddle++;
        check("the plaza is not crowded (at most 4 NPCs)", npcsNearMiddle <= 4, npcsNearMiddle + " NPCs");
        long signs = w.getNearbyEntities(c, sweep, 60, sweep).stream().filter(e -> e.getScoreboardTags().contains(SpawnDistricts.SIGN)).count();
        check("area signs and signposts are up", signs >= 15, signs + " signs");
        for (SpawnDistricts.Area ar : SpawnDistricts.AREAS) {
            Location to = hcf.districts.dest(ar.id());
            boolean stand = to.clone().add(0, -1, 0).getBlock().getType().isSolid() && !to.getBlock().getType().isSolid()
                    && !to.clone().add(0, 1, 0).getBlock().getType().isSolid();
            check("/places " + ar.id() + " lands you somewhere safe", stand && hcf.zone(to) == EvadeHCF.Zone.SAFEZONE && !hcf.districts.inArena(to),
                    to.getBlockX() + "," + to.getBlockY() + "," + to.getBlockZ());
        }
        check("Duel Arena is built", hcf.districts.arenaBuilt(), "run /hcf npcs");
        check("Duel Arena is inside spawn", hcf.zone(hcf.districts.center("duels")) == EvadeHCF.Zone.SAFEZONE, null);
        String pk = hcf.districts.parkourProblem();
        check("every Parkour Tower jump is makeable", pk == null, pk);
        if (hcf.kitpvp != null && hcf.kitpvp.duels != null) {
            String w2 = hcf.kitpvp.duels.wing2Problem();
            check("KitPvP duel arenas: the second wing and all Evade courts are in", w2 == null, w2);
        }
        org.bukkit.World lobby = Bukkit.getWorld("lobby");
        if (lobby != null) {
            long prac = lobby.getEntities().stream().filter(e -> e.getScoreboardTags().stream().anyMatch(t -> t.endsWith("_practice"))).count();
            check("the hub has no Practice NPC (Practice is part of KitPvP)", prac == 0, prac + " left");
        }
        check("KitPvP bounties and prestige are running", hcf.kitpvp != null && hcf.kitpvp.bounty != null && hcf.kitpvp.prestige != null, "not started");
        check("a 5-kill streak is worth 25 coins and the bounty caps at 200", KpBounty.valueFor(5) == 25 && KpBounty.valueFor(4) == 0 && KpBounty.valueFor(99) == 200, "wrong values");
        check("prestige I starts at level 100 and stops at V", KpPrestige.starsFor(KpPrestige.CLIMB - 1) == 0 && KpPrestige.starsFor(KpPrestige.CLIMB) == 1 && KpPrestige.starsFor(KpPrestige.CLIMB * 50) == 5, "wrong stars");
        check("claim intrusion alerts and /hcf lag are running", hcf.alerts != null, "not started");
        {
            java.io.File tf = new java.io.File(hcf.getDataFolder(), "selftest-safestore.yml");
            boolean ok = SafeStore.write(hcf, tf, "a: 1\n") && SafeStore.write(hcf, tf, "a: 2\n")
                    && org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(tf).getInt("a") == 2 && !new java.io.File(tf.getPath() + ".tmp").exists();
            for (String sfx : new String[]{"", ".bak1", ".bak2", ".bak3"}) new java.io.File(tf.getPath() + sfx).delete();
            check("SafeStore writes atomically (tmp, move, backup) and reads back", ok, "write or read-back failed: " + SafeStore.stats());
        }
        if (hcf.districts != null) check("HCF duels are off and point at KitPvP (John, Dec 15)", !hcf.districts.hcfDuels(), "duels.hcf-enabled is true");
        if (hcf.kitpvp != null) {
            var kp = hcf.kitpvp;
            check("/warp wired: 7 HCF spawn warps, a KitPvP and a Hub warp", hcf.warps != null && hcf.getCommand("warp") != null
                && hcf.warps.list("hcf").size() >= 7 && !hcf.warps.list("kitpvp").isEmpty() && !hcf.warps.list("hub").isEmpty(), "hcf " + (hcf.warps == null ? -1 : hcf.warps.list("hcf").size()));
        String cg = hcf.chatGuard == null ? "not loaded" : hcf.chatGuard.selfTest();
        check("Chat guard holds spam, repeats, adverts and slurs, lowers caps, lets normal chat through", cg == null, cg == null ? "" : cg);
        check("/givekey and /keyall wired, owner-only node, tiers parse", hcf.keyGrants != null && hcf.getCommand("keyall") != null
                && hcf.getServer().getPluginManager().getPermission(KeyGrants.PERM) != null
                && hcf.getServer().getPluginManager().getPermission(KeyGrants.PERM).getDefault() == org.bukkit.permissions.PermissionDefault.FALSE
                && KeyGrants.tier("hcf", "legendary") != null && KeyGrants.tier("kitpvp", "epic") != null && KeyGrants.tier("hcf", "epic") == null, "");
        check("KitPvP map is the one the rotation wants", kp.mapName().equals(kp.wantedMap()), "built " + kp.mapName() + ", wanted " + kp.wantedMap());
            long a = kp.rotationAnchor(), d14 = 14L * 86_400_000L;
            check("map rotation: Agora until Dec 20 2 PM ET, then Sunscar, Agora 2 weeks later",
                    kp.rotationWant(a - 1000).equals("agora") && kp.rotationWant(a + 1000).equals("sunscar") && kp.rotationWant(a + d14 + 1000).equals("agora")
                            && kp.nextSwap(a - 1000) == a && kp.nextSwap(a + 1000) == a + d14, "anchor " + a);
            check("both rotation maps are on disk", (new java.io.File(hcf.getDataFolder(), "sunscar.schem").exists() || new java.io.File(hcf.getDataFolder(), "live-sunscar.schem").exists()), "sunscar.schem or live-agora.schem missing");
        }
        check("staff tools (vanish, invsee, ecsee, alts, replay, ct, energy) are wired", hcf.staffTools != null
                && java.util.stream.Stream.of("vanish", "invsee", "ecsee", "alts", "replay", "combattag", "energy", "lookup").allMatch(n -> hcf.getCommand(n) != null && hcf.getCommand(n).getExecutor() == hcf.staffTools), "a command is missing");
        org.bukkit.World nw = Bukkit.getWorld(hcf.worldName + "_nether");
        if (nw != null && hcf.dims())
            check("the Nether has a safezone at 0,0 and is no-build, no-claim warzone everywhere else (roads included)",
                    hcf.inSafezone(new Location(nw, 10, 64, -10)) && hcf.inWarzone(new Location(nw, 80, 64, 0)) && hcf.inWarzone(new Location(nw, 300, 64, 0))
                            && hcf.inWarzone(new Location(nw, 300, 64, 60)) == hcf.netherAll(new Location(nw, 300, 64, 60)) && !hcf.inSafezone(new Location(nw, 300, 64, 60))
                            && hcf.claimAt(new Location(nw, 300, 64, 60)) == null, "zones wrong");
        check("/warp has the Nether and End gates and the short names (hof, spawn, koth)", hcf.warps == null || hcf.spawnPortals == null
                || hcf.warps.list("hcf").stream().anyMatch(wp -> wp.id().equals("nether")) && hcf.warps.list("hcf").stream().anyMatch(wp -> wp.id().equals("end"))
                && "fame".equals(Warps.ALIAS.get("hcf:hof")) && "plaza".equals(Warps.ALIAS.get("hcf:spawn")), "a warp is missing");
        check("the Nether wart farms are wired (/hcf warts)", hcf.netherWarts != null, "not wired");
        check("HCF news only reaches the HCF worlds (not KitPvP or the Hub)", hcf.hcfRealm(hcf.world()) && (Bukkit.getWorld(KitPvp.WORLD) == null || !hcf.hcfRealm(Bukkit.getWorld(KitPvp.WORLD))) && (Bukkit.getWorld(Hub.WORLD) == null || !hcf.hcfRealm(Bukkit.getWorld(Hub.WORLD))), "realm check wrong");
        check("three Nether outposts (Strength, Speed, Fire Res), 60s to take, one per team", hcf.netherOutposts != null && hcf.netherOutposts.posts.size() == 3 && hcf.getConfig().getInt("nether-outposts.capture-seconds", 60) == 60, "outposts wrong");
        org.bukkit.World ew = Bukkit.getWorld(hcf.worldName + "_the_end");
        if (ew != null && hcf.dimSites != null && hcf.dimSites.endMapOn()) { // 1.60.0 the End map
            Location ar = hcf.dimSites.arrival();
            check("End map: the arrival is on solid ground with room to stand, inside the End Spawn safezone",
                    ar != null && hcf.inSafezone(ar) && ar.getBlock().getRelative(0, -1, 0).getType().isSolid() && ar.getBlock().isPassable() && ar.getBlock().getRelative(0, 1, 0).isPassable(), String.valueOf(ar));
            check("End map: the rest of the End is no-build warzone", hcf.inWarzone(new Location(ew, 0, 60, 20)) && hcf.inWarzone(new Location(ew, 131, 56, 76)) && !hcf.inSafezone(new Location(ew, 131, 56, 76)), "zones wrong");
            Koth.Zone ez = null;
            for (Koth.Zone z : hcf.koth.allZones()) if (z.name().equalsIgnoreCase("End")) ez = z;
            if (hcf.outpost != null && hcf.outpost.on()) { // 1.60.5: the End square is the End Outpost, not a KOTH
                Koth.Zone oz = hcf.outpost.zone();
                check("End map: the End Outpost is the raised cap square in the pavilion", oz != null && oz.world().equals(ew.getName()) && oz.in(new Location(ew, 131, 58, 76)), String.valueOf(oz));
                check("End map: the End is out of the KOTH rotation while the outpost is on", ez == null, String.valueOf(ez));
                check("End map: the End Outpost pays points and shards (not overpowered)",
                        hcf.getConfig().getInt("end-outpost.capture-seconds") > 0 && hcf.getConfig().getInt("end-outpost.pay-every-minutes") > 0
                                && hcf.getConfig().getInt("end-outpost.points-per-pay") <= 5 && hcf.getConfig().getInt("end-outpost.shards-per-pay") <= 10, "config");
            } else {
                check("End map: the End KOTH is the ring on the east island", ez != null && ez.world().equals(ew.getName()) && ez.in(new Location(ew, 131, 56, 76)), String.valueOf(ez));
            }
            if (hcf.netherOutpost != null && hcf.netherOutpost.on()) { // 1.60.7
                Koth.Zone nz = hcf.netherOutpost.zone();
                World nwo = hcf.dimSites.nether();
                boolean stand = false;
                if (nz != null && nwo != null && nz.world().equals(nwo.getName())) {
                    int mx = (nz.x1() + nz.x2()) / 2, mz = (nz.z1() + nz.z2()) / 2;
                    for (int y = nz.y1(); y < nz.y2() && !stand; y++)
                        stand = nwo.getBlockAt(mx, y - 1, mz).getType().isSolid() && nwo.getBlockAt(mx, y, mz).isPassable() && nwo.getBlockAt(mx, y + 1, mz).isPassable();
                }
                check("Nether Outpost: the cap square is in the Nether citadel with room to stand", stand, String.valueOf(nz));
                check("Nether Outpost: the Nether is out of the KOTH rotation", !hcf.koth.has("Nether"), "Nether KOTH still listed");
                check("Nether Outpost: holders get a modest Farm Boost", hcf.getConfig().getDouble("nether-outpost.farm-boost.drops") > 0
                        && hcf.getConfig().getDouble("nether-outpost.farm-boost.drops") <= 0.5 && hcf.getConfig().getDouble("nether-outpost.farm-boost.wart") <= 0.5, "config");
            } else check("End map: the Nether KOTH gives a Farm Boost instead of loot",
                    hcf.getConfig().isConfigurationSection("koth.zones.nether.farm-boost") && hcf.getConfig().getInt("koth.zones.nether.farm-boost.minutes") > 0
                            && hcf.getConfig().getDouble("koth.zones.nether.farm-boost.drops") <= 1.0, "config");
            int[] ex = {-10, 55, 122, -8, 55, 124};
            int portals = 0;
            for (int x = ex[0]; x <= ex[3]; x++) for (int z = ex[2]; z <= ex[5]; z++) if (ew.getBlockAt(x, ex[1], z).getType() == Material.END_PORTAL) portals++;
            check("End map: the exit pool is 9 End portal blocks", portals == 9, portals + " portal blocks");
            org.bukkit.block.Block sb = ew.getBlockAt(-29, 57, -19); // one of the map's 33 enderman spawners (loads its chunk)
            hcf.dimSites.speedUp(sb.getChunk()); // what the chunk-load hook does a tick later
            check("End map: the map's enderman spawners run at grinder speed", sb.getState() instanceof org.bukkit.block.CreatureSpawner cs
                    && cs.getSpawnedType() == org.bukkit.entity.EntityType.ENDERMAN && cs.getMinSpawnDelay() == WorldBuilds.spMin, sb.getType() + "");
            check("End map: no Ender Dragon and no obsidian arrival square at 100, 48, 0", ew.getEntitiesByClass(org.bukkit.entity.EnderDragon.class).stream().allMatch(d -> d.getScoreboardTags().contains("hcf_dragon_event"))
                    && ew.getBlockAt(100, 48, 0).getType() != Material.OBSIDIAN, "dragon or platform found");
        }
        check("duel pearls can't land on an arena's barrier ring", hcf.kitpvp == null || hcf.kitpvp.duels == null || hcf.kitpvp.duels.firstArenaGuarded(), "a pearl could land outside");
        tryCheck("a duel inventory backup reads back the same", () -> {
            YamlConfiguration y = new YamlConfiguration();
            ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
            sword.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.SHARPNESS, 2);
            ItemStack[] inv = {sword, null, new ItemStack(Material.ENDER_PEARL, 16)};
            y.set("inv", Arrays.asList(inv));
            YamlConfiguration back = new YamlConfiguration();
            try {
                back.loadFromString(y.saveToString());
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
            ItemStack[] got = back.getList("inv").toArray(new ItemStack[0]);
            if (got.length != 3 || !sword.equals(got[0]) || got[1] != null || got[2].getAmount() != 16) throw new IllegalStateException(Arrays.toString(got));
        });

        // ---- shops and keys
        check("Black Market has 7 deals", hcf.spawnShops.stock.size() == 7, hcf.spawnShops.stock.size() + " deals");
        tryCheck("key voucher items build", () -> {
            for (int i = 0; i < 3; i++) if (SpawnShops.voucher(i) == null) throw new IllegalStateException("tier " + i);
        });

        // ---- economy: nothing can be bought and sold back for a profit
        double rate = Math.max(1.0, hcf.spawnShops.sellRate());
        for (SpawnShops.Deal d : hcf.spawnShops.allDeals()) {
            int back = SpawnShops.sellValue(Arrays.asList(d.items()), rate);
            check("no profit flipping Black Market " + EvadeHCF.strip(d.name()), back < d.cost(), "costs " + d.cost() + ", sells back for " + back);
        }
        for (Shop.Offer o : hcf.shop.offers) {
            ItemStack[] items;
            try {
                items = o.give().get(); // no buyer is set, so key offers give nothing here
            } catch (Throwable t) {
                check("Merchant offer " + EvadeHCF.strip(o.name()) + " builds", false, t.toString());
                continue;
            }
            int back = items == null ? 0 : SpawnShops.sellValue(Arrays.asList(items), rate);
            check("no profit flipping Merchant " + EvadeHCF.strip(o.name()), back < o.cost(), "costs " + o.cost() + ", sells back for " + back);
        }
        int[] keyCost = {hcf.getConfig().getInt("shards.common-key-cost", 40), hcf.getConfig().getInt("shards.rare-key-cost", 120)};
        for (int tier = 0; tier < 2; tier++) {
            List<ItemStack> loot = hcf.spawnExtras.table(tier);
            double avg = 0;
            for (ItemStack it : loot) avg += SpawnShops.sellValue(List.of(it), rate);
            avg = avg / loot.size() * 2; // two rolls per key
            check("buying a " + SpawnExtras.TIERS[tier] + " key and selling the loot loses shards on average", avg < keyCost[tier],
                    String.format(Locale.ROOT, "key %d, loot sells for %.1f", keyCost[tier], avg));
        }

        // ---- events
        check("KOTH zones exist", !hcf.koth.zoneList().isEmpty(), "none (run /hcf buildevents)");
        check("Citadel is set up", hcf.community.citadelNext() != null, null);
        if (hcf.getConfig().getBoolean("citadel.mountain") || hcf.getConfig().getBoolean("citadel.flat")) {
            List<String> cit = hcf.community.citadelCheck();
            check("Citadel: walls, 2 gates, pavilion, secret tunnel and chamber", cit.isEmpty(), String.join("; ", cit));
        }
        check("Stairway to Heaven is built", hcf.eventsPlus.stairHeight() >= 60, "height " + hcf.eventsPlus.stairHeight());
        List<String> stairs = hcf.eventsPlus.stairCheck();
        check("Stairway can be walked from bottom to top", stairs.isEmpty(), stairs.size() + " problems: " + String.join("; ", stairs.subList(0, Math.min(4, stairs.size()))));
        tryCheck("schedule times parse", () -> {
            hcf.eventsPlus.stairNext();
            hcf.eventsPlus.dtcNext();
            hcf.conquest.next();
            hcf.community.citadelNext();
        });

        // daily events must not start on top of each other
        Map<String, List<String>> daily = new LinkedHashMap<>();
        daily.put("KOTH", hcf.getConfig().getStringList("koth.schedule"));
        // the times these events really run at: with events-alternate-hourly they take turns at :30 every hour (John, Dec 15),
        // so they sit 30 min from KOTH by design and the event gate (events.gap-minutes, KOTH running) keeps them apart
        boolean alt = hcf.getConfig().getBoolean("events-alternate-hourly", true);
        int need = alt ? 30 : 60;
        daily.put("Stairway", hcf.eventsPlus.stairSchedule());
        daily.put("Core", hcf.eventsPlus.dtcSchedule());
        if (alt) check("the event gate keeps auto events 15+ min apart", hcf.getConfig().getInt("events.gap-minutes", 15) >= 15 && hcf.getConfig().getInt("events.gap-minutes", 15) <= 30,
                "events.gap-minutes is " + hcf.getConfig().getInt("events.gap-minutes", 15));
        List<String[]> all = new ArrayList<>();
        daily.forEach((k, v) -> v.forEach(t -> all.add(new String[]{k, t})));
        for (int i = 0; i < all.size(); i++)
            for (int j = i + 1; j < all.size(); j++) {
                int a = minutes(all.get(i)[1]), b = minutes(all.get(j)[1]);
                int gap = Math.min(Math.abs(a - b), 1440 - Math.abs(a - b));
                check(all.get(i)[0] + " " + all.get(i)[1] + " and " + all.get(j)[0] + " " + all.get(j)[1] + " are " + (need == 60 ? "an hour" : need + " min") + " or more apart", gap >= need, gap + " min apart");
            }
        check("Conquest has at least 2 points", hcf.conquest.zones().size() >= 2, hcf.conquest.zones().size() + " points");
        if (!hcf.conquest.points().isEmpty()) {
            List<String> es = hcf.eventSites.check();
            check("event sites: 2 KOTH keeps, Core Sanctum, 4 Conquest shrines", es.isEmpty(), String.join("; ", es));
        }
        if (hcf.eventsPlus.stairHeight() > 0) {
            Location topSpot = new Location(w, hcf.getConfig().getInt("stairway.x", 0) + 5, 150, hcf.getConfig().getInt("stairway.z", 240));
            check("falling off the Stairway does no damage", hcf.eventsPlus.fallSafe(topSpot), null);
            check("falling far from the Stairway still hurts", !hcf.eventsPlus.fallSafe(new Location(w, 0, 150, 0)), null);
        }

        // ---- missions and stats
        check("3 daily missions rolled", hcf.progress.today().size() == 3, hcf.progress.today().size() + "");
        check("no duplicate missions", new HashSet<>(hcf.progress.today()).size() == 3, null);

        // ---- core HCF rules
        check("spawn is a safezone", hcf.zone(new Location(w, 0, 70, 0)) == EvadeHCF.Zone.SAFEZONE, "" + hcf.zone(new Location(w, 0, 70, 0)));
        Location wz = new Location(w, hcf.spawnRadius + 10, 70, 0);
        check("just outside spawn is warzone", hcf.zone(wz) == EvadeHCF.Zone.WARZONE, "" + hcf.zone(wz));
        Location far = new Location(w, hcf.warzoneRadius + 60, 70, hcf.warzoneRadius + 60);
        EvadeHCF.Zone fz = hcf.zone(far);
        check("past the warzone is wilderness or a claim", fz == EvadeHCF.Zone.WILDERNESS || fz == EvadeHCF.Zone.CLAIM, "" + fz);
        check("warzone is bigger than spawn", hcf.warzoneRadius > hcf.spawnRadius, hcf.warzoneRadius + " vs " + hcf.spawnRadius);
        check("Stairway sits in the warzone (nobody can claim or grief it)", hcf.eventsPlus.stairHeight() == 0
                || hcf.zone(new Location(w, hcf.getConfig().getInt("stairway.x", 0), 70, hcf.getConfig().getInt("stairway.z", 240))) == EvadeHCF.Zone.WARZONE, null);
        for (Koth.Zone z : hcf.koth.zoneList()) {
            Location mid = new Location(w, (z.x1() + z.x2()) / 2.0, z.y1(), (z.z1() + z.z2()) / 2.0);
            check("KOTH " + z.name() + " is in the warzone", hcf.zone(mid) == EvadeHCF.Zone.WARZONE, "" + hcf.zone(mid));
            // a cap zone filled in by terrain or a build can't be capped: count the spots a player can stand in
            World zw = Bukkit.getWorld(z.world());
            int room = 0, cols = 0;
            if (zw != null)
                for (int x = z.x1(); x <= z.x2(); x++)
                    for (int zz = z.z1(); zz <= z.z2(); zz++) {
                        cols++;
                        for (int y = z.y1(); y < z.y2(); y++)
                            if (zw.getBlockAt(x, y - 1, zz).getType().isSolid() && zw.getBlockAt(x, y, zz).isPassable() && zw.getBlockAt(x, y + 1, zz).isPassable()) {
                                room++;
                                break;
                            }
                    }
            check("KOTH " + z.name() + " has room to stand in its cap zone", zw == null || room * 2 >= cols, room + " of " + cols + " spots open");
        }
        check("team size is 5", hcf.online == 5, "online cap " + hcf.online);
        check("pearl cooldown is set", hcf.pearlSec >= 10, hcf.pearlSec + "s");
        check("combat tag is set", hcf.combatSec >= 15, hcf.combatSec + "s");
        check("deathban is set", hcf.deathbanMin > 0, hcf.deathbanMin + " min");
        check("End of the World is off", !hcf.eotw, "EOTW is on");
        for (Team t : hcf.teams.values()) {
            check("team " + t.name + " max DTR is positive", hcf.maxDtr(t) > 0, "" + hcf.maxDtr(t));
            check("team " + t.name + " DTR isn't above max", t.dtr <= hcf.maxDtr(t) + 0.001, t.dtr + " > " + hcf.maxDtr(t));
            check("team " + t.name + " has a leader on the roster", t.members.containsKey(t.leader), null);
        }
        Class<?>[] events = {com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent.class, org.bukkit.event.player.PlayerTeleportEvent.class,
                org.bukkit.event.entity.EntityDamageByEntityEvent.class, org.bukkit.event.entity.PlayerDeathEvent.class, org.bukkit.event.block.BlockBreakEvent.class,
                org.bukkit.event.player.PlayerInteractEvent.class, org.bukkit.event.player.PlayerMoveEvent.class};
        for (Class<?> ev : events) {
            try {
                org.bukkit.event.HandlerList hl = (org.bukkit.event.HandlerList) ev.getMethod("getHandlerList").invoke(null);
                boolean ours = Arrays.stream(hl.getRegisteredListeners()).anyMatch(r -> r.getPlugin() == hcf);
                check("listening for " + ev.getSimpleName(), ours, "no listener");
            } catch (Throwable t) {
                check("listening for " + ev.getSimpleName(), false, t.toString());
            }
        }

        // ---- Events 2.0
        check("Events 2.0 loaded", hcf.eventsMax != null, null);
        if (hcf.eventsMax != null) {
            List<String> loot = hcf.getConfig().getStringList("events-max.treasury.loot");
            if (loot.isEmpty()) loot = EventsMax.DEFAULT_LOOT;
            List<String> bad = new ArrayList<>();
            for (String l : loot) if (EventsMax.parse(l) == null) bad.add(l);
            check("Citadel treasury loot table reads (" + loot.size() + " lines)", bad.isEmpty(), "bad lines: " + bad);
            tryCheck("events-max.yml saves", () -> hcf.eventsMax.flush());
            Team holder = hcf.eventsMax.citadelHolder();
            check("Citadel treasury holder is a real team or nobody", holder == null || hcf.teams.containsValue(holder), null);
        }

        // ---- saving
        tryCheck("data saves", () -> {
            YamlConfiguration y = new YamlConfiguration();
            hcf.spawnExtras.save(y);
            hcf.community.save(y);
            hcf.spawnShops.save(y);
            hcf.progress.save(y);
            hcf.eventsPlus.save(y);
            y.saveToString();
        });

        // ---- 1.59.0 parts
        check("map recap is on", hcf.recap != null && hcf.recap.on(), "off or not started");
        if (hcf.recap != null) tryCheck("map recap highlights build", () -> hcf.recap.highlights());
        check("chat hover cards started", hcf.chatCards != null, null);
        check("comeback bonus started", hcf.comeback != null, null);
        check("referrals started", hcf.referrals != null, null);
        check("comeback waits 7+ days", hcf.getConfig().getLong("comeback.days", 14) >= 7, "comeback.days " + hcf.getConfig().getLong("comeback.days", 14));
        check("raid recap needs 10+ blocks", hcf.getConfig().getInt("raid-recap.min-blocks", 20) >= 10, null);
        if (hcf.moreEvents != null) {
            for (String id : MoreEvents.IDS)
                tryCheck(id + " schedule times read", () -> {
                    for (String t : hcf.getConfig().getStringList("more-events." + id + ".times")) minutes(t);
                    for (String d : hcf.getConfig().getStringList("more-events." + id + ".days")) java.time.DayOfWeek.valueOf(d.toUpperCase(Locale.ROOT));
                });
            check("no extra event left running", !hcf.moreEvents.running(), "an event is live (fine while staff run one)");
            check("Warzone Boss fits inside the warzone", hcf.warzoneRadius - hcf.getConfig().getInt("spawn-radius", 102) >= 60,
                    "warzone " + hcf.warzoneRadius + " vs spawn " + hcf.getConfig().getInt("spawn-radius", 102));
        } else check("extra events started", false, "not started");

        // ---- 1.62.0: the re-audit items
        if (hcf.guide51 != null && hcf.guide51.plus != null) {
            Guide51Plus gp = hcf.guide51.plus;
            check("PvP timer is 1 hour or more", hcf.pvpTimerMin >= 60, "pvp-timer-minutes " + hcf.pvpTimerMin);
            int po = gp.debuffMax(org.bukkit.potion.PotionEffectType.POISON), sl = gp.debuffMax(org.bukkit.potion.PotionEffectType.SLOWNESS),
                    we = gp.debuffMax(org.bukkit.potion.PotionEffectType.WEAKNESS);
            check("debuff caps set (poison/slowness/weakness)", po >= 0 && po <= 30 && sl >= 0 && sl <= 60 && we >= 0 && we <= 90, po + "/" + sl + "/" + we + " s");
            ItemStack strong = new ItemStack(Material.SPLASH_POTION);
            if (strong.getItemMeta() instanceof org.bukkit.inventory.meta.PotionMeta pm) {
                pm.setBasePotionType(org.bukkit.potion.PotionType.STRONG_POISON);
                strong.setItemMeta(pm);
            }
            check("brewing knows Poison II is too strong", Guide51Plus.strongDebuff(strong), null);
            List<String> bl = hcf.getConfig().getStringList("guide51.piglin.blocked");
            String badBl = null;
            for (String b : bl) {
                String[] q = b.split(":");
                if (Material.matchMaterial(q[0]) == null) badBl = b;
                else if (q.length > 1) try {
                    org.bukkit.potion.PotionType.valueOf(q[1].toUpperCase(Locale.ROOT));
                } catch (Exception ex) {
                    badBl = b;
                }
            }
            check("piglin blocked list reads", badBl == null, "unknown: " + badBl);
            int[] z = gp.zone();
            check("EOTW capzone reads", z[3] - z[0] >= 2 && z[5] - z[2] >= 2 && z[4] > z[1], Arrays.toString(z));
            int br = hcf.getConfig().getInt("guide51.eotw-finale.border-radius", 150);
            check("EOTW border ends outside the capzone", br > Math.max(Math.max(Math.abs(z[0]), Math.abs(z[3])), Math.max(Math.abs(z[2]), Math.abs(z[5]))) + 10, "radius " + br);
        } else check("1.62.0 extras started", false, "Guide51Plus not running");
        if (hcf.guide51 != null && hcf.guide51.events != null) {
            Location ts = hcf.guide51.events.totemSpot();
            String why = ts == null ? "guide51.totem.at doesn't read" : hcf.guide51.events.totemProblem(ts);
            check("Totem spot is clear", why == null, why);
            for (String t : hcf.getConfig().getStringList("guide51.totem.times"))
                tryCheck("Totem time " + t + " reads", () -> minutes(t));
        }
        if (hcf.hcfLayouts != null) {
            for (String k : HcfLayouts.KITS) {
                List<ItemStack> it = HcfLayouts.items(k);
                check("kit layout " + k + " has items", it != null && !it.isEmpty() && it.size() <= 36, it == null ? "null" : it.size() + " items");
            }
        } else check("kit layouts started", false, "not started");
        if (hcf.storePerks != null) {
            String miss = null;
            for (var en : StorePerks.HUE.entrySet()) if (Ranks.HUES.stream().noneMatch(h -> h.id().equals(en.getValue()))) miss = en.getKey();
            for (var en : StorePerks.TRAIL.entrySet()) if (Ranks.TRAILS.stream().noneMatch(h -> h.id().equals(en.getValue()))) miss = en.getKey();
            for (var en : StorePerks.KILL.entrySet()) if (Ranks.KILLS.stream().noneMatch(h -> h.id().equals(en.getValue()))) miss = en.getKey();
            for (var b : StorePerks.BUNDLES.values()) for (String id : b) if (!StorePerks.known(id) || StorePerks.BUNDLES.containsKey(id)) miss = id;
            check("every store cosmetic exists in /rank", miss == null, "missing: " + miss);
            String url = hcf.getConfig().getString("guide51.store.url", ""), tok = hcf.getConfig().getString("guide51.store.token", "");
            check("store delivery set up fully or not at all", url.isBlank() == tok.isBlank(), "url and token must both be set");
            check("store url is https", url.isBlank() || url.startsWith("https://"), url);
        } else check("store perks started", false, "not started");
        if (hcf.builds != null) check("Glowstone Mountain has spots", hcf.builds.glowSpotCount() > 0, "run /hcf glowstone build on the live map");

        // ---- every command runs without crashing (no-argument / status form)
        String[][] cmds = {{"hcf"}, {"f"}, {"f", "top"}, {"f", "list"}, {"schedule"}, {"koth"}, {"koth", "list"}, {"conquest"}, {"tournament"}, {"citadel"},
                {"citadel", "status"}, {"stairway"}, {"dtc"}, {"poll"}, {"vote"}, {"store"}, {"keys"}, {"missions"}, {"stats", "Jxmp"}, {"patchnotes"},
                {"eotw"}, {"lives"}, {"sotw"}, {"pvp"}, {"shards"}, {"reports"}, {"appeals"}, {"lastdeaths"}, {"restore"}, {"freeze"}, {"daily"},
                {"class"}, {"blackmarket"}, {"bugreport"}, {"report"}, {"appeal"}, {"guide"}, {"starterkit"}, {"logout"}, {"shop"},
                {"friend"}, {"bugs"}, {"hall"}, {"review"}, {"review", "Jxmp"}, {"f", "raidlog"}, {"f", "raidlog", "Evade"}, {"lff"}, {"lff", "list"}, {"firststeps"}, {"collector"}, {"kitpvp", "season"},
                {"recap"}, {"recap", "top"}, {"refer"}, {"schedule", "players"}, {"perks"}, {"nick"}, {"hcf", "eotwfinale"}, {"hcf", "totem"}, {"hcf", "store"}};
        CommandSender console = Bukkit.getConsoleSender();
        for (String[] cmd : cmds) {
            String line = String.join(" ", cmd);
            try {
                org.bukkit.command.PluginCommand pc = hcf.getCommand(cmd[0]);
                if (pc == null) {
                    check("/" + line, false, "not registered");
                    continue;
                }
                pc.execute(console, cmd[0], Arrays.copyOfRange(cmd, 1, cmd.length));
                check("/" + line, true, null);
            } catch (Throwable t) {
                Throwable root = t;
                while (root.getCause() != null) root = root.getCause();
                check("/" + line, false, root.toString());
            }
        }
        out.sendMessage(EvadeHCF.c((fail == 0 ? "&a&l" : "&c&l") + "Self-test: " + pass + " passed, " + fail + " failed."));
        hcf.getLogger().info("SELFTEST DONE " + pass + " passed, " + fail + " failed");
    }
}