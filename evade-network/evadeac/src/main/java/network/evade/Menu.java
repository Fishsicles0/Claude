package network.evade;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;

final class Menu implements Listener {
    private final EvadeAC ac;
    private final Settings cfg;
    Menu(EvadeAC ac) {this.ac=ac;cfg=ac.settings;}
    private static final String STAFF="evadeac.staff", ADMIN="evadeac.admin";
    private final class Page implements InventoryHolder {
        final Player owner;
        final Inventory inv;
        final Runnable[] actions=new Runnable[54];
        final long revision=cfg.revision;
        boolean pending;
        Page(Player p,String title,Runnable back) {
            owner=p;
            inv=Bukkit.createInventory(this,54,"§8EvadeAC §3/ §8"+title);
            for(int i=0;i<54;i++) if(i<9 || i>=45 || i%9==0 || i%9==8)
                add(i,Material.GRAY_STAINED_GLASS_PANE," ",null);
            add(4,Material.ENDER_EYE,"§b§lEVADE §f/ "+title,null,
                "§7Alerts + short freeze • Never bans by itself",p.hasPermission(ADMIN)?"§aAdministrator":"§7Staff • Read only");
            if(back!=null) add(45,Material.ARROW,"§bBack",back);
            add(49,Material.BARRIER,"§cClose",p::closeInventory);
        }
        public Inventory getInventory() {return inv;}
        void add(int slot,Material type,String name,Runnable action,String... lore) {
            ItemStack item=new ItemStack(type);
            var meta=item.getItemMeta();
            meta.setDisplayName(name);
            meta.setLore(Arrays.asList(lore));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
            inv.setItem(slot,item);
            actions[slot]=action;
        }
        void open() {owner.openInventory(inv);}
    }
    private static boolean allowed(Player p) {
        if(p.hasPermission(ADMIN)) return true;
        p.sendMessage("§cOnly EvadeAC administrators can change settings.");
        return false;
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void click(InventoryClickEvent e) {
        if(!(e.getView().getTopInventory().getHolder() instanceof Page page)) return;
        e.setCancelled(true);
        int slot=e.getRawSlot();
        if(page.pending || e.getWhoClicked()!=page.owner || slot<0 || slot>=54 ||
            e.getClick()!=ClickType.LEFT || page.actions[slot]==null) return;
        page.pending=true;
        Bukkit.getScheduler().runTask(ac.plugin,()->{
            page.pending=false;
            Player p=page.owner;
            if(!p.isOnline() || p.getOpenInventory().getTopInventory().getHolder()!=page) return;
            if(!p.hasPermission(STAFF)) {p.closeInventory();return;}
            if(page.revision!=cfg.revision) {
                p.sendMessage("§eSettings changed. Dashboard refreshed."); home(p); return;
            }
            page.actions[slot].run();
        });
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void drag(InventoryDragEvent e) {
        if(e.getView().getTopInventory().getHolder() instanceof Page) e.setCancelled(true);
    }
    void closeAll() {
        for(Player p:Bukkit.getOnlinePlayers())
            if(p.getOpenInventory().getTopInventory().getHolder() instanceof Page) p.closeInventory();
    }
    void home(Player p) {
        Page g=new Page(p,"Dashboard",null);
        boolean on=ac.watching.contains(p.getUniqueId());
        g.add(11,Material.SHIELD,"§bChecks",()->checks(p),"§7Inspect or toggle four checks");
        g.add(13,Material.COMPARATOR,"§bProfiles",()->profiles(p),"§7Edit thresholds and default",
            "§fDefault: "+cfg.yaml.getString("profile","practice"));
        g.add(15,Material.GRASS_BLOCK,"§bWorlds",()->worlds(p,0),"§7Assign profiles by world",
            "§fHere: "+cfg.yaml.getString("worlds."+p.getWorld().getName(),cfg.yaml.getString("profile","practice")));
        g.add(29,on?Material.LIME_DYE:Material.GRAY_DYE,"§bLive alerts "+(on?"§aON":"§7OFF"),
            ()->{ac.toggle(p);home(p);},"§7Toggle for this login","§8/evadeac alerts");
        g.add(31,Material.WRITABLE_BOOK,"§bRecent alerts",()->recent(p,0),
            "§7Browse last 250 • "+ac.book.size()+" available","§8/evadeac recent");
        g.add(21,Material.PLAYER_HEAD,"§bPlayer inspector",()->players(p,0),"§7Browse online players","§8/evadeac players");
        g.add(23,Material.HOPPER,"§bReview queue",()->queue(p),"§fOpen: "+ac.book.find(null,Casebook.Verdict.OPEN).size(),"§8/evadeac review");
        g.add(33,Material.CLOCK,"§bSession stats",()->stats(p),ac.stats());
        g.add(53,Material.BOOK,"§bCommands & help",()->help(p));
        g.add(47,Material.ENDER_EYE,"§c§lEvadeAC Control Center",()->{p.closeInventory();p.performCommand("guard menu");},
            "§7Every check, suspects, freezes, ghosts,","§7settings and the ban wave","§8/guard");
        g.open();
    }
    private void help(Player p) {
        Page g=new Page(p,"Commands",()->home(p));
        g.add(11,Material.NETHER_STAR,"§b/EvadeAC",()->home(p),"§7Open dashboard • also /evadeac gui");
        g.add(13,Material.BELL,"§b/EvadeAC alerts",()->{ac.toggle(p);home(p);},"§7Toggle your alerts");
        g.add(15,Material.PAPER,"§b/EvadeAC recent",()->recent(p,0),"§7Browse session evidence");
        g.add(31,Material.CLOCK,"§b/EvadeAC stats",()->stats(p),"§7View counters");
        g.add(29,Material.PLAYER_HEAD,"§b/EvadeAC players",()->players(p,0),"§7/EvadeAC inspect <player>");
        g.add(33,Material.HOPPER,"§b/EvadeAC review",()->queue(p),"§7Review open alerts");
        g.open();
    }
    private void stats(Player p) {
        Page g=new Page(p,"Session stats",()->home(p));
        g.add(22,Material.CLOCK,"§bSince startup",()->stats(p),ac.stats());
        g.add(53,Material.SUNFLOWER,"§bRefresh",()->stats(p));g.open();
    }
    private void checks(Player p) {
        Page g=new Page(p,"Checks",()->home(p));
        String[] titles={"Tracking","Reach","Horizontal speed","Placement"};
        String[] details={"Repeated precise turns","Eye to target distance","Horizontal travel","Blocks placed per second"};
        for(int i=0;i<4;i++) {
            String key=Settings.CHECKS.get(i);
            boolean on=cfg.enabled(key);
            g.add(19+i*2,on?Material.LIME_CONCRETE:Material.RED_CONCRETE,"§f"+titles[i]+(on?" §aON":" §cOFF"),
                ()->confirm(p,"checks."+key,on,!on,()->checks(p)),"§7"+details[i],"§7All worlds • Click to change");
        }
        g.add(40,Material.COMPARATOR,"§bThresholds",()->profiles(p));g.open();
    }
    private void profiles(Player p) {
        list(p,"Profiles",cfg.names("profiles"),0,()->home(p),name->edit(p,name),
            name->name.equals(cfg.yaml.getString("profile","practice"))?"§aDefault • Click to edit":"§7Click to edit");
    }
    private void edit(Player p,String name) {
        Page g=new Page(p,"Profile",()->profiles(p));
        Runnable back=()->edit(p,name);
        g.add(13,Material.NETHER_STAR,"§b"+name,()->confirm(p,"profile",cfg.yaml.getString("profile","practice"),name,back),
            "§7Make server default","§7World overrides take priority");
        number(g,29,name,"reach","Reach • blocks",3.45,0.05,1,10,back);
        number(g,31,name,"blocks-per-second","Speed • blocks/sec",11,0.5,1,100,back);
        number(g,33,name,"placements","Placements/sec",18,1,1,128,back);
        g.open();
    }
    private void number(Page g,int slot,String name,String key,String title,double fallback,double step,double min,double max,Runnable back) {
        String path="profiles."+name+"."+key;
        double value=cfg.yaml.getDouble(path,fallback);
        g.add(slot,Material.REPEATER,"§b"+title,()->adjust(g.owner,path,title,value,value,step,min,max,back),
            "§fCurrent: "+value,"§7Click to adjust");
    }
    private void adjust(Player p,String path,String title,double old,double n,double step,double min,double max,Runnable back) {
        if(!allowed(p)) return;
        Page g=new Page(p,"Adjust",back);
        for(int mult:new int[]{-5,-1,1,5}) {
            double change=Math.round(mult*step*100)/100.0;
            double next=Math.clamp(Math.round((n+change)*100)/100.0,min,max);
            g.add(22+Integer.signum(mult)*(Math.abs(mult)==5?3:2),mult<0?Material.RED_DYE:Material.LIME_DYE,
                "§f"+(mult>0?"+":"")+change,()->adjust(p,path,title,old,next,step,min,max,back));
        }
        Object value=Double.valueOf(n);
        if(path.endsWith(".placements")) value=Integer.valueOf((int)n);
        Object proposed=value;
        g.add(22,Material.COMPARATOR,"§b"+title,null,"§7Saved: "+old,"§fDraft: "+n);
        g.add(40,Material.EMERALD,"§aReview change",()->confirm(p,path,old,proposed,back));g.open();
    }
    private void worlds(Player p,int page) {
        Set<String> names=new TreeSet<>(cfg.names("worlds"));
        for(World world:Bukkit.getWorlds()) names.add(world.getName());
        list(p,"Worlds",new ArrayList<>(names),page,()->home(p),world->{
            String key="worlds."+world;
            if(world.contains(".")) {p.sendMessage("§cDotted world names are not supported.");return;}
            Runnable back=()->worlds(p,page);
            List<String> choices=new ArrayList<>(cfg.names("profiles"));
            choices.add(0,"<inherit>");
            list(p,"Assign profile",choices,0,back,name->confirm(p,key,cfg.yaml.get(key),
                name.equals("<inherit>")?null:name,back),name->"§7World: "+world);
        },w->"§7Profile: "+cfg.yaml.getString("worlds."+w,"inherit"));
    }
    private void list(Player p,String title,List<String> names,int page,Runnable back,
                      java.util.function.Consumer<String> action,java.util.function.Function<String,String> lore) {
        Page g=new Page(p,title,back);
        for(int i=0;i<28 && page*28+i<names.size();i++) {
            String name=names.get(page*28+i);
            g.add(10+i/7*9+i%7,Material.MAP,"§b"+name,()->action.accept(name),lore.apply(name));
        }
        if(page>0) g.add(47,Material.ARROW,"§bPrevious",()->list(p,title,names,page-1,back,action,lore));
        if((page+1)*28<names.size()) g.add(51,Material.ARROW,"§bNext",()->list(p,title,names,page+1,back,action,lore));
        g.open();
    }
    void players(Player p,int page) {
        Map<String,UUID> ids=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for(Player t:Bukkit.getOnlinePlayers()) if(p.canSee(t)) ids.put(t.getName(),t.getUniqueId());
        Map<UUID,Integer> counts=new HashMap<>();
        for(var e:ac.book.find(null,Casebook.Verdict.OPEN)) counts.merge(e.user(),1,Integer::sum);
        list(p,"Players",new ArrayList<>(ids.keySet()),page,()->home(p),
            n->inspect(p,ids.get(n),()->players(p,0)),n->"§7Open: "+counts.getOrDefault(ids.get(n),0)+" • Inspect");
    }
    void inspect(Player p,UUID id,Runnable back) {
        Player t=Bukkit.getPlayer(id);
        if(t==null || !p.canSee(t)) {p.sendMessage("§7Player unavailable.");back.run();return;}
        Runnable reload=()->inspect(p,id,back);
        Page g=new Page(p,t.getName(),back);
        g.add(13,Material.PLAYER_HEAD,"§b"+t.getName(),reload,ac.inspect(t));
        var all=ac.book.find(id,null);
        List<String> counts=new ArrayList<>();
        for(String key:List.of("Tracking","Reach","Horizontal","Placement"))
            counts.add("§7"+key+": §f"+all.stream().filter(e->e.check().equals(key)).count());
        g.add(29,Material.BOOK,"§bRetained alerts • "+all.size(),
            ()->browse(p,id,null,reload),counts.toArray(String[]::new));
        g.add(33,Material.WRITABLE_BOOK,"§bOpen • "+ac.book.find(id,Casebook.Verdict.OPEN).size(),
            ()->browse(p,id,Casebook.Verdict.OPEN,reload),"§7Review pending alerts");
        g.add(53,Material.SUNFLOWER,"§bRefresh",reload);g.open();
    }
    void queue(Player p) {browse(p,null,Casebook.Verdict.OPEN,()->home(p));}
    private void recent(Player p,int ignored) {browse(p,null,null,()->home(p));}
    private void browse(Player p,UUID user,Casebook.Verdict filter,Runnable back) {
        history(p,user,filter,back,ac.book.find(user,filter),0);
    }
    private void history(Player p,UUID user,Casebook.Verdict filter,Runnable back,List<Casebook.Entry> rows,int page) {
        String label=filter==null?"All":filter==Casebook.Verdict.FALSE_POSITIVE?"False positives":filter==Casebook.Verdict.OPEN?"Open":"Reviewed";
        Page g=new Page(p,label+" "+(page+1)+"/"+Math.max(1,(rows.size()+27)/28),back);
        Runnable here=()->history(p,user,filter,back,rows,page);
        Runnable refresh=()->browse(p,user,filter,back);
        for(int i=0;i<28 && page*28+i<rows.size();i++) {
            var e=rows.get(page*28+i);
            var live=ac.book.get(e.id());
            int slot=10+i/7*9+i%7;
            if(live==null || (filter!=null && live.verdict()!=filter)) {
                g.add(slot,Material.GRAY_DYE,"§7Updated • refresh list",refresh);continue;
            }
            g.add(slot,live.verdict()==Casebook.Verdict.OPEN?Material.PAPER:Material.BOOK,
                "§b#"+e.id()+" §f"+e.name()+" • "+e.check(),()->detail(p,e.id(),here),
                "§7"+e.measured(),"§7"+e.stamp(),"§f"+live.verdict(),"§bClick for evidence");
        }
        if(rows.isEmpty()) g.add(22,Material.BOOK,"§7No matching alerts",null);
        if(page>0) g.add(47,Material.ARROW,"§bPrevious",()->history(p,user,filter,back,rows,page-1));
        if(rows.size()>28*(page+1)) g.add(51,Material.ARROW,"§bNext",()->history(p,user,filter,back,rows,page+1));
        var next=filter==null?Casebook.Verdict.OPEN:filter==Casebook.Verdict.OPEN?Casebook.Verdict.REVIEWED:
            filter==Casebook.Verdict.REVIEWED?Casebook.Verdict.FALSE_POSITIVE:null;
        g.add(46,Material.HOPPER,"§bFilter: "+label,()->browse(p,user,next,back),"§7Next: "+(next==null?"All":next));
        g.add(53,Material.SUNFLOWER,"§bRefresh",refresh,"§7Load newest first");g.open();
    }
    private void detail(Player p,long id,Runnable back) {
        var e=ac.book.get(id);
        if(e==null) {p.sendMessage("§7Alert expired.");back.run();return;}
        Page g=new Page(p,"Alert #"+id,back);
        g.add(11,Material.PLAYER_HEAD,"§b"+e.name(),()->inspect(p,e.user(),()->home(p)),
            "§7At alert: "+e.world()+" / "+e.profile(),"§7Ping: "+e.ping()+" ms","§bInspect if online");
        g.add(13,Material.SPYGLASS,"§b"+e.check(),()->p.sendMessage(e.summary()),
            "§f"+e.measured(),"§7"+e.stamp(),"§7Server tick "+e.tick(),"§7Observation, not proof","§bSend to chat");
        g.add(15,Material.BOOK,"§b"+e.verdict(),null,"§7Reviewer: "+(e.reviewer().isEmpty()?"None":e.reviewer()),
            "§7Session only • No punishment");
        if(p.hasPermission("evadeac.review")) {
            verdict(g,29,Material.LIME_DYE,"Reviewed",e,Casebook.Verdict.REVIEWED,back);
            verdict(g,31,Material.ORANGE_DYE,"False positive",e,Casebook.Verdict.FALSE_POSITIVE,back);
            verdict(g,33,Material.GRAY_DYE,"Reopen",e,Casebook.Verdict.OPEN,back);
        } else g.add(31,Material.PAPER,"§7Read only",null,"§7Requires evadeac.review");
        g.open();
    }
    private void verdict(Page g,int slot,Material icon,String label,Casebook.Entry e,Casebook.Verdict result,Runnable back) {
        if(e.verdict()==result) return;
        Player p=g.owner;
        g.add(slot,icon,"§b"+label,()->{
            if(!p.hasPermission("evadeac.review")) {p.closeInventory();return;}
            if(ac.book.mark(e,result,p.getName())) {
                ac.getLogger().info(p.getName()+" marked #"+e.id()+" ("+e.name()+") "+result);
                p.sendMessage("§a#"+e.id()+" • "+result);
            } else p.sendMessage("§eAlert changed or expired. No change saved.");
            detail(p,e.id(),back);
        },"§7Update review status only");
    }
    private void confirm(Player p,String key,Object old,Object value,Runnable back) {
        if(!allowed(p)) return;
        Page g=new Page(p,"Confirm",back);
        g.add(20,Material.RED_CONCRETE,"§cCancel",back);
        g.add(22,Material.PAPER,"§b"+key,null,"§7Before: "+Objects.toString(old,"inherit"),
            "§fAfter: "+Objects.toString(value,"inherit"),"§7Applies immediately • Resets samples");
        g.add(24,Material.LIME_CONCRETE,"§aSave & apply",()->{
            if(!allowed(p)) return;
            try {
                cfg.save(g.revision,key,value);
                ac.changed();
                ac.getLogger().info(p.getName()+" updated "+key+": "+old+" -> "+value);
                p.sendMessage("§aEvadeAC saved "+key);
            } catch(Exception ex) {
                ac.getLogger().warning("Settings not saved: "+ex);
                p.sendMessage("§cSave failed. Check console; live settings unchanged.");
            }
            back.run();
        });g.open();
    }
}
