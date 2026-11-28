package fr.reapxr.games.zombies;
import java.util.*;
import static fr.reapxr.games.zombies.ZombieCommerce.Status.*;
public final class ZombieCommerceTest {
    static int n;
    static void check(boolean b){n++;if(!b)throw new AssertionError("check "+n);}
    static final UUID A=new UUID(0,1),B=new UUID(0,2),OTHER=new UUID(0,3);
    static class Fake implements ZombieCommerce.Port {
        boolean auth=true,success=true,throwsError,packed,stock=true; int units,grants,powerCalls;
        public boolean authorize(UUID p,ZombieCommerce.Access a,long target){return auth;}
        public boolean available(ZombieShopRules.Offer o){return stock;}
        public boolean give(UUID p,ZombieShopRules.Offer o,int count){if(throwsError)throw new IllegalStateException();if(!success)return false;units+=count;grants++;return true;}
        public boolean pack(UUID p,float mult){if(packed||!success)return false;packed=true;return true;}
        public boolean perk(UUID p,ZombieRules.Perk perk){return success;}
        public boolean openZone(UUID p,ZombieShopRules.Zone z){return success;}
        public boolean power(UUID p,ZombieCommerce.Drop d){powerCalls++;return success;}
    }
    static long e;
    static void killWave(ZombieRun r,UUID p){while(r.fighting()){var s=r.requestSpawn().orElseThrow();UUID id=new UUID(1,++e);check(r.confirmSpawn(s,id));check(r.death(id,s.token(),p));}}
    static void next(ZombieRun r){for(int i=0;i<100;i++)r.tick();check(r.begin());}
    public static void main(String[] args){
        var r=new ZombieRun(List.of(A,B,new UUID(0,4),new UUID(0,5)),1,false,42);var c=r.commerce();var p=new Fake();
        check(c.buy(A,100,1,p)==DENIED);check(c.buy(OTHER,100,1,p)==DENIED);
        r.presence(A,true,true);check(c.buy(A,100,1,p)==UNAVAILABLE);r.presence(A,true,false);check(r.begin());
        check(r.activateDouble(A));for(int w=1;w<=6;w++){killWave(r,A);if(w<6)next(r);}
        long balance=r.balance(A);check(balance>10000);r.presence(A,true,true);
        check(c.buy(A,200,5,p)==OK);check(p.units==150);check(r.balance(A)==balance-750);balance=r.balance(A);
        check(c.buy(A,100,5,p)==UNAVAILABLE);check(c.buy(A,106,1,p)==UNAVAILABLE);check(c.buy(A,12345,1,p)==UNAVAILABLE);
        p.success=false;check(c.buy(A,100,1,p)==FAILED);check(r.balance(A)==balance);p.success=true;p.throwsError=true;check(c.buy(A,100,1,p)==FAILED);check(r.balance(A)==balance);p.throwsError=false;
        p.auth=false;check(c.buy(A,100,1,p)==DENIED);p.auth=true;p.stock=false;check(c.startMystery(A,p)==UNAVAILABLE);p.stock=true;
        check(c.startMystery(A,p)==OK);check(r.balance(A)==balance-950);check(c.startMystery(A,p)==WAITING);check(c.claimMystery(A,p)==WAITING);
        var draw=c.mystery(A).orElseThrow();for(int i=0;i<40;i++)r.tick();p.success=false;check(c.claimMystery(A,p)==FAILED);check(c.mystery(A).orElseThrow().equals(draw));p.success=true;check(c.claimMystery(A,p)==OK);check(c.claimMystery(A,p)==UNAVAILABLE);balance=r.balance(A);
        check(c.openZone(A,501,p)==UNAVAILABLE);p.success=false;check(c.openZone(A,500,p)==FAILED);check(c.stage()==0&&r.balance(A)==balance);p.success=true;check(c.openZone(A,500,p)==OK);check(c.stage()==1);check(c.openZone(A,500,p)==UNAVAILABLE);check(c.openZone(A,501,p)==OK);check(c.stage()==2);
        check(c.buyPerk(A,403,p)==OK);check(c.buyPerk(A,403,p)==UNAVAILABLE);check(c.perks(A).contains(403));
        check(c.pack(A,p)==OK);balance=r.balance(A);check(c.pack(A,p)==FAILED);check(r.balance(A)==balance);check(c.perks(B).isEmpty());
        r.presence(A,true,false);for(int i=0;i<100;i++)r.tick();check(r.begin());check(c.consumeSecondChance(A));check(!c.consumeSecondChance(A));check(!c.perks(A).contains(403));check(c.buyPerk(A,403,p)==UNAVAILABLE);
        check(c.buy(A,200,1,p)==DENIED);r.presence(A,false,false);check(c.startMystery(A,p)==DENIED);r.presence(A,true,false);
        // Observe actual deterministic drops across waves and validate expiry, ownership, failure and single consumption.
        Set<ZombieRules.Power> seen=EnumSet.noneOf(ZombieRules.Power.class);
        for(int w=7;w<30;w++){
            while(r.fighting()){
                var s=r.requestSpawn().orElseThrow();UUID id=new UUID(1,++e);check(r.confirmSpawn(s,id));check(r.death(id,s.token(),A));
                check(c.drops().size()<=ZombieRules.POWER_LIMIT);
                if(r.fighting())for(var d:c.drops()){
                    check(c.collect(OTHER,d.id(),p)==DENIED);p.success=false;check(c.collect(A,d.id(),p)==FAILED);p.success=true;
                    check(c.collect(A,d.id(),p)==OK);check(c.collect(A,d.id(),p)==UNAVAILABLE);seen.add(d.power());
                    if(d.power()==ZombieRules.Power.INSTA)check(c.instantKills());
                }
            }
            next(r);
        }
        check(seen.size()==4);killWave(r,A);for(int i=0;i<600;i++)r.tick();check(c.drops().isEmpty());check(!c.instantKills());
        r.presence(A,true,true);balance=r.balance(A);check(c.startMystery(A,p)==OK);r.finish();check(r.balance(A)==balance);check(c.mystery(A).isEmpty());check(c.drops().isEmpty());check(c.buy(A,100,1,p)==DENIED);
        System.out.println("ZombieCommerceTest: "+n+" checks passed");
    }
}
