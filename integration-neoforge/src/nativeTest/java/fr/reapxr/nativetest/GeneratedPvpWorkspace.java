package fr.reapxr.nativetest;

import fr.reapxr.games.core.*;
import net.minecraft.server.level.ServerLevel;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.UUID;

/** Test-only generated arena lease. No region files are copied or passed off as mounted
 * worlds. The fixed dimension stays loaded, and terrain is rebuilt on every acquisition. */
final class GeneratedPvpWorkspace implements ArenaSessionManager.Workspace {
    private final ServerLevel level;
    private final ArenaDefinition map;
    private final Path diagnosticPath;
    private UUID active;
    GeneratedPvpWorkspace(ServerLevel level,ArenaDefinition map,Path diagnosticPath){
        this.level=Objects.requireNonNull(level);this.map=Objects.requireNonNull(map);
        this.diagnosticPath=Objects.requireNonNull(diagnosticPath);
        if(!PvpTrialTerrain.DIMENSION.equals(level.dimension()))throw new IllegalArgumentException("Wrong trial dimension");
    }
    @Override public boolean available(ArenaDefinition definition){return map.equals(definition);}
    @Override public Path prepare(UUID id,ArenaDefinition definition)throws IOException{
        if(active!=null||!available(definition))throw new IOException("Trial terrain unavailable");
        active=Objects.requireNonNull(id);
        PvpTrialTerrain.prepare(level,map);
        return diagnosticPath.resolve(id.toString()); // identity only; no native world is mounted from this path
    }
    @Override public void cleanup(UUID id)throws IOException{
        if(active==null)return;
        if(!active.equals(id))throw new IOException("Foreign generated lease");
        // Offline participants retain snapshots, online participants must have left.
        if(!level.players().isEmpty())throw new IOException("Trial still occupied");
        active=null;
    }
    @Override public void cleanupOrphans()throws IOException{
        if(active!=null)throw new IOException("Live generated lease");
        // At boot no persistent workspace exists; player snapshots are recovered separately.
    }
}
