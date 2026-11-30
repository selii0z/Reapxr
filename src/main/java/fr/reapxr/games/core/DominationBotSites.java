package fr.reapxr.games.core;

import java.util.*;

/** Server-authored bot objectives. Ownership comes from the live domination model,
 * never from client markers or block colors. Native geometry is checked separately. */
public final class DominationBotSites {
    private DominationBotSites(){}
    /** Stable, distributed standing destinations wholly within the capture sphere.
     * Center remains a fallback for small zones or blocked positions. */
    public static List<BotBrain.Pos> standingSlots(ArenaDefinition.Zone zone,UUID actor){
        Objects.requireNonNull(zone);Objects.requireNonNull(actor);
        var p=zone.center();var center=new BotBrain.Pos(p.x()+.5,p.y(),p.z()+.5);
        int step=Math.min(3,(int)Math.floor((zone.radius()-.75)/Math.sqrt(2)));
        if(step<1)return List.of(center);
        int[][] offsets={{1,0},{1,1},{0,1},{-1,1},{-1,0},{-1,-1},{0,-1},{1,-1}};
        int first=Math.floorMod(actor.hashCode(),offsets.length);
        var slots=new ArrayList<BotBrain.Pos>();
        for(int i=0;i<offsets.length;i++){
            var o=offsets[(first+i)%offsets.length];
            slots.add(new BotBrain.Pos(center.x()+o[0]*step,center.y(),center.z()+o[1]*step));
        }
        slots.add(center);return List.copyOf(slots);
    }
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
