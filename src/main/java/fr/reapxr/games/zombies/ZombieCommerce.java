package fr.reapxr.games.zombies;

import java.util.*;

/** Server-thread only. One instance per run; never deserialize these commands from untrusted clients. */
public final class ZombieCommerce {
    public enum Access { SHOP, MACHINE, GATE, PICKUP }
    public enum Status { OK, DENIED, UNAVAILABLE, FAILED, WAITING }
    public record Mystery(ZombieShopRules.Offer offer,long readyAt) {}
    public record Drop(long id,UUID origin,ZombieRules.Power power,long expiresAt) {}
    /** Native port checks session, position, target and actual inventory. False/exception must leave no side effects.
     * Operations are synchronous, atomic, and must not re-enter the run. */
    public interface Port {
        boolean authorize(UUID player,Access access,long target);
        boolean give(UUID player,ZombieShopRules.Offer offer,int units);
        boolean pack(UUID player,float multiplier);
        boolean perk(UUID player,ZombieRules.Perk perk);
        boolean openZone(UUID player,ZombieShopRules.Zone zone);
        boolean power(UUID player,Drop drop);
        boolean available(ZombieShopRules.Offer offer);
    }
    private final ZombieRun run;
    private final Random random;
    private final Map<UUID,Set<Integer>> perks=new HashMap<>();
    private final Set<UUID> secondChanceUsed=new HashSet<>();
    private final Map<UUID,Mystery> mysteries=new HashMap<>();
    private final Map<Long,Drop> drops=new LinkedHashMap<>();
    private int stage;
    private long nextDrop, instaUntil;
    private boolean busy;
    ZombieCommerce(ZombieRun run,long seed){this.run=run;random=new Random(seed);}
    public int stage(){return stage;}
    public Set<Integer> perks(UUID id){return Set.copyOf(perks.getOrDefault(id,Set.of()));}
    long instaRemaining(){return Math.max(0,instaUntil-run.clock());}
    public boolean instantKills(){return run.fighting()&&run.clock()<instaUntil;}
    public List<Drop> drops(){expire();return List.copyOf(drops.values());}
    public Optional<Mystery> mystery(UUID id){return Optional.ofNullable(mysteries.get(id));}
    private boolean allowed(UUID id,Access access,long target,Port p){
        return run.canInteract(id,access==Access.SHOP,access==Access.PICKUP)&&p.authorize(id,access,target);
    }
    private Status action(java.util.function.Supplier<Status> f){
        if(busy)return Status.DENIED;busy=true;
        try{return f.get();}catch(RuntimeException e){return Status.FAILED;}finally{busy=false;}
    }
    public Status buy(UUID id,int offerId,int count,Port p){return action(()->{
        if(!allowed(id,Access.SHOP,offerId,p))return Status.DENIED;
        var o=ZombieShopRules.find(offerId);
        if(!ZombieShopRules.canPurchase(offerId,count,run.shopWave(),run.balance(id))||!p.available(o))return Status.UNAVAILABLE;
        return pay(id,ZombieShopRules.totalPrice(o,count),()->p.give(id,o,ZombieShopRules.totalUnits(o,count)));
    });}
    private Status pay(UUID id,long price,java.util.function.BooleanSupplier effect){
        if(!run.debit(id,price))return Status.UNAVAILABLE;
        boolean ok=false;try{ok=effect.getAsBoolean();return ok?Status.OK:Status.FAILED;}finally{if(!ok)run.refund(id,price);}
    }
    public Status buyPerk(UUID id,int perkId,Port p){return action(()->{
        if(!allowed(id,Access.MACHINE,perkId,p))return Status.DENIED;
        var perk=ZombieRules.PERKS.stream().filter(k->k.id()==perkId).findFirst().orElse(null);
        if(!ZombieRules.canBuy(perk,run.shopWave(),run.balance(id),perks(id).contains(perkId),secondChanceUsed.contains(id)))return Status.UNAVAILABLE;
        Status s=pay(id,perk.price(),()->p.perk(id,perk));
        if(s==Status.OK)perks.computeIfAbsent(id,k->new HashSet<>()).add(perkId);return s;
    });}
    /** Native caller must first validate a fatal hit. */
    public boolean consumeSecondChance(UUID id){
        if(!run.fighting()||!run.canInteract(id,false,true)||!perks(id).contains(403)||!secondChanceUsed.add(id))return false;
        perks.get(id).remove(403);return true;
    }
    public Status pack(UUID id,Port p){return action(()->{
        if(!allowed(id,Access.MACHINE,301,p))return Status.DENIED;
        if(!ZombieShopRules.canPack(run.shopWave(),run.balance(id),false))return Status.UNAVAILABLE;
        // Port must atomically reject a previously packed or invalid held item.
        return pay(id,ZombieShopRules.PACK_PRICE,()->p.pack(id,ZombieShopRules.PACK_MULTIPLIER));
    });}
    public Status openZone(UUID id,int zoneId,Port p){return action(()->{
        if(!allowed(id,Access.GATE,zoneId,p))return Status.DENIED;
        var zone=ZombieShopRules.ZONES.stream().filter(z->z.id()==zoneId).findFirst().orElse(null);
        if(!ZombieShopRules.canBuyZone(zone,stage,run.shopWave(),run.balance(id)))return Status.UNAVAILABLE;
        Status s=pay(id,zone.price(),()->p.openZone(id,zone));if(s==Status.OK)stage++;return s;
    });}
    public Status startMystery(UUID id,Port p){return action(()->{
        if(!allowed(id,Access.MACHINE,300,p))return Status.DENIED;
        if(mysteries.containsKey(id))return Status.WAITING;
        var pool=ZombieShopRules.OFFERS.stream().filter(o->!o.ammo()&&p.available(o)).toList();
        int weight=pool.stream().mapToInt(o->ZombieShopRules.weight(o.id())).sum();
        if(weight<=0||!run.debit(id,ZombieShopRules.BOX_PRICE))return Status.UNAVAILABLE;
        mysteries.put(id,new Mystery(ZombieShopRules.draw(pool,random.nextInt(weight)),run.clock()+ZombieShopRules.BOX_DELAY));return Status.OK;
    });}
    public Status claimMystery(UUID id,Port p){return action(()->{
        if(!allowed(id,Access.MACHINE,300,p))return Status.DENIED;
        Mystery m=mysteries.get(id);if(m==null)return Status.UNAVAILABLE;
        if(run.clock()<m.readyAt())return Status.WAITING;
        if(!p.available(m.offer())||!p.give(id,m.offer(),1))return Status.FAILED;
        mysteries.remove(id);return Status.OK;
    });}
    private boolean refundMystery(UUID id){if(mysteries.remove(id)==null)return false;run.refund(id,ZombieShopRules.BOX_PRICE);return true;}
    void playerEliminated(UUID id){refundMystery(id);perks.remove(id);}
    void finish(){for(UUID id:List.copyOf(mysteries.keySet()))refundMystery(id);drops.clear();perks.clear();secondChanceUsed.clear();instaUntil=0;}
    void expire(){drops.values().removeIf(d->run.clock()>=d.expiresAt());}
    void onKill(UUID origin){
        expire();if(drops.size()>=ZombieRules.POWER_LIMIT)return;
        var power=ZombieRules.power(random.nextInt(100),random.nextInt(4),true);
        if(power!=null){long id=++nextDrop;drops.put(id,new Drop(id,origin,power,run.clock()+ZombieRules.POWER_LIFETIME));}
    }
    public Status collect(UUID id,long dropId,Port p){
        return collect(id,dropId,()->allowed(id,Access.PICKUP,dropId,p),d->p.power(id,d));
    }
    /** Package-private: only the combat controller may call after validating a physical pickup. */
    Status collectPhysical(UUID id,long dropId,java.util.function.Predicate<Drop> effect){
        return collect(id,dropId,()->run.canInteract(id,false,true),effect);
    }
    private Status collect(UUID id,long dropId,java.util.function.BooleanSupplier authorize,java.util.function.Predicate<Drop> effect){return action(()->{
        expire();Drop d=drops.get(dropId);
        if(d==null)return Status.UNAVAILABLE;
        if(!authorize.getAsBoolean())return Status.DENIED;
        // Native adapter owns physical collection, ammunition and elimination events.
        if(!effect.test(d))return Status.FAILED;
        drops.remove(dropId);
        if(d.power()==ZombieRules.Power.DOUBLE)run.activateDouble(id);
        if(d.power()==ZombieRules.Power.INSTA)instaUntil=run.clock()+ZombieRules.POWER_DURATION;
        return Status.OK;
    });}
}
