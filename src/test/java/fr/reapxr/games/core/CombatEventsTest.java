package fr.reapxr.games.core;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static fr.reapxr.games.core.MilitaryCombatEvents.*;
import static fr.reapxr.games.core.MilitaryChallenges.*;
import static fr.reapxr.games.core.KillstreakTracker.Bonus;
public final class CombatEventsTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    interface Attempt{void run()throws Exception;}
    static void rejects(Class<? extends Throwable> kind,Attempt a)throws Exception{checks++;try{a.run();}catch(Throwable e){if(kind.isInstance(e))return;throw new AssertionError(e);}throw new AssertionError("Missing rejection");}
    static final LocalDate DATE=LocalDate.of(2026,11,26);
    static final String GUN="tacz:m4a1";
    static final Gun LOADOUT=new Gun(GUN,true,true,false);
    static Fighter f(UUID id,boolean bot,int team){return new Fighter(id,bot,team,Set.of(Bonus.RECON),false);}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("fo-combat-test");try(var store=new MilitaryProfileStore(dir)){
            var cat=ArmoryCatalog.base();var svc=new MilitaryProgressService(store,cat,l->100000,WeaponProgress::proposedCurve);UUID a=UUID.randomUUID(),b=UUID.randomUUID(),bot=UUID.randomUUID(),helper=UUID.randomUUID(),id=UUID.randomUUID();long match=store.allocateMatch();
            for(UUID p:List.of(a,b,helper)){svc.loadOrCreate(p,DATE,42);svc.start(p,match,id,Mode.DEATHMATCH,"shipment",true,DATE);}
            var e=new MilitaryCombatEvents(match,id,Mode.DEATHMATCH,false,BotDifficulty.ELITE,cat,svc,List.of(f(a,false,0),f(b,false,1),f(bot,true,1),f(helper,false,0)));
            rejects(IllegalStateException.class,()->e.accept(2,0,DATE,new Shot(a,GUN)));rejects(IllegalArgumentException.class,()->e.accept(1,0,DATE,new Shot(a,"unknown:gun")));rejects(IllegalArgumentException.class,()->e.accept(1,0,DATE,new Damage(a,helper,GUN,10)));rejects(IllegalArgumentException.class,()->e.accept(1,0,DATE,new ObjectiveDone(a,Objective.CAPTURE)));
            check(e.accept(1,0,DATE,new Shot(a,GUN)).fresh());check(!e.accept(1,0,DATE,new Shot(a,GUN)).fresh());rejects(IllegalArgumentException.class,()->e.accept(1,0,DATE,new Shot(b,GUN)));
            check(e.accept(2,0,DATE,new Damage(a,bot,GUN,100)).fresh());
            var first=e.accept(3,0,DATE,new Elimination(a,bot,Cause.GUN,LOADOUT,true));check(first.notices().getLast().xp()>=300);check(e.streak(a)==1);check(e.counts(a).kills()==1);check(e.counts(bot).get(MilitaryStatistics.Metric.DEATHS)==1);
            var p=store.read(a).orElseThrow();check(p.active().weaponXp()==200);check(p.challenges().medals().get(Medal.HEADSHOT)==1);check(!e.accept(3,0,DATE,new Elimination(a,bot,Cause.GUN,LOADOUT,true)).fresh());check(store.read(a).orElseThrow().equals(p));
            e.accept(4,20,DATE,new Elimination(a,b,Cause.GUN,LOADOUT,false));check(e.streak(a)==2);check(store.read(a).orElseThrow().challenges().medals().get(Medal.DOUBLE_KILL)==1);
            var third=e.accept(5,100,DATE,new Elimination(a,bot,Cause.GUN,LOADOUT,false));check(third.notices().stream().anyMatch(n->n.key().equals("killstreak:RECON")));check(e.available(a,Bonus.RECON)==1);
            e.accept(6,101,DATE,new Elimination(a,bot,Cause.KILLSTREAK,null,false));check(e.streak(a)==3);check(e.counts(a).kills()==4);check(e.extra(a).weapons().get(GUN).kills()==3);
            e.accept(7,102,DATE,new BonusUsed(a,Bonus.RECON));check(e.available(a,Bonus.RECON)==0);rejects(IllegalArgumentException.class,()->e.accept(8,103,DATE,new BonusUsed(a,Bonus.RECON)));
            e.accept(8,103,DATE,new Elimination(b,a,Cause.GUN,LOADOUT,false));check(e.streak(a)==0&&e.bestStreak(a)==3);check(e.counts(a).get(MilitaryStatistics.Metric.DEATHS)==1);
            e.accept(9,104,DATE,new ObjectiveDone(helper,Objective.ASSIST));check(e.counts(helper).get(MilitaryStatistics.Metric.ASSISTS)==1);
            e.accept(10,110,DATE,new Completed(a,MilitaryStatistics.Outcome.LEFT,OptionalInt.empty()));check(e.closed(a));rejects(IllegalArgumentException.class,()->e.accept(11,111,DATE,new Shot(a,GUN)));check(e.extra(a).headshots()==1&&e.extra(a).shots()==1&&e.extra(a).hits()==1);check(e.feed().size()==5);check(e.feed().getFirst().headshot()&&e.feed().getFirst().gun().equals(GUN));check(e.extra(a).weapons().get(GUN).get(MilitaryStatistics.Metric.DAMAGE)==100);
            var saved=store.read(a).orElseThrow();check(saved.active().weaponXp()==500);check(saved.armory().progress().get(GUN).counters().get(WeaponProgress.Challenge.ELIMINATIONS)==3);check(saved.armory().progress().get(GUN).counters().get(WeaponProgress.Challenge.DOUBLE_KILLS)==1);
            // Actual arena model bridge: shot, friendly hit rejection, assist, kill, match completion and report.
            UUID x=UUID.randomUUID(),y=UUID.randomUUID(),z=UUID.randomUUID(),mid=UUID.randomUUID();long second=store.allocateMatch();for(UUID h:List.of(x,y)){svc.loadOrCreate(h,DATE,2);svc.start(h,second,mid,Mode.DEATHMATCH,"rust",true,DATE);}
            var arena=new ArenaMatch(new ArenaMatch.Rules(ArenaMatch.Variant.TEAM,1,1000,100,false,100),List.of(new ArenaMatch.Fighter(x,ArenaMatch.Side.BLUE,false),new ArenaMatch.Fighter(y,ArenaMatch.Side.BLUE,false),new ArenaMatch.Fighter(z,ArenaMatch.Side.RED,true)));arena.start();
            var events=new MilitaryCombatEvents(second,mid,Mode.DEATHMATCH,false,BotDifficulty.NORMAL,cat,svc,List.of(f(x,false,0),f(y,false,0),f(z,true,1)));var bridge=new ArenaCombatBridge(arena,events);
            rejects(IllegalArgumentException.class,()->bridge.shot(x,"invalid",DATE));bridge.shot(y,GUN,DATE);check(bridge.hit(y,x,10,false,Cause.GUN,LOADOUT,false,DATE).hit().dealt()==0);bridge.hit(y,z,20,false,Cause.GUN,LOADOUT,false,DATE);bridge.shot(x,GUN,DATE);var hit=bridge.hit(x,z,100,false,Cause.GUN,LOADOUT,true,DATE);check(hit.hit().killed());check(hit.hit().assists().contains(y));check(events.counts(y).get(MilitaryStatistics.Metric.ASSISTS)==1);check(arena.result().isPresent());check(bridge.finishRewards(DATE).size()==2);check(bridge.finishRewards(DATE).isEmpty());
            var report=bridge.report(second,mid,x,"rust",Instant.now(),true);check(report.outcome()==MilitaryStatistics.Outcome.WIN);check(report.counts().kills()==1);check(report.counts().get(MilitaryStatistics.Metric.DAMAGE)==80);check(report.counts().get(MilitaryStatistics.Metric.HEADSHOTS)==1);check(report.bestStreak()==1);check(svc.finish(report));check(!svc.finish(report));check(svc.finish(bridge.report(second,mid,y,"rust",Instant.now(),true)));check(store.read(x).orElseThrow().statistics().global().wins()==1);
            // Capture from actual Domination tick, never client-supplied progress.
            UUID d=UUID.randomUUID(),db=UUID.randomUUID(),did=UUID.randomUUID();long dm=store.allocateMatch();svc.loadOrCreate(d,DATE,8);svc.start(d,dm,did,Mode.DOMINATION,"terminal",true,DATE);
            var dom=new ArenaMatch(ArenaMatch.Rules.standard(ArenaMatch.Variant.DOMINATION),List.of(new ArenaMatch.Fighter(d,ArenaMatch.Side.BLUE,false),new ArenaMatch.Fighter(db,ArenaMatch.Side.RED,true)));dom.start();
            var de=new MilitaryCombatEvents(dm,did,Mode.DOMINATION,false,BotDifficulty.NORMAL,cat,svc,List.of(f(d,false,0),f(db,true,1)));var bridgeDom=new ArenaCombatBridge(dom,de);
            for(int i=0;i<200;i++)bridgeDom.tick(List.of(Set.of(d,db),Set.of(),Set.of()),DATE);check(de.counts(d).get(MilitaryStatistics.Metric.CAPTURES)==0);
            for(int i=0;i<200;i++)bridgeDom.tick(List.of(Set.of(d),Set.of(),Set.of()),DATE);check(de.counts(d).get(MilitaryStatistics.Metric.CAPTURES)==1);check(store.read(d).orElseThrow().challenges().medals().get(Medal.CAPTURE)==1);
            bridgeDom.hit(d,db,100,true,Cause.GUN,LOADOUT,false,DATE);check(de.counts(d).get(MilitaryStatistics.Metric.DEFENSES)==1);rejects(IllegalArgumentException.class,()->bridgeDom.shot(db,GUN,DATE));
            dom.abort();bridgeDom.finishRewards(DATE);check(svc.finish(bridgeDom.report(dm,did,d,"terminal",Instant.now(),true)));
            // BR accepts normalized events but not arena bonuses; no direct model hook in this version.
            UUID q=UUID.randomUUID(),r=UUID.randomUUID(),rid=UUID.randomUUID();long thirdMatch=store.allocateMatch();svc.loadOrCreate(q,DATE,7);svc.start(q,thirdMatch,rid,Mode.ROYALE,"island",true,DATE);var br=new MilitaryCombatEvents(thirdMatch,rid,Mode.ROYALE,false,BotDifficulty.NORMAL,cat,svc,List.of(f(q,false,0),f(r,true,1)));br.accept(1,1,DATE,new ObjectiveDone(q,Objective.CONTRACT));br.accept(2,2,DATE,new ObjectiveDone(q,Objective.REVIVE));rejects(IllegalArgumentException.class,()->br.accept(3,3,DATE,new BonusUsed(q,Bonus.RECON)));br.accept(3,3,DATE,new Completed(q,MilitaryStatistics.Outcome.WIN,OptionalInt.of(1)));check(br.closed(q));check(store.read(q).orElseThrow().challenges().medals().get(Medal.WIN)==1);
        }finally{try(var files=Files.walk(dir)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS: "+checks+" checks (combat routing, XP, weapon challenges, replay, streaks and arena bridge)");
    }
}
