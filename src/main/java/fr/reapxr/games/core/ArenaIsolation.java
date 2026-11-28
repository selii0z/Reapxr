package fr.reapxr.games.core;

import java.util.*;

/** Fail-closed gate independent from map lifetime. Keep protected humans until their
 * survival restoration is persisted, even if an arena has not been mounted or is unloading. */
public final class ArenaIsolation {
    private final String dimension;
    private final Set<UUID> protectedPlayers=new HashSet<>();
    private final Set<UUID> released=new HashSet<>();
    private ArenaProtection rules;
    private boolean running;
    public ArenaIsolation(String dimension){if(dimension==null||dimension.isBlank())throw new IllegalArgumentException();this.dimension=dimension;}
    public void protect(UUID id){protectedPlayers.add(Objects.requireNonNull(id));released.remove(id);}
    public void restored(UUID id){protectedPlayers.remove(id);released.add(id);}
    public void mount(ArenaDefinition map,Set<UUID> members){if(rules!=null)throw new IllegalStateException("Arena mounted");rules=new ArenaProtection(dimension,map,members);released.clear();running=false;}
    public void start(){if(rules==null)throw new IllegalStateException("No arena");running=true;}
    public void freeze(){running=false;}
    public void unmount(){if(running)throw new IllegalStateException("Freeze first");rules=null;}
    public boolean scoped(UUID actor,String world){return dimension.equals(world)||(actor!=null&&protectedPlayers.contains(actor));}
    public boolean allow(UUID actor,String world,ArenaDefinition.Block pos,ArenaProtection.Action action){
        if(!scoped(actor,world))return true;
        if(!dimension.equals(world)||rules==null||!running||released.contains(actor))return false;
        // Items must not cross inventory boundaries through ordinary native pickup/drop.
        if(action==ArenaProtection.Action.DROP||action==ArenaProtection.Action.PICKUP)return false;
        return rules.allowed(new ArenaProtection.Context(world,pos,actor),action,true);
    }
    public boolean allowWorldMutation(String world){return !dimension.equals(world);}
    public boolean allowVanillaDamage(UUID actor,String sourceWorld,UUID target,String targetWorld){return !scoped(actor,sourceWorld)&&!scoped(target,targetWorld);}
}
