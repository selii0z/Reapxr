package fr.reapxr.games.core;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static fr.reapxr.games.core.MilitaryCombatEvents.*;
import static fr.reapxr.games.core.MilitaryChallenges.Mode;
import static fr.reapxr.games.core.MilitaryStatistics.Metric;
import static fr.reapxr.games.core.GasZone.*;
public final class RoyaleCombatBridgeTest {
    private static int checks;
    private static void ok(boolean b){checks++;if(!b)throw new AssertionError("BR bridge check "+checks);}
    private static final LocalDate DATE=LocalDate.of(2026,11,26);
    private static final Position ORIGIN=new Position(0,0);
    private static final Gun GUN=new Gun("tacz:m4a1",true,true,false);
    private record Setup(RoyaleMatch match,RoyaleCombatBridge bridge,MilitaryCombatEvents events,List<UUID> ids,long seq,UUID mid){}
    private static Setup setup(MilitaryProfileStore store,MilitaryProgressService svc,ArmoryCatalog cat,int squad)throws Exception{
        var ids=java.util.stream.IntStream.range(0,16).mapToObj(i->UUID.randomUUID()).toList();var roster=new ArrayList<RoyaleMatch.Fighter>();var fighters=new ArrayList<Fighter>();var spawns=new HashMap<UUID,Position>();
        long seq=store.allocateMatch();UUID mid=UUID.randomUUID();for(int i=0;i<16;i++){UUID id=ids.get(i);boolean bot=i>=2;roster.add(new RoyaleMatch.Fighter(id,i/squad,bot));fighters.add(new Fighter(id,bot,i/squad,Set.of(),false));spawns.put(id,ORIGIN);if(!bot){svc.loadOrCreate(id,DATE,42);svc.start(id,seq,mid,Mode.ROYALE,"island",true,DATE);}}
        var match=new RoyaleMatch(squad,roster,spawns,new GasZone(new Circle(ORIGIN,100),List.of(new Phase(new Circle(ORIGIN,50),100000,100,100))));
        var events=new MilitaryCombatEvents(seq,mid,Mode.ROYALE,false,BotDifficulty.NORMAL,cat,svc,fighters);var bridge=new RoyaleCombatBridge(match,events);match.start();return new Setup(match,bridge,events,ids,seq,mid);
    }
    private static void ticks(RoyaleCombatBridge b,int n)throws Exception{for(int i=0;i<n;i++)b.tick(DATE);}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("fo-br-bridge");try(var store=new MilitaryProfileStore(dir)){
            var cat=ArmoryCatalog.base();var svc=new MilitaryProgressService(store,cat,l->100000,WeaponProgress::proposedCurve);
            var x=setup(store,svc,cat,2);var m=x.match;var b=x.bridge;var e=x.events;var a=x.ids.get(0);var ally=x.ids.get(1);var bot=x.ids.get(2);var botAlly=x.ids.get(3);
            b.shot(a,GUN.id(),DATE);ok(b.hit(a,ally,200,Cause.GUN,GUN,true,DATE).dealt()==0);ok(e.counts(a).get(Metric.DAMAGE)==0);
            ok(b.hit(a,bot,200,Cause.GUN,GUN,true,DATE).dealt()==200);ok(m.view(bot).life()==RoyaleMatch.Life.DOWNED);ok(e.counts(a).kills()==0);ok(e.counts(a).get(Metric.HEADSHOTS)==0);
            ticks(b,599);ok(e.counts(a).kills()==0);b.tick(DATE);ok(e.counts(a).kills()==1);ok(e.counts(a).get(Metric.HEADSHOTS)==1);ok(e.counts(bot).get(Metric.DEATHS)==1);ok(e.feed().getLast().gun().equals(GUN.id()));
            b.hit(botAlly,a,200,Cause.GUN,GUN,false,DATE);ok(m.view(a).life()==RoyaleMatch.Life.DOWNED);ok(m.beginRevive(ally,a));ticks(b,100);ok(m.view(a).life()==RoyaleMatch.Life.ALIVE);ok(e.counts(ally).get(Metric.REVIVES)==1);
            ok(m.startContract(a,RoyaleEconomy.ContractType.RECON,2,500));UUID cid=m.contract(0).orElseThrow().id();ok(b.contractProgress(a,cid,1,DATE).accepted());ok(e.counts(a).get(Metric.CONTRACTS)==0);ok(b.contractProgress(ally,cid,1,DATE).accepted());ok(!b.contractProgress(a,cid,1,DATE).accepted());ok(e.counts(a).get(Metric.CONTRACTS)==1);ok(e.counts(ally).get(Metric.CONTRACTS)==1);
            b.hit(a,botAlly,200,Cause.EQUIPMENT,null,false,DATE);ok(e.counts(a).kills()==2);ok(e.counts(a).get(Metric.DAMAGE)==400);
            // Gas causes an uncredited death, then a buyback permits another life.
            m.move(a,new Position(200,0));ticks(b,40);ok(m.view(a).life()==RoyaleMatch.Life.ELIMINATED);ok(e.counts(a).get(Metric.DEATHS)==1);m.credit(ally,4000);ok(m.buyback(ally,a,ORIGIN,true));ok(m.view(a).life()==RoyaleMatch.Life.ALIVE);
            // Every remaining squad is eliminated; team wipe credits both victims correctly.
            for(int i=4;i<16;i++)b.hit(a,x.ids.get(i),200,Cause.GUN,GUN,false,DATE);
            ok(m.status()==RoyaleMatch.Status.FINISHED);ok(e.counts(a).kills()==14);ok(e.bestStreak(a)==12);ok(b.finishRewards(DATE).size()==2);ok(b.finishRewards(DATE).isEmpty());
            var report=b.report(x.seq,x.mid,a,"island",Instant.EPOCH,true);ok(report.outcome()==MilitaryStatistics.Outcome.WIN);ok(report.placement().orElseThrow()==1);ok(report.counts().kills()==14);ok(report.counts().get(Metric.DEATHS)==1);ok(report.counts().get(Metric.CONTRACTS)==1);ok(report.counts().get(Metric.SHOTS)==1);ok(svc.finish(report));ok(!svc.finish(report));ok(svc.finish(b.report(x.seq,x.mid,ally,"island",Instant.EPOCH,true)));ok(store.read(a).orElseThrow().statistics().global().wins()==1);
            // A departed attacker earns no new delayed kill; remaining ally can continue.
            var y=setup(store,svc,cat,2);var p=y.ids.get(0);var q=y.ids.get(1);var r=y.ids.get(2);y.bridge.hit(p,r,200,Cause.GUN,GUN,true,DATE);y.bridge.leave(p,DATE);ticks(y.bridge,600);ok(y.events.counts(p).kills()==0);ok(y.events.counts(r).get(Metric.DEATHS)==1);y.bridge.leave(q,DATE);y.bridge.finishRewards(DATE);var left=y.bridge.report(y.seq,y.mid,p,"island",Instant.EPOCH,true);ok(left.outcome()==MilitaryStatistics.Outcome.LEFT);ok(left.placement().isEmpty());ok(svc.finish(left));ok(store.read(p).orElseThrow().statistics().global().losses()==0);
            // All humans eliminated: stop bot-only simulation, but preserve their actual loss/placement.
            var z=setup(store,svc,cat,2);var victim=z.ids.get(0);var victimAlly=z.ids.get(1);var enemy=z.ids.get(2);z.bridge.hit(enemy,victim,200,Cause.GUN,GUN,false,DATE);z.bridge.hit(enemy,victimAlly,200,Cause.GUN,GUN,false,DATE);ok(z.match.result().orElseThrow().abandoned());z.bridge.finishRewards(DATE);var lost=z.bridge.report(z.seq,z.mid,victim,"island",Instant.EPOCH,true);ok(lost.outcome()==MilitaryStatistics.Outcome.LOSS);ok(lost.placement().orElseThrow()==8);ok(svc.finish(lost));ok(store.read(victim).orElseThrow().statistics().global().losses()==1);

        }finally{try(var files=Files.walk(dir)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS: "+checks+" checks (BR combat bridge, delayed elimination, gas, revival, contracts, buyback, finish and departure)");
    }
}
