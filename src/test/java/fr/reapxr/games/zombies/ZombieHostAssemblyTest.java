package fr.reapxr.games.zombies;
import fr.reapxr.games.core.*;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;

public final class ZombieHostAssemblyTest {
    static int checks;
    static void check(boolean b){if(!b)throw new AssertionError("check "+(checks+1));checks++;}
    interface Action{void run()throws Exception;}
    static void reject(Action a)throws Exception{try{a.run();}catch(IOException e){checks++;return;}throw new AssertionError("expected IOException");}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("reapxr-host");
        UUID a=UUID.randomUUID(),b=UUID.randomUUID(),c=UUID.randomUUID(),id=UUID.randomUUID();LocalDate date=LocalDate.of(2026,11,28);Instant now=date.atStartOfDay(ZoneOffset.UTC).toInstant();
        try(var store=new MilitaryProfileStore(root.resolve("profiles"))){
            var service=new MilitaryProgressService(store,ArmoryCatalog.base(),l->100,WeaponProgress::proposedCurve);
            var lifecycle=new ZombieProfileLifecycle(store,service,new ZombieProgress(service,root.resolve("records.tsv")));
            long seq=lifecycle.allocate();check(seq==1);lifecycle.enter(a,id,seq,0,true,date);var active=store.read(a).orElseThrow();
            lifecycle.enter(a,id,seq,0,true,date);check(active.equals(store.read(a).orElseThrow()));
            reject(()->lifecycle.enter(a,id,seq,0,false,date));reject(()->lifecycle.enter(a,UUID.randomUUID(),seq,0,true,date));
            reject(()->lifecycle.settle(a,id,seq,1,Optional.empty(),now,date));
            lifecycle.settle(b,id,seq,0,Optional.empty(),now,date);check(store.read(b).isEmpty());
            lifecycle.settle(a,id,seq,0,Optional.empty(),now,date);var ended=store.read(a).orElseThrow();check(ended.active()==null);check(ended.statistics().history().getFirst().outcome()==MilitaryStatistics.Outcome.INTERRUPTED);check(ended.statistics().global().militaryXp()==0);
            lifecycle.settle(a,id,seq,0,Optional.empty(),now,date);check(ended.equals(store.read(a).orElseThrow()));
            reject(()->lifecycle.enter(a,id,seq,0,true,date));
            long second=lifecycle.allocate();UUID next=UUID.randomUUID();lifecycle.enter(a,next,second,0,true,date);
            reject(()->lifecycle.settle(a,id,seq,0,Optional.empty(),now,date));
            var result=new ZombieRun.Result(a,0,10,20,1000,1000);reject(()->lifecycle.settle(b,next,second,0,Optional.of(result),now,date));
            lifecycle.settle(a,next,second,0,Optional.of(result),now,date);var done=store.read(a).orElseThrow();check(done.statistics().global().militaryXp()==1000);
            lifecycle.settle(a,next,second,0,Optional.of(result),now,date);check(done.equals(store.read(a).orElseThrow()));
            reject(()->lifecycle.settle(a,next,second,0,Optional.empty(),now,date));
            long third=lifecycle.allocate();lifecycle.enter(c,id,third,0,true,date);check(store.read(c).orElseThrow().active()!=null);
            var sender=new ZombieHudSender();var run=new ZombieRun(List.of(a),0,false,3);var v=run.hud(a).orElseThrow();
            var cache=new ZombieHudCache();var receiver=new ZombieHudWire.Receiver(cache);Object conn=new Object();receiver.bind(conn,a);
            var first=sender.next(id,a,Optional.of(v));check(receiver.accept(conn,conn,a,ZombieHudWire.encode(first),1));
            var close=sender.next(id,a,Optional.empty());check(receiver.accept(conn,conn,a,ZombieHudWire.encode(close),2));check(cache.current(a,2).isEmpty());
            for(int i=0;i<100;i++){var packet=sender.next(id,b,Optional.empty());check(packet.sequence()==3+i);}
            var other=sender.next(next,a,Optional.of(v));check(receiver.accept(conn,conn,a,ZombieHudWire.encode(other),3));check(!receiver.accept(conn,conn,a,ZombieHudWire.encode(first),4));check(cache.current(a,4).isPresent());
        }finally{try(var files=Files.walk(root)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("ZombieHostAssemblyTest: "+checks+" checks passed");
    }
}
