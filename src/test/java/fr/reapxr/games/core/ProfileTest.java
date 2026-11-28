package fr.reapxr.games.core;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static fr.reapxr.games.core.MilitaryChallenges.*;
public final class ProfileTest {
    static int checks;
    interface Attempt {void run()throws Exception;}
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    static void rejects(Class<? extends Throwable> type,Attempt a)throws Exception{checks++;try{a.run();}catch(Throwable e){if(type.isInstance(e))return;throw new AssertionError("Unexpected exception",e);}throw new AssertionError("Expected "+type);}
    static final LocalDate DATE=LocalDate.of(2026,11,26);
    static final UUID PLAYER=UUID.randomUUID(), MATCH=UUID.randomUUID();
    static MilitaryProgressService service(MilitaryProfileStore s,ArmoryCatalog c){return new MilitaryProgressService(s,c,l->100,WeaponProgress::proposedCurve);}
    static MilitaryProgressService.Event event(long seq,String gun){return new MilitaryProgressService.Event(seq,DATE,Map.of(Metric.KILLS,10L,Metric.BOT_KILLS,10L),Map.of(Medal.HEADSHOT,1L),350,List.of(new MilitaryProgressService.WeaponAward(gun,600,Map.of(WeaponProgress.Challenge.ELIMINATIONS,10L))));}
    static MilitaryStatistics.Report report(long n,UUID id,boolean eligible,MilitaryStatistics.Outcome outcome){var count=new MilitaryStatistics.Counts(Map.of(MilitaryStatistics.Metric.BOT_KILLS,10L));return new MilitaryStatistics.Report(n,id,PLAYER,Mode.DEATHMATCH,"shipment",Instant.parse("2026-11-26T20:00:00Z"),300,outcome,eligible,OptionalInt.empty(),count,10,Map.of("tacz:m4a1",count),999999,999999);}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("fo-profile-test");var catalog=ArmoryCatalog.base();MilitaryProfile first,after;long seq;
        try{
            try(var store=new MilitaryProfileStore(dir)){
                var svc=service(store,catalog);first=svc.loadOrCreate(PLAYER,DATE,12);check(first.challenges().rank().level()==1);check(first.equals(store.read(PLAYER).orElseThrow()));check(store.readCounter()==0);
                rejects(IOException.class,()->{try(var ignored=new MilitaryProfileStore(dir)){ignored.readCounter();}});
                seq=store.allocateMatch();check(seq==1);rejects(IllegalArgumentException.class,()->svc.start(PLAYER,2,MATCH,Mode.DEATHMATCH,"shipment",true,DATE));
                svc.start(PLAYER,seq,MATCH,Mode.DEATHMATCH,"shipment",true,DATE);var before=store.read(PLAYER).orElseThrow();
                rejects(IllegalArgumentException.class,()->svc.apply(PLAYER,seq,MATCH,event(2,"tacz:m4a1")));check(before.equals(store.read(PLAYER).orElseThrow()));
                rejects(IllegalArgumentException.class,()->svc.apply(PLAYER,seq,MATCH,event(1,"unknown:gun")));check(before.equals(store.read(PLAYER).orElseThrow()));
                var result=svc.apply(PLAYER,seq,MATCH,event(1,"tacz:m4a1"));check(result.applied());check(result.militaryXp()>=350);check(result.weaponXp()==600);after=result.profile();check(after.challenges().sequence()==1);check(after.armory().progress().get("tacz:m4a1").level()==2);check(after.armory().progress().get("tacz:m4a1").counters().get(WeaponProgress.Challenge.ELIMINATIONS)==10);
                check(!svc.apply(PLAYER,seq,MATCH,event(1,"tacz:m4a1")).applied());check(after.equals(store.read(PLAYER).orElseThrow()));
                check(!svc.apply(PLAYER,seq,UUID.randomUUID(),event(2,"tacz:m4a1")).applied());rejects(IOException.class,()->store.commit(Optional.of(first),after));
                rejects(IllegalStateException.class,()->svc.prestige(PLAYER));
                check(after.equals(MilitaryProfileCodec.decode(MilitaryProfileCodec.encode(after))));
            }
            // Reopen with persisted sequence, active match and gains.
            MilitaryProfile completed;
            try(var store=new MilitaryProfileStore(dir)){
                var svc=service(store,catalog);check(after.equals(svc.loadOrCreate(PLAYER,DATE.plusDays(1),999)));check(!svc.apply(PLAYER,seq,MATCH,event(1,"tacz:m4a1")).applied());
                var applied=svc.apply(PLAYER,seq,MATCH,event(2,"tacz:m4a1"));check(applied.applied());check(applied.profile().active().weaponXp()==1200);
                rejects(IllegalArgumentException.class,()->svc.finish(report(seq,UUID.randomUUID(),true,MilitaryStatistics.Outcome.LEFT)));
                check(svc.finish(report(seq,MATCH,true,MilitaryStatistics.Outcome.LEFT)));check(!svc.finish(report(seq,MATCH,true,MilitaryStatistics.Outcome.LEFT)));completed=store.read(PLAYER).orElseThrow();check(completed.active()==null);check(completed.statistics().global().left()==1);check(completed.statistics().global().losses()==0);check(completed.statistics().global().militaryXp()==applied.profile().active().militaryXp());check(completed.statistics().global().weaponXp()==1200);check(completed.statistics().history().getFirst().weaponXp()==1200);
                var preset=new MilitaryArmory(catalog).presets().getFirst();check(svc.saveClass(PLAYER,0,preset).armory().classes().get(0).equals(preset));check(svc.selectCosmetics(PLAYER,"operator_001",null,null).cosmetics().operator().equals("operator_001"));rejects(IllegalArgumentException.class,()->svc.selectCosmetics(PLAYER,"operator_020",null,null));
                long second=store.allocateMatch();check(second==2);UUID other=UUID.randomUUID();svc.start(PLAYER,second,other,Mode.DEATHMATCH,"shipment",false,DATE);var excluded=svc.apply(PLAYER,second,other,event(1,"tacz:m4a1"));check(excluded.applied());check(excluded.militaryXp()==0&&excluded.weaponXp()==0);check(excluded.profile().armory().progress().equals(completed.armory().progress()));check(svc.finish(report(second,other,false,MilitaryStatistics.Outcome.INTERRUPTED)));var p=store.read(PLAYER).orElseThrow();check(p.statistics().history().size()==2&&p.statistics().global().played()==1);check(p.equals(MilitaryProfileCodec.decode(MilitaryProfileCodec.encode(p))));
                long third=store.allocateMatch();UUID thirdId=UUID.randomUUID();svc.start(PLAYER,third,thirdId,Mode.DEATHMATCH,"shipment",true,DATE);svc.apply(PLAYER,third,thirdId,new MilitaryProgressService.Event(1,DATE,Map.of(),Map.of(),100000,List.of()));check(svc.finish(report(third,thirdId,true,MilitaryStatistics.Outcome.INTERRUPTED)));var pre=store.read(PLAYER).orElseThrow();var post=svc.prestige(PLAYER);check(post.challenges().rank().prestige()==1&&post.challenges().rank().level()==1);check(post.armory().equals(pre.armory()));check(post.statistics().equals(pre.statistics()));check(post.cosmetics().equals(pre.cosmetics()));
            }
            // Damage a profile: must report corruption instead of creating a fresh profile.
            Path file=dir.resolve(PLAYER+".bin");byte[] bytes=Files.readAllBytes(file);bytes[bytes.length-1]^=1;Files.write(file,bytes);
            try(var store=new MilitaryProfileStore(dir)){rejects(IOException.class,()->service(store,catalog).loadOrCreate(PLAYER,DATE,12));check(store.readCounter()==3);}
            Files.delete(dir.resolve("match-counter.bin"));rejects(IOException.class,()->{try(var ignored=new MilitaryProfileStore(dir)){ignored.readCounter();}});
        }finally{try(var paths=Files.walk(dir)){for(var p:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS: "+checks+" checks (durable profile, restart, replay, invalid transactions, corruption)");
    }
}
