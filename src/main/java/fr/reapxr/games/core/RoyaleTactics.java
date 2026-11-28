package fr.reapxr.games.core;

import java.util.*;
import static fr.reapxr.games.core.ArenaDefinition.Block;

/** Server-owned, match-local team markers. No client-reported enemy position is trusted. */
public final class RoyaleTactics {
    public enum Kind { DESTINATION, LOOT, ENEMY }
    public record Ping(UUID owner,Kind kind,Block location,long expiresAt) {
        public Ping {Objects.requireNonNull(owner);Objects.requireNonNull(kind);Objects.requireNonNull(location);if(expiresAt<0)throw new IllegalArgumentException("Expiry");}
    }
    public record Radar(UUID enemy,GasZone.Position position) {
        public Radar {Objects.requireNonNull(enemy);Objects.requireNonNull(position);}
    }
    public record View(long tick,List<Ping> pings,List<Radar> radar,long radarTicks) {
        public View {if(tick<0||radarTicks<0)throw new IllegalArgumentException("Tick");pings=List.copyOf(pings);radar=List.copyOf(radar);}
    }
    private final RoyaleMatch match;
    private final ArenaDefinition.Bounds bounds;
    private final Map<UUID,Ping> pings=new HashMap<>();
    private final Map<UUID,Long> last=new HashMap<>();
    private final Map<Integer,Long> uav=new HashMap<>();
    public RoyaleTactics(RoyaleMatch match,ArenaDefinition.Bounds bounds){this.match=Objects.requireNonNull(match);this.bounds=Objects.requireNonNull(bounds);}
    private RoyaleMatch.View fighter(UUID id){return match.scores().stream().filter(x->x.fighter().id().equals(id)).findFirst().orElse(null);}
    private boolean alive(RoyaleMatch.View v){return v!=null&&v.life()==RoyaleMatch.Life.ALIVE;}
    /** verified is supplied by the native port, not the incoming packet. */
    public boolean ping(UUID id,Kind kind,Block block,boolean verified){
        var v=fighter(id);long t=match.elapsed();
        if(match.status()!=RoyaleMatch.Status.RUNNING||!alive(v)||kind==null||block==null||!bounds.contains(block)||!verified||t-last.getOrDefault(id,-20L)<20)return false;
        last.put(id,t);pings.put(id,new Ping(id,kind,block,t+200));return true;
    }
    /** Only after a successful authoritative UAV purchase. */
    void activateUav(UUID buyer){var v=fighter(buyer);if(match.status()!=RoyaleMatch.Status.RUNNING||!alive(v))throw new IllegalStateException("UAV buyer");uav.put(v.fighter().team(),match.elapsed()+600);}
    public View view(UUID viewer){
        var v=fighter(viewer);long t=match.elapsed();
        if(match.status()!=RoyaleMatch.Status.RUNNING||v==null||v.fighter().bot()||v.life()==RoyaleMatch.Life.LEFT)throw new IllegalArgumentException("Not a participant");
        int team=v.fighter().team();long duration=Math.max(0,uav.getOrDefault(team,0L)-t);
        var allowed=pings.values().stream().filter(p->{var f=fighter(p.owner());return p.expiresAt()>t&&alive(f)&&f.fighter().team()==team;}).sorted(Comparator.comparing(Ping::owner)).toList();
        // Eliminated spectators receive team pings, not enemy radar; no enemy data without active UAV.
        if(v.life()==RoyaleMatch.Life.ELIMINATED)duration=0;
        List<Radar> radar=duration==0?List.of():match.scores().stream().filter(f->alive(f)&&f.fighter().team()!=team).map(f->new Radar(f.fighter().id(),match.position(f.fighter().id()))).sorted(Comparator.comparing(Radar::enemy)).toList();
        return new View(t,allowed,radar,duration);
    }
}
