package fr.reapxr.games.core;

import java.util.*;

/** Pure authorization policy; all mutation hooks must call it, not just player break/place events.
 * The native adapter must independently reject teleport/commands, containers and cross-boundary items. */
public final class ArenaProtection {
    public enum Action { BREAK, PLACE, EXPLOSION_BLOCK, FIRE_SPREAD, PISTON, FLUID, MOB_GRIEF, DOOR, CHEST, STATION, OTHER_INTERACTION, DROP, PICKUP }
    public record Context(String dimension, ArenaDefinition.Block pos, UUID player) {public Context{Objects.requireNonNull(dimension);Objects.requireNonNull(pos);}}
    private final String dimension;
    private final ArenaDefinition map;
    private final Set<UUID> members;
    public ArenaProtection(String dimension,ArenaDefinition map,Set<UUID> members){if(dimension==null||dimension.isBlank())throw new IllegalArgumentException();this.dimension=dimension;this.map=Objects.requireNonNull(map);this.members=Set.copyOf(members);}
    public boolean allowed(Context c,Action action,boolean running){
        Objects.requireNonNull(action);if(!dimension.equals(c.dimension))return c.player==null||!members.contains(c.player);
        if(!running||c.player==null||!members.contains(c.player)||!map.bounds().contains(c.pos))return false;
        return switch(action){case DOOR -> map.doors().contains(c.pos);case CHEST -> map.chests().contains(c.pos);case STATION -> map.stations().contains(c.pos);case DROP,PICKUP -> true;default -> false;};
    }
    /** World changes without a player (explosions, fire, fluid, etc.) must be denied in the arena. */
    public boolean allowsWorldMutation(String targetDimension){return !dimension.equals(targetDimension);}
    public boolean allowsEntry(String targetDimension,UUID player){return !dimension.equals(targetDimension)||members.contains(player);}
}
