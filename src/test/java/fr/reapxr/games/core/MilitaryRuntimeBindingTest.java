package fr.reapxr.games.core;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static fr.reapxr.games.core.ServerMatchLifecycle.LoginDisposition.*;
import static fr.reapxr.games.core.GamesWire.*;
public final class MilitaryRuntimeBindingTest {
    private static int checks;
    static void ok(boolean b){if(!b)throw new AssertionError("Runtime binding check "+(checks+1));checks++;}
    interface Attempt{void run()throws Exception;}
    static void rejects(Class<? extends Throwable> type,Attempt a)throws Exception{try{a.run();}catch(Throwable e){ok(type.isInstance(e));return;}throw new AssertionError("Expected "+type);}
    static class Life implements MilitaryRuntimeBinding.Lifecycle {
        int boots, ticks, recoveries, logins, disconnects; boolean failBoot,failTick,failRecover,fault;
        ServerMatchLifecycle.LoginDisposition disposition=NORMAL;
        public void recoverBoot()throws IOException{boots++;if(failBoot)throw new IOException("boot");}
        public ServerMatchLifecycle.LoginDisposition login(UUID p){logins++;return disposition;}
        public void disconnect(UUID p){disconnects++;}
        public void tick()throws IOException{ticks++;if(failTick)throw new IOException("tick");}
        public void recover()throws IOException{recoveries++;if(failRecover)throw new IOException("recovery");fault=false;}
        public boolean faulty(){return fault;}
    }
    static GamesNetwork network()throws IOException{var coord=new GameCoordinator();var lobby=new GamesLobby(new PartyRegistry(),ArmoryCatalog.base(),()->new GamesLobby.Policy(EnumSet.allOf(GameCoordinator.Mode.class),100,100),List::of,id->true,()->true,p->UUID.randomUUID());return new GamesNetwork(lobby,coord::active);}
    public static void main(String[] args)throws Exception{
        var life=new Life();var runtime=new MilitaryRuntimeBinding(life,network());var player=UUID.randomUUID();var other=UUID.randomUUID();Object a=new Object(),b=new Object();byte[] open=encodeRequest(new Open());
        ok(!runtime.ready());ok(runtime.login(player,a)==BLOCKED);ok(life.logins==0);ok(runtime.receive(player,a,open).isEmpty());runtime.tick();ok(life.ticks==0);
        runtime.start();ok(runtime.ready());ok(life.boots==1);rejects(IllegalStateException.class,runtime::start);
        life.disposition=BLOCKED;ok(runtime.login(player,a)==BLOCKED);ok(runtime.receive(player,a,open).isEmpty());
        life.disposition=NORMAL;ok(runtime.login(player,a)==NORMAL);byte[] first=runtime.receive(player,a,open).orElseThrow();ok(decodeResponse(first).sequence()==1);ok(runtime.receive(other,a,open).isEmpty());
        for(int i=0;i<7;i++)ok(runtime.receive(player,a,open).isPresent());ok(((Rejected)decodeResponse(runtime.receive(player,a,open).orElseThrow()).message()).error()==GamesWire.Error.RATE_LIMIT);ok(runtime.receive(player,a,open).isEmpty());
        for(int i=0;i<20;i++)runtime.tick();ok(life.ticks==20);ok(runtime.receive(player,a,open).isPresent());
        life.disposition=RESUMED;ok(runtime.login(player,b)==RESUMED);ok(runtime.receive(player,a,open).isEmpty());runtime.logout(player,a);ok(life.disconnects==0);byte[] newFirst=runtime.receive(player,b,open).orElseThrow();ok(decodeResponse(newFirst).sequence()==1);
        var client=new MilitaryClientBinding();ok(client.request(a,new Open()).isEmpty());client.connect(a);ok(client.request(a,new Open()).isPresent());ok(client.accept(a,a,first));ok(!client.accept(a,a,first));ok(client.state(a).lobby().isPresent());
        client.connect(b);ok(client.state(b).lobby().isEmpty());ok(!client.accept(b,a,first));ok(client.accept(b,b,newFirst));client.disconnect(a);ok(client.state(b).lobby().isPresent());client.disconnect(b);ok(client.state(b).lobby().isEmpty());ok(client.request(b,new Open()).isEmpty());ok(!client.accept(null,b,newFirst));
        life.failTick=true;rejects(IOException.class,runtime::tick);ok(!runtime.ready());ok(runtime.receive(player,b,open).isEmpty());runtime.tick();ok(life.ticks==21);
        life.failRecover=true;rejects(IOException.class,runtime::recover);ok(!runtime.ready());life.failRecover=false;life.failTick=false;runtime.recover();ok(runtime.ready());runtime.tick();ok(life.ticks==22);
        runtime.logout(player,b);ok(life.disconnects==1);runtime.logout(player,b);ok(life.disconnects==1);ok(runtime.receive(player,b,open).isEmpty());runtime.stop();ok(!runtime.ready());ok(life.recoveries==3);runtime.stop();ok(life.recoveries==3);rejects(IllegalStateException.class,runtime::recover);
        var bad=new Life();bad.failBoot=true;var blocked=new MilitaryRuntimeBinding(bad,network());rejects(IOException.class,blocked::start);ok(!blocked.ready());rejects(IllegalStateException.class,blocked::recover);blocked.stop();ok(bad.recoveries==0);
        AtomicReference<Throwable> error=new AtomicReference<>();Thread t=new Thread(()->{try{runtime.ready();}catch(Throwable e){error.set(e);}});t.start();t.join();ok(error.get() instanceof IllegalStateException);
        System.out.println("PASS: "+checks+" checks (runtime lifecycle, authenticated listener replacement, recovery, client reset)");
    }
}
