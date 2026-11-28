package fr.reapxr.games.zombies;
import java.util.*;
import java.io.IOException;
import static fr.reapxr.games.zombies.ZombieShopProtocol.*;
public final class ZombieShopSessionTest {
    static int n;static void check(boolean b){if(!b)throw new AssertionError("check "+n);n++;}
    interface IO {void call()throws IOException;}
    static void bad(IO f){try{f.call();throw new AssertionError("bad packet accepted");}catch(IOException e){n++;}}
    public static void main(String[] args)throws Exception{
        UUID a=new UUID(0,1),b=new UUID(0,2);Object connection=new Object();var run=new ZombieRun(List.of(a,b),1,false,42);var p=new ZombieCommerceTest.Fake();var s=new ZombieShopSession(run,p);var c=new ZombieShopClient();
        check(s.open(a,connection).isEmpty());check(run.begin());for(int w=1;w<=6;w++){ZombieCommerceTest.killWave(run,a);if(w<6)ZombieCommerceTest.next(run);}run.presence(a,true,true);
        var start=s.open(a,connection).orElseThrow();check(start.status()==Status.OPEN);check(start.equals(response(encode(start))));c.open(start);long balance=start.points();
        var req=c.request(200,5).orElseThrow();check(req.equals(request(encode(req))));check(c.request(100,1).isEmpty());check(s.handle(b,connection,req).isEmpty());check(s.handle(a,new Object(),req).isEmpty());check(s.handle(a,connection,new Request(UUID.randomUUID(),1,200,5)).isEmpty());check(s.handle(a,connection,new Request(start.token(),2,200,5)).isEmpty());
        var ok=s.handle(a,connection,req).orElseThrow();check(ok.status()==Status.OK&&ok.points()==balance-750&&p.grants==1&&p.units==150);check(s.handle(a,connection,req).isEmpty()&&p.grants==1);check(c.receive(ok));check(!c.receive(ok));check(c.view().orElseThrow().points()==balance-750);
        p.success=false;var fail=s.handle(a,connection,c.request(100,1).orElseThrow()).orElseThrow();check(fail.status()==Status.FAILED&&fail.points()==ok.points());check(c.receive(fail));p.success=true;
        var locked=s.handle(a,connection,c.request(106,1).orElseThrow()).orElseThrow();check(locked.status()==Status.UNAVAILABLE&&locked.points()==ok.points());check(c.receive(locked));
        p.stock=false;var refresh=s.handle(a,connection,c.request(0,0).orElseThrow()).orElseThrow();check(refresh.offers().isEmpty());check(c.receive(refresh));check(ZombieShopView.rows(refresh,ZombieShopView.Category.AMMO,10).stream().allMatch(row->row.state()==ZombieShopView.State.UNAVAILABLE));p.stock=true;
        var newOpen=s.open(a,connection).orElseThrow();check(!newOpen.token().equals(start.token()));check(s.handle(a,connection,new Request(start.token(),5,100,1)).isEmpty());c.open(newOpen);run.presence(a,true,false);var closed=s.handle(a,connection,c.request(100,1).orElseThrow()).orElseThrow();check(closed.status()==Status.CLOSED);check(c.receive(closed)&&c.view().isEmpty());check(s.handle(a,connection,new Request(newOpen.token(),2,100,1)).isEmpty());
        byte[] rb=encode(req),sb=encode(ok);for(int i=0;i<rb.length;i++){int j=i;bad(()->request(Arrays.copyOf(rb,j)));}for(int i=0;i<sb.length;i++){int j=i;bad(()->response(Arrays.copyOf(sb,j)));}bad(()->request(Arrays.copyOf(rb,rb.length+1)));bad(()->response(Arrays.copyOf(sb,sb.length+1)));rb[0]=0;bad(()->request(rb));sb[25]=(byte)255;bad(()->response(sb));
        s.clear();check(s.handle(a,connection,req).isEmpty());System.out.println("ZombieShopSessionTest: "+n+" checks passed");
    }
}
