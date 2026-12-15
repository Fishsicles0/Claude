package network.evade;

import java.util.UUID;
import static network.evade.Casebook.Verdict.*;

public class ReviewTest {
    static int count;
    static void ok(boolean result) {
        if(!result) throw new AssertionError("Review assertion "+(count+1));
        count++;
    }
    public static void main(String[] args) {
        var book=new Casebook();
        UUID a=UUID.randomUUID(), b=UUID.randomUUID();
        var first=book.add(a,"Alex","Reach",3.456,3.35,"practice","arena",44,900);
        var snapshot=book.find(null,OPEN);
        var second=book.add(b,"Alex","Tracking",22,20,"hcf","world",23,950);
        ok(snapshot.size()==1 && snapshot.getFirst()==first);
        ok(book.find(a,null).size()==1 && book.find(b,null).getFirst()==second);
        ok(book.find(null,null).getFirst()==second);
        ok(second.measured().contains("22/24"));
        ok(first.summary().contains("arena / practice"));
        ok(book.mark(first,REVIEWED,"R1"));
        ok(!book.mark(first,FALSE_POSITIVE,"R2"));
        ok(book.get(first.id()).reviewer().equals("R1"));
        ok(book.find(null,OPEN).size()==1);
        ok(book.mark(book.get(first.id()),FALSE_POSITIVE,"R2"));
        ok(book.find(a,FALSE_POSITIVE).size()==1);
        ok(book.mark(book.get(first.id()),OPEN,"R2"));
        ok(!book.mark(first,REVIEWED,"R1"));
        for(int i=0;i<250;i++) book.add(b,"B","Placement",23,18,"hcf","world",23,990+i);
        ok(book.size()==250 && book.get(1)==null);
        ok(!book.mark(second,REVIEWED,"R1"));
        ok(book.find(null,null).getFirst().id()==252);
        ok(book.add(a,"A","Reach",3.3501,3.35,"practice","arena",44,1400).measured().startsWith("3.3501 > 3.35"));
        var r=new Engine.Evidence();
        r.review(1,true);r.review(2,true);
        ok(r.review(3,true));
        for(int i=4;i<203;i++) if(r.review(i,true)) throw new AssertionError();
        ok(!r.review(203,true));ok(!r.review(204,true));ok(r.review(205,true));
        var t=new Engine.Tracking();
        t.observe(1,0,0);t.observe(2,4,4);
        for(int i=3;i<30;i++) t.observe(i,4,4);
        t.observe(30,8,8);
        ok(t.samples==1);
        System.out.println(count+" review and timing assertions passed");
    }
}
