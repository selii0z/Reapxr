package fr.reapxr.nativetest;

import fr.reapxr.games.core.*;
import fr.reapxr.games.neoforge.ZombieChunkTickets;
import fr.reapxr.games.zombies.ZombieArenaPlan;
import java.util.HashSet;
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
    // Reuse the already validated chunk lease adapter; trial server modes are mutually exclusive.
    private final ZombieChunkTickets tickets;
    private final boolean gameTest;
    GeneratedPvpWorkspace(ServerLevel level,ArenaDefinition map,Path diagnosticPath){
        this(level,map,diagnosticPath,false);
    }
    static GeneratedPvpWorkspace forGameTest(ServerLevel level,ArenaDefinition map,Path path){
        if(!(level.getServer() instanceof net.minecraft.gametest.framework.GameTestServer)
                ||!net.minecraft.world.level.Level.NETHER.equals(level.dimension()))
            throw new IllegalArgumentException("Not a disposable GameTest dimension");
        return new GeneratedPvpWorkspace(level,map,path,true);
    }
    private GeneratedPvpWorkspace(ServerLevel level,ArenaDefinition map,Path diagnosticPath,boolean gameTest){
        this.level=Objects.requireNonNull(level);this.map=Objects.requireNonNull(map);
        this.diagnosticPath=Objects.requireNonNull(diagnosticPath);this.gameTest=gameTest;
        if(!gameTest&&!PvpTrialTerrain.DIMENSION.equals(level.dimension()))throw new IllegalArgumentException("Wrong trial dimension");
        tickets=new ZombieChunkTickets(level);
    }
    @Override public boolean available(ArenaDefinition definition){return map.equals(definition);}
    @Override public Path prepare(UUID id,ArenaDefinition definition)throws IOException{
        if(active!=null||!available(definition))throw new IOException("Trial terrain unavailable");
        active=Objects.requireNonNull(id);
        var chunks=new HashSet<ZombieArenaPlan.Chunk>();
        var min=map.bounds().min();var max=map.bounds().max();
        for(int x=Math.floorDiv(min.x(),16);x<=Math.floorDiv(max.x(),16);x++)
            for(int z=Math.floorDiv(min.z(),16);z<=Math.floorDiv(max.z(),16);z++)
                chunks.add(new ZombieArenaPlan.Chunk(x,z));
        if(!tickets.acquire(id,chunks))throw new IOException("PvP chunk lease unavailable");
        if(gameTest)PvpTrialTerrain.prepareGameTest(level,map);else PvpTrialTerrain.prepare(level,map);
        return diagnosticPath.resolve(id.toString()); // identity only; no native world is mounted from this path
    }
    @Override public void cleanup(UUID id)throws IOException{
        if(active==null)return;
        if(!active.equals(id))throw new IOException("Foreign generated lease");
        // Offline participants retain snapshots, online participants must have left.
        if(!level.players().isEmpty())throw new IOException("Trial still occupied");
        tickets.release(id);
        active=null;
    }
    @Override public void cleanupOrphans()throws IOException{
        if(active!=null)throw new IOException("Live generated lease");
        // At boot no persistent workspace exists; player snapshots are recovered separately.
    }
}
