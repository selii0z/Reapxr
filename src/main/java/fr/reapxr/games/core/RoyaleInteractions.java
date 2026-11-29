package fr.reapxr.games.core;

import java.io.IOException;
import java.time.LocalDate;
import java.util.*;
import static fr.reapxr.games.core.ArenaDefinition.Block;
import static fr.reapxr.games.core.RoyaleEconomy.*;

/** Server-thread interactions. All location/capacity observations come from a trusted world port.
 * External delivery failure is fatal to the temporary match; never replay a debited action. */
public final class RoyaleInteractions {
    public sealed interface Reward permits LootReward,PurchaseReward,ClassReward,OfferReward {}
    public record LootReward(Chest chest) implements Reward {}
    public record PurchaseReward(Purchase purchase) implements Reward {}
    public record ClassReward(MatchLoadouts.Kit kit) implements Reward {}
    public record OfferReward(String id,boolean attachment,int price) implements Reward {}
    public record VisibleDrop(UUID id,DropType type,Block location) {}
    public record ContractView(RoyaleMatch.Contract contract,Optional<Block> target,Optional<UUID> enemy,int holdTicks,long elapsedTicks) {}
    public interface Port {
        /** Verify dimension, actual block/entity, distance and line of sight; false by default. */
        default boolean royaleReach(UUID session,UUID actor,Block location)throws IOException{return false;}
        default boolean royaleCanDeliver(UUID session,UUID actor,Reward reward)throws IOException{return false;}
        default void royaleDeliver(UUID session,UUID actor,Reward reward)throws IOException{throw new IOException("Unimplemented BR delivery");}
        /** Place temporary marker/container once by drop UUID; empty defers placement. */
        default Optional<Block> royalePlaceDrop(UUID session,RoyaleMatch.Drop drop)throws IOException{return Optional.empty();}
        default Optional<Block> royaleBuybackSpawn(UUID session,UUID actor,UUID target,Block station)throws IOException{return Optional.empty();}
        default void royaleReturnFighter(UUID session,UUID target,Block spawn,MatchLoadouts.Kit starter)throws IOException{throw new IOException("Unimplemented buyback");}
    }
    @FunctionalInterface interface Notices {void accept(List<MilitaryCombatEvents.Notice> notices)throws IOException;}
    private record DropState(RoyaleMatch.Drop drop,Block location,Chest loot,Set<UUID> claimed) {}
    private record ContractState(UUID id,ContractType type,UUID owner,Block target,UUID enemy,long baseline,long started,int consecutive) {}
    private final UUID session;private final ArenaDefinition map;private final RoyaleMatch match;private final RoyaleCombatBridge bridge;
    private final ArmoryCatalog catalog;private final Port port;private final Random random;private final Notices notices;
    private final RoyaleEconomy economy;private final Map<String,Block> chestBlocks=new LinkedHashMap<>();
    private final Map<UUID,RoyaleMatch.Drop> pending=new LinkedHashMap<>();private final Map<UUID,DropState> drops=new LinkedHashMap<>();
    private final Map<Integer,ContractState> contracts=new HashMap<>();private final Map<Integer,Set<Block>> usedContracts=new HashMap<>();
    RoyaleInteractions(UUID session,ArenaDefinition map,RoyaleMatch match,RoyaleCombatBridge bridge,ArmoryCatalog catalog,Port port,Random random,Notices notices){
        this(session,map,match,bridge,catalog,port,random,notices,false);
    }
    RoyaleInteractions(UUID session,ArenaDefinition map,RoyaleMatch match,RoyaleCombatBridge bridge,ArmoryCatalog catalog,Port port,Random random,Notices notices,boolean richLoot){
        this.session=session;this.map=map;this.match=match;this.bridge=bridge;this.catalog=catalog;this.port=port;this.random=random;this.notices=notices;
        var candidates=map.chests().stream().sorted(Comparator.comparingInt(Block::x).thenComparingInt(Block::y).thenComparingInt(Block::z)).toList();
        for(Block b:candidates)chestBlocks.put(key(b),b);
        economy=new RoyaleEconomy(chestBlocks.keySet(),Math.max(1,(int)((candidates.size()*3L+3)/4)),catalog,random,richLoot);
    }
    private static String key(Block b){return b.x()+":"+b.y()+":"+b.z();}
    private RoyaleMatch.View fighter(UUID actor){return match.scores().stream().filter(v->v.fighter().id().equals(actor)).findFirst().orElse(null);}
    private boolean alive(UUID actor){var f=fighter(actor);return match.status()==RoyaleMatch.Status.RUNNING&&f!=null&&f.life()==RoyaleMatch.Life.ALIVE;}
    private boolean near(UUID actor,Block b)throws IOException{return b!=null&&map.bounds().contains(b)&&alive(actor)&&port.royaleReach(session,actor,b);}
    private boolean station(UUID actor,Block b)throws IOException{return b!=null&&map.stations().contains(b)&&near(actor,b);}
    private boolean capacity(UUID actor,Reward reward)throws IOException{return port.royaleCanDeliver(session,actor,reward);}
    private void deliver(UUID actor,Reward reward)throws IOException{port.royaleDeliver(session,actor,reward);}
    public Set<Block> chestLocations(){return economy.locations().stream().map(chestBlocks::get).collect(java.util.stream.Collectors.toUnmodifiableSet());}
    private void loot(UUID actor,Chest c)throws IOException{deliver(actor,new LootReward(c));match.credit(actor,c.cash());match.grantPlates(actor,c.plates());}
    public boolean openChest(UUID actor,Block b,LocalDate date)throws IOException{
        if(b==null||!map.chests().contains(b)||!near(actor,b))return false;
        var chest=economy.unopened(key(b));if(chest.isEmpty()||!capacity(actor,new LootReward(chest.get())))return false;
        Chest c=economy.open(key(b)).orElseThrow();loot(actor,c);
        var state=contracts.get(fighter(actor).fighter().team());if(state!=null&&(state.type()==ContractType.SUPPLY||state.type()==ContractType.EXCEPTIONAL_CHEST&&b.equals(state.target())))advance(actor,state,1,date);
        return true;
    }
    public boolean purchase(UUID actor,Block b,Purchase purchase)throws IOException{
        if(purchase==null||purchase==Purchase.BUYBACK||!station(actor,b))return false;
        boolean external=Set.of(Purchase.AMMO,Purchase.UAV,Purchase.AIRSTRIKE).contains(purchase);
        var reward=new PurchaseReward(purchase);if(external&&!capacity(actor,reward))return false;
        if(!match.purchase(actor,purchase,true))return false;
        if(external)deliver(actor,reward);return true;
    }
    /** Prices resolved from the server catalogue, not supplied by the client. */
    public boolean offer(UUID actor,Block b,String item,boolean attachment)throws IOException{
        if(item==null||!station(actor,b))return false;
        int price;if(attachment){if(!catalog.accessories().containsKey(item))return false;price=750;}
        else{var gun=catalog.weapons().get(item);if(gun==null)return false;price=Math.min(6000,1000+gun.rank()*80);}
        var reward=new OfferReward(item,attachment,price);if(!capacity(actor,reward)||!match.buyWeaponOrAccessory(actor,price,true))return false;deliver(actor,reward);return true;
    }
    public boolean buyback(UUID actor,Block b,UUID target)throws IOException{
        if(!station(actor,b))return false;var a=fighter(actor);var t=fighter(target);
        if(t==null||t.life()!=RoyaleMatch.Life.ELIMINATED||a.fighter().team()!=t.fighter().team()||a.cash()<Purchase.BUYBACK.price)return false;
        var spawn=port.royaleBuybackSpawn(session,actor,target,b);if(spawn.isEmpty()||!map.bounds().contains(spawn.get()))return false;
        Block s=spawn.get();if(!match.buyback(actor,target,new GasZone.Position(s.x()+.5,s.z()+.5),true))return false;
        port.royaleReturnFighter(session,target,s,MatchLoadouts.starter(catalog));return true;
    }
    private Chest dropLoot(RoyaleMatch.Drop d){
        var guns=catalog.weapons().keySet().stream().sorted().toList();String gun=guns.get(random.nextInt(guns.size()));boolean legendary=d.type()==DropType.LEGENDARY;
        return new Chest(d.id().toString(),legendary?ChestTier.LEGENDARY:ChestTier.RARE,RoyaleEconomy.weapon(catalog,gun,legendary?Rarity.LEGENDARY:Rarity.RARE,random),legendary?3000:1000,legendary?5:3,Optional.empty());
    }
    void publishDrops()throws IOException{
        for(var d:match.drainDrops())pending.putIfAbsent(d.id(),d);
        for(var d:List.copyOf(pending.values())){var placed=port.royalePlaceDrop(session,d);if(placed.isEmpty())continue;Block b=placed.get();
            if(!map.bounds().contains(b)||map.chests().contains(b)||map.stations().contains(b)||map.doors().contains(b)||drops.values().stream().anyMatch(x->x.location().equals(b)))throw new IOException("Invalid drop placement");
            drops.put(d.id(),new DropState(d,b,d.type()==DropType.LOADOUT?null:dropLoot(d),new HashSet<>()));pending.remove(d.id());
        }
    }
    private boolean permitted(UUID actor,DropState d){var f=fighter(actor);return f!=null&&(!d.drop().team().isPresent()||d.drop().team().getAsInt()==f.fighter().team())&&(d.drop().type()==DropType.LOADOUT?!d.claimed().contains(actor):d.claimed().isEmpty());}
    public List<VisibleDrop> visibleDrops(UUID actor){if(!alive(actor))return List.of();return drops.values().stream().filter(d->permitted(actor,d)).map(d->new VisibleDrop(d.drop().id(),d.drop().type(),d.location())).toList();}
    public boolean claimDrop(UUID actor,UUID id,MatchLoadouts.Kit kit)throws IOException{
        var d=drops.get(id);if(d==null||!permitted(actor,d)||!near(actor,d.location()))return false;
        if(d.drop().type()==DropType.LOADOUT&&kit==null||d.drop().type()!=DropType.LOADOUT&&kit!=null)return false;
        Reward reward=kit!=null?new ClassReward(kit):new LootReward(d.loot());if(!capacity(actor,reward))return false;
        d.claimed().add(actor);if(kit!=null)deliver(actor,reward);else loot(actor,d.loot());return true;
    }
    public boolean startContract(UUID actor,Block b,ContractType type)throws IOException{
        if(type==null||!station(actor,b))return false;int team=fighter(actor).fighter().team();
        if(match.contract(team).isPresent()||usedContracts.getOrDefault(team,Set.of()).contains(b))return false;
        Block target=null;UUID enemy=null;int units=1,duration=2400;
        switch(type){
            case SUPPLY -> {units=3;if(economy.locations().stream().filter(x->economy.unopened(x).isPresent()).count()<units)return false;}
            case RECON -> target=b;
            case SUPPLY_RUN -> {target=map.stations().stream().filter(x->!x.equals(b)).sorted(Comparator.comparing(RoyaleInteractions::key)).findFirst().orElse(null);if(target==null)return false;}
            case EXCEPTIONAL_CHEST -> {target=economy.locations().stream().sorted().filter(x->economy.unopened(x).filter(c->c.tier().ordinal()>=ChestTier.EPIC.ordinal()).isPresent()).map(chestBlocks::get).findFirst().orElse(null);if(target==null)return false;}
            case BOUNTY -> {enemy=match.scores().stream().filter(x->x.fighter().team()!=team&&x.life()==RoyaleMatch.Life.ALIVE).map(x->x.fighter().id()).sorted().findFirst().orElse(null);if(enemy==null)return false;}
            case MOST_WANTED -> duration=1801;
        }
        if(!match.startContract(actor,type,units,duration))return false;
        var c=match.contract(team).orElseThrow();contracts.put(team,new ContractState(c.id(),type,actor,target,enemy,type==ContractType.MOST_WANTED?fighter(actor).deaths():match.eliminationSequence(),match.elapsed(),0));usedContracts.computeIfAbsent(team,x->new HashSet<>()).add(b);return true;
    }
    public Optional<ContractView> contractView(UUID actor){
        var f=fighter(actor);if(f==null||f.life()==RoyaleMatch.Life.LEFT||match.status()!=RoyaleMatch.Status.RUNNING)return Optional.empty();
        var c=contracts.get(f.fighter().team());if(c==null)return Optional.empty();
        return match.contract(f.fighter().team()).filter(v->v.id().equals(c.id())).map(v->new ContractView(v,Optional.ofNullable(c.target()),Optional.ofNullable(c.enemy()),c.consecutive(),match.elapsed()-c.started()));
    }
    private void advance(UUID actor,ContractState c,int units,LocalDate date)throws IOException{
        var result=bridge.contractProgress(actor,c.id(),units,date);notices.accept(result.notices());
        int team=fighter(actor).fighter().team();if(match.contract(team).isEmpty())contracts.remove(team);
    }
    void tick(LocalDate date)throws IOException{
        if(match.status()!=RoyaleMatch.Status.RUNNING)return;publishDrops();
        for(var e:List.copyOf(contracts.entrySet())){int team=e.getKey();var c=e.getValue();if(match.contract(team).filter(x->x.id().equals(c.id())).isEmpty()){contracts.remove(team);continue;}
            var active=match.scores().stream().filter(f->f.fighter().team()==team&&f.life()==RoyaleMatch.Life.ALIVE).map(f->f.fighter().id()).toList();if(active.isEmpty()&&c.type()!=ContractType.MOST_WANTED)continue;
            switch(c.type()){
                case RECON -> {UUID holder=null;for(UUID p:active)if(near(p,c.target())){holder=p;break;}int n=holder==null?0:c.consecutive()+1;if(n>=200)advance(holder,c,1,date);else contracts.put(team,new ContractState(c.id(),c.type(),c.owner(),c.target(),c.enemy(),c.baseline(),c.started(),n));}
                case SUPPLY_RUN -> {for(UUID p:active)if(near(p,c.target())){advance(p,c,1,date);break;}}
                case BOUNTY -> {if(match.eliminationCredit(c.enemy()).filter(x->x.sequence()>c.baseline()&&x.team()==team).isPresent())advance(active.getFirst(),c,1,date);}
                case MOST_WANTED -> {var owner=fighter(c.owner());if(owner==null||owner.deaths()!=c.baseline()||owner.life()==RoyaleMatch.Life.LEFT){match.cancelContract(team,c.id());contracts.remove(team);}else if(match.elapsed()-c.started()>=1800&&alive(c.owner()))advance(c.owner(),c,1,date);}
                default -> {}
            }
        }
    }
}
