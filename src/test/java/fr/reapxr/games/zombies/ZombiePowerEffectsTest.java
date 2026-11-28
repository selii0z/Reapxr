package fr.reapxr.games.zombies;
import java.util.*;
import static fr.reapxr.games.zombies.ZombieCommerce.Status.*;

public final class ZombiePowerEffectsTest {
    static int checks;static long entity;
    static final UUID A=new UUID(0,1),B=new UUID(0,2),C=new UUID(0,3),D=new UUID(0,4),S=new UUID(0,5),OTHER=new UUID(0,6);
    static final String W="reapxr:arena";
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    static ZombieCommerce.Drop drop(ZombieRun r,ZombieRules.Power want){
        var c=r.commerce();var fake=new ZombieCommerceTest.Fake();
        for(int i=0;i<2000;i++){
            c.onKill(new UUID(5,i));
            for(var d:c.drops())if(d.power()==want)return d;else check(c.collect(A,d.id(),fake)==OK);
        }
        throw new AssertionError("no drop");
    }
    static UUID spawn(ZombieRun r){var s=r.requestSpawn().orElseThrow();UUID id=new UUID(8,++entity);check(r.confirmSpawn(s,id));return id;}
    static class Port implements ZombiePowerEffects.Port{
        final Set<UUID> ammo=new HashSet<>(),removed=new HashSet<>();UUID fail;
        public boolean refill(UUID id){check(ammo.add(id));return !id.equals(fail);}
        public boolean discard(UUID id,long token){check(token>0);check(removed.add(id));return !id.equals(fail);}
    }
    static ZombiePowerEffects.Outcome collect(ZombieRun r,ZombiePowerEffects e,ZombieCommerce.Drop d,Port p){
        var out=new ZombiePowerEffects.Outcome[1];var commerce=new ZombieCommerceTest.Fake(){public boolean power(UUID who,ZombieCommerce.Drop actual){out[0]=e.apply(S,W,who,actual,p);return out[0].accepted();}};
        check(r.commerce().collect(A,d.id(),commerce)==OK);check(r.commerce().collect(A,d.id(),commerce)==UNAVAILABLE);return out[0];
    }
    public static void main(String[] args){
        var r=new ZombieRun(List.of(A,B,C,D),0,false,42);var e=new ZombiePowerEffects(r,S,W);check(r.begin());
        r.presence(C,false,false);check(r.fatalHit(D)==ZombieRun.FatalResult.DOWNED);
        var p=new Port();p.fail=B;var ammo=drop(r,ZombieRules.Power.AMMO);
        check(!e.apply(OTHER,W,A,ammo,p).accepted());check(!e.apply(S,"other",A,ammo,p).accepted());check(!e.apply(S,W,C,ammo,p).accepted());check(!e.apply(S,W,D,ammo,p).accepted());
        var out=collect(r,e,ammo,p);check(out.affected()==1&&out.failed()==1);check(p.ammo.equals(Set.of(A,B)));check(!e.apply(S,W,A,ammo,p).accepted());
        // Clear some of wave 1, but leave one failed physical removal and all unspawned zombies.
        UUID z1=spawn(r),z2=spawn(r),z3=spawn(r);var active=r.activeSpawns();long before=r.balance(A);int remaining=r.view(A).remaining();
        p=new Port();p.fail=z2;out=collect(r,e,drop(r,ZombieRules.Power.NUKE),p);check(out.affected()==2&&out.failed()==1);check(r.balance(A)==before);check(r.view(A).remaining()==remaining-2);check(r.ownsZombie(z2,active.get(z2).token()));check(!r.ownsZombie(z1,active.get(z1).token()));check(!r.lost(z3,active.get(z3).token()));check(!r.death(z1,active.get(z1).token(),A));
        check(r.death(z2,active.get(z2).token(),A));ZombieCommerceTest.killWave(r,A);
        for(int w=2;w<10;w++){ZombieCommerceTest.next(r);ZombieCommerceTest.killWave(r,A);}ZombieCommerceTest.next(r);
        UUID boss=spawn(r),normal=spawn(r);check(r.activeSpawns().get(boss).variant()==ZombieRules.Variant.BOSS);
        p=new Port();out=collect(r,e,drop(r,ZombieRules.Power.NUKE),p);check(out.affected()==1&&out.failed()==0);check(p.removed.equals(Set.of(normal)));check(r.activeSpawns().containsKey(boss));
        check(r.hud(A).orElseThrow().kills()>0);e.close();check(!e.apply(S,W,A,drop(r,ZombieRules.Power.AMMO),new Port()).accepted());r.finish();
        // Final active entity removed by nuke must finish the wave with no kill or points.
        r=new ZombieRun(List.of(A),0,false,99);e=new ZombiePowerEffects(r,S,W);check(r.begin());
        for(int i=0;i<4;i++){UUID z=spawn(r);check(r.death(z,r.activeSpawns().get(z).token(),A));}
        spawn(r);before=r.balance(A);int kills=r.hud(A).orElseThrow().kills();out=collect(r,e,drop(r,ZombieRules.Power.NUKE),new Port());check(out.affected()==1);check(r.view(A).phase()==ZombieRun.Phase.BREAK);check(r.view(A).completed()==1);check(r.balance(A)==before);check(r.hud(A).orElseThrow().kills()==kills);
        System.out.println("ZombiePowerEffectsTest: "+checks+" checks passed");
    }
}
