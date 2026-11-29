package fr.reapxr.nativetest;

import fr.reapxr.games.zombies.ZombieArenaPlan.Chunk;
import fr.reapxr.games.zombies.ZombieChunkLease;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import java.io.IOException;
import java.util.Comparator;
import java.util.Set;
import java.util.UUID;

/** Test-only, nonpersistent NeoForge force-ticking tickets, including when no
 * player is in the arena. Never use vanilla persistent forceload flags. */
final class PvpChunkTickets {
    private static final TicketType<UUID> TYPE=TicketType.create("reapxr_pvp_trial",Comparator.<UUID>naturalOrder());
    private final ServerLevel level;
    private final ZombieChunkLease lease;
    PvpChunkTickets(ServerLevel level){
        this.level=level;
        lease=new ZombieChunkLease(new ZombieChunkLease.Port(){
            public void add(UUID id,Chunk c){level.getChunkSource().addRegionTicket(TYPE,new ChunkPos(c.x(),c.z()),2,id,true);}
            public boolean ready(Chunk c){return level.getChunk(c.x(),c.z())!=null;}
            public void remove(UUID id,Chunk c){level.getChunkSource().removeRegionTicket(TYPE,new ChunkPos(c.x(),c.z()),2,id,true);}
        });
    }
    private void thread(){if(!level.getServer().isSameThread())throw new IllegalStateException("Foreign trial thread");}
    boolean acquire(UUID id,Set<Chunk> chunks)throws IOException{thread();return lease.acquire(id,chunks);}
    boolean blocked(){thread();return lease.blocked();}
    void release(UUID id)throws IOException{thread();if(!lease.release(id))throw new IOException("PvP ticket release pending");}
}
