package fr.reapxr.games.core;

import java.util.*;
import static fr.reapxr.games.core.DominationPoint.Team.*;
import static fr.reapxr.games.core.BotBrain.SiteKind.*;

public final class DominationBotSitesTest {
    private static void check(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args){
        var map=PvpTrialMaps.definitions().stream().filter(m->m.id().equals("trial-domination")).findFirst().orElseThrow();
        var neutral=new DominationPoint.State(null,null,0,false);
        var blue=new DominationPoint.State(BLUE,RED,.3,true);
        var red=new DominationPoint.State(RED,null,0,false);
        var states=List.of(neutral,blue,red);
        var a=DominationBotSites.forTeam(map,ArenaMatch.Side.BLUE,states);
        var b=DominationBotSites.forTeam(map,ArenaMatch.Side.RED,states);
        check(a.size()==3&&b.size()==3);
        check(a.get(0).kind()==CAPTURE&&b.get(0).kind()==CAPTURE);
        check(a.get(1).kind()==DEFEND&&b.get(1).kind()==CAPTURE);
        check(a.get(2).kind()==CAPTURE&&b.get(2).kind()==DEFEND);
        check(DominationBotSites.forTeam(map,ArenaMatch.Side.BLUE,List.of()).isEmpty());
        var all=DominationBotSites.forTeam(map,ArenaMatch.Side.BLUE,List.of(neutral,blue,red,neutral,red));
        check(all.size()==5&&all.get(4).id().equals("objective_E"));
        for(int i=0;i<5;i++){var center=map.objectives().get(String.valueOf((char)('A'+i))).center();check(all.get(i).pos().equals(new BotBrain.Pos(center.x()+.5,center.y(),center.z()+.5)));}
        try{DominationBotSites.forTeam(map,ArenaMatch.Side.BLUE,List.of(neutral));throw new AssertionError("Invalid count accepted");}catch(IllegalArgumentException expected){}
        var wrong=PvpTrialMaps.definitions().stream().filter(m->m.id().equals("trial-deathmatch")).findFirst().orElseThrow();
        try{DominationBotSites.forTeam(wrong,ArenaMatch.Side.BLUE,states);throw new AssertionError("Foreign map accepted");}catch(IllegalArgumentException expected){}
        System.out.println("DominationBotSitesTest: objective ownership and classic/large variants passed");
    }
}
