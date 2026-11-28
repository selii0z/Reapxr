package fr.reapxr.games.zombies;
import java.util.*;
import static fr.reapxr.games.zombies.ZombieCommerce.Access.*;
import static fr.reapxr.games.zombies.ZombieCommerce.Status.*;
public final class ZombieInteractionsTest {
    static int checks;static void check(boolean b){if(!b)throw new AssertionError("check "+(checks+1));checks++;}
    static final UUID P=new UUID(1,1),SESSION=new UUID(2,2),OTHER=new UUID(3,3);
    static final String WORLD="reapxr:arena";
    static class Fake implements ZombieInteractions.World {
        ZombieInteractions.Actor actor=new ZombieInteractions.Actor(SESSION,WORLD,new ZombieInteractions.Position(0,0,0));
        UUID targetSession=SESSION; String targetWorld=WORLD;boolean visible=true,allowed=true,full=false;int delivered;
        public Optional<ZombieInteractions.Actor> actor(UUID p){return p.equals(P)?Optional.ofNullable(actor):Optional.empty();}
        public Optional<ZombieInteractions.Target> target(ZombieCommerce.Access a,long id){return Optional.of(new ZombieInteractions.Target(a,id,targetSession,targetWorld,new ZombieInteractions.Position(0,0,0)));}
        public boolean visible(UUID p,ZombieInteractions.Target t){return visible;}
        public boolean authorize(UUID p,ZombieCommerce.Access a,long id){return allowed;}
        public boolean available(ZombieShopRules.Offer o){return true;}
        public boolean give(UUID p,ZombieShopRules.Offer o,int units){if(full)return false;delivered+=units;return true;}
        public boolean pack(UUID p,float m){return true;} public boolean perk(UUID p,ZombieRules.Perk k){return true;}public boolean openZone(UUID p,ZombieShopRules.Zone z){return true;} public boolean power(UUID p,ZombieCommerce.Drop d){return true;}
    }
    private static void specialMachines() {
        var r = new ZombieRun(List.of(P), 0, false, 42);
        var effects = new ZombieEffects(r, SESSION, WORLD);
        var w = new Fake() {
            @Override public boolean pack(UUID player, float multiplier) {
                return effects.pack(SESSION, WORLD, player, "tacz:glock_17", true, multiplier);
            }
        };
        var gate = new ZombieInteractions(SESSION, WORLD, r, w);
        check(gate.use(P, MACHINE, 301) == UNAVAILABLE);
        long serial = 1;
        for (int wave = 1; wave <= 8; wave++) {
            check(r.begin()); check(r.activateDouble(P));
            while (r.fighting()) {
                var spawn = r.requestSpawn().orElseThrow(); var mob = new UUID(7, serial++);
                check(r.confirmSpawn(spawn, mob)); check(r.death(mob, spawn.token(), P));
            }
            for (int tick = 0; tick < 100; tick++) r.tick();
        }
        long balance = r.balance(P);
        w.visible = false;
        check(gate.use(P, MACHINE, 300) == DENIED); check(r.balance(P) == balance);
        w.visible = true;
        check(gate.use(P, MACHINE, 300) == OK); balance -= ZombieShopRules.BOX_PRICE;
        check(gate.use(P, MACHINE, 300) == DENIED); check(r.balance(P) == balance);
        r.tick(); check(gate.use(P, MACHINE, 300) == WAITING); check(r.balance(P) == balance);
        for (int tick = 0; tick < ZombieShopRules.BOX_DELAY; tick++) r.tick();
        var pending = r.commerce().mystery(P).orElseThrow();
        w.full = true;
        check(gate.use(P, MACHINE, 300) == FAILED); check(r.balance(P) == balance);
        check(r.commerce().mystery(P).orElseThrow().equals(pending)); check(w.delivered == 0);
        w.full = false;
        check(gate.use(P, MACHINE, 300) == DENIED); check(w.delivered == 0);
        r.tick(); check(gate.use(P, MACHINE, 300) == OK); check(r.balance(P) == balance);
        check(r.commerce().mystery(P).isEmpty()); check(w.delivered == 1);
        check(gate.use(P, MACHINE, 300) == DENIED); check(r.balance(P) == balance);
        check(r.commerce().mystery(P).isEmpty()); check(w.delivered == 1);
        check(gate.use(P, MACHINE, 301) == DENIED); check(r.balance(P) == balance);
        r.tick(); check(gate.use(P, MACHINE, 301) == OK); balance -= ZombieShopRules.PACK_PRICE;
        check(gate.use(P, MACHINE, 301) == DENIED); check(r.balance(P) == balance);
        r.tick(); check(gate.use(P, MACHINE, 301) == FAILED); check(r.balance(P) == balance);
        for (var perk : ZombieRules.PERKS) {
            r.tick(); check(gate.use(P, MACHINE, perk.id()) == OK); balance -= perk.price();
            check(gate.use(P, MACHINE, perk.id()) == DENIED); check(r.balance(P) == balance);
            r.tick(); check(gate.use(P, MACHINE, perk.id()) == UNAVAILABLE); check(r.balance(P) == balance);
        }
        check(r.begin());
        var spawn = r.requestSpawn().orElseThrow(); var mob = new UUID(7, serial);
        check(r.confirmSpawn(spawn, mob));
        check(effects.outgoing(SESSION, WORLD, P, mob, spawn.token(), "tacz:glock_17", 10).orElseThrow() == 15);
        check(effects.perks(SESSION, WORLD, P).speedFactor() == 1.2);
        check(effects.perks(SESSION, WORLD, P).reducibleDamageFactor() == .8);
        check(effects.healing(SESSION, WORLD, P, 100, 10, 20) == 1);
        check(r.fatalHit(P) == ZombieRun.FatalResult.SECOND_CHANCE);
        gate.close(); r.finish(); effects.close();
        check(gate.use(P, MACHINE, 300) == DENIED); check(r.commerce().perks(P).isEmpty());
        check(effects.outgoing(SESSION, WORLD, P, mob, spawn.token(), "tacz:glock_17", 10).isEmpty());
    }
    public static void main(String[] args){
        specialMachines();
        var r=new ZombieRun(List.of(P),1,false,42);var w=new Fake();var gate=new ZombieInteractions(SESSION,WORLD,r,w);r.presence(P,true,true);
        check(gate.authorize(P,SHOP,0));check(gate.authorize(P,SHOP,100));check(!gate.authorize(P,SHOP,999));check(!gate.authorize(P,SHOP,-4294967196L));check(!gate.authorize(OTHER,SHOP,0));check(!gate.authorize(P,MACHINE,999));
        w.targetSession=OTHER;check(!gate.authorize(P,SHOP,0));w.targetSession=SESSION;w.targetWorld="other";check(!gate.authorize(P,SHOP,0));w.targetWorld=WORLD;
        w.visible=false;check(!gate.authorize(P,SHOP,0));w.visible=true;w.allowed=false;check(!gate.authorize(P,SHOP,0));w.allowed=true;
        w.actor=new ZombieInteractions.Actor(SESSION,WORLD,new ZombieInteractions.Position(5.01,0,0));check(!gate.authorize(P,SHOP,0));w.actor=new ZombieInteractions.Actor(SESSION,WORLD,new ZombieInteractions.Position(5,0,0));check(gate.authorize(P,SHOP,0));
        w.actor=new ZombieInteractions.Actor(OTHER,WORLD,new ZombieInteractions.Position(0,0,0));check(!gate.authorize(P,SHOP,0));w.actor=new ZombieInteractions.Actor(SESSION,WORLD,new ZombieInteractions.Position(0,0,0));
        r.presence(P,true,false);check(!gate.authorize(P,SHOP,0));check(r.begin());check(r.activateDouble(P));long serial=1;
        for(int wave=1;wave<=5;wave++){while(r.fighting()){var s=r.requestSpawn().orElseThrow();var id=new UUID(9,serial++);check(r.confirmSpawn(s,id));check(r.death(id,s.token(),P));}if(wave<5){for(int i=0;i<100;i++)r.tick();check(r.begin());}}
        r.presence(P,true,true);long points=r.balance(P);check(points>=5000);w.full=true;check(r.commerce().buy(P,200,5,gate)==FAILED);check(r.balance(P)==points);check(w.delivered==0);w.full=false;check(r.commerce().buy(P,200,5,gate)==OK);check(w.delivered==150);check(r.balance(P)==points-750);
        check(gate.use(P,MACHINE,300)==OK);check(gate.use(P,MACHINE,300)==DENIED);r.tick();check(gate.use(P,MACHINE,300)==WAITING);for(int i=0;i<40;i++)r.tick();check(gate.use(P,MACHINE,300)==OK);check(w.delivered==151);
        check(gate.use(P,GATE,500)==OK);check(r.commerce().stage()==1);check(gate.use(P,GATE,500)==UNAVAILABLE);gate.close();check(!gate.authorize(P,SHOP,0));check(gate.use(P,MACHINE,301)==DENIED);
        var empty=new ZombieInventoryPlan.Slot(true,false,0,64);var mixed=new ZombieInventoryPlan.Slot(false,true,60,64);var unrelated=new ZombieInventoryPlan.Slot(false,false,1,1);
        var slots=List.of(empty,mixed,unrelated);check(ZombieInventoryPlan.insert(slots,68,64).orElseThrow().equals(List.of(new ZombieInventoryPlan.Addition(1,4),new ZombieInventoryPlan.Addition(0,64))));check(ZombieInventoryPlan.insert(slots,69,64).isEmpty());
        for(int cap=1;cap<=64;cap++)for(int n=1;n<=128;n++){var plan=ZombieInventoryPlan.insert(List.of(empty,empty),n,cap);check(plan.isPresent()==(n<=2*cap));if(plan.isPresent()){check(plan.get().stream().mapToInt(ZombieInventoryPlan.Addition::units).sum()==n);for(var a:plan.get())check(a.units()<=cap);}}
        System.out.println("ZombieInteractionsTest: "+checks+" checks passed");
    }
}
