package network.evade;

import java.util.*;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.player.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.block.Block;
import java.util.logging.Logger;
import org.bukkit.util.BoundingBox;

/**
 * John's EvadeAC 0.1.2 review engine (GPL-3.0-only), now running inside the merged EvadeAC 1.0.0 plugin
 * next to the EvadeGuard checks. Changes from 0.1.2 are marked "1.0.0:".
 */
public final class EvadeAC implements Listener, CommandExecutor, TabCompleter {
    /** 1.0.0: where flags go besides the casebook (the shared alert stream: chat, Discord, flag log, /guard info). */
    public interface Sink { void flag(Player p, String check, String detail); }
    final JavaPlugin plugin;
    private final Sink sink;
    /** 3.1.0: false when a plugin (area damage, builder's wand) or a spear made this hit or block, not the player's own click. */
    public java.util.function.BiPredicate<Player,org.bukkit.entity.Entity> ownHit=(p,t)->true;
    public java.util.function.Predicate<Player> ownPlace=p->true;
    /** 3.1.0: attributes from items, kits and plugins raise the limits, like the EvadeGuard checks. */
    private static double attr(Player p,org.bukkit.attribute.Attribute a,double def) {
        var i=p.getAttribute(a);
        return i==null?def:i.getValue();
    }
    public EvadeAC(JavaPlugin plugin, Sink sink) { this.plugin = plugin; this.sink = sink; }
    Logger getLogger() { return plugin.getLogger(); }
    Server getServer() { return plugin.getServer(); }
    private record Profile(String name,double reach,double speed,int places) {}
    private static final class State {
        UUID opponent;
        long until;
        Engine.Tracking tracking=new Engine.Tracking();
        Engine.History boxes=new Engine.History();
        Engine.Rate rate=new Engine.Rate();
        Engine.Evidence reach=new Engine.Evidence(), speed=new Engine.Evidence(), build=new Engine.Evidence();
        long warm, pause, start;
        double x,z;
        State(long tick) {warm=tick+12;}
    }
    private final Map<UUID,State> data=new HashMap<>();
    final Set<UUID> watching=new HashSet<>();
    final Casebook book=new Casebook();
    String[] inspect(Player p) {
        State s=data.get(p.getUniqueId());
        String status=s==null || tick<s.warm?"Warming up":ready(p,s)?"Eligible":"Out of scope";
        return new String[]{"World: "+p.getWorld().getName(),"Profile: "+profile(p).name,
            "Ping: "+p.getPing()+" ms","Mode: "+p.getGameMode(),"Base eligibility: "+status,
            "Motion grace: "+(s==null?0:Math.max(0,s.pause-tick))+" ticks"};
    }
    final Settings settings=new Settings();
    private final Menu menu=new Menu(this);
    void changed() { profiles.clear(); data.clear(); }
    String[] stats() {
        return new String[]{"Melee hits: "+attacks,"Motion windows: "+moves,
            "Placements: "+places,"Alerts: "+alerts,"Tracked players: "+data.size()};
    }
    void toggle(Player p) {
        if(watching.add(p.getUniqueId())) p.sendMessage("EvadeAC alerts on");
        else { watching.remove(p.getUniqueId()); p.sendMessage("EvadeAC alerts off"); }
    }
    private final Map<UUID,Profile> profiles=new HashMap<>();
    private long tick,previous,attacks,moves,places,alerts;
    private State state(Player p) {
        return data.computeIfAbsent(p.getUniqueId(),id->new State(tick));
    }
    private Profile profile(Player p) {
        return profiles.computeIfAbsent(p.getWorld().getUID(),id->{
            var config=settings.yaml;
            // 1.6.0: a world that isn't listed uses fallback-profile (default hcf, the lenient one), not the strict practice
            String fallback=config.getString("fallback-profile","hcf");
            if(!config.isConfigurationSection("profiles."+fallback)) fallback=config.getString("profile","practice");
            String name=config.getString("worlds."+p.getWorld().getName(),fallback);
            String key="profiles."+name+".";
            return new Profile(name,config.getDouble(key+"reach",3.45),
                config.getDouble(key+"blocks-per-second",11),config.getInt(key+"placements",18));
        });
    }
    public void onEnable() {
        // 1.0.0: own file, so it doesn't clash with the EvadeGuard config.yml
        if(!new java.io.File(plugin.getDataFolder(),"evadeac.yml").exists()) plugin.saveResource("evadeac.yml",false);
        try { settings.load(plugin.getDataFolder().toPath().resolve("evadeac.yml")); }
        catch(Exception ex) { throw new IllegalStateException("Cannot load EvadeAC config",ex); }
        getServer().getPluginManager().registerEvents(menu,plugin);
        getServer().getPluginManager().registerEvents(this,plugin);
        getServer().getScheduler().runTaskTimer(plugin,this::sample,1,1);
        // 1.8.3: review verdicts survive restarts
        try { if(java.nio.file.Files.exists(casesFile())) book.fromYaml(java.nio.file.Files.readString(casesFile())); }
        catch(Exception ex) { getLogger().warning("Couldn't read evadeac-cases.yml: "+ex.getMessage()); }
        getServer().getScheduler().runTaskTimer(plugin,()->saveCases(true),600,600);
    }
    private java.nio.file.Path casesFile() {return plugin.getDataFolder().toPath().resolve("evadeac-cases.yml");}
    private void saveCases(boolean async) {
        if(!book.dirty) return;
        var text=book.snapshot();
        Runnable w=()->{ try {
            // 3.1.0: written next to it first, so a crash half way can't leave half a file
            var tmp=casesFile().resolveSibling("evadeac-cases.yml.tmp");
            synchronized(book) { java.nio.file.Files.writeString(tmp,text.get()); java.nio.file.Files.move(tmp,casesFile(),java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
        } catch(Exception ex) { getLogger().warning("Couldn't save evadeac-cases.yml: "+ex.getMessage()); } };
        if(async) getServer().getScheduler().runTaskAsynchronously(plugin,w); else w.run();
    }
    public void onDisable() {menu.closeAll(); saveCases(false);}
    private static long ms() {return System.nanoTime()/1000000;}
    private static Engine.Box box(Player p) {
        BoundingBox b=p.getBoundingBox();
        return new Engine.Box(b.getMinX(),b.getMinY(),b.getMinZ(),b.getMaxX(),b.getMaxY(),b.getMaxZ());
    }
    private boolean ready(Player p,State s) {
        // 1.6.0: no review while the server itself lags (same gate as the EvadeGuard checks)
        return tick>=s.warm && !p.isDead() && p.getPing()<=200 && !p.hasPermission("evadeguard.bypass") &&
            Bukkit.getTPS()[0]>=17.5 &&
            p.getUniqueId().getMostSignificantBits()!=0 && /* 1.0.0: Bedrock (Geyser) players move differently */
            (p.getGameMode()==GameMode.SURVIVAL || p.getGameMode()==GameMode.ADVENTURE);
    }
    private void sample() {
        tick++;
        long now=ms();
        if(now-previous>120) data.clear();
        previous=now;
        for(Player p:Bukkit.getOnlinePlayers()) {
            State s=state(p);
            s.boxes.add(tick,box(p));
            if(settings.enabled("tracking") && s.opponent!=null && tick<=s.until && ready(p,s)) {
                Player target=Bukkit.getPlayer(s.opponent);
                if(target!=null && target.getWorld()==p.getWorld() && ready(target,state(target))) {
                    Location a=p.getLocation(), b=target.getLocation();
                    double dx=b.getX()-a.getX(), dz=b.getZ()-a.getZ();
                    double range=dx*dx+dz*dz;
                    if(range>=2.25 && range<=36 &&
                        s.tracking.observe(tick,Math.toDegrees(Math.atan2(-dx,dz)),a.getYaw()))
                        flag(p,"Tracking",s.tracking.lastPrecise,20);
                }
            }
            if(!settings.enabled("horizontal") || !ready(p,s) || tick<s.pause || p.isInsideVehicle() || p.isFlying() ||
                p.isGliding() || p.isRiptiding() || p.isSwimming() ||
                odd(p) || p.getWalkSpeed()>0.201f) {
                s.start=0;
                continue;
            }
            Location l=p.getLocation();
            if(s.start!=0 && now-s.start<500) continue;
            if(s.start!=0) {
                moves++;
                double value=Engine.speed(l.getX()-s.x,l.getZ()-s.z,now-s.start);
                Profile cfg=profile(p);
                double limit=cfg.speed*speedFactor(p);
                if(s.speed.review(tick,value>limit)) flag(p,"Horizontal",value,limit);
            }
            s.start=now; s.x=l.getX(); s.z=l.getZ();
        }
    }
    /** 1.0.0: effects and ground that make fast legit movement normal. 0.1.2 skipped anyone with ANY effect,
     *  which switched the check off for every HCF class (Bard, Archer, Rogue, Miner always have effects). */
    private static boolean odd(Player p) {
        if(p.hasPotionEffect(PotionEffectType.LEVITATION) || p.hasPotionEffect(PotionEffectType.DOLPHINS_GRACE)
            || p.isInsideVehicle() || p.isInWater()) return true;
        Block under=p.getLocation().subtract(0,0.6,0).getBlock();
        String m=under.getType().name();
        return m.contains("ICE") || m.equals("SLIME_BLOCK") || m.contains("SOUL_") || m.equals("HONEY_BLOCK");
    }
    /** 1.0.0: Speed I adds 20% per level, so the limit grows the same way. */
    private static double speedFactor(Player p) {
        PotionEffect sp=p.getPotionEffect(PotionEffectType.SPEED);
        double potion=sp==null?1:1+0.2*(sp.getAmplifier()+1);
        return Math.max(potion,attr(p,org.bukkit.attribute.Attribute.MOVEMENT_SPEED,0.1)/(p.isSprinting()?1.3:1)/0.1);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void melee(EntityDamageByEntityEvent e) {
        if(e.getCause()!=DamageCause.ENTITY_ATTACK || !(e.getDamager() instanceof Player p)
            || !(e.getEntity() instanceof Player target) || p.getWorld()!=target.getWorld()) return;
        State s=state(p), t=state(target);
        if(!ready(p,s) || !ready(target,t)) return;
        if(!ownHit.test(p,target)) return;
        attacks++;
        if(!target.getUniqueId().equals(s.opponent) || tick>s.until) {
            s.opponent=target.getUniqueId();
            s.tracking=new Engine.Tracking();
        }
        s.until=tick+40;
        if(!settings.enabled("reach")) return;
        Location eye=p.getEyeLocation();
        double value=t.boxes.nearest(tick-2-(p.getPing()+49)/50,eye.getX(),eye.getY(),eye.getZ(),box(target));
        double limit=profile(p).reach+Math.max(0,attr(p,org.bukkit.attribute.Attribute.ENTITY_INTERACTION_RANGE,3)-3);
        if(s.reach.review(tick,value>limit)) flag(p,"Reach",value,limit);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void place(BlockPlaceEvent e) {
        Player p=e.getPlayer();
        State s=state(p);
        if(!settings.enabled("placement") || !ready(p,s) || !ownPlace.test(p)) return;
        places++;
        int n=s.rate.add(ms()), limit=profile(p).places;
        if(s.build.review(tick,n>limit)) flag(p,"Placement",n,limit);
    }
    /** Main thread only. Call before a custom ability moves a player. */
    public void allowMotion(Player player,int ticks) {
        State s=state(player);
        s.pause=Math.max(s.pause,tick+Math.max(0,ticks));
        s.start=0;
        s.speed=new Engine.Evidence();
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void velocity(PlayerVelocityEvent e) {allowMotion(e.getPlayer(),25);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void teleport(PlayerTeleportEvent e) {allowMotion(e.getPlayer(),25);} // 1.6.0: pearls no longer wipe a player's evidence
    @EventHandler public void respawn(PlayerRespawnEvent e) {data.remove(e.getPlayer().getUniqueId());}
    @EventHandler public void world(PlayerChangedWorldEvent e) {data.remove(e.getPlayer().getUniqueId());}
    @EventHandler public void quit(PlayerQuitEvent e) {
        UUID id=e.getPlayer().getUniqueId();
        data.remove(id); watching.remove(id);
    }
    private void flag(Player p,String check,double value,double limit) {
        alerts++;
        String line=book.add(p.getUniqueId(),p.getName(),check,value,limit,profile(p).name,
            p.getWorld().getName(),p.getPing(),tick).summary();
        getLogger().info(line);
        if(sink!=null) try { sink.flag(p,check,String.format(Locale.ROOT,"%s (limit %s)",fmt(value),fmt(limit))); }
            catch(RuntimeException ex) { getLogger().warning("alert hand-off failed: "+ex); }
        for(UUID id:watching) {
            Player staff=Bukkit.getPlayer(id);
            if(staff!=null && staff(staff)) staff.sendMessage(line);
        }
    }
    private static String fmt(double v) { return v==Math.rint(v)?String.valueOf((long)v):String.format(Locale.ROOT,"%.2f",v); }
    /** 1.0.0: EvadeGuard checks also land in the review casebook, so /evadeac review covers every check. */
    public void external(Player p,String check,String detail) {
        book.add(p.getUniqueId(),p.getName(),check,0,0,profile(p).name,p.getWorld().getName(),p.getPing(),tick,detail);
    }
    /** 1.6.0: the same staff rule as /guard (evadeac.staff gives evadeguard.staff; evadehcf.admin also counts). */
    public static boolean staff(CommandSender s) {
        return s.hasPermission("evadeac.staff") || s.hasPermission("evadeguard.staff") || s.hasPermission("evadehcf.admin");
    }
    @Override public boolean onCommand(CommandSender sender,Command cmd,String alias,String[] args) {
        if(!staff(sender)) {sender.sendMessage("§4§lEvadeAC §8» §7Staff only.");return true;}
        switch(args.length==0?(sender instanceof Player?"gui":"stats"):args[0].toLowerCase(Locale.ROOT)) {
            case "gui" -> {
                if(sender instanceof Player p) menu.home(p);
                else sender.sendMessage("Open the dashboard in game.");
            }
            case "alerts" -> {
                if(!(sender instanceof Player p)) {sender.sendMessage("Console logs all alerts.");return true;}
                toggle(p);
            }
            case "recent" -> {
                if(book.size()==0) sender.sendMessage("No alerts this session.");
                book.find(null,null).stream().limit(10).forEach(e->sender.sendMessage(e.summary()));
            }
            case "players","inspect","review" -> {
                if(!(sender instanceof Player p)) {sender.sendMessage("Open this screen in game.");return true;}
                if(args[0].equalsIgnoreCase("review")) menu.queue(p);
                else if(args[0].equalsIgnoreCase("players") || args.length<2) menu.players(p,0);
                else {
                    Player target=Bukkit.getPlayerExact(args[1]);
                    if(target==null || !p.canSee(target)) p.sendMessage("Player not available.");
                    else menu.inspect(p,target.getUniqueId(),()->menu.players(p,0));
                }
            }
            case "stats" -> sender.sendMessage("Review only | hits "+attacks+" | motion windows "+moves+
                " | placements "+places+" | alerts "+alerts);
            default -> {return false;}
        }
        return true;
    }
    /** 1.8.1: /evadeac had no tab completion. */
    @Override public List<String> onTabComplete(CommandSender sender,Command cmd,String alias,String[] args) {
        if(!staff(sender)) return List.of();
        List<String> opts=new ArrayList<>();
        if(args.length==1) opts.addAll(List.of("gui","alerts","recent","stats","players","inspect","review"));
        else if(args.length==2 && args[0].equalsIgnoreCase("inspect"))
            for(Player p:Bukkit.getOnlinePlayers()) if(!(sender instanceof Player me) || me.canSee(p)) opts.add(p.getName());
        String last=args.length==0?"":args[args.length-1].toLowerCase(Locale.ROOT);
        opts.removeIf(o->!o.toLowerCase(Locale.ROOT).startsWith(last));
        return opts;
    }
}
