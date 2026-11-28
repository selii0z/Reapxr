package fr.reapxr.games.core;
import java.util.*;
import static fr.reapxr.games.core.ArenaEffects.WorldAction.*;
import static fr.reapxr.games.core.BotBrain.Pos;
public final class ArenaProjectilesTest {
    static int checks;
    static void check(boolean b){if(!b)throw new AssertionError("check "+(checks+1));checks++;}
    static ArenaEffects.Command cmd(ArenaEffects.WorldAction a){return new ArenaEffects.Command(UUID.randomUUID(),a,UUID.randomUUID(),1000);}
    public static void main(String[] args)throws Exception{
        var id=UUID.randomUUID();var other=UUID.randomUUID();var bounds=new ArenaDefinition.Bounds(new ArenaDefinition.Block(-20,0,-20),new ArenaDefinition.Block(20,30,20));
        var p=new ArenaProjectiles(id,bounds);var origin=new Pos(0,10,0);var motion=new Pos(.5,0,0);var c=cmd(FRAG);
        check(!p.launch(other,0,c,origin,motion,4,false));check(!p.launch(id,0,cmd(C4),origin,motion,4,false));check(!p.launch(id,0,c,new Pos(21,10,0),motion,4,false));check(!p.launch(id,0,c,origin,new Pos(3,0,0),4,false));
        check(p.launch(id,0,c,origin,motion,4,false));check(!p.launch(id,0,c,origin,motion,4,false));check(p.tick(other,1,(a,b)->ArenaProjectiles.Contact.CLEAR,t->true).isEmpty());
        check(p.tick(id,1,(a,b)->ArenaProjectiles.Contact.CLEAR,t->true).isEmpty());check(p.flights().getFirst().position().equals(new Pos(.5,10,0)));check(p.tick(id,1,(a,b)->ArenaProjectiles.Contact.CLEAR,t->true).isEmpty());
        check(p.tick(id,2,(a,b)->ArenaProjectiles.Contact.BLOCKED,t->true).isEmpty());check(p.flights().getFirst().resting());check(p.tick(id,3,(a,b)->{throw new AssertionError();},t->true).isEmpty());var impact=p.tick(id,4,(a,b)->{throw new AssertionError();},t->true);check(impact.size()==1&&impact.getFirst().reason()==ArenaProjectiles.End.TIMER);check(p.flights().isEmpty());
        check(p.launch(id,4,cmd(MOLOTOV),origin,motion,4,true));check(p.tick(id,5,(a,b)->ArenaProjectiles.Contact.BLOCKED,t->true).getFirst().reason()==ArenaProjectiles.End.CONTACT);
        check(p.launch(id,5,cmd(SMOKE),origin,motion,4,false));check(p.tick(id,6,(a,b)->ArenaProjectiles.Contact.UNAVAILABLE,t->true).isEmpty());check(p.flights().isEmpty());
        check(p.launch(id,6,cmd(FRAG),new Pos(20.8,10,0),motion,4,false));check(p.tick(id,7,(a,b)->{throw new AssertionError();},t->true).isEmpty());check(p.flights().isEmpty());
        check(p.launch(id,7,cmd(FRAG),origin,motion,4,false));check(p.tick(id,8,(a,b)->{throw new AssertionError();},t->false).isEmpty());check(p.flights().isEmpty());
        for(int i=0;i<64;i++)check(p.launch(id,8,cmd(SMOKE),origin,motion,4,false));check(!p.launch(id,8,cmd(SMOKE),origin,motion,4,false));p.close();check(p.flights().isEmpty());check(!p.launch(id,9,cmd(SMOKE),origin,motion,4,false));
        var smoke=new SpatialCombatCues(id,bounds);var at=new ArenaDefinition.Block(0,10,0);smoke.resolved(id,10,at,SMOKE);
        for(int t=10;t<210;t++){check(smoke.obscures(id,t,new Pos(-8,10.5,.5),new Pos(8,10.5,.5)));check(!smoke.obscures(id,t,new Pos(-8,15,.5),new Pos(8,15,.5)));check(!smoke.obscures(other,t,origin,origin));}
        check(!smoke.obscures(id,210,origin,origin));check(!smoke.obscures(id,9,origin,origin));smoke.close();check(!smoke.obscures(id,11,origin,origin));
        System.out.println("PASS: "+checks+" checks (virtual flights, collision, bounds, expiration, smoke visibility)");
    }
}
