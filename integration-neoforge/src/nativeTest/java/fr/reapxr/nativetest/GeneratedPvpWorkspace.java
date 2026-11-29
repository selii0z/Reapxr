package fr.reapxr.nativetest;

import fr.reapxr.games.core.*;

import fr.reapxr.games.zombies.ZombieArenaPlan;
import java.util.HashSet;
import java.util.TreeSet;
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
    private final PvpChunkTickets tickets;
    private final PvpChunkTickets warmTickets;
    private final UUID warmOwner=UUID.randomUUID();
    private boolean warming;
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
        tickets=new PvpChunkTickets(level);
        warmTickets=new PvpChunkTickets(level);
    }
    private java.util.Set<ZombieArenaPlan.Chunk> chunks(){
        var chunks=new HashSet<ZombieArenaPlan.Chunk>();
        var min=map.bounds().min();var max=map.bounds().max();
        // Entity-ticking chunks require a surrounding FULL neighborhood. Load a
        // two-chunk halo explicitly instead of relying on asynchronous generation.
        for(int x=Math.floorDiv(min.x(),16)-2;x<=Math.floorDiv(max.x(),16)+2;x++)
            for(int z=Math.floorDiv(min.z(),16)-2;z<=Math.floorDiv(max.z(),16)+2;z++)
                chunks.add(new ZombieArenaPlan.Chunk(x,z));
        return java.util.Set.copyOf(chunks);
    }
    /** Keep the test dimension warm before entity deployment. FULL terrain alone does
     * not establish entity-ticking visibility in the same server tick. */
    void warm()throws IOException{
        if(warming||active!=null)throw new IOException("Trial warmup already reserved");
        warming=true;
        if(!warmTickets.acquire(warmOwner,chunks()))throw new IOException("PvP warmup unavailable");
    }
    boolean ready(){
        return warming&&level.getServer().isSameThread()&&map.spawns().stream().allMatch(p->
            level.isPositionEntityTicking(PvpTrialTerrain.pos(p)));
    }
    String readiness(){
        long loaded=map.spawns().stream().filter(p->level.hasChunkAt(PvpTrialTerrain.pos(p))).count();
        long ticking=map.spawns().stream().filter(p->level.isPositionEntityTicking(PvpTrialTerrain.pos(p))).count();
        var missing=new TreeSet<String>();
        for(var p:map.spawns())if(!level.isPositionEntityTicking(PvpTrialTerrain.pos(p)))
            missing.add(Math.floorDiv(p.x(),16)+":"+Math.floorDiv(p.z(),16));
        return "loaded="+loaded+"/"+map.spawns().size()+", entity-ticking="+ticking+", missing chunks="+missing;
    }
    void closeWarmup()throws IOException{
        if(!warming)return;
        if(active!=null)throw new IOException("Trial still reserved");
        if(warmTickets.blocked())warmTickets.release(warmOwner);
        warming=false;
    }
    @Override public boolean available(ArenaDefinition definition){return map.equals(definition)&&ready();}
    @Override public Path prepare(UUID id,ArenaDefinition definition)throws IOException{
        if(active!=null||!available(definition))throw new IOException("Trial terrain unavailable or entity chunks not ready");
        active=Objects.requireNonNull(id);
        if(!tickets.acquire(id,chunks()))throw new IOException("PvP chunk lease unavailable");
        if(gameTest)PvpTrialTerrain.prepareGameTest(level,map);else PvpTrialTerrain.prepare(level,map);
        return diagnosticPath.resolve(id.toString()); // identity only; no native world is mounted from this path
    }
    @Override public void cleanup(UUID id)throws IOException{
        if(active==null)return;
        if(!active.equals(id))throw new IOException("Foreign generated lease");
        // Offline participants retain snapshots, online participants must have left.
        if(!level.players().isEmpty())throw new IOException("Trial still occupied");
        if(tickets.blocked())tickets.release(id);
        active=null;
    }
    @Override public void cleanupOrphans()throws IOException{
        if(active!=null)throw new IOException("Live generated lease");
        // At boot no persistent workspace exists; player snapshots are recovered separately.
    }
}
