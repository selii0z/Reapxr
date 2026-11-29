package fr.reapxr.games.core;

import java.io.IOException;
import java.util.*;
import java.util.random.RandomGenerator;

/** Server-thread bridge between map selection, disposable workspace and arena protection.
 * Loader must verify physical spawns/blocks, actual dimension, and world unload before activation. */
public final class ArenaSessionManager {
    public record Active(UUID session,ArenaDefinition map,MapRotation.Variant variant,Set<UUID> members,boolean running){public Active{members=Set.copyOf(members);}}
    /** Trusted server terrain ownership. Production uses ArenaWorkspace; generated
     * test terrain may use a separate implementation that never copies imported worlds. */
    public interface Workspace {
        boolean available(ArenaDefinition map);
        java.nio.file.Path prepare(UUID id,ArenaDefinition map)throws IOException;
        void cleanup(UUID id)throws IOException;
        void cleanupOrphans()throws IOException;
    }
    private final Workspace workspace;
    private final MapRotation rotation=new MapRotation();
    private Map<String,ArenaDefinition> maps;
    private final String dimension;
    private Active active;
    private UUID preparing;
    public ArenaSessionManager(Workspace workspace,String dimension,Collection<ArenaDefinition> definitions){
        this.workspace=Objects.requireNonNull(workspace);if(dimension==null||dimension.isBlank())throw new IllegalArgumentException("Dimension required");this.dimension=dimension;
        replaceDefinitions(definitions);
    }
    /** Reload the published catalog between games, preserving rotation history. */
    public void replaceDefinitions(Collection<ArenaDefinition> definitions){
        if(active!=null||preparing!=null)throw new IllegalStateException("Arena reserved");
        Map<String,ArenaDefinition> m=new LinkedHashMap<>();for(var def:definitions)if(m.putIfAbsent(def.id(),def)!=null)throw new IllegalArgumentException("Duplicate map");maps=Collections.unmodifiableMap(m);
    }
    public boolean idle(){return active==null&&preparing==null;}
    public Optional<Active> active(){return Optional.ofNullable(active);}
    public List<MapRotation.Arena> catalog(){return maps.values().stream().map(m->m.rotationEntry(workspace.available(m))).toList();}
    public Active prepare(GameCoordinator.Session session,MapRotation.Variant variant,int fighters,Set<String> featured,RandomGenerator random)throws IOException{
        return prepare(session,variant,fighters,featured,random,null);
    }
    public Active prepare(GameCoordinator.Session session,MapRotation.Variant variant,int fighters,Set<String> featured,RandomGenerator random,String mapId)throws IOException{
        if(active!=null||preparing!=null)throw new IllegalStateException("Arena reserved");
        if(session.phase()!=GameCoordinator.Phase.PREPARING||fighters<session.players().size()||!compatible(session.mode(),variant))throw new IllegalArgumentException("Session settings incompatible");
        if(variant==MapRotation.Variant.BR&&!Set.of(16,32,64,100).contains(fighters))throw new IllegalArgumentException("Unsupported BR format");
        if((variant==MapRotation.Variant.TEAM||variant==MapRotation.Variant.DOMINATION||variant==MapRotation.Variant.GRANDE_DOMINATION)&&fighters%2!=0)throw new IllegalArgumentException("Team format requires even roster");
        GamesLobby.validateMapId(mapId);
        var available=catalog();
        var selected=mapId==null?rotation.select(variant,fighters,available,featured,random):available.stream()
                .filter(a->a.id().equals(mapId)&&a.available()&&a.variants().contains(variant)&&fighters>=a.min()&&fighters<=a.max())
                .findFirst().orElseThrow(()->new IllegalStateException("Selected map unavailable"));
        var map=maps.get(selected.id());
        preparing=session.id();workspace.prepare(session.id(),map);active=new Active(session.id(),map,variant,session.players(),false);preparing=null;return active;
    }
    private static boolean compatible(GameCoordinator.Mode mode,MapRotation.Variant variant){return switch(mode){case ZOMBIES->false;case BATTLE_ROYALE->variant==MapRotation.Variant.BR;case DOMINATION->variant==MapRotation.Variant.DOMINATION||variant==MapRotation.Variant.GRANDE_DOMINATION;case MATCH_A_MORT->variant==MapRotation.Variant.INDIVIDUAL||variant==MapRotation.Variant.TEAM;};}
    private Active require(UUID session){if(active==null||!active.session.equals(session))throw new IllegalStateException("Stale arena");return active;}
    public void start(UUID session){var a=require(session);if(a.running)throw new IllegalStateException("Already running");rotation.markPlayed(a.variant,a.map.rotationEntry(true));active=new Active(a.session,a.map,a.variant,a.members,true);}
    /** Only after restoration is durably complete, so outgoing player stays guarded during transfer. */
    public void releasePlayer(UUID session,UUID player){var a=require(session);var members=new HashSet<>(a.members);members.remove(player);active=new Active(a.session,a.map,a.variant,members,a.running);}
    public void freeze(UUID session){var a=require(session);active=new Active(a.session,a.map,a.variant,a.members,false);}
    public boolean allowed(ArenaProtection.Context c,ArenaProtection.Action action){
        if(active==null)return !dimension.equals(c.dimension());
        return new ArenaProtection(dimension,active.map,active.members).allowed(c,action,active.running);
    }
    public boolean allowsWorldMutation(String targetDimension){return !dimension.equals(targetDimension);}
    public boolean allowsEntry(String targetDimension,UUID player){return !dimension.equals(targetDimension)||(active!=null&&active.members.contains(player));}
    public void cleanup(UUID session)throws IOException{
        if(active!=null)freeze(session);else if(preparing!=null&&!preparing.equals(session))throw new IllegalStateException("Stale preparation");
        workspace.cleanup(session);active=null;preparing=null;
    }
    public void cleanupOrphans()throws IOException{if(active!=null||preparing!=null)throw new IllegalStateException("Active arena");workspace.cleanupOrphans();}
}
