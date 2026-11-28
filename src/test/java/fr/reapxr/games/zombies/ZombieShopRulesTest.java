package fr.reapxr.games.zombies;
import java.util.*;
import static fr.reapxr.games.zombies.ZombieShopRules.*;
public final class ZombieShopRulesTest {
    private static int n;
    private static void check(boolean b){n++;if(!b)throw new AssertionError("check "+n);}
    private static void rejects(Runnable r){try{r.run();throw new AssertionError("accepted invalid input");}catch(IllegalArgumentException ok){n++;}}
    public static void main(String[] args){
        check(OFFERS.size()==14);check(MACHINES.size()==6);check(ZONES.size()==2);
        for(var o:OFFERS)for(int c=-1;c<=12;c++)for(int w=0;w<=16;w++){
            boolean legal=c==1||o.ammo()&&(c==5||c==10);
            check(totalPrice(o,c)==(legal?(long)o.price()*c:-1));
            check(totalUnits(o,c)==(legal?o.units()*c:-1));
            long cost=(long)o.price()*c;
            check(canPurchase(o.id(),c,w,cost)==(legal&&w>=o.unlockWave()));
            check(!canPurchase(o.id(),c,w,cost-1));
        }
        var pool=OFFERS.stream().filter(o->!o.ammo()).toList();Map<Integer,Integer> counts=new HashMap<>();
        for(int i=0;i<100;i++)counts.merge(draw(pool,i).id(),1,Integer::sum);
        for(var o:pool)check(counts.get(o.id())==weight(o.id()));
        rejects(()->draw(pool,-1));rejects(()->draw(pool,100));rejects(()->draw(List.of(pool.getFirst(),pool.getFirst()),0));rejects(()->draw(List.of(OFFERS.getLast()),0));
        check(canPack(5,5000,false));check(!canPack(4,5000,false));check(!canPack(5,4999,false));check(!canPack(5,5000,true));
        for(var m:MACHINES){check(m.base().startsWith("reapxr:"));check(m.top().startsWith("reapxr:"));check(fieldOffer(m.id())==(m.id()==301||m.id()==400));}
        for(int mask=0;mask<32;mask++)check(canClick((mask&1)!=0,(mask&2)!=0,(mask&4)!=0,(mask&8)!=0,(mask&16)!=0)==(mask==31));
        check(inReach(.5,.5,.5,0,0,0,0));check(!inReach(.5,.5,.5,0,0,0,-1));check(!inReach(Double.NaN,0,0,0,0,0,1));
        for(var z:ZONES){check(canBuyZone(z,z.requiredStage(),z.wave(),z.price()));check(!canBuyZone(z,z.requiredStage()+1,z.wave(),z.price()));check(!canBuyZone(z,z.requiredStage(),z.wave()-1,z.price()));check(!canBuyZone(z,z.requiredStage(),z.wave(),z.price()-1));}
        for(int map=1;map<=2;map++)for(var g:gates(map))check(validBoundary(map,g));
        check(!allowed(1,0,Double.NaN,0));check(!allowed(1,-1,0,0));
        System.out.println("ZombieShopRulesTest: "+n+" checks passed");
    }
}
