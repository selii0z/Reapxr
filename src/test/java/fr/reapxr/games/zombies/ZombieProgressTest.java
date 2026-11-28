package fr.reapxr.games.zombies;

import fr.reapxr.games.core.*;
import java.nio.file.*;
import java.io.*;
import java.time.*;
import java.util.*;

public final class ZombieProgressTest {
    private static int checks;
    private static void check(boolean yes){checks++;if(!yes)throw new AssertionError("check "+checks);}
    private interface Action {void run()throws Exception;}
    private static void reject(Class<? extends Throwable> type,Action a)throws Exception{checks++;try{a.run();}catch(Throwable e){if(type.isInstance(e))return;throw new AssertionError(e);}throw new AssertionError("expected "+type);}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("reapxr-zombie-progress");Path records=dir.resolve("records.tsv");
        UUID player=UUID.randomUUID(),id=UUID.randomUUID(),other=UUID.randomUUID();LocalDate date=LocalDate.of(2026,11,28);Instant now=date.atStartOfDay(ZoneOffset.UTC).toInstant();
        long sequence;ZombieRun.Result result;
        try{
            // Obtain the result from a real autonomous wave controller, not an arbitrary XP value.
            var run=new ZombieRun(List.of(player),1,false,3);
            for(int w=1;w<=10;w++){
                check(run.begin());run.tick();
                while(run.view(player).phase()==ZombieRun.Phase.FIGHT){var spawn=run.requestSpawn().orElseThrow();UUID z=UUID.randomUUID();check(run.confirmSpawn(spawn,z));check(run.death(z,spawn.token(),player));}
                for(int t=0;t<100;t++)run.tick();
            }
            result=run.finish().getFirst();check(result.waves()==10&&result.xp()==1000&&result.kills()>0);
            try(var store=new MilitaryProfileStore(dir.resolve("profiles"))){
                var svc=new MilitaryProgressService(store,ArmoryCatalog.base(),l->100,WeaponProgress::proposedCurve);
                svc.loadOrCreate(player,date,1);sequence=store.allocateMatch();svc.startZombie(player,sequence,id,result.board(),true,date);
                var active=store.read(player).orElseThrow();check(active.active().mode()==MilitaryChallenges.Mode.ZOMBIES);
                reject(IllegalArgumentException.class,()->svc.finishZombie(sequence,other,result,now,date));
                reject(IllegalArgumentException.class,()->svc.finishZombie(sequence,id,new ZombieRun.Result(player,result.board(),10,10,1,9999),now,date));
                reject(IllegalArgumentException.class,()->svc.apply(player,sequence,id,new MilitaryProgressService.Event(1,date,Map.of(),Map.of(),100000,List.of())));
                check(store.read(player).orElseThrow().equals(active));
                // Force the record projection to fail after the profile transaction has committed.
                Files.createDirectory(records);var bridge=new ZombieProgress(svc,records);
                reject(IOException.class,()->bridge.settle(sequence,id,result,now,date));
                var saved=store.read(player).orElseThrow();check(saved.active()==null);check(saved.challenges().rank().level()==11);
                check(saved.statistics().global().militaryXp()==1000);check(saved.statistics().global().counts().kills()==0);
                check(saved.statistics().mode(MilitaryChallenges.Mode.ZOMBIES).counts().get(MilitaryStatistics.Metric.ZOMBIE_KILLS)==result.kills());
                check(saved.statistics().global().counts().get(MilitaryStatistics.Metric.ZOMBIE_WAVES)==10);
                Files.delete(records);
            }
            try(var store=new MilitaryProfileStore(dir.resolve("profiles"))){
                var svc=new MilitaryProgressService(store,ArmoryCatalog.base(),l->100,WeaponProgress::proposedCurve);var bridge=new ZombieProgress(svc,records);
                var before=store.read(player).orElseThrow();check(bridge.settle(sequence,id,result,now,date).isPresent());check(bridge.settle(sequence,id,result,now,date).isPresent());check(before.equals(store.read(player).orElseThrow()));
                check(ZombieRecordBook.load(records).personal(result.board(),player).orElseThrow().waves()==10);
                check(bridge.settle(sequence,other,result,now,date).isEmpty());
                long second=store.allocateMatch();svc.startZombie(player,second,other,result.board(),false,date);check(bridge.settle(second,other,result,now,date).orElseThrow().militaryXp()==0);
                var after=store.read(player).orElseThrow();check(after.challenges().rank().equals(before.challenges().rank()));check(after.statistics().global().played()==1);check(after.statistics().history().size()==2);
                UUID third=UUID.randomUUID();long seq3=store.allocateMatch();svc.startZombie(player,seq3,third,result.board(),true,date);var shortResult=new ZombieRun.Result(player,result.board(),9,3,200,0);check(bridge.settle(seq3,third,shortResult,now,date).orElseThrow().militaryXp()==0);
                check(ZombieRecordBook.load(records).personal(result.board(),player).orElseThrow().waves()==10);
                // Earn enough XP across several runs to prestige, preserving records and stats.
                for(int j=0;j<6;j++){UUID m=UUID.randomUUID();long n=store.allocateMatch();svc.startZombie(player,n,m,result.board(),true,date);bridge.settle(n,m,result,now,date);}
                var pre=store.read(player).orElseThrow();check(pre.challenges().rank().canPrestige(l->100));var post=svc.prestige(player);check(post.challenges().rank().prestige()==1);check(post.statistics().equals(pre.statistics()));check(ZombieRecordBook.load(records).personal(result.board(),player).isPresent());
            }
        }finally{try(var files=Files.walk(dir)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("ZombieProgressTest: "+checks+" checks passed");
    }
}
