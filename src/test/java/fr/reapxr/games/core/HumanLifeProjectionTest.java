package fr.reapxr.games.core;
import java.util.*;
import static fr.reapxr.games.core.GameCoordinator.Mode.*;
import static fr.reapxr.games.core.BotBrain.Life.ALIVE;
import static fr.reapxr.games.core.BotBrain.Life.INACTIVE;
import static fr.reapxr.games.core.HumanLifeProjection.State.*;
public final class HumanLifeProjectionTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    static void reject(Runnable r){try{r.run();throw new AssertionError("Expected rejection");}catch(IllegalArgumentException ex){check(true);}}
    public static void main(String[] args){
        UUID s=UUID.randomUUID(),p=UUID.randomUUID();
        var live=new PhysicalMatchFrame.Member(p,p,PhysicalMatchFrame.Kind.PLAYER,ALIVE,80,100,0);
        var down=new PhysicalMatchFrame.Member(p,p,PhysicalMatchFrame.Kind.PLAYER,BotBrain.Life.DOWNED,30,100,0);
        var dead=new PhysicalMatchFrame.Member(p,p,PhysicalMatchFrame.Kind.PLAYER,INACTIVE,0,100,0);
        for(var mode:List.of(DOMINATION,MATCH_A_MORT,BATTLE_ROYALE)){
            var a=HumanLifeProjection.from(s,mode,live,false);check(a.state()==FIGHTING&&a.canFight()&&!a.spectator()&&!a.downed()&&!a.respawnReady());check(a.session().equals(s)&&a.fighter().equals(p)&&a.nativeHealth(20)==16);
            var b=HumanLifeProjection.from(s,mode,dead,false);check(b.spectator()&&!b.canFight()&&!b.respawnReady()&&b.nativeHealth(20)==1);check(b.state()==(mode==BATTLE_ROYALE?SPECTATOR:WAITING_RESPAWN));
            reject(()->HumanLifeProjection.from(s,mode,live,true));
            if(mode==BATTLE_ROYALE){var d=HumanLifeProjection.from(s,mode,down,false);check(d.downed()&&!d.canFight()&&!d.spectator()&&d.nativeHealth(20)==6);reject(()->HumanLifeProjection.from(s,mode,dead,true));}
            else{check(HumanLifeProjection.from(s,mode,dead,true).respawnReady());reject(()->HumanLifeProjection.from(s,mode,down,false));}
        }
        reject(()->HumanLifeProjection.from(s,ZOMBIES,live,false));reject(()->HumanLifeProjection.from(s,DOMINATION,new PhysicalMatchFrame.Member(p,p,PhysicalMatchFrame.Kind.BOT,ALIVE,100,100,0),false));reject(()->HumanLifeProjection.from(s,BATTLE_ROYALE,new PhysicalMatchFrame.Member(p,UUID.randomUUID(),PhysicalMatchFrame.Kind.BODY,ALIVE,100,100,0),false));
        reject(()->new HumanLifeProjection(s,p,FIGHTING,0,100,false));reject(()->new HumanLifeProjection(s,p,SPECTATOR,1,100,false));reject(()->new HumanLifeProjection(s,p,FIGHTING,101,100,false));reject(()->HumanLifeProjection.from(s,DOMINATION,live,false).nativeHealth(Float.NaN));
        System.out.println("PASS: "+checks+" checks (human life states, respawn readiness, BR downed/spectator)");
    }
}
