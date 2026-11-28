package fr.reapxr.games.core;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.Predicate;
import java.util.function.BooleanSupplier;
import static fr.reapxr.games.core.ArenaDefinition.*;

/** Server-thread authoring service. All requests must be routed on the server thread;
 * actor is the authenticated connection identity, never a UUID supplied by a client. */
public final class ArenaEditor {
    public enum Marker { SPAWN, CHEST, STATION, DOOR }
    public interface PhysicalValidator {
        /** Fail closed unless the staged template, geometry and marker blocks are verified. */
        void verify(ArenaDefinition definition) throws IOException;
    }
    public record Draft(UUID token, UUID owner, String id, long revision,
                        Set<MapRotation.Variant> variants, int min, int max, Bounds bounds,
                        List<Block> spawns, Map<String,Zone> objectives, Set<Block> chests,
                        Set<Block> stations, Set<Block> doors) {
        public Draft {
            variants=Set.copyOf(variants);spawns=List.copyOf(spawns);objectives=Map.copyOf(objectives);
            chests=Set.copyOf(chests);stations=Set.copyOf(stations);doors=Set.copyOf(doors);
        }
        public ArenaDefinition definition(){return new ArenaDefinition(id,variants,min,max,bounds,spawns,objectives,chests,stations,doors);}
    }
    private record Entry(Draft draft,ArenaDefinition original) {}
    private final ArenaManifestStore store;
    private final Predicate<UUID> administrators;
    private final BooleanSupplier idle;
    private final PhysicalValidator validator;
    private final Map<UUID,Entry> drafts=new HashMap<>();
    public ArenaEditor(ArenaManifestStore store,Predicate<UUID> administrators,BooleanSupplier idle,PhysicalValidator validator){
        this.store=Objects.requireNonNull(store);this.administrators=Objects.requireNonNull(administrators);
        this.idle=Objects.requireNonNull(idle);this.validator=Objects.requireNonNull(validator);
    }
    private void authorize(UUID actor){if(actor==null||!administrators.test(actor))throw new SecurityException("Administrator required");}
    public List<ArenaDefinition> catalog(UUID actor)throws IOException{authorize(actor);return store.list();}
    public Optional<Draft> current(UUID actor){authorize(actor);return Optional.ofNullable(drafts.get(actor)).map(Entry::draft);}
    public Draft open(UUID actor,String id)throws IOException{
        authorize(actor);ArenaManifestStore.validateId(id);
        if(drafts.containsKey(actor))throw new IllegalStateException("Close existing draft first");
        var original=store.find(id).orElse(null);UUID token=UUID.randomUUID();
        var d=original==null?new Draft(token,actor,id,0,Set.of(),2,2,null,List.of(),Map.of(),Set.of(),Set.of(),Set.of()):
            new Draft(token,actor,id,0,original.variants(),original.min(),original.max(),original.bounds(),original.spawns(),original.objectives(),original.chests(),original.stations(),original.doors());
        drafts.put(actor,new Entry(d,original));return d;
    }
    private Entry require(UUID actor,UUID token,long revision){authorize(actor);var e=drafts.get(actor);if(e==null||!e.draft.token.equals(token)||e.draft.revision!=revision)throw new IllegalStateException("Stale or foreign draft");return e;}
    private Draft replace(Entry e,Set<MapRotation.Variant> variants,int min,int max,Bounds bounds,List<Block> spawns,Map<String,Zone> objectives,Set<Block> chests,Set<Block> stations,Set<Block> doors){
        var old=e.draft;var d=new Draft(old.token,old.owner,old.id,Math.incrementExact(old.revision),variants,min,max,bounds,spawns,objectives,chests,stations,doors);
        drafts.put(old.owner,new Entry(d,e.original));return d;
    }
    public Draft configure(UUID actor,UUID token,long rev,Set<MapRotation.Variant> variants,int min,int max,Bounds bounds){
        var e=require(actor,token,rev);var d=e.draft;Objects.requireNonNull(bounds);variants=Set.copyOf(variants);
        if(variants.isEmpty()||variants.contains(MapRotation.Variant.ZOMBIES)||min<1||max<min||max>100||max>64&&variants.stream().anyMatch(v->v!=MapRotation.Variant.BR))throw new IllegalArgumentException("Invalid arena configuration");
        // Do not silently discard existing markers when a bound is resized; validate at publication.
        return replace(e,variants,min,max,bounds,d.spawns,d.objectives,d.chests,d.stations,d.doors);
    }
    public Draft marker(UUID actor,UUID token,long rev,Marker marker,Block pos,boolean add){
        var e=require(actor,token,rev);var d=e.draft;Objects.requireNonNull(marker);Objects.requireNonNull(pos);
        if(add&&(d.bounds==null||!d.bounds.contains(pos)||marker==Marker.SPAWN&&pos.y()>=d.bounds.max().y()))throw new IllegalArgumentException("Marker outside arena");
        var spawns=new ArrayList<>(d.spawns);var chests=new HashSet<>(d.chests);var stations=new HashSet<>(d.stations);var doors=new HashSet<>(d.doors);
        Collection<Block> target=switch(marker){case SPAWN->spawns;case CHEST->chests;case STATION->stations;case DOOR->doors;};
        if(add){if(target.contains(pos))throw new IllegalArgumentException("Duplicate marker");if(spawns.size()+chests.size()+stations.size()+doors.size()>=5000)throw new IllegalArgumentException("Marker limit");
            if(marker!=Marker.SPAWN&&(chests.contains(pos)||stations.contains(pos)||doors.contains(pos)))throw new IllegalArgumentException("Interaction already registered");target.add(pos);
        }else if(!target.remove(pos))throw new IllegalArgumentException("Marker not found");
        return replace(e,d.variants,d.min,d.max,d.bounds,spawns,d.objectives,chests,stations,doors);
    }
    public Draft objective(UUID actor,UUID token,long rev,String name,Zone zone){
        var e=require(actor,token,rev);var d=e.draft;if(!Set.of("A","B","C","D","E").contains(name))throw new IllegalArgumentException("Invalid objective");
        var objectives=new HashMap<>(d.objectives);
        if(zone==null){if(objectives.remove(name)==null)throw new IllegalArgumentException("Objective missing");}
        else{var p=zone.center();int r=zone.radius();if(d.bounds==null||!d.bounds.contains(p)||!d.bounds.contains(new Block(p.x()-r,p.y(),p.z()-r))||!d.bounds.contains(new Block(p.x()+r,p.y(),p.z()+r)))throw new IllegalArgumentException("Objective outside arena");objectives.put(name,zone);}
        return replace(e,d.variants,d.min,d.max,d.bounds,d.spawns,objectives,d.chests,d.stations,d.doors);
    }
    public List<String> issues(UUID actor,UUID token,long rev){var d=require(actor,token,rev).draft;var issues=new ArrayList<String>();
        if(d.bounds==null)issues.add("Limites manquantes");if(d.variants.isEmpty())issues.add("Mode manquant");if(d.spawns.size()<d.max)issues.add("Points de réapparition insuffisants");
        if(d.variants.contains(MapRotation.Variant.DOMINATION)||d.variants.contains(MapRotation.Variant.GRANDE_DOMINATION))for(String key:List.of("A","B","C"))if(!d.objectives.containsKey(key))issues.add("Objectif "+key+" manquant");
        if(d.variants.contains(MapRotation.Variant.GRANDE_DOMINATION))for(String key:List.of("D","E"))if(!d.objectives.containsKey(key))issues.add("Objectif "+key+" manquant");
        if(d.variants.contains(MapRotation.Variant.BR)){if(d.chests.isEmpty())issues.add("Coffres manquants");if(d.stations.isEmpty())issues.add("Stations manquantes");}
        if(issues.isEmpty())try{d.definition();}catch(IllegalArgumentException ex){issues.add(ex.getMessage());}return List.copyOf(issues);
    }
    public ArenaDefinition publish(UUID actor,UUID token,long rev)throws IOException{
        var e=require(actor,token,rev);if(!idle.getAsBoolean())throw new IllegalStateException("Partie active");
        var errors=issues(actor,token,rev);if(!errors.isEmpty())throw new IllegalArgumentException(String.join("; ",errors));
        var def=e.draft.definition();validator.verify(def); // mandatory native check; never infer readiness from file existence
        authorize(actor);if(!idle.getAsBoolean())throw new IllegalStateException("Partie active");
        store.publish(def,e.original);drafts.remove(actor);return def;
    }
    public void discard(UUID actor,UUID token,long rev){require(actor,token,rev);drafts.remove(actor);}
    /** Called by server lifecycle on logout, including a player whose permissions were revoked. */
    public void disconnect(UUID actor){drafts.remove(actor);}
}
