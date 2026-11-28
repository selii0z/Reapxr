package fr.reapxr.games.core;
import java.util.*;
import static fr.reapxr.games.core.PhysicalMatchFrame.*;
public final class PhysicalSessionAuthorityTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    static void reject(Runnable r){try{r.run();throw new AssertionError("Expected rejection");}catch(IllegalArgumentException ex){check(true);}}
    public static void main(String[] args){
        UUID s=UUID.randomUUID(),foreign=UUID.randomUUID(),p=UUID.randomUUID(),b=UUID.randomUUID(),owner=UUID.randomUUID(),body=UUID.randomUUID();String dim="field:arena";
        var human=new Member(p,p,Kind.PLAYER,BotBrain.Life.ALIVE,100,100,0);var bot=new Member(b,b,Kind.BOT,BotBrain.Life.ALIVE,100,100,0);var corpse=new Member(owner,body,Kind.BODY,BotBrain.Life.DOWNED,40,100,0);
        var roster=List.of(human,bot,corpse);var gate=new PhysicalSessionAuthority(s,dim,roster);
        var running=new GameCoordinator.Session(s,GameCoordinator.Mode.BATTLE_ROYALE,Set.of(p,owner),GameCoordinator.Phase.RUNNING);
        for(var m:roster){check(gate.member(m.entity()).orElseThrow().equals(m));check(gate.authorized(running,s,dim,m,m.entity(),m.kind(),m.fighter()));
            check(!gate.authorized(running,foreign,dim,m,m.entity(),m.kind(),m.fighter()));check(!gate.authorized(running,s,"other:world",m,m.entity(),m.kind(),m.fighter()));
            check(!gate.authorized(running,s,dim,m,foreign,m.kind(),m.fighter()));check(!gate.authorized(running,s,dim,m,m.entity(),m.kind(),null));check(!gate.authorized(running,s,dim,m,m.entity(),m.kind(),foreign));
            for(var k:Kind.values())if(k!=m.kind())check(!gate.authorized(running,s,dim,m,m.entity(),k,m.fighter()));
            for(var phase:GameCoordinator.Phase.values())if(phase!=GameCoordinator.Phase.RUNNING)check(!gate.authorized(new GameCoordinator.Session(s,running.mode(),running.players(),phase),s,dim,m,m.entity(),m.kind(),m.fighter()));
        }
        check(!gate.authorized(running,s,dim,new Member(p,p,Kind.PLAYER,BotBrain.Life.ALIVE,80,100,0),p,Kind.PLAYER,p));
        check(!gate.authorized(running,s,dim,human,null,Kind.PLAYER,p));check(!gate.authorized(null,s,dim,human,p,Kind.PLAYER,p));
        check(!gate.authorized(new GameCoordinator.Session(s,running.mode(),Set.of(b),running.phase()),s,dim,bot,b,Kind.BOT,b));
        check(!gate.authorized(new GameCoordinator.Session(s,running.mode(),Set.of(p),running.phase()),s,dim,corpse,body,Kind.BODY,owner));
        check(!gate.owns(new GameCoordinator.Session(s,GameCoordinator.Mode.ZOMBIES,Set.of(p),running.phase()),s,dim));
        check(!gate.authorized(new GameCoordinator.Session(s,GameCoordinator.Mode.DOMINATION,running.players(),running.phase()),s,dim,corpse,body,Kind.BODY,owner));
        check(!gate.owns(new GameCoordinator.Session(foreign,running.mode(),running.players(),running.phase()),s,dim));
        check(gate.member(owner).isEmpty());reject(()->new PhysicalSessionAuthority(s,dim,List.of(human,human)));
        for(var v:MapRotation.Variant.values())if(v!=MapRotation.Variant.ZOMBIES)check(PhysicalSessionAuthority.objectives(GamesLobby.Settings.quick(v))==switch(v){case DOMINATION->3;case GRANDE_DOMINATION->5;default->0;});
        System.out.println("PASS: "+checks+" checks (shared physical session authority)");
    }
}
