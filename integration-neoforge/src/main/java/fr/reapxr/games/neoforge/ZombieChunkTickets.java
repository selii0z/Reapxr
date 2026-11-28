package fr.reapxr.games.neoforge;

import fr.reapxr.games.zombies.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import java.io.IOException;
import java.util.*;

/** Native candidate, not compiled. One instance per ServerLevel. Runtime must retry failed rollback
 * before accepting any new arena, and keep it alive until release succeeds. No forced-chunk flags. */
public final class ZombieChunkTickets {
    private static final TicketType<UUID> TYPE=TicketType.create("reapxr_zombies",Comparator.<UUID>naturalOrder());
    private final ServerLevel level;
    private final ZombieChunkLease lease;
    public ZombieChunkTickets(ServerLevel level){
        this.level=Objects.requireNonNull(level);
        lease=new ZombieChunkLease(new ZombieChunkLease.Port(){
            public void add(UUID owner,ZombieArenaPlan.Chunk c){level.getChunkSource().addRegionTicket(TYPE,new ChunkPos(c.x(),c.z()),2,owner);}
            public boolean ready(ZombieArenaPlan.Chunk c){return level.getChunk(c.x(),c.z())!=null;}
            public void remove(UUID owner,ZombieArenaPlan.Chunk c){level.getChunkSource().removeRegionTicket(TYPE,new ChunkPos(c.x(),c.z()),2,owner);}
        });
    }
    private void thread(){if(!level.getServer().isSameThread())throw new IllegalStateException("Not server thread");}
    public boolean acquire(UUID session,Set<ZombieArenaPlan.Chunk> chunks)throws IOException{thread();return lease.acquire(session,chunks);}
    public void release(UUID session)throws IOException{thread();if(!lease.release(session))throw new IOException("Ticket release pending or foreign owner");}
    public boolean retry(){thread();return lease.retry();}
    public boolean blocked(){thread();return lease.blocked();}
}
