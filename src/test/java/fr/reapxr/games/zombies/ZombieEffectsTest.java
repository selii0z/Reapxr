package fr.reapxr.games.zombies;
import java.util.*;
public final class ZombieEffectsTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    static final UUID A=new UUID(0,1),B=new UUID(0,2),S=new UUID(0,3),OTHER=new UUID(0,4);
    static final String W="reapxr:arena",G="tacz:ak47";
    public static void main(String[] args){
        var r=new ZombieRun(List.of(A,B),0,false,42);var e=new ZombieEffects(r,S,W);var p=new ZombieCommerceTest.Fake(){ @Override public boolean pack(UUID player,float multiplier){return e.pack(S,W,player,G,true,multiplier);} };
        check(r.begin());for(int w=1;w<=6;w++){ZombieCommerceTest.killWave(r,A);if(w<6)ZombieCommerceTest.next(r);}
        r.refund(A,20_000); for(int perk:new int[]{400,401,402})check(r.commerce().buyPerk(A,perk,p)==ZombieCommerce.Status.OK);
        long before=r.balance(A);check(r.commerce().pack(A,p)==ZombieCommerce.Status.OK);check(r.balance(A)==before-5000);before=r.balance(A);check(r.commerce().pack(A,p)==ZombieCommerce.Status.FAILED);check(r.balance(A)==before);check(!e.pack(S,W,A,G,true,1.5f));check(!e.pack(OTHER,W,A,"tacz:m4a1",true,1.5f));check(!e.pack(S,W,A,"tacz:m4a1",false,1.5f));check(!e.pack(S,W,A,"bad",true,1.5f));check(!e.pack(S,W,A,"tacz:m4a1",true,2));
        check(e.perks(S,W,A).speedFactor()==1);ZombieCommerceTest.next(r);
        var spawn=r.requestSpawn().orElseThrow();UUID z=new UUID(8,1);check(r.confirmSpawn(spawn,z));
        check(e.perks(S,W,A).speedFactor()==1.2);check(e.perks(S,W,A).reducibleDamageFactor()==.8);check(e.perks(S,W,B).speedFactor()==1);
        for(int i=1;i<=100;i++){check(e.outgoing(S,W,A,z,spawn.token(),G,i).orElseThrow()==i*1.5);check(e.outgoing(S,W,B,z,spawn.token(),G,i).orElseThrow()==i);check(e.outgoing(S,W,A,z,spawn.token(),"tacz:m4a1",i).orElseThrow()==i);}
        check(e.outgoing(OTHER,W,A,z,spawn.token(),G,1).isEmpty());check(e.outgoing(S,"other",A,z,spawn.token(),G,1).isEmpty());check(e.outgoing(S,W,A,z,spawn.token()+1,G,1).isEmpty());check(e.outgoing(S,W,A,OTHER,spawn.token(),G,1).isEmpty());check(e.outgoing(S,W,A,z,spawn.token(),G,Double.NaN).isEmpty());
        check(e.healing(S,W,A,100,10,20)==1);check(e.healing(S,W,A,100,10,20)==0);check(e.healing(S,W,A,101,10,20)==0);check(e.healing(S,W,A,200,19.5,20)==.5);check(e.healing(S,W,A,300,20,20)==0);check(e.healing(S,W,B,300,10,20)==0);check(e.healing(S,W,A,300,0,20)==0);
        check(r.death(z,spawn.token(),A));check(e.outgoing(S,W,A,z,spawn.token(),G,1).isEmpty());
        r.presence(A,false,false);check(e.perks(S,W,A).speedFactor()==1);r.presence(A,true,false);check(r.fatalHit(A)==ZombieRun.FatalResult.DOWNED);check(e.perks(S,W,A).speedFactor()==1);check(e.healing(S,W,A,400,1,20)==0);
        // Separate run: acquire an actual deterministic instant-kill drop through commerce.
        var r2=new ZombieRun(List.of(A,B),0,false,42);var e2=new ZombieEffects(r2,S,W);
        var port=new ZombieCommerceTest.Fake();boolean seen=false;check(r2.begin());
        outer: for(int wave=1;wave<=50;wave++){
            while(r2.fighting()){
                var sp=r2.requestSpawn().orElseThrow();UUID id=new UUID(9,++ZombieCommerceTest.e);check(r2.confirmSpawn(sp,id));check(r2.death(id,sp.token(),A));
                if(r2.fighting())for(var d:r2.commerce().drops()){
                    check(r2.commerce().collect(A,d.id(),port)==ZombieCommerce.Status.OK);
                    if(d.power()==ZombieRules.Power.INSTA){seen=true;break outer;}
                }
            }
            ZombieCommerceTest.next(r2);
        }
        check(seen);var sp=r2.requestSpawn().orElseThrow();UUID id=new UUID(9,++ZombieCommerceTest.e);check(r2.confirmSpawn(sp,id));
        check(e2.outgoing(S,W,A,id,sp.token(),G,2).orElseThrow()==1_000_000);
        check(e2.outgoing(S,W,B,id,sp.token(),G,2).orElseThrow()==1_000_000);
        for(int i=0;i<600;i++)r2.tick();check(e2.outgoing(S,W,A,id,sp.token(),G,2).orElseThrow()==2);
        r2.finish();e2.close();
        r.finish();check(e.perks(S,W,A).speedFactor()==1);e.close();check(!e.pack(S,W,A,G,true,1.5f));
        System.out.println("ZombieEffectsTest: "+checks+" checks passed");
    }
}
