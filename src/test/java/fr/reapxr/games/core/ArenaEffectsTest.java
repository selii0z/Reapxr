package fr.reapxr.games.core;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static fr.reapxr.games.core.MilitaryEquipment.*;
import static fr.reapxr.games.core.MilitaryCombatEvents.*;
import static fr.reapxr.games.core.KillstreakTracker.Bonus;
public final class ArenaEffectsTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    interface Attempt{void run()throws Exception;}
    static void rejects(Attempt a)throws Exception{checks++;try{a.run();}catch(IllegalArgumentException|IllegalStateException e){return;}throw new AssertionError("Expected rejection");}
    static final LocalDate DATE=LocalDate.of(2026,11,26);
    static MilitaryArmory.Loadout load(Perks p,Offensive o,Tactical t){var g=new MilitaryArmory.GunChoice("tacz:m4a1",List.of());return new MilitaryArmory.Loadout("test",g,g,p,o,t,Set.of(Bonus.RECON,Bonus.JAMMER,Bonus.JUGGERNAUT));}
    static ArenaMatch.Score score(ArenaMatch a,UUID id){return a.scores().stream().filter(s->s.fighter().id().equals(id)).findFirst().orElseThrow();}
    public static void main(String[] args)throws Exception{
        var p=new Perks(Set.of(Perk.DEXTERITY,Perk.BLAST_SHIELD,Perk.DETERMINATION));check(p.switchTimeFactor()==.75);check(p.explosiveDamageFactor()==.65);check(p.threshold(Bonus.RECON)==2);check(p.threshold(Bonus.NUKE)==30);
        var p2=new Perks(Set.of(Perk.ATHLETE,Perk.RESISTANCE,Perk.DEAD_SILENCE));check(p2.fallDamageFactor()==.5);check(p2.impairmentTimeFactor()==.5);check(p2.footstepVolumeFactor()==.25);
        var p3=new Perks(Set.of(Perk.MARATHON,Perk.REGENERATION,Perk.SCAVENGER));check(p3.infiniteSprint());check(p3.regenDelayTicks()==60);check(p3.scavenges());
        var p4=new Perks(Set.of(Perk.AGILITY,Perk.GHOST,Perk.ENGINEER));check(p4.movementFactor()==1.15);check(p4.ordinaryReconHidden());check(p4.equipmentDetection());
        var p5=new Perks(Set.of(Perk.FAST_RELOAD,Perk.COLD_BLOODED,Perk.OVERKILL));check(p5.reloadTimeFactor()==.75);check(p5.thermalHidden());check(p5.doublePrimary());
        var dir=Files.createTempDirectory("fo-effects");try(var store=new MilitaryProfileStore(dir)){
            var cat=ArmoryCatalog.base();var svc=new MilitaryProgressService(store,cat,l->100000,WeaponProgress::proposedCurve);UUID a=UUID.randomUUID(),b=UUID.randomUUID(),c=UUID.randomUUID(),mid=UUID.randomUUID();long m=store.allocateMatch();svc.loadOrCreate(a,DATE,42);svc.start(a,m,mid,MilitaryChallenges.Mode.DEATHMATCH,"rust",true,DATE);
            var match=new ArenaMatch(new ArenaMatch.Rules(ArenaMatch.Variant.TEAM,100,18000,100,false,100),List.of(new ArenaMatch.Fighter(a,ArenaMatch.Side.BLUE,false),new ArenaMatch.Fighter(b,ArenaMatch.Side.RED,true),new ArenaMatch.Fighter(c,ArenaMatch.Side.BLUE,true)));match.start();
            var events=new MilitaryCombatEvents(m,mid,MilitaryChallenges.Mode.DEATHMATCH,false,BotDifficulty.NORMAL,cat,svc,List.of(new Fighter(a,false,0,Set.of(Bonus.RECON,Bonus.JAMMER,Bonus.JUGGERNAUT),false),new Fighter(b,true,1,Set.of(),false),new Fighter(c,true,0,Set.of(),false)));
            var bridge=new ArenaCombatBridge(match,events);var fx=new ArenaEffects(match,bridge,events);var al=load(p3,Offensive.FRAG,Tactical.FLASH);var bl=load(p,Offensive.FRAG,Tactical.STIM);var cl=load(p4,Offensive.SEMTEX,Tactical.TROPHY);
            fx.equip(a,al);fx.equip(b,bl);fx.equip(c,cl);rejects(()->fx.equip(a,al));check(fx.offensiveReady(a));var frag=fx.offensive(a);check(!fx.offensiveReady(a));rejects(()->fx.offensive(a));rejects(()->fx.resolve(frag.token(),Set.of(UUID.randomUUID()),DATE));fx.resolve(frag.token(),Set.of(b,c),DATE);check(score(match,b).health()==48);check(score(match,c).health()==100);rejects(()->fx.resolve(frag.token(),Set.of(b),DATE));
            check(fx.tactical(b).isEmpty());check(score(match,b).health()==88);rejects(()->fx.tactical(b));var flash=fx.tactical(a).orElseThrow();fx.resolve(flash.token(),Set.of(b,c),DATE);check(fx.active(b,ArenaEffects.Effect.FLASH));check(!fx.active(c,ArenaEffects.Effect.FLASH));check(fx.feedback(b).flashTicks()==60);check(fx.feedback(c).equals(CombatFeedback.Status.NONE));var trophy=fx.tactical(c).orElseThrow();var placed=new ArenaDefinition.Block(10,64,10);
            check(!fx.active(c,ArenaEffects.Effect.TROPHY));rejects(()->fx.resolve(trophy.token(),Set.of(),DATE));
            check(!fx.resolve(trophy.token(),Set.of(),DATE,placed).intercepted());check(fx.active(c,ArenaEffects.Effect.TROPHY));
            rejects(()->fx.resolve(trophy.token(),Set.of(),DATE,placed));
            var friendly=fx.offensive(c);check(!fx.resolve(friendly.token(),Set.of(),DATE,placed).intercepted());
            var edge=new ArenaDefinition.Block(15,64,10);var distant=new ArenaDefinition.Block(16,64,10);
            var incoming=fx.offensive(b);check(fx.resolve(incoming.token(),Set.of(c),DATE,edge).intercepted());check(score(match,c).health()==100);
            rejects(()->fx.resolve(incoming.token(),Set.of(c),DATE,placed));
            check(fx.radar(a).enemies().isEmpty());rejects(()->fx.bonus(a,Bonus.RECON,DATE));
            var gun=new Gun("tacz:m4a1",false,true,false);
            for(int i=1;i<=30;i++){
                var hit=bridge.hit(a,b,100,false,Cause.GUN,gun,false,DATE);if(i==30)check(hit.notices().stream().anyMatch(n->n.actor().equals(a)&&n.key().equals("nuclear")));else check(match.status()==ArenaMatch.Status.RUNNING);check(score(match,b).health()==0);check(fx.feedback(b).equals(CombatFeedback.Status.NONE));
                if(i==3){fx.bonus(a,Bonus.RECON,DATE);check(events.available(a,Bonus.RECON)==0);check(fx.radar(a).enemies().isEmpty());}
                if(i==4){fx.bonus(a,Bonus.JAMMER,DATE);check(!fx.radar(a).jammed());}
                if(i==12){fx.bonus(a,Bonus.JUGGERNAUT,DATE);check(fx.active(a,ArenaEffects.Effect.JUGGERNAUT));}
                if(i==30)break;
                for(int j=0;j<60;j++)bridge.tick(List.of(),DATE);check(match.respawn(b,true));
                if(i==3)check(fx.radar(a).enemies().isEmpty()); // no stale perks between respawn and equip
                fx.equip(b,bl);match.attack(b);fx.cleanup();
                if(i<=4){var thrown=fx.offensive(b);
                    if(i==1){check(!fx.resolve(thrown.token(),Set.of(),DATE,distant).intercepted());check(fx.active(c,ArenaEffects.Effect.TROPHY));}
                    else {check(fx.resolve(thrown.token(),Set.of(c),DATE,placed).intercepted()==(i<4));
                        if(i<4){check(score(match,c).health()==100);check(fx.active(c,ArenaEffects.Effect.TROPHY)==(i==2));}
                        else check(score(match,c).health()==20);}
                }
                if(i==3){check(fx.radar(c).enemies().contains(b));check(!fx.active(b,ArenaEffects.Effect.FLASH));check(fx.feedback(b).equals(CombatFeedback.Status.NONE));}
                if(i==4)check(fx.radar(b).jammed());
                if(i==12){check(bridge.hit(b,a,20,false,Cause.GUN,gun,false,DATE).hit().dealt()==10);}
                if(i==23)check(!fx.active(a,ArenaEffects.Effect.JUGGERNAUT));
            }
            check(events.available(a,Bonus.NUKE)==0);rejects(()->fx.bonus(a,Bonus.NUKE,DATE));check(match.status()==ArenaMatch.Status.FINISHED);check(match.result().orElseThrow().reason()==ArenaMatch.EndReason.NUKE);check(match.result().orElseThrow().winners().equals(Set.of(a,c)));check(events.counts(a).get(MilitaryStatistics.Metric.NUKES)==1);bridge.finishRewards(DATE);var report=bridge.report(m,mid,a,"rust",Instant.now(),true);check(report.outcome()==MilitaryStatistics.Outcome.WIN);check(report.counts().kills()==30);check(svc.finish(report));fx.cleanup();rejects(()->fx.offensive(a));
            UUID x=UUID.randomUUID(),y=UUID.randomUUID(),mid2=UUID.randomUUID();long m2=store.allocateMatch();svc.loadOrCreate(x,DATE,42);svc.start(x,m2,mid2,MilitaryChallenges.Mode.DEATHMATCH,"shipment",true,DATE);
            var second=new ArenaMatch(new ArenaMatch.Rules(ArenaMatch.Variant.INDIVIDUAL,50,18000,100,false,100),List.of(new ArenaMatch.Fighter(x,null,false),new ArenaMatch.Fighter(y,null,true)));second.start();
            var ev2=new MilitaryCombatEvents(m2,mid2,MilitaryChallenges.Mode.DEATHMATCH,true,BotDifficulty.NORMAL,cat,svc,List.of(new Fighter(x,false,0,Set.of(Bonus.RECON,Bonus.CARE_PACKAGE),false),new Fighter(y,true,1,Set.of(),false)));var br2=new ArenaCombatBridge(second,ev2);var f2=new ArenaEffects(second,br2,ev2);
            var xl=load(p3,Offensive.MOLOTOV,Tactical.HEARTBEAT);var yl=load(p4,Offensive.FRAG,Tactical.STUN);f2.equip(x,xl);f2.equip(y,yl);check(f2.heartbeatReady(x));check(f2.heartbeat(x,Set.of(y)).isEmpty());check(!f2.heartbeatReady(x));rejects(()->f2.heartbeat(x,Set.of(y)));
            for(int i=1;i<=5;i++){br2.hit(x,y,100,false,Cause.GUN,gun,false,DATE);for(int j=0;j<60;j++)br2.tick(List.of(),DATE);check(second.respawn(y,true));f2.equip(y,yl);second.attack(y);}
            check(f2.heartbeatReady(x));check(f2.heartbeat(x,Set.of(y)).isEmpty());f2.bonus(x,Bonus.RECON,DATE);check(f2.radar(x).enemies().isEmpty());var crate=f2.bonus(x,Bonus.CARE_PACKAGE,DATE).command().orElseThrow();rejects(()->f2.claimCarePackage(y,crate.token(),new Random(2),DATE));var reward=f2.claimCarePackage(x,crate.token(),new Random(2),DATE);check(reward.reward()!=Bonus.NUKE&&reward.reward()!=Bonus.CARE_PACKAGE);check(ev2.available(x,reward.reward())==1);rejects(()->f2.claimCarePackage(x,crate.token(),new Random(2),DATE));
            var late=f2.offensive(x);for(int j=0;j<600;j++)br2.tick(List.of(),DATE);f2.cleanup();rejects(()->f2.resolve(late.token(),Set.of(y),DATE));check(f2.radar(x).enemies().isEmpty());second.abort();br2.finishRewards(DATE);check(svc.finish(br2.report(m2,mid2,x,"shipment",Instant.now(),true)));

        }finally{try(var files=Files.walk(dir)){for(var f:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}}
        System.out.println("PASS: "+checks+" checks (perks, equipment consumption, friendly protection, radar, juggernaut, nuclear victory)");
    }
}
