package fr.reapxr.games.zombies;

import java.util.*;

/** Server-thread bridge between a single run and its isolated physical arena.
 * Ports must not re-enter this bridge. UNKNOWN never authorizes a replacement. */
public final class ZombieSpawnBridge {
    public enum Presence { LIVE, ABSENT, UNKNOWN }
    public record Identity(UUID session,String world,UUID entity,long token) {
        public Identity { Objects.requireNonNull(session);Objects.requireNonNull(world);Objects.requireNonNull(entity);if(token<=0)throw new IllegalArgumentException("token"); }
    }
    public interface Port {
        /** Create exactly the specified identity; false or exception may leave an entity requiring cleanup. */
        boolean spawn(Identity id,ZombieRun.Spawn spawn);
        Presence presence(Identity id);
        /** True only when the exact owned entity is confirmed absent. Never remove foreign entities. */
        boolean remove(Identity id);
    }
    private final ZombieRun run;
    private final UUID session;
    private final String world;
    private final Port port;
    private final Map<UUID,Identity> live=new LinkedHashMap<>();
    private Identity unconfirmed;
    private boolean closed,busy;
    public ZombieSpawnBridge(ZombieRun run,UUID session,String world,Port port){
        this.run=Objects.requireNonNull(run);this.session=Objects.requireNonNull(session);this.world=Objects.requireNonNull(world);this.port=Objects.requireNonNull(port);
    }
    private boolean matches(Identity id){return id!=null&&session.equals(id.session())&&world.equals(id.world());}
    private Presence probe(Identity id){try{return Objects.requireNonNullElse(port.presence(id),Presence.UNKNOWN);}catch(RuntimeException|LinkageError ex){return Presence.UNKNOWN;}}
    private boolean remove(Identity id){try{return port.remove(id)&&probe(id)==Presence.ABSENT;}catch(RuntimeException|LinkageError ex){return false;}}
    /** At most one creation per call. Call on the server thread, at the runtime's spawn cadence. */
    public boolean step(){
        if(closed||busy)return false;busy=true;
        try {
            if(unconfirmed!=null){if(!remove(unconfirmed))return false;unconfirmed=null;}
            for(var id:List.copyOf(live.values())){
                if(!run.ownsZombie(id.entity(),id.token())){if(!remove(id))return false;live.remove(id.entity());}
                else if(probe(id)==Presence.ABSENT){if(!remove(id))return false;run.lost(id.entity(),id.token());live.remove(id.entity());}
            }
            var req=run.requestSpawn().orElse(null);if(req==null)return false;
            var id=new Identity(session,world,UUID.randomUUID(),req.token());unconfirmed=id;
            boolean created;
            try{created=port.spawn(id,req);}catch(RuntimeException|LinkageError ex){created=false;}
            if(!created||probe(id)!=Presence.LIVE||!run.confirmSpawn(req,id.entity())){if(remove(id))unconfirmed=null;return false;}
            live.put(id.entity(),id);unconfirmed=null;return true;
        }finally{busy=false;}
    }
    /** Native caller authenticates the death event and killer from actual entities, not a packet. */
    public boolean death(Identity id,UUID killer){
        if(closed||busy||!matches(id)||!id.equals(live.get(id.entity())))return false;busy=true;
        try{if(!run.death(id.entity(),id.token(),killer))return false; // keep identity until the corpse is physically removed
            return true;
        }finally{busy=false;}
    }
    public Optional<Identity> identity(UUID entity){var id=live.get(entity);return !closed&&id!=null&&run.ownsZombie(entity,id.token())?Optional.of(id):Optional.empty();}
    /** Retry on subsequent server ticks until all owned entities are confirmed absent. */
    public boolean close(){
        if(busy)return false;closed=true;busy=true;
        try{if(unconfirmed!=null&&remove(unconfirmed))unconfirmed=null;
            for(var id:List.copyOf(live.values()))if(remove(id))live.remove(id.entity());
            return unconfirmed==null&&live.isEmpty();
        }finally{busy=false;}
    }
}
