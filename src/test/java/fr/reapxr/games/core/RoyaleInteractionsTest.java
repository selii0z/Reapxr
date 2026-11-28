package fr.reapxr.games.core;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static fr.reapxr.games.core.ArenaDefinition.*;
import static fr.reapxr.games.core.RoyaleEconomy.*;
import static fr.reapxr.games.core.GasZone.*;

public final class RoyaleInteractionsTest {
    static int checks;
    static void ok(boolean b){checks++;if(!b)throw new AssertionError("interaction "+checks);}
    static final LocalDate DATE=LocalDate.of(2026,11,27);
    static final Block S=new Block(10,10,10),T=new Block(20,10,20);
    static class Port implements RoyaleInteractions.Port {
        final Set<Block> reach=new HashSet<>(); final List<RoyaleInteractions.Reward> rewards=new ArrayList<>();boolean capacity=true,place=true,fail;int returned,places;
        public boolean royaleReach(UUID s,UUID p,Block b){return reach.contains(b);}
        public boolean royaleCanDeliver(UUID s,UUID p,RoyaleInteractions.Reward r){return capacity;}
        public void royaleDeliver(UUID s,UUID p,RoyaleInteractions.Reward r)throws IOException{if(fail)throw new IOException("delivery");rewards.add(r);}
        public Optional<Block> royalePlaceDrop(UUID s,RoyaleMatch.Drop d){return place?Optional.of(new Block(30+places++,10,30)):Optional.empty();}
        public Optional<Block> royaleBuybackSpawn(UUID s,UUID a,UUID t,Block b){return Optional.of(new Block(1,10,1));}
        public void royaleReturnFighter(UUID s,UUID t,Block b,MatchLoadouts.Kit k){ok(k.royaleStarter());returned++;}
    }
    record Setup(RoyaleMatch m,RoyaleCombatBridge b,RoyaleInteractions i,Port p,List<UUID> ids,ArenaDefinition map,MilitaryCombatEvents events){}
    static Setup setup(MilitaryProfileStore store,ArmoryCatalog cat,MilitaryProgressService service,int seed)throws Exception{
        var ids=java.util.stream.IntStream.range(0,16).mapToObj(i->new UUID(seed,i+1)).toList();var roster=new ArrayList<RoyaleMatch.Fighter>();var fighters=new ArrayList<MilitaryCombatEvents.Fighter>();var spawns=new HashMap<UUID,Position>();UUID mid=UUID.randomUUID();long seq=store.allocateMatch();var blocks=new ArrayList<Block>();var chests=new HashSet<Block>();
        for(int i=0;i<16;i++){UUID id=ids.get(i);boolean bot=i>=2;roster.add(new RoyaleMatch.Fighter(id,i/2,bot));fighters.add(new MilitaryCombatEvents.Fighter(id,bot,i/2,Set.of(),false));spawns.put(id,new Position(0,0));blocks.add(new Block(i,10,0));if(!bot){service.loadOrCreate(id,DATE,seed);service.start(id,seq,mid,MilitaryChallenges.Mode.ROYALE,"test",true,DATE);}}
        for(int i=0;i<40;i++)chests.add(new Block(-50+i,10,20));
        var map=new ArenaDefinition("test",Set.of(MapRotation.Variant.BR),16,16,new Bounds(new Block(-100,0,-100),new Block(100,50,100)),blocks,Map.of(),chests,Set.of(S,T),Set.of());
        var m=new RoyaleMatch(2,roster,spawns,new GasZone(new Circle(new Position(0,0),100),List.of(new Phase(new Circle(new Position(0,0),80),100000,100,2))));
        var events=new MilitaryCombatEvents(seq,mid,MilitaryChallenges.Mode.ROYALE,false,BotDifficulty.NORMAL,cat,service,fighters);var b=new RoyaleCombatBridge(m,events);var port=new Port();var i=new RoyaleInteractions(mid,map,m,b,cat,port,new Random(seed),n->{});m.start();return new Setup(m,b,i,port,ids,map,events);
    }
    static void ticks(Setup x,int n)throws Exception{for(int j=0;j<n;j++){x.b.tick(DATE);x.i.tick(DATE);}}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("br-interactions");try(var store=new MilitaryProfileStore(dir)){
            var cat=ArmoryCatalog.base();var service=new MilitaryProgressService(store,cat,n->10000,n->500);
            var x=setup(store,cat,service,42);var a=x.ids.get(0);var ally=x.ids.get(1);var enemy=x.ids.get(2);var m=x.m;var i=x.i;var p=x.p;
            ok(i.chestLocations().size()==30);var chest=i.chestLocations().iterator().next();ok(!i.openChest(a,chest,DATE));p.reach.add(chest);p.capacity=false;ok(!i.openChest(a,chest,DATE));ok(m.view(a).cash()==0);p.capacity=true;ok(!i.openChest(new UUID(0,0),chest,DATE));ok(i.openChest(a,chest,DATE));var loot=(RoyaleInteractions.LootReward)p.rewards.getLast();ok(m.view(a).cash()==loot.chest().cash());ok(m.view(a).reserve()==loot.chest().plates());ok(!i.openChest(ally,chest,DATE));ok(!i.openChest(a,S,DATE));ok(!i.purchase(a,S,Purchase.AMMO));p.reach.add(S);m.credit(a,30000);int cash=m.view(a).cash();p.capacity=false;ok(!i.purchase(a,S,Purchase.AMMO));ok(m.view(a).cash()==cash);p.capacity=true;ok(i.purchase(a,S,Purchase.AMMO));ok(m.view(a).cash()==cash-500);ok(i.purchase(a,S,Purchase.SELF_REVIVE));ok(m.view(a).selfRevive());ok(!i.purchase(a,S,Purchase.SELF_REVIVE));ok(!i.offer(a,S,"bad",false));ok(i.offer(a,S,"tacz:m4a1",false));ok(p.rewards.getLast() instanceof RoyaleInteractions.OfferReward);ok(i.offer(a,S,cat.accessories().keySet().iterator().next(),true));
            // Purchased team drop is deferred, then placed once and claimed once per ally.
            p.place=false;ok(i.purchase(a,S,Purchase.LOADOUT));i.publishDrops();ok(i.visibleDrops(a).isEmpty());p.place=true;i.publishDrops();i.publishDrops();ok(p.places==1);var drop=i.visibleDrops(a).getFirst();ok(i.visibleDrops(enemy).isEmpty());p.reach.add(drop.location());var kit=MatchLoadouts.starter(cat);ok(!i.claimDrop(enemy,drop.id(),kit));ok(!i.claimDrop(a,drop.id(),null));p.capacity=false;ok(!i.claimDrop(a,drop.id(),kit));p.capacity=true;ok(i.claimDrop(a,drop.id(),kit));ok(!i.claimDrop(a,drop.id(),kit));ok(i.claimDrop(ally,drop.id(),kit));
            // Supply contract counts only actual fresh chests and splits cash.
            ok(i.startContract(a,S,ContractType.SUPPLY));ok(i.contractView(a).isPresent());ok(i.contractView(ally).isPresent());ok(i.contractView(enemy).isEmpty());ok(!i.startContract(ally,S,ContractType.RECON));var fresh=i.chestLocations().stream().filter(c->!c.equals(chest)).limit(3).toList();for(var c:fresh){p.reach.add(c);ok(i.openChest(a,c,DATE));ok(!i.openChest(a,c,DATE));}ok(m.contract(0).isEmpty());ok(i.contractView(a).isEmpty());ok(m.view(a).completedContracts()==1&&m.view(ally).completedContracts()==1);ok(x.events.counts(a).get(MilitaryStatistics.Metric.CONTRACTS)==1);ok(!i.startContract(a,S,ContractType.SUPPLY));
            // Recon progress resets when everyone leaves the objective.
            p.reach.add(T);ok(i.startContract(a,T,ContractType.RECON));ticks(x,199);ok(m.contract(0).isPresent());p.reach.remove(T);ticks(x,1);p.reach.add(T);ticks(x,199);ok(m.contract(0).isPresent());ticks(x,1);ok(m.contract(0).isEmpty());ok(m.view(a).completedContracts()==2);
            var y=setup(store,cat,service,43);var ya=y.ids.get(0);var ye=y.ids.get(2);y.p.reach.add(S);ok(y.i.startContract(ya,S,ContractType.SUPPLY_RUN));ticks(y,1);ok(y.m.contract(0).isPresent());y.p.reach.add(T);ticks(y,1);ok(y.m.contract(0).isEmpty());ok(y.i.startContract(ya,T,ContractType.BOUNTY));y.b.hit(ya,ye,200,MilitaryCombatEvents.Cause.EQUIPMENT,null,false,DATE);ticks(y,1);ok(y.m.contract(0).isPresent());y.b.hit(ya,ye,100,MilitaryCombatEvents.Cause.EQUIPMENT,null,false,DATE);ticks(y,1);ok(y.m.contract(0).isEmpty());ok(y.m.view(ya).completedContracts()==2);
            var z=setup(store,cat,service,44);var za=z.ids.get(0);var zally=z.ids.get(1);z.p.reach.add(S);ok(z.i.startContract(za,S,ContractType.MOST_WANTED));ticks(z,1799);ok(z.m.contract(0).isPresent());ticks(z,1);ok(z.m.contract(0).isEmpty());ok(z.m.view(za).completedContracts()==1);z.p.reach.add(T);ok(z.i.startContract(za,T,ContractType.EXCEPTIONAL_CHEST));for(Block c:z.i.chestLocations()){z.p.reach.add(c);z.i.openChest(za,c,DATE);}ok(z.m.contract(0).isEmpty());ok(z.m.view(za).completedContracts()==2);
            z.b.hit(z.ids.get(2),zally,200,MilitaryCombatEvents.Cause.EQUIPMENT,null,false,DATE);z.b.hit(z.ids.get(2),zally,100,MilitaryCombatEvents.Cause.EQUIPMENT,null,false,DATE);z.m.credit(za,4000);ok(!z.i.buyback(za,S,z.ids.get(2)));ok(z.i.buyback(za,S,zally));ok(z.p.returned==1);ok(z.m.view(zally).life()==RoyaleMatch.Life.ALIVE);ok(!z.i.buyback(za,S,zally));
            // Public drops: single claim, legendary loot comes from catalogue.
            ticks(z,6000-(int)z.m.elapsed());var pub=z.i.visibleDrops(za).stream().filter(d->d.type()==DropType.PUBLIC_SUPPLY).findFirst().orElseThrow();z.p.reach.add(pub.location());ok(z.i.claimDrop(za,pub.id(),null));ok(!z.i.claimDrop(zally,pub.id(),null));ticks(z,3000);var leg=z.i.visibleDrops(za).stream().filter(d->d.type()==DropType.LEGENDARY).findFirst().orElseThrow();z.p.reach.add(leg.location());ok(z.i.claimDrop(za,leg.id(),null));ok(((RoyaleInteractions.LootReward)z.p.rewards.getLast()).chest().weapon().rarity()==Rarity.LEGENDARY);
        }finally{try(var files=Files.walk(dir)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS: "+checks+" checks (BR interactions, station authority, drops and six contracts)");
    }
}
