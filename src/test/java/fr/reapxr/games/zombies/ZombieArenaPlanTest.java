package fr.reapxr.games.zombies;
import fr.reapxr.games.core.ArenaDefinition.Block;
import fr.reapxr.games.core.ArenaDefinition.Bounds;
import java.util.*;

public final class ZombieArenaPlanTest {
    private static int checks;
    private static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    private static void reject(Runnable r){checks++;try{r.run();throw new AssertionError("accepted invalid geometry");}catch(IllegalArgumentException|NullPointerException expected){}}
    private static Block p(int x,int y,int z){return new Block(x,y,z);}
    private static Bounds b(int x,int y,int z,int a,int c,int d){return new Bounds(p(x,y,z),p(a,c,d));}
    public static void main(String[] args){
        var all=b(-32,0,-16,31,20,31);var field=b(-32,0,-16,15,20,31);var shop=b(16,0,-16,31,20,31);
        var entry=new ArrayList<>(List.of(p(-10,2,0),p(-8,2,0),p(-6,2,0),p(-4,2,0)));
        var safe=List.of(p(18,2,0),p(20,2,0),p(22,2,0),p(24,2,0));var enemies=List.of(p(0,2,0),p(2,2,0));
        var plan=new ZombieArenaPlan(all,field,shop,entry,safe,enemies);
        entry.clear();check(plan.entry().size()==4);check(plan.chunks().size()==12);check(plan.chunks().contains(new ZombieArenaPlan.Chunk(-2,-1)));check(plan.chunks().contains(new ZombieArenaPlan.Chunk(1,1)));
        for(int x=-35;x<=35;x++)for(int z=-18;z<=33;z++){
            var expected=x>=-32&&x<=31&&z>=-16&&z<=31?(x<16?ZombieSession.Presence.ARENA:ZombieSession.Presence.SHOP):ZombieSession.Presence.ABSENT;
            check(plan.zone(p(x,2,z),p(x,3,z))==expected);
        }
        check(plan.zone(p(15,2,0),p(16,3,0))==ZombieSession.Presence.ABSENT);
        check(plan.zone(p(0,20,0),p(0,21,0))==ZombieSession.Presence.ABSENT);
        check(plan.zone(null,p(0,1,0))==ZombieSession.Presence.ABSENT);
        var players=List.of(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());
        for(int n=1;n<=4;n++){var roster=plan.roster(players.subList(0,n));check(roster.size()==n);for(int i=0;i<n;i++){check(roster.get(players.get(i))==i);check(plan.destination(i,false).equals(plan.entry().get(i)));check(plan.destination(i,true).equals(safe.get(i)));}}
        reject(()->plan.roster(List.of()));reject(()->plan.roster(List.of(players.getFirst(),players.getFirst())));reject(()->plan.roster(List.of(players.get(0),players.get(1),players.get(2),players.get(3),UUID.randomUUID())));
        reject(()->new ZombieArenaPlan(all,field,field,plan.entry(),safe,enemies));
        reject(()->new ZombieArenaPlan(all,field,b(16,0,-16,32,20,31),plan.entry(),safe,enemies));
        reject(()->new ZombieArenaPlan(all,field,shop,plan.entry().subList(0,3),safe,enemies));
        reject(()->new ZombieArenaPlan(all,field,shop,plan.entry(),safe,List.of(plan.entry().getFirst())));
        reject(()->new ZombieArenaPlan(all,field,shop,plan.entry(),safe,List.of(p(0,0,0))));
        reject(()->new ZombieArenaPlan(all,field,shop,plan.entry(),safe,List.of(p(0,20,0))));
        reject(()->new ZombieArenaPlan(all,field,shop,plan.entry(),safe,List.of(p(18,2,0))));
        reject(()->new ZombieArenaPlan(b(-1000,0,-1000,1000,20,1000),field,shop,plan.entry(),safe,enemies));
        System.out.println("ZombieArenaPlanTest: "+checks+" checks passed");
    }
}
