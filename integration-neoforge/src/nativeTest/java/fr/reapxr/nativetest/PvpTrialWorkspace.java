package fr.reapxr.nativetest;

import fr.reapxr.games.core.ArenaDefinition;
import fr.reapxr.games.core.ArenaSessionManager;
import fr.reapxr.games.core.PvpTrialMaps;
import fr.reapxr.games.neoforge.MinecraftPvpTrialTerrain;
import fr.reapxr.games.neoforge.ZombieChunkTickets;
import fr.reapxr.games.zombies.ZombieArenaPlan;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** Disposable native test dimension only. The normal template-copy workspace is unchanged.
 * The manager cannot publish a map before its chunks and generated terrain are verified.
 * Keep the reservation through failures until cleanup confirms that all players left. */
final class PvpTrialWorkspace implements ArenaSessionManager.Workspace {
    private final ServerLevel level;
    private final ZombieChunkTickets tickets;
    private UUID owner;
    private ArenaDefinition map;
    private boolean ready,boot,fullLease,cleared;
    PvpTrialWorkspace(ServerLevel level){
        this.level=Objects.requireNonNull(level);
        if(!"reapxr_native_tests:pvp_trial".equals(level.dimension().location().toString()))
            throw new IllegalArgumentException("Only the disposable PvP dimension");
        tickets=new ZombieChunkTickets(level);
    }
    private void scope()throws IOException{
        if(!level.getServer().isSameThread()||!level.players().isEmpty())
            throw new IOException("Wrong thread or occupied PvP dimension");
    }
    private static Set<ZombieArenaPlan.Chunk> chunks(ArenaDefinition map){
        var b=map.bounds();var result=new HashSet<ZombieArenaPlan.Chunk>();
        for(int x=Math.floorDiv(b.min().x(),16);x<=Math.floorDiv(b.max().x(),16);x++)
            for(int z=Math.floorDiv(b.min().z(),16);z<=Math.floorDiv(b.max().z(),16);z++)
                result.add(new ZombieArenaPlan.Chunk(x,z));
        return Set.copyOf(result);
    }
    public boolean available(ArenaDefinition candidate){
        return ready&&PvpTrialMaps.definitions().contains(candidate);
    }
    public boolean idle(){return owner==null&&!tickets.blocked();}
    private void clearMap()throws IOException{
        scope();
        for(var c:chunks(map))if(!level.areEntitiesLoaded(ChunkPos.asLong(c.x(),c.z()))||!level.isPositionEntityTicking(new BlockPos(c.x()*16,64,c.z()*16)))throw new IOException("Arena entity chunks not ready");
        var b=map.bounds();var found=new ArrayList<Entity>();
        for(var e:level.getAllEntities()){
            var p=e.blockPosition();
            if(p.getX()>=b.min().x()&&p.getX()<=b.max().x()&&p.getZ()>=b.min().z()&&p.getZ()<=b.max().z()){
                if(e instanceof Player)throw new IOException("Player still in trial arena");
                found.add(e);
            }
        }
        // Only this disposable dimension's selected arena; never the survival world.
        for(var e:found){e.discard();if(!e.isRemoved())throw new IOException("Arena entity removal failed");}
    }
    private void claim(UUID id,ArenaDefinition selected)throws IOException{
        scope();Objects.requireNonNull(id);
        if(!idle()||!PvpTrialMaps.definitions().contains(selected))throw new IOException("Trial workspace unavailable");
        owner=id;map=selected;fullLease=false;cleared=false;
        try{
            if(!tickets.acquire(id,chunks(selected)))throw new IOException("Arena chunks unavailable");
            fullLease=true;clearMap();
            MinecraftPvpTrialTerrain.prepareMap(level,selected);
        }catch(IOException|RuntimeException ex){
            try{cleanup(id);}catch(IOException|RuntimeException recovery){ex.addSuppressed(recovery);}
            throw ex;
        }
    }
    public void mount(UUID id,ArenaDefinition selected)throws IOException{
        if(!available(selected)||boot)throw new IOException("Trial boot recovery incomplete");
        claim(id,selected);
    }
    public void cleanup(UUID id)throws IOException{
        Objects.requireNonNull(id);
        if(owner==null){if(tickets.blocked())throw new IOException("Unowned ticket recovery");return;}
        if(!owner.equals(id))throw new IllegalStateException("Foreign trial session");
        scope();
        if(fullLease&&!cleared){clearMap();cleared=true;}
        if(tickets.blocked())tickets.release(id);
        if(tickets.blocked())throw new IOException("Chunk release pending");
        owner=null;map=null;fullLease=false;cleared=false;
    }
    public void cleanupOrphans()throws IOException{
        scope();
        if(owner!=null){
            if(!boot)throw new IOException("Live trial reservation");
            cleanup(owner);
        }
        ready=false;boot=true;
        try{
            for(var selected:PvpTrialMaps.definitions()){
                var id=UUID.randomUUID();
                claim(id,selected);cleanup(id);
            }
            ready=true;
        }finally{if(owner==null)boot=false;}
    }
}
