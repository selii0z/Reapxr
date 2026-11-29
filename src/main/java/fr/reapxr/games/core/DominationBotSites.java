package fr.reapxr.games.core;

import java.util.*;

/** Server-authored bot objectives. Ownership comes from the live domination model,
 * never from client markers or block colors. Native geometry is checked separately. */
public final class DominationBotSites {
    private DominationBotSites(){}
    public static List<BotBrain.Site> forTeam(ArenaDefinition map,ArenaMatch.Side side,List<DominationPoint.State> states){
        Objects.requireNonNull(map);Objects.requireNonNull(side);
        var copy=List.copyOf(states);
        if(copy.isEmpty())return List.of();
        if(copy.size()!=3&&copy.size()!=5)throw new IllegalArgumentException("Invalid domination objective count");
        var variant=copy.size()==3?MapRotation.Variant.DOMINATION:MapRotation.Variant.GRANDE_DOMINATION;
        if(!map.variants().contains(variant))throw new IllegalArgumentException("Wrong domination map");
        var team=DominationPoint.Team.valueOf(side.name());
        var result=new ArrayList<BotBrain.Site>();
        for(int i=0;i<copy.size();i++){
            String name=String.valueOf((char)('A'+i));
            var zone=Objects.requireNonNull(map.objectives().get(name),"Missing objective");
            var point=zone.center();
            var state=copy.get(i);
            var kind=state.owner()==team?BotBrain.SiteKind.DEFEND:BotBrain.SiteKind.CAPTURE;
            result.add(new BotBrain.Site("objective_"+name,kind,new BotBrain.Pos(point.x()+.5,point.y(),point.z()+.5),true));
        }
        return List.copyOf(result);
    }
}
