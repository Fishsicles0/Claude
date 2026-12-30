package network.evade;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Bounded, main-thread session history. Immutable snapshots keep GUI pages stable. */
final class Casebook {
    static final int LIMIT=250;
    enum Verdict { OPEN, REVIEWED, FALSE_POSITIVE }
    record Entry(long id, UUID user, String name, String check, double measurement, double limit,
                 String profile, String world, int ping, long tick, Instant time,
                 Verdict verdict, String reviewer, int version, String note) {
        String measured() {
            if(note!=null && !note.isEmpty()) return note; // 1.0.0: EvadeGuard checks describe themselves
            return switch(check) {
                case "Tracking" -> (int)measurement+"/24 precise turns (minimum "+((int)limit+1)+")";
                case "Placement" -> (int)measurement+" > "+(int)limit+" placements/s";
                default -> String.format(Locale.ROOT,"%s > %s %s",
                    displayValue(),
                    Double.isFinite(limit)?java.math.BigDecimal.valueOf(limit).stripTrailingZeros().toPlainString():String.valueOf(limit),
                    check.equals("Reach")?"blocks":"blocks/s");
            };
        }
        private String displayValue() {
            if(!Double.isFinite(measurement) || !Double.isFinite(limit)) return String.valueOf(measurement); // 1.6.0: NaN/Infinity crashed BigDecimal
            var exact=java.math.BigDecimal.valueOf(measurement);
            var rounded=exact.setScale(3,java.math.RoundingMode.HALF_UP);
            return (rounded.doubleValue()>limit?rounded:exact).toPlainString();
        }
        String stamp() {return DateTimeFormatter.ISO_INSTANT.format(time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS));}
        String summary() {
            return "[EvadeAC #"+id+"] "+name+" "+check+" "+measured()+" | "+world+
                " / "+profile+" | "+ping+"ms | tick "+tick+" | "+stamp()+" | "+verdict;
        }
    }
    private final LinkedHashMap<Long,Entry> entries=new LinkedHashMap<>();
    private long sequence;
    Entry add(UUID user,String name,String check,double measurement,double limit,String profile,String world,int ping,long tick) {
        return add(user,name,check,measurement,limit,profile,world,ping,tick,"");
    }
    Entry add(UUID user,String name,String check,double measurement,double limit,String profile,String world,int ping,long tick,String note) {
        Entry e=new Entry(++sequence,user,name,check,measurement,limit,profile,world,ping,tick,
            Instant.now(),Verdict.OPEN,"",0,note);
        entries.put(e.id,e);
        if(entries.size()>LIMIT) entries.pollFirstEntry();
        dirty=true;
        return e;
    }
    Entry get(long id) {return entries.get(id);}
    /** 1.8.3: verdicts used to be lost on every restart. Kept in evadeac-cases.yml now (3.4.1: the text is built off the main thread). */
    boolean dirty;
    String toYaml() {return snapshot().get();}
    /** 3.4.1: a copy taken now (main thread); the text itself can be built on another thread. */
    java.util.function.Supplier<String> snapshot() {
        long seq=sequence;
        var list=List.copyOf(entries.values());
        dirty=false;
        return ()->yaml(seq,list);
    }
    private static String yaml(long sequence,List<Entry> entries) {
        var y=new org.bukkit.configuration.file.YamlConfiguration();
        y.set("sequence",sequence);
        int i=0;
        for(Entry e:entries) {
            String k="cases."+(i++)+".";
            y.set(k+"id",e.id); y.set(k+"user",e.user.toString()); y.set(k+"name",e.name); y.set(k+"check",e.check);
            y.set(k+"measurement",e.measurement); y.set(k+"limit",e.limit); y.set(k+"profile",e.profile); y.set(k+"world",e.world);
            y.set(k+"ping",e.ping); y.set(k+"tick",e.tick); y.set(k+"time",e.time.toEpochMilli()); y.set(k+"verdict",e.verdict.name());
            y.set(k+"reviewer",e.reviewer); y.set(k+"version",e.version); y.set(k+"note",e.note);
        }
        return y.saveToString();
    }
    void fromYaml(String text) throws Exception {
        var y=new org.bukkit.configuration.file.YamlConfiguration();
        y.loadFromString(text);
        var cs=y.getConfigurationSection("cases");
        if(cs!=null) for(String k:cs.getKeys(false)) {
            var c=cs.getConfigurationSection(k);
            if(c==null) continue;
            try {
                Entry e=new Entry(c.getLong("id"),UUID.fromString(c.getString("user","")),c.getString("name","?"),c.getString("check","?"),
                    c.getDouble("measurement"),c.getDouble("limit"),c.getString("profile",""),c.getString("world",""),c.getInt("ping"),
                    c.getLong("tick"),Instant.ofEpochMilli(c.getLong("time")),Verdict.valueOf(c.getString("verdict","OPEN")),
                    c.getString("reviewer",""),c.getInt("version"),c.getString("note",""));
                entries.put(e.id,e);
            } catch(RuntimeException bad) {} // one broken entry must not lose the rest
        }
        while(entries.size()>LIMIT) entries.pollFirstEntry();
        sequence=Math.max(y.getLong("sequence"),entries.keySet().stream().mapToLong(Long::longValue).max().orElse(0));
    }
    int size() {return entries.size();}
    List<Entry> find(UUID user,Verdict status) {
        return entries.reversed().values().stream()
            .filter(e->(user==null || user.equals(e.user)) && (status==null || status==e.verdict)).toList();
    }
    boolean mark(Entry seen,Verdict verdict,String reviewer) {
        if(entries.get(seen.id)!=seen || seen.verdict==verdict) return false;
        entries.put(seen.id,new Entry(seen.id,seen.user,seen.name,seen.check,seen.measurement,
            seen.limit,seen.profile,seen.world,seen.ping,seen.tick,seen.time,verdict,reviewer,seen.version+1,seen.note));
        dirty=true;
        return true;
    }
}

