package fr.reapxr.games.core;
import java.util.*;

/** Server-authorized arena minimap data, separate from ally markers. */
public record ArenaIntel(boolean jammed, boolean advanced, List<GasZone.Position> radar,
                         List<GasZone.Position> heartbeat) {
    public static final ArenaIntel NONE=new ArenaIntel(false,false,List.of(),List.of());
    public ArenaIntel {
        radar=List.copyOf(radar); heartbeat=List.copyOf(heartbeat);
        if(radar.size()>64||heartbeat.size()>64||jammed&&(advanced||!radar.isEmpty()))
            throw new IllegalArgumentException("Invalid arena intel");
    }
    static List<GasZone.Position> project(Set<UUID> permitted,Map<UUID,GasZone.Position> frame){
        return permitted.stream().sorted().map(frame::get).filter(Objects::nonNull).toList();
    }
    static Set<UUID> nearby(UUID actor,Map<UUID,GasZone.Position> frame,Set<UUID> known){
        var origin=frame.get(actor);
        if(origin==null)return Set.of();
        var out=new HashSet<UUID>();
        for(var id:known){var p=frame.get(id);if(p!=null&&!id.equals(actor)&&origin.distance(p)<=32)out.add(id);}
        return Set.copyOf(out);
    }
    record Scan(int deaths,long until,List<GasZone.Position> positions){
        Scan{positions=List.copyOf(positions);}
        List<GasZone.Position> view(int life,long tick){return life==deaths&&tick<until?positions:List.of();}
    }
}
