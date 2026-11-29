package fr.reapxr.games.core;
import java.util.*;
import static fr.reapxr.games.core.GasZone.*;
import static fr.reapxr.games.core.RoyaleEconomy.*;
import static fr.reapxr.games.core.RoyaleMatch.*;
public final class RoyaleTest {
    private static int checks;
    private static void ok(boolean x){checks++;if(!x)throw new AssertionError("Royale check "+checks);}
    private static void reject(Runnable r){boolean b=false;try{r.run();}catch(IllegalArgumentException|IllegalStateException e){b=true;}ok(b);}
    private static final Position ORIGIN=new Position(0,0);
    private static final List<UUID> IDS=java.util.stream.IntStream.range(0,16).mapToObj(i->new UUID(0,i+1)).toList();
    private static UUID id(int i){return IDS.get(i);}
    private static GasZone stable(){return new GasZone(new Circle(ORIGIN,100),List.of(new Phase(new Circle(ORIGIN,50),100000,100,2)));}
    private static RoyaleMatch match(int squad){var f=new ArrayList<Fighter>();var p=new HashMap<UUID,Position>();for(int i=0;i<16;i++){f.add(new Fighter(id(i),i/squad,i>=4));p.put(id(i),ORIGIN);}return new RoyaleMatch(squad,f,p,stable());}
    private static void ticks(RoyaleMatch m,int n){for(int i=0;i<n;i++)m.tick();}
    public static void main(String[] args){
        var z=new GasZone(new Circle(ORIGIN,100),List.of(new Phase(new Circle(new Position(10,0),50),10,20,2),new Phase(new Circle(new Position(50,0),20),0,20,5)));
        ok(z.view().current().radius()==100&&z.view().next().radius()==50);ok(!z.view().closing());for(int i=0;i<10;i++)z.tick();ok(z.view().closing()&&z.view().current().radius()==100);for(int i=0;i<10;i++)z.tick();ok(z.view().current().radius()==75&&z.view().current().center().x()==5);for(int i=0;i<10;i++)z.tick();ok(z.view().damagePerSecond()==5&&z.view().phase()==2);for(int i=0;i<20;i++)z.tick();ok(z.view().current().center().x()==50&&z.view().ticksRemaining()==0);ok(z.outside(ORIGIN));ok(!z.outside(new Position(50,0)));
        reject(()->new Circle(ORIGIN,0));reject(()->new Position(Double.NaN,0));reject(()->new GasZone(new Circle(ORIGIN,10),List.of(new Phase(new Circle(new Position(20,0),2),0,1,1))));
        for(int size:new int[]{16,32,60,64,100}){var standard=GasZone.standard(500,size,new Random(size));ok(standard.view().current().radius()==215);ok(standard.view().next().radius()<215);}
        for(int squad=1;squad<=4;squad++){
            var roster=new ArrayList<Fighter>();var positions=new HashMap<UUID,Position>();
            for(int i=0;i<60;i++){var id=new UUID(1,i+1);roster.add(new Fighter(id,i/squad,i>0));positions.put(id,ORIGIN);}
            var sixty=new RoyaleMatch(squad,roster,positions,stable());sixty.start();
            ok(sixty.scores().size()==60);ok(sixty.scores().stream().map(v->v.fighter().team()).distinct().count()==60/squad);
        }
        reject(()->GasZone.standard(500,59,new Random(1)));
        var gun=new Gun("base:test",List.of("a","b","c","d","e"));var rng=new Random(8);for(Rarity r:Rarity.values()){int n=RoyaleEconomy.weapon(gun,r,rng).attachments().size();ok(switch(r){case COMMON->n==0;case UNCOMMON->n==1;case RARE->n==2;case EPIC->n==3||n==4;case LEGENDARY->n==5;});}
        var loot=new RoyaleEconomy(List.of("a","b","c","d"),3,List.of(gun),rng);ok(loot.locations().size()==3);String loc=loot.locations().iterator().next();ok(loot.open(loc).isPresent());ok(loot.open(loc).isEmpty());ok(loot.open("invalid").isEmpty());
        var m=match(2);reject(()->m.hit(id(0),id(2),10));m.start();ok(m.view(id(0)).health()==100&&m.view(id(0)).armor()==100&&m.view(id(0)).cash()==0);ok(m.hit(id(0),id(1),200)==0);ok(m.hit(id(2),id(0),120)==120);ok(m.view(id(0)).health()==80&&m.view(id(0)).armor()==0);ticks(m,99);ok(m.view(id(0)).health()==80);m.tick();ok(m.view(id(0)).health()==85);ticks(m,12);ok(m.view(id(0)).health()==100);
        m.grantPlates(id(0),10);ok(m.view(id(0)).reserve()==5);ok(m.startPlate(id(0)));ok(!m.startPlate(id(0)));ticks(m,39);ok(m.view(id(0)).armor()==0);m.tick();ok(m.view(id(0)).armor()==50&&m.view(id(0)).reserve()==4);ok(m.startPlate(id(0)));m.hit(id(2),id(0),10);ticks(m,40);ok(m.view(id(0)).armor()==40&&m.view(id(0)).reserve()==4);
        m.hit(id(2),id(0),200);ok(m.view(id(0)).life()==Life.DOWNED);ok(m.view(id(2)).kills()==0);ok(!m.beginRevive(id(2),id(0)));ok(m.beginRevive(id(1),id(0)));ticks(m,99);ok(m.view(id(0)).life()==Life.DOWNED);m.tick();ok(m.view(id(0)).life()==Life.ALIVE&&m.view(id(0)).health()==50&&m.view(id(1)).revives()==1);
        m.hit(id(2),id(0),200);ok(m.beginRevive(id(1),id(0)));m.move(id(1),new Position(10,0));m.tick();ticks(m,100);ok(m.view(id(0)).life()==Life.DOWNED);m.hit(id(2),id(0),100);ok(m.view(id(0)).life()==Life.ELIMINATED&&m.view(id(2)).playerKills()==1);ok(m.spectatorTargets(id(0)).equals(Set.of(id(1))));ok(!m.buyback(id(1),id(0),ORIGIN,true));m.credit(id(1),4000);ok(!m.buyback(id(1),id(0),ORIGIN,false));ok(m.buyback(id(1),id(0),ORIGIN,true));ok(m.view(id(1)).cash()==0&&m.view(id(0)).life()==Life.ALIVE);ok(!m.buyback(id(1),id(0),ORIGIN,true));
        m.credit(id(1),10000);ok(m.purchase(id(1),Purchase.LOADOUT,true));ok(m.drainDrops().getFirst().team().orElseThrow()==0);ok(m.drainDrops().isEmpty());ok(!m.purchase(id(1),Purchase.AMMO,true));m.credit(id(1),3000);ok(m.purchase(id(1),Purchase.SELF_REVIVE,true));ok(!m.purchase(id(1),Purchase.SELF_REVIVE,true));
        ok(m.startContract(id(0),ContractType.SUPPLY,2,500));ok(!m.startContract(id(1),ContractType.BOUNTY,1,500));var contract=m.contract(0).orElseThrow();ok(!m.contractProgress(id(0),UUID.randomUUID(),1));ok(m.contractProgress(id(0),contract.id(),1));ok(m.contract(0).orElseThrow().progress()==1);ok(m.contractProgress(id(1),contract.id(),1));ok(m.contract(0).isEmpty());ok(m.view(id(0)).cash()==1500&&m.view(id(1)).cash()==1500);ok(!m.contractProgress(id(1),contract.id(),1));ok(m.startContract(id(0),ContractType.RECON,1,1));m.tick();ok(m.contract(0).isEmpty());
        var solo=match(1);solo.start();solo.credit(id(0),3000);ok(solo.purchase(id(0),Purchase.SELF_REVIVE,true));solo.hit(id(1),id(0),200);ok(solo.view(id(0)).life()==Life.DOWNED);ok(solo.beginRevive(id(0),id(0)));ticks(solo,100);ok(solo.view(id(0)).life()==Life.ALIVE&&!solo.view(id(0)).selfRevive());solo.hit(id(1),id(0),100);ok(solo.view(id(0)).life()==Life.ELIMINATED&&solo.spectatorTargets(id(0)).isEmpty());
        var gas=match(1);gas.start();gas.credit(id(0),2000);ok(gas.purchase(id(0),Purchase.GAS_MASK,true));gas.move(id(0),new Position(200,0));ticks(gas,600);ok(gas.view(id(0)).maskSeconds()==0&&gas.view(id(0)).health()==100);ticks(gas,20);ok(gas.view(id(0)).health()==98&&gas.view(id(0)).armor()==100);
        var win=match(1);win.start();for(int i=1;i<16;i++)win.hit(id(0),id(i),200);ok(win.status()==Status.FINISHED);ok(win.result().orElseThrow().winningTeam().orElseThrow()==0);ok(win.result().orElseThrow().placements().get(0)==1&&win.result().orElseThrow().placements().get(1)==16);ok(win.view(id(0)).kills()==15&&win.view(id(0)).botKills()==12);reject(win::tick);
        var wipe=match(2);wipe.start();wipe.hit(id(2),id(0),200);wipe.hit(id(2),id(1),200);ok(wipe.view(id(0)).life()==Life.ELIMINATED&&wipe.view(id(1)).life()==Life.ELIMINATED);ok(wipe.view(id(2)).kills()==2);ok(wipe.spectatorTargets(id(0)).isEmpty());wipe.leave(id(2));wipe.leave(id(3));ok(wipe.result().orElseThrow().abandoned());
        var drops=match(1);drops.start();ticks(drops,6000);ok(drops.drainDrops().getFirst().type()==DropType.PUBLIC_SUPPLY);ticks(drops,3000);ok(drops.drainDrops().getFirst().type()==DropType.LEGENDARY);ticks(drops,3000);ok(drops.drainDrops().getFirst().type()==DropType.PUBLIC_SUPPLY);
        var fighters=java.util.stream.IntStream.range(0,16).mapToObj(i->new Fighter(id(i),i/4,i>0)).toList();
        var clusters=java.util.stream.IntStream.range(0,4).mapToObj(i->new RoyaleSpawnPlanner.Cluster("zone"+i,List.of(new Position(i*100,0),new Position(i*100+1,0),new Position(i*100,1),new Position(i*100+1,1)))).toList();
        var plan=RoyaleSpawnPlanner.assign(fighters,clusters,50,5,new Random(42)).orElseThrow();ok(plan.size()==16);ok(new HashSet<>(plan.values()).size()==16);ok(plan.get(id(0)).distance(plan.get(id(3)))<=5);ok(plan.get(id(0)).distance(plan.get(id(4)))>=50);ok(RoyaleSpawnPlanner.assign(fighters,clusters,500,5,new Random(42)).isEmpty());
        var report=MilitaryReportFactory.royale(1,UUID.randomUUID(),id(0),"verdansk",java.time.Instant.EPOCH,true,win,MilitaryReportFactory.Extra.empty());ok(report.outcome()==MilitaryStatistics.Outcome.WIN&&report.placement().orElseThrow()==1);ok(report.counts().kills()==15&&report.bestStreak()==15);ok(report.counts().get(MilitaryStatistics.Metric.BOT_KILLS)==12);
        var loss=MilitaryReportFactory.royale(1,UUID.randomUUID(),id(1),"verdansk",java.time.Instant.EPOCH,true,win,MilitaryReportFactory.Extra.empty());ok(loss.outcome()==MilitaryStatistics.Outcome.LOSS&&loss.placement().orElseThrow()==16&&loss.counts().get(MilitaryStatistics.Metric.DEATHS)==1);
        ok(m.view(id(0)).completedContracts()==1&&m.view(id(1)).completedContracts()==1);ok(m.view(id(0)).deaths()==1);
        System.out.println("PASS: "+checks+" checks (Battle Royale domain model)");
    }
}
