package fr.reapxr.games.core;
import java.util.*;
import static fr.reapxr.games.core.PhysicalMatchFrame.*;
import static fr.reapxr.games.core.ArenaDefinition.*;
public final class PhysicalMatchFrameTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    static void reject(Runnable r){try{r.run();throw new AssertionError("Expected rejection");}catch(IllegalArgumentException ex){check(true);}}
    public static void main(String[] args){
        var session=UUID.randomUUID();var foreign=UUID.randomUUID();var player=UUID.randomUUID();var bot=UUID.randomUUID();var owner=UUID.randomUUID();var body=UUID.randomUUID();var dead=UUID.randomUUID();var down=UUID.randomUUID();String dim="field:arena";
        var bounds=new Bounds(new Block(0,0,0),new Block(100,50,100));var map=new ArenaDefinition("test",Set.of(MapRotation.Variant.DOMINATION),1,2,bounds,List.of(new Block(1,1,1),new Block(2,1,1)),Map.of("A",new Zone(new Block(10,10,10),5),"B",new Zone(new Block(14,10,10),5),"C",new Zone(new Block(80,10,80),5)),Set.of(),Set.of(),Set.of());
        var roster=List.of(new Member(player,player,Kind.PLAYER,BotBrain.Life.ALIVE,50,100,0),new Member(bot,bot,Kind.BOT,BotBrain.Life.ALIVE,100,100,0),new Member(owner,body,Kind.BODY,BotBrain.Life.ALIVE,80,100,80),new Member(dead,dead,Kind.PLAYER,BotBrain.Life.INACTIVE,0,100,0),new Member(down,down,Kind.PLAYER,BotBrain.Life.DOWNED,40,100,0));
        var observations=List.of(new Observation(session,player,dim,new BotBrain.Pos(12.5,10.5,10.5)),new Observation(session,bot,dim,new BotBrain.Pos(14.5,10.5,10.5)),new Observation(session,body,dim,new BotBrain.Pos(80.5,10.5,80.5)),new Observation(session,dead,dim,new BotBrain.Pos(80.5,10.5,80.5)),new Observation(session,down,dim,new BotBrain.Pos(80.5,10.5,80.5)),new Observation(foreign,player,dim,new BotBrain.Pos(80,10,80)),new Observation(session,player,"other:world",new BotBrain.Pos(80,10,80)),new Observation(session,UUID.randomUUID(),dim,new BotBrain.Pos(80,10,80)));
        var f=project(session,dim,map,3,roster,observations);check(f.occupancy().equals(List.of(Set.of(player),Set.of(bot),Set.of())));check(f.positions().size()==4);check(f.positions().containsKey(owner));check(!f.positions().containsKey(body));check(!f.positions().containsKey(dead));check(f.positions().containsKey(down));check(f.positions().get(player).equals(new GasZone.Position(12.5,10.5)));
        var br=project(session,dim,map,0,roster,observations);check(br.occupancy().isEmpty());check(br.positions().equals(f.positions()));
        for(var pos:List.of(new BotBrain.Pos(-.01,10,10),new BotBrain.Pos(101,10,10),new BotBrain.Pos(10,51,10),new BotBrain.Pos(10,10,101),new BotBrain.Pos(10,-.01,10))){check(!inside(bounds,pos));check(project(session,dim,map,3,roster,List.of(new Observation(session,player,dim,pos))).positions().isEmpty());}
        check(inside(bounds,new BotBrain.Pos(100.99,50.99,100.99)));var high=project(session,dim,map,3,roster,List.of(new Observation(session,player,dim,new BotBrain.Pos(10.5,20,10.5))));check(high.occupancy().stream().allMatch(Set::isEmpty));check(high.positions().containsKey(player));
        reject(()->project(session,dim,map,3,roster,List.of(observations.getFirst(),observations.getFirst())));reject(()->project(session,dim,map,3,List.of(roster.getFirst(),roster.getFirst()),List.of()));reject(()->project(session,dim,map,2,roster,observations));reject(()->new Member(player,player,Kind.BODY,BotBrain.Life.ALIVE,100,100,0));reject(()->new Member(owner,body,Kind.PLAYER,BotBrain.Life.ALIVE,100,100,0));reject(()->new Member(player,player,Kind.PLAYER,BotBrain.Life.INACTIVE,50,100,0));
        check(roster.getFirst().nativeHealth(20)==10);check(roster.get(1).nativeHealth(20)==20);check(roster.get(3).nativeHealth(20)==1);check(roster.get(4).nativeHealth(20)==8);reject(()->roster.getFirst().nativeHealth(Float.NaN));
        for(int i=1;i<=100;i++){var m=new Member(player,player,Kind.PLAYER,BotBrain.Life.ALIVE,i,100,0);check(Math.abs(m.nativeHealth(20)-Math.max(1,i*.2))<.00001);}
        System.out.println("PASS: "+checks+" checks (physical match frame, identity, bounds, capture, model health)");
    }
}
