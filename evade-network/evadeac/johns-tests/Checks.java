package network.evade;

public class Checks {
    static int tests;
    static void check(boolean ok) {
        if(!ok) throw new AssertionError("Failed check "+(tests+1));
        tests++;
    }
    static boolean trace(int mode) {
        Engine.Tracking t=new Engine.Tracking();
        double angle=177;
        for(int i=0;i<=24;i++) {
            angle+=mode==1 || (i/4)%2==0 ? 3 : -3;
            double yaw=Engine.Tracking.wrap(angle+(mode==2?i%2:0));
            if(t.observe(mode==3?i*5:i,angle,yaw)) return true;
        }
        return false;
    }
    public static void main(String[] args) {
        check(trace(0)); check(!trace(1)); check(!trace(2)); check(!trace(3));
        check(Engine.Tracking.wrap(-358)==2);
        Engine.Box box=new Engine.Box(3,0,0,4,2,1);
        check(box.distance(0,1,0)==3); check(box.distance(3,1,0)==0);
        check(box.distance(0,6,0)==5);
        Engine.History h=new Engine.History();
        h.add(1,new Engine.Box(2,0,0,3,2,1));
        check(h.nearest(1,0,1,0,box)==2); check(h.nearest(2,0,1,0,box)==3);
        for(int i=2;i<40;i++) h.add(i,box);
        check(h.frames.size()==10);
        Engine.Rate r=new Engine.Rate();
        check(r.add(0)==1); check(r.add(999)==2); check(r.add(1000)==2);
        check(Engine.speed(3,4,500)==10);
        Engine.Evidence e=new Engine.Evidence();
        check(!e.review(0,true)); check(!e.review(0,true)); check(!e.review(1,true));
        check(e.review(2,true)); check(!e.review(3,true)); check(!e.review(4,true));
        check(!e.review(5,true)); check(!e.review(300,true));
        System.out.println(tests+" synthetic assertions passed");
    }
}
