package network.evade;

import java.util.ArrayDeque;

final class Engine {
    // Compare changes in bearing, not absolute crosshair position.
    static final class Tracking {
        long last=-100, cooldown, lastTurn=-100;
        double bearing, yaw, direction;
        int samples, precise, reversals, lastPrecise;
        static double wrap(double degrees) {return Math.IEEEremainder(degrees,360);}
        boolean observe(long tick,double target,double look) {
            if(tick==last || !Double.isFinite(target) || !Double.isFinite(look)) return false; // 1.6.0
            double change=wrap(target-bearing), turn=wrap(look-yaw);
            long gap=tick-last;
            last=tick; bearing=target; yaw=look;
            if(tick<cooldown || gap>3 || Math.abs(change)>45) {
                samples=precise=reversals=0; direction=0;
                return false;
            }
            if(Math.abs(change)<1.5) return false;
            if(tick-lastTurn>20) {samples=precise=reversals=0;direction=0;}
            lastTurn=tick;
            if(direction*change<0) reversals++;
            direction=change;
            if(Math.abs(wrap(change-turn))<0.18 && Math.abs(wrap(target-look))<5) precise++;
            if(++samples<24) return false;
            boolean result=precise>=21 && reversals>=3 && tick>=cooldown;
            lastPrecise=precise;
            samples=precise=reversals=0; direction=0;
            if(result) cooldown=tick+400;
            return result;
        }
    }
    record Box(double x, double y, double z, double maxX, double maxY, double maxZ) {
        private static double gap(double p, double lo, double hi) {
            return Math.max(0, Math.max(lo-p, p-hi));
        }
        double distance(double a, double b, double c) {
            double dx=gap(a,x,maxX), dy=gap(b,y,maxY), dz=gap(c,z,maxZ);
            return Math.sqrt(dx*dx+dy*dy+dz*dz);
        }
    }
    record Sample(long tick, Box box) {}
    static final class History {
        final ArrayDeque<Sample> frames = new ArrayDeque<>();
        void add(long tick, Box box) {
            frames.addLast(new Sample(tick,box));
            while(frames.size()>10) frames.removeFirst();
        }
        double nearest(long since, double x, double y, double z, Box current) {
            double best=current.distance(x,y,z);
            for(Sample s: frames)
                if(s.tick>=since) best=Math.min(best,s.box.distance(x,y,z));
            return best;
        }
    }
    static final class Evidence {
        int count;
        long last=-1000, next;
        boolean review(long tick, boolean suspect) {
            if(tick<next) return false;
            if(tick-last>100) count=0;
            if(!suspect) { count=Math.max(0,count-1); return false; }
            if(tick==last) return false;
            last=tick;
            if(++count<3) return false;
            count=0;
            next=tick+200;
            return true;
        }
    }
    static final class Rate {
        final ArrayDeque<Long> times=new ArrayDeque<>();
        int add(long ms) {
            while(!times.isEmpty() && ms-times.peekFirst()>=1000) times.removeFirst();
            times.addLast(ms);
            if(times.size()>128) times.removeFirst();
            return times.size();
        }
    }
    static double speed(double dx,double dz,long elapsedMs) {
        return Math.hypot(dx,dz)*1000/Math.max(1,elapsedMs);
    }
}

