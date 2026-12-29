package network.evade;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.SkullMeta;

/**
 * /evadeac menus. 1.1.1: redesigned in the same red/black look as the /guard control center, with real player
 * heads, times in Eastern time, quick review clicks (shift-left = reviewed, shift-right = false alarm),
 * one-click tools on every case (teleport, ghost, lure, freeze, debug) and links into /guard.
 * John's flow is unchanged: every settings change still goes through Adjust -> Confirm -> atomic save.
 */
final class Menu implements Listener {
    private final EvadeAC ac;
    private final Settings cfg;
    Menu(EvadeAC ac) {this.ac=ac;cfg=ac.settings;}
    private static final String STAFF="evadeac.staff", ADMIN="evadeac.admin", REVIEW="evadeac.review";
    private static final LegacyComponentSerializer LEGACY=LegacyComponentSerializer.legacySection();
    private static final DateTimeFormatter ET=DateTimeFormatter.ofPattern("MMM d, h:mm:ss a",Locale.US).withZone(com.evaderaid.guard.Alerts.zone());
    private static final String[] CHECK_TITLES={"Tracking","Reach","Horizontal speed","Placement"};
    private static final String[] CHECK_INFO={"Repeated precise turns (aim lock)","Eye-to-target distance on hits","Horizontal travel per second","Blocks placed per second"};
    private static final Material[] CHECK_ICON={Material.ENDER_EYE,Material.IRON_SWORD,Material.FEATHER,Material.LADDER};

    private final class Page implements InventoryHolder {
        final Player owner;
        final Inventory inv;
        final Runnable[] actions=new Runnable[54];
        final Runnable[] shiftLeft=new Runnable[54], shiftRight=new Runnable[54];
        final long revision=cfg.revision;
        boolean pending;
        Page(Player p,String title,Runnable back) {
            owner=p;
            inv=Bukkit.createInventory(this,54,LEGACY.deserialize(shortTitle(title)));
            ItemStack dark=pane(Material.BLACK_STAINED_GLASS_PANE), red=pane(Material.RED_STAINED_GLASS_PANE);
            for(int i=0;i<54;i++) if(i<9 || i>=45 || i%9==0 || i%9==8)
                inv.setItem(i,(i==0 || i==8 || i==45 || i==53)?red:dark);
            add(4,Material.ENDER_EYE,"§4§lEVADE§f§lAC §7Review",null,
                "§7Alerts + a short freeze • never bans by itself",
                p.hasPermission(ADMIN)?"§aAdministrator":p.hasPermission(REVIEW)?"§bReviewer":"§7Staff • read only");
            glow(4);
            if(back!=null) add(45,Material.ARROW,"§f« Back",back);
            add(49,Material.BARRIER,"§cClose",p::closeInventory);
        }
        public Inventory getInventory() {return inv;}
        void add(int slot,Material type,String name,Runnable action,String... lore) {
            set(slot,new ItemStack(type),name,action,lore);
        }
        void set(int slot,ItemStack item,String name,Runnable action,String... lore) {
            var meta=item.getItemMeta();
            meta.displayName(text(name));
            List<Component> l=new ArrayList<>();
            for(String s:lore) l.add(text(s));
            meta.lore(l);
            meta.addItemFlags(ItemFlag.values());
            item.setItemMeta(meta);
            inv.setItem(slot,item);
            actions[slot]=action;
            shiftLeft[slot]=null;
            shiftRight[slot]=null;
        }
        void head(int slot,UUID id,String name,Runnable action,String... lore) {
            ItemStack h=new ItemStack(Material.PLAYER_HEAD);
            SkullMeta sm=(SkullMeta)h.getItemMeta();
            sm.setOwningPlayer(Bukkit.getOfflinePlayer(id));
            h.setItemMeta(sm);
            set(slot,h,name,action,lore);
        }
        void glow(int slot) {
            ItemStack it=inv.getItem(slot);
            if(it==null) return;
            var m=it.getItemMeta();
            m.setEnchantmentGlintOverride(true);
            it.setItemMeta(m);
        }
        void open() {owner.openInventory(inv);}
    }
    private static Component text(String s) {return LEGACY.deserialize(s).decoration(TextDecoration.ITALIC,false);}
    private static ItemStack pane(Material m) {
        ItemStack it=new ItemStack(m);
        var meta=it.getItemMeta();
        meta.displayName(Component.text(" "));
        meta.addItemFlags(ItemFlag.values());
        it.setItemMeta(meta);
        return it;
    }
    /** 1.6.0: window titles at most 31 characters with colour codes (1.8 clients through ViaRewind). */
    static String shortTitle(String name) {
        String t="§4EvadeAC §8» §f"+(name==null?"":name);
        if(t.length()<=31) return t;
        t=t.substring(0,31);
        return t.endsWith("§")?t.substring(0,30):t;
    }
    private static boolean allowed(Player p) {
        if(p.hasPermission(ADMIN)) return true;
        p.sendMessage("§c§lEvadeAC §8» §7Only EvadeAC administrators can change settings.");
        p.playSound(p.getLocation(),Sound.ENTITY_VILLAGER_NO,0.5f,1f);
        return false;
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void click(InventoryClickEvent e) {
        if(!(e.getView().getTopInventory().getHolder(false) instanceof Page page)) return;
        e.setCancelled(true);
        int slot=e.getRawSlot();
        if(page.pending || e.getWhoClicked()!=page.owner || slot<0 || slot>=54) return;
        Runnable run=switch(e.getClick()) {
            case LEFT, RIGHT -> page.actions[slot];
            case SHIFT_LEFT -> page.shiftLeft[slot]!=null?page.shiftLeft[slot]:page.actions[slot];
            case SHIFT_RIGHT -> page.shiftRight[slot];
            default -> null;
        };
        if(run==null) return;
        page.pending=true;
        Bukkit.getScheduler().runTask(ac.plugin,()->{
            page.pending=false;
            Player p=page.owner;
            if(!p.isOnline() || p.getOpenInventory().getTopInventory().getHolder(false)!=page) return;
            if(!EvadeAC.staff(p)) {p.closeInventory();return;}
            if(page.revision!=cfg.revision) {
                p.sendMessage("§eSettings changed. Dashboard refreshed."); home(p); return;
            }
            p.playSound(p.getLocation(),Sound.UI_BUTTON_CLICK,0.3f,1.5f);
            run.run();
        });
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void drag(InventoryDragEvent e) {
        if(e.getView().getTopInventory().getHolder(false) instanceof Page) e.setCancelled(true);
    }
    void closeAll() {
        for(Player p:Bukkit.getOnlinePlayers())
            if(p.getOpenInventory().getTopInventory().getHolder(false) instanceof Page) p.closeInventory();
    }
    private static String bar(int n,int max) {
        int k=max<=0?0:Math.min(10,Math.round(n*10f/max));
        return (k>=8?"§c":k>=4?"§6":"§a")+"|".repeat(k)+"§8"+"|".repeat(10-k);
    }
    private static int[] grid() {
        int[] s=new int[28];
        for(int i=0;i<28;i++) s[i]=10+i/7*9+i%7;
        return s;
    }
    private void guard(Player p,String args) {p.closeInventory();p.performCommand("guard "+args);}

    // ============================================================ dashboard
    void home(Player p) {
        Page g=new Page(p,"Review dashboard",null);
        boolean on=ac.watching.contains(p.getUniqueId());
        var all=ac.book.find(null,null);
        int open=0,rev=0,fp=0;
        for(var e:all) switch(e.verdict()) {case OPEN->open++;case REVIEWED->rev++;default->fp++;}
        g.add(4,Material.ENDER_EYE,"§4§lEVADE§f§lAC §7Review",null,
            "§7Cases kept this session §f"+all.size()+"§8/"+Casebook.LIMIT,
            "§7Open §e"+open+" §8| §7Reviewed §a"+rev+" §8| §7False alarm §6"+fp,
            "","§8Alerts from every check land here as","§8cases. Nothing is ever banned from here.");
        g.glow(4);
        // the players with the most open cases, as real heads
        Map<UUID,Integer> openBy=new HashMap<>();
        Map<UUID,String> names=new HashMap<>();
        for(var e:ac.book.find(null,Casebook.Verdict.OPEN)) {openBy.merge(e.user(),1,Integer::sum);names.putIfAbsent(e.user(),e.name());}
        List<UUID> top=new ArrayList<>(openBy.keySet());
        top.sort(Comparator.comparingInt((UUID u)->-openBy.get(u)));
        int[] slots={10,11,12,13,14,15,16};
        if(top.isEmpty()) g.add(13,Material.LIME_STAINED_GLASS_PANE,"§aNo open cases",null,"§7Players with open cases show up here.");
        int max=top.isEmpty()?1:openBy.get(top.get(0));
        for(int i=0;i<Math.min(slots.length,top.size());i++) {
            UUID u=top.get(i);
            boolean online=Bukkit.getPlayer(u)!=null;
            g.head(slots[i],u,(online?"§c":"§7")+names.get(u),()->browse(p,u,Casebook.Verdict.OPEN,()->home(p)),
                "§7Open cases "+bar(openBy.get(u),Math.max(max,5))+" §f"+openBy.get(u),
                online?"§aOnline":"§8Offline","","§eClick §7to review their cases");
        }
        g.add(28,Material.HOPPER,"§fReview queue §e("+open+")",()->queue(p),"§7Open cases, newest first",
            "§8Shift-left = reviewed, shift-right = false alarm","","§eClick §7to open");
        if(open>0) g.glow(28);
        g.add(29,Material.WRITABLE_BOOK,"§fAll cases",()->browse(p,null,null,()->home(p)),"§7Every case this session, any verdict","","§eClick §7to open");
        g.add(30,Material.PLAYER_HEAD,"§fPlayer inspector",()->players(p,0),"§7Online players, most open cases first","","§eClick §7to open");
        g.add(31,on?Material.LIME_DYE:Material.GRAY_DYE,"§fYour EvadeAC alerts "+(on?"§aON":"§7OFF"),()->{ac.toggle(p);home(p);},
            "§7Case alerts in your chat for this login","§8/evadeac alerts","","§eClick §7to switch");
        g.add(32,Material.IRON_CHESTPLATE,"§fReview checks",()->checks(p),"§7Tracking, Reach, Horizontal, Placement","","§eClick §7to open");
        g.add(33,Material.COMPARATOR,"§fProfiles",()->profiles(p),"§7Limits per game mode","§8Default: "+cfg.yaml.getString("profile","practice"),"","§eClick §7to open");
        g.add(34,Material.GRASS_BLOCK,"§fWorlds",()->worlds(p,0),"§7Which profile each world uses",
            "§8Here: "+cfg.yaml.getString("worlds."+p.getWorld().getName(),cfg.yaml.getString("profile","practice")),"","§eClick §7to open");
        g.add(40,Material.NETHER_STAR,"§c§lControl Center",()->guard(p,"menu"),
            "§7All EvadeGuard checks, suspects, freezes, ghosts,","§7settings and the ban wave","§8/guard","","§eClick §7to open");
        g.glow(40);
        g.add(47,Material.BOOK,"§fCommands",()->help(p),"§7Every /evadeac command");
        g.add(51,Material.CLOCK,"§fSession stats",()->stats(p),ac.stats());
        g.add(52,Material.SUNFLOWER,"§fRefresh",()->home(p));
        g.open();
    }
    private void help(Player p) {
        Page g=new Page(p,"Commands",()->home(p));
        g.add(20,Material.NETHER_STAR,"§f/evadeac",()->home(p),"§7This dashboard");
        g.add(21,Material.HOPPER,"§f/evadeac review",()->queue(p),"§7Open cases");
        g.add(22,Material.PLAYER_HEAD,"§f/evadeac players",()->players(p,0),"§7Everyone online");
        g.add(23,Material.ENDER_EYE,"§f/evadeac inspect <player>",()->players(p,0),"§7One player's cases");
        g.add(24,Material.NOTE_BLOCK,"§f/evadeac alerts",()->{ac.toggle(p);help(p);},"§7Switch your alerts");
        g.add(31,Material.IRON_CHESTPLATE,"§f/guard",()->guard(p,"menu"),"§7The control center");
        g.open();
    }
    private void stats(Player p) {
        Page g=new Page(p,"Session stats",()->home(p));
        g.add(22,Material.CLOCK,"§fSince startup",null,ac.stats());
        g.add(52,Material.SUNFLOWER,"§fRefresh",()->stats(p));g.open();
    }

    // ============================================================ Review checks, profiles, worlds
    private void checks(Player p) {
        Page g=new Page(p,"Review checks",()->home(p));
        for(int i=0;i<4;i++) {
            String key=Settings.CHECKS.get(i);
            boolean on=cfg.enabled(key);
            int slot=19+i*2;
            g.add(slot,CHECK_ICON[i],(on?"§a":"§c")+CHECK_TITLES[i]+(on?" §aON":" §cOFF"),
                ()->confirm(p,"checks."+key,on,!on,()->checks(p)),"§7"+CHECK_INFO[i],"§8All worlds","","§eClick §7to turn "+(on?"off":"on"));
            if(on) g.glow(slot);
        }
        g.add(39,Material.COMPARATOR,"§fLimits (profiles)",()->profiles(p),"§7Reach, speed and placement per mode");
        g.add(41,Material.NETHER_STAR,"§c§lAll EvadeGuard checks",()->guard(p,"menu"),"§7In the /guard control center");
        g.open();
    }
    private void profiles(Player p) {
        String def=cfg.yaml.getString("profile","practice");
        List<String> names=cfg.names("profiles");
        Page g=new Page(p,"Profiles",()->home(p));
        int[] slots=grid();
        for(int i=0;i<Math.min(slots.length,names.size());i++) {
            String n=names.get(i);
            String base="profiles."+n+".";
            boolean d=n.equals(def);
            g.add(slots[i],d?Material.NETHER_STAR:Material.BOOK,(d?"§a":"§f")+n,()->edit(p,n),
                "§7Reach §f"+trim(cfg.yaml.getDouble(base+"reach",3.45))+" §7blocks",
                "§7Speed §f"+trim(cfg.yaml.getDouble(base+"blocks-per-second",11))+" §7blocks/s",
                "§7Placements §f"+cfg.yaml.getInt(base+"placements",18)+" §7/s",
                d?"§aServer default":"§8 ","","§eClick §7to edit");
            if(d) g.glow(slots[i]);
        }
        g.open();
    }
    private void edit(Player p,String name) {
        Page g=new Page(p,"Profile "+name,()->profiles(p));
        Runnable back=()->edit(p,name);
        boolean d=name.equals(cfg.yaml.getString("profile","practice"));
        g.add(13,Material.NETHER_STAR,d?"§a"+name+" is the default":"§fMake §e"+name+" §fthe default",
            d?null:()->confirm(p,"profile",cfg.yaml.getString("profile","practice"),name,back),
            "§7Worlds without their own profile use it","§8World settings win over this");
        if(d) g.glow(13);
        number(g,29,name,"reach","Reach (blocks)",Material.IRON_SWORD,3.45,0.05,1,10,back);
        number(g,31,name,"blocks-per-second","Speed (blocks/s)",Material.FEATHER,11,0.5,1,100,back);
        number(g,33,name,"placements","Placements per second",Material.LADDER,18,1,1,128,back);
        g.open();
    }
    private void number(Page g,int slot,String name,String key,String title,Material icon,double fallback,double step,double min,double max,Runnable back) {
        String path="profiles."+name+"."+key;
        double value=cfg.yaml.getDouble(path,fallback);
        g.add(slot,icon,"§f"+title+" §e"+trim(value),()->adjust(g.owner,path,title,value,value,step,min,max,back),
            "§7Range "+trim(min)+" to "+trim(max),"§8"+path,"","§eClick §7to adjust");
    }
    private static String trim(double d) {return java.math.BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();}
    private void adjust(Player p,String path,String title,double old,double n,double step,double min,double max,Runnable back) {
        if(!allowed(p)) return;
        Page g=new Page(p,"Adjust",back);
        int[] mults={-5,-1,1,5};
        int[] slots={19,20,24,25};
        for(int i=0;i<4;i++) {
            int mult=mults[i];
            double change=Math.round(mult*step*100)/100.0;
            double next=Math.clamp(Math.round((n+change)*100)/100.0,min,max);
            g.add(slots[i],mult<0?Material.RED_TERRACOTTA:Material.LIME_TERRACOTTA,
                (mult<0?"§c":"§a")+(mult>0?"+":"")+trim(change),()->adjust(p,path,title,old,next,step,min,max,back),"§7Draft becomes §f"+trim(next));
        }
        Object value=Double.valueOf(n);
        if(path.endsWith(".placements")) value=Integer.valueOf((int)n);
        Object proposed=value;
        g.add(22,Material.COMPARATOR,"§f"+title,null,"§7Saved §f"+trim(old),"§7Draft §e"+trim(n),n==old?"§8No change yet":"§6Not saved yet");
        if(n!=old) g.glow(22);
        g.add(40,Material.EMERALD,"§aReview change",()->confirm(p,path,old,proposed,back),"§7See before and after, then save");
        g.open();
    }
    private void worlds(Player p,int page) {
        Set<String> names=new TreeSet<>(cfg.names("worlds"));
        for(World world:Bukkit.getWorlds()) names.add(world.getName());
        List<String> list=new ArrayList<>(names);
        Page g=new Page(p,"Worlds",()->home(p));
        String def=cfg.yaml.getString("profile","practice");
        int[] slots=grid();
        for(int i=0;i<28 && page*28+i<list.size();i++) {
            String world=list.get(page*28+i);
            World w=Bukkit.getWorld(world);
            Material icon=w==null?Material.GRAY_DYE:switch(w.getEnvironment()){case NETHER->Material.NETHERRACK;case THE_END->Material.END_STONE;default->Material.GRASS_BLOCK;};
            String prof=cfg.yaml.getString("worlds."+world,null);
            g.add(slots[i],icon,"§f"+world,()->assign(p,world,page),
                "§7Profile §e"+(prof==null?"default ("+def+")":prof),
                w==null?"§8Not loaded":"§8"+w.getPlayers().size()+" players here","","§eClick §7to change");
        }
        if(page>0) g.add(48,Material.ARROW,"§f« Previous",()->worlds(p,page-1));
        if((page+1)*28<list.size()) g.add(50,Material.ARROW,"§fNext »",()->worlds(p,page+1));
        g.open();
    }
    private void assign(Player p,String world,int page) {
        String key="worlds."+world;
        if(world.contains(".")) {p.sendMessage("§cDotted world names are not supported.");return;}
        Runnable back=()->worlds(p,page);
        Page g=new Page(p,world,back);
        List<String> choices=new ArrayList<>(cfg.names("profiles"));
        choices.add(0,"<inherit>");
        String cur=cfg.yaml.getString(key,null);
        int[] slots=grid();
        for(int i=0;i<Math.min(28,choices.size());i++) {
            String n=choices.get(i);
            boolean inherit=n.equals("<inherit>");
            boolean here=inherit?cur==null:n.equals(cur);
            g.add(slots[i],here?Material.NETHER_STAR:inherit?Material.PAPER:Material.BOOK,
                (here?"§a":"§f")+(inherit?"Use the default":n),
                here?null:()->confirm(p,key,cfg.yaml.get(key),inherit?null:n,back),
                here?"§aIn use here":"§eClick §7to use in "+world);
            if(here) g.glow(slots[i]);
        }
        g.open();
    }

    // ============================================================ players and cases
    void players(Player p,int page) {
        List<Player> online=new ArrayList<>();
        for(Player t:Bukkit.getOnlinePlayers()) if(p.canSee(t)) online.add(t);
        Map<UUID,Integer> counts=new HashMap<>();
        for(var e:ac.book.find(null,Casebook.Verdict.OPEN)) counts.merge(e.user(),1,Integer::sum);
        online.sort(Comparator.comparingInt((Player t)->-counts.getOrDefault(t.getUniqueId(),0)).thenComparing(Player::getName,String.CASE_INSENSITIVE_ORDER));
        Page g=new Page(p,"Players "+online.size(),()->home(p));
        int[] slots=grid();
        for(int i=0;i<28 && page*28+i<online.size();i++) {
            Player t=online.get(page*28+i);
            int n=counts.getOrDefault(t.getUniqueId(),0);
            g.head(slots[i],t.getUniqueId(),(n>0?"§c":"§a")+t.getName(),()->inspect(p,t.getUniqueId(),()->players(p,page)),
                n>0?"§7Open cases §e"+n:"§aNo open cases","§7Ping §f"+t.getPing()+" ms §8| §7"+t.getWorld().getName(),"","§eClick §7to inspect");
        }
        if(page>0) g.add(48,Material.ARROW,"§f« Previous",()->players(p,page-1));
        if((page+1)*28<online.size()) g.add(50,Material.ARROW,"§fNext »",()->players(p,page+1));
        g.add(52,Material.SUNFLOWER,"§fRefresh",()->players(p,page));
        g.open();
    }
    void inspect(Player p,UUID id,Runnable back) {
        Player t=Bukkit.getPlayer(id);
        if(t==null || !p.canSee(t)) {p.sendMessage("§7Player unavailable.");back.run();return;}
        Runnable reload=()->inspect(p,id,back);
        Page g=new Page(p,t.getName(),back);
        g.head(13,id,"§f§l"+t.getName(),null,ac.inspect(t));
        var all=ac.book.find(id,null);
        Map<String,Integer> byCheck=new HashMap<>();
        for(var e:all) byCheck.merge(e.check(),1,Integer::sum);
        List<String> lines=new ArrayList<>();
        byCheck.entrySet().stream().sorted(Map.Entry.<String,Integer>comparingByValue().reversed()).limit(8)
            .forEach(e->lines.add("§7"+e.getKey()+" §f"+e.getValue()));
        if(lines.isEmpty()) lines.add("§aNothing yet");
        lines.add("");lines.add("§eClick §7to browse");
        g.add(20,Material.BOOK,"§fAll cases §e"+all.size(),()->browse(p,id,null,reload),lines.toArray(String[]::new));
        int open=ac.book.find(id,Casebook.Verdict.OPEN).size();
        g.add(22,Material.WRITABLE_BOOK,"§fOpen cases §e"+open,()->browse(p,id,Casebook.Verdict.OPEN,reload),"§7Still waiting for a look","","§eClick §7to review");
        if(open>0) g.glow(22);
        g.add(24,Material.NETHER_STAR,"§c§lTheir control-center page",()->guard(p,"menu "+t.getName()),
            "§7Flags from all EvadeGuard checks, ghost, lure,","§7freeze, debug and ban-wave buttons");
        tools(g,t.getName(),reload);
        g.add(52,Material.SUNFLOWER,"§fRefresh",reload);g.open();
    }
    /** The same one-click tools as the control center. Each runs the normal /guard command, so permissions still apply. */
    private void tools(Page g,String name,Runnable after) {
        Player p=g.owner;
        g.add(37,Material.ENDER_PEARL,"§fTeleport",()->{p.closeInventory();p.performCommand("tp "+name);},"§7/tp "+name);
        g.add(38,Material.GHAST_TEAR,"§fSend a ghost §8(2 min)",()->{p.performCommand("guard ghost "+name+" 120");after.run();},"§7Kill aura hits the invisible watcher");
        g.add(39,Material.HAY_BLOCK,"§fAim-assist lure",()->{p.performCommand("guard lure "+name);after.run();},"§7Aim pulled onto it = flagged");
        // 1.6.0: shift-click only (misclick guard); the length comes from config
        g.add(41,Material.PACKED_ICE,"§bFreeze §8("+ac.plugin.getConfig().getLong("freeze.seconds",5)+" s)",()->{},"§7No moving, no damage","§8Logout punishment: see freeze.logout","","§cShift-click §7to freeze");
        g.shiftLeft[41]=()->{p.performCommand("guard freeze "+name);after.run();};
        g.add(42,Material.MAGMA_CREAM,"§aUnfreeze",()->{p.performCommand("guard unfreeze "+name);after.run();},"§7Let them go now");
        g.add(43,Material.REDSTONE_TORCH,"§fLive debug",()->{p.performCommand("guard debug "+name);after.run();},"§7Every check result in your chat");
    }
    void queue(Player p) {browse(p,null,Casebook.Verdict.OPEN,()->home(p));}
    private void browse(Player p,UUID user,Casebook.Verdict filter,Runnable back) {
        history(p,user,filter,back,ac.book.find(user,filter),0);
    }
    private static String label(Casebook.Verdict v) {
        return v==null?"All cases":v==Casebook.Verdict.FALSE_POSITIVE?"False alarms":v==Casebook.Verdict.OPEN?"Open cases":"Reviewed";
    }
    private static Material icon(Casebook.Entry e) {
        return switch(e.verdict()) {
            case OPEN -> switch(e.check()) {
                case "Tracking" -> Material.ENDER_EYE;
                case "Reach" -> Material.IRON_SWORD;
                case "Horizontal" -> Material.FEATHER;
                case "Placement" -> Material.LADDER;
                default -> e.check().startsWith("Matrix")?Material.DISPENSER:Material.PAPER;
            };
            case REVIEWED -> Material.LIME_DYE;
            default -> Material.ORANGE_DYE;
        };
    }
    private static String status(Casebook.Entry e) {
        return switch(e.verdict()) {
            case OPEN -> "§eOpen";
            case REVIEWED -> "§aReviewed by "+e.reviewer();
            default -> "§6False alarm §8("+e.reviewer()+")";
        };
    }
    private void history(Player p,UUID user,Casebook.Verdict filter,Runnable back,List<Casebook.Entry> rows,int page) {
        int pages=Math.max(1,(rows.size()+27)/28);
        Page g=new Page(p,label(filter)+(pages>1?" "+(page+1)+"/"+pages:""),back);
        Runnable here=()->history(p,user,filter,back,ac.book.find(user,filter),Math.min(page,Math.max(0,(ac.book.find(user,filter).size()-1)/28)));
        Runnable refresh=()->browse(p,user,filter,back);
        boolean reviewer=p.hasPermission(REVIEW);
        int[] slots=grid();
        for(int i=0;i<28 && page*28+i<rows.size();i++) {
            var e=rows.get(page*28+i);
            var live=ac.book.get(e.id());
            int slot=slots[i];
            if(live==null || (filter!=null && live.verdict()!=filter)) {
                g.add(slot,Material.GRAY_DYE,"§7Updated • refresh list",refresh);continue;
            }
            List<String> lore=new ArrayList<>();
            for(String part:wrap(live.measured(),38)) lore.add("§7"+part);
            lore.add("§8"+ET.format(live.time())+com.evaderaid.guard.Alerts.tz());
            lore.add("§8"+live.world()+" • "+live.ping()+" ms");
            lore.add(status(live));
            lore.add("");
            lore.add("§eClick §7for the evidence");
            if(reviewer && live.verdict()==Casebook.Verdict.OPEN) {lore.add("§eShift-left §7= reviewed");lore.add("§eShift-right §7= false alarm");}
            g.set(slot,new ItemStack(icon(live)),"§f#"+live.id()+" "+live.name()+" §8» §c"+live.check(),()->detail(p,live.id(),here),lore.toArray(String[]::new));
            if(live.verdict()==Casebook.Verdict.OPEN) {
                g.glow(slot);
                if(reviewer) {
                    g.shiftLeft[slot]=()->{quick(p,live,Casebook.Verdict.REVIEWED);here.run();};
                    g.shiftRight[slot]=()->{quick(p,live,Casebook.Verdict.FALSE_POSITIVE);here.run();};
                }
            }
        }
        if(rows.isEmpty()) g.add(22,Material.LIME_STAINED_GLASS_PANE,"§aNothing here",null,"§7No "+label(filter).toLowerCase(Locale.ROOT)+" right now.");
        if(page>0) g.add(48,Material.ARROW,"§f« Previous",()->history(p,user,filter,back,rows,page-1));
        if(rows.size()>28*(page+1)) g.add(50,Material.ARROW,"§fNext »",()->history(p,user,filter,back,rows,page+1));
        var next=filter==null?Casebook.Verdict.OPEN:filter==Casebook.Verdict.OPEN?Casebook.Verdict.REVIEWED:
            filter==Casebook.Verdict.REVIEWED?Casebook.Verdict.FALSE_POSITIVE:null;
        g.add(46,Material.HOPPER,"§fShowing §e"+label(filter),()->browse(p,user,next,back),"§7Click for §f"+label(next));
        if(reviewer && filter==Casebook.Verdict.OPEN && user!=null && !rows.isEmpty()) {
            String who=rows.get(0).name();
            g.add(47,Material.LIME_TERRACOTTA,"§aMark all "+rows.size()+" reviewed",null,"§7Only "+who+"'s open cases","§eShift-click §7to confirm");
            g.shiftLeft[47]=()->{
                int n=0;
                for(var e:ac.book.find(user,Casebook.Verdict.OPEN)) if(ac.book.mark(e,Casebook.Verdict.REVIEWED,p.getName())) n++;
                ac.getLogger().info(p.getName()+" marked "+n+" open cases of "+who+" reviewed");
                p.sendMessage("§a"+n+" cases marked reviewed.");
                refresh.run();
            };
        }
        g.add(52,Material.SUNFLOWER,"§fRefresh",refresh,"§7Newest first");g.open();
    }
    private void quick(Player p,Casebook.Entry e,Casebook.Verdict v) {
        if(!p.hasPermission(REVIEW)) return;
        if(ac.book.mark(e,v,p.getName())) {
            ac.getLogger().info(p.getName()+" marked #"+e.id()+" ("+e.name()+") "+v);
            p.playSound(p.getLocation(),Sound.BLOCK_NOTE_BLOCK_PLING,0.5f,v==Casebook.Verdict.REVIEWED?1.8f:1.2f);
        }
    }
    private static List<String> wrap(String s,int w) {
        List<String> out=new ArrayList<>();
        StringBuilder b=new StringBuilder();
        for(String word:s.split(" ")) {
            if(b.length()+word.length()+1>w && b.length()>0) {out.add(b.toString());b.setLength(0);}
            if(b.length()>0) b.append(' ');
            b.append(word);
        }
        if(b.length()>0) out.add(b.toString());
        return out.size()>4?out.subList(0,4):out;
    }
    private void detail(Player p,long id,Runnable back) {
        var e=ac.book.get(id);
        if(e==null) {p.sendMessage("§7Alert expired.");back.run();return;}
        Page g=new Page(p,"Case #"+id,back);
        boolean online=Bukkit.getPlayer(e.user())!=null;
        Runnable self=()->detail(p,id,back);
        g.head(11,e.user(),"§f"+e.name(),online?()->inspect(p,e.user(),self):null,
            "§7At the time: "+e.world()+" / "+e.profile(),"§7Ping "+e.ping()+" ms",online?"§aOnline §8- §eclick to inspect":"§8Offline");
        List<String> ev=new ArrayList<>();
        for(String part:wrap(e.measured(),38)) ev.add("§f"+part);
        ev.add("§8"+ET.format(e.time())+com.evaderaid.guard.Alerts.tz()+" • tick "+e.tick());
        ev.add("§7An observation, not proof");
        ev.add("");ev.add("§eClick §7to copy it to your chat");
        g.add(13,icon(e),"§c"+e.check(),()->p.sendMessage(e.summary()),ev.toArray(String[]::new));
        g.glow(13);
        g.add(15,Material.BOOK,status(e),null,"§8Kept for this session (last "+Casebook.LIMIT+")");
        if(p.hasPermission(REVIEW)) {
            verdict(g,29,Material.LIME_TERRACOTTA,"§aReviewed","§7Looked at it, nothing more to do",e,Casebook.Verdict.REVIEWED,back);
            verdict(g,31,Material.ORANGE_TERRACOTTA,"§6False alarm","§7Helps tune the limits",e,Casebook.Verdict.FALSE_POSITIVE,back);
            verdict(g,33,Material.GRAY_TERRACOTTA,"§7Reopen","§7Back into the queue",e,Casebook.Verdict.OPEN,back);
        } else g.add(31,Material.PAPER,"§7Read only",null,"§7Reviewing needs evadeac.review");
        if(online) {
            tools(g,e.name(),self);
            g.add(40,Material.NETHER_STAR,"§c§lTheir control-center page",()->guard(p,"menu "+e.name()),"§7All their flags in /guard");
        }
        g.open();
    }
    private void verdict(Page g,int slot,Material icon,String label,String what,Casebook.Entry e,Casebook.Verdict result,Runnable back) {
        if(e.verdict()==result) return;
        Player p=g.owner;
        g.add(slot,icon,label,()->{
            if(!p.hasPermission(REVIEW)) {p.closeInventory();return;}
            if(ac.book.mark(e,result,p.getName())) {
                ac.getLogger().info(p.getName()+" marked #"+e.id()+" ("+e.name()+") "+result);
                p.sendMessage("§a#"+e.id()+" "+e.name()+" • "+(result==Casebook.Verdict.OPEN?"reopened":result==Casebook.Verdict.REVIEWED?"reviewed":"false alarm"));
                p.playSound(p.getLocation(),Sound.BLOCK_NOTE_BLOCK_PLING,0.5f,1.6f);
            } else p.sendMessage("§eAlert changed or expired. No change saved.");
            detail(p,e.id(),back);
        },what,"§8Changes the review status only");
    }
    private static String shown(Object v) {
        if(v==null) return "default";
        if(v instanceof Boolean b) return b?"§aON":"§cOFF";
        if(v instanceof Double d) return trim(d);
        return v.toString();
    }
    private void confirm(Player p,String key,Object old,Object value,Runnable back) {
        if(!allowed(p)) return;
        Page g=new Page(p,"Confirm",back);
        g.add(20,Material.RED_TERRACOTTA,"§cCancel",back);
        g.add(22,Material.PAPER,"§f"+key,null,"§7Before §f"+shown(old),"§7After §e"+shown(value),"§8Applies at once • restarts this check's samples");
        g.add(24,Material.LIME_TERRACOTTA,"§aSave & apply",()->{
            if(!allowed(p)) return;
            try {
                cfg.save(g.revision,key,value);
                ac.changed();
                ac.getLogger().info(p.getName()+" updated "+key+": "+old+" -> "+value);
                p.sendMessage("§aEvadeAC saved "+key);
                p.playSound(p.getLocation(),Sound.BLOCK_NOTE_BLOCK_PLING,0.5f,1.8f);
            } catch(Exception ex) {
                ac.getLogger().warning("Settings not saved: "+ex);
                p.sendMessage("§cSave failed. Check console; live settings unchanged.");
            }
            back.run();
        });g.open();
    }
}


