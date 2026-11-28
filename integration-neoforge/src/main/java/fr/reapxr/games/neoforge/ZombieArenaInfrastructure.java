package fr.reapxr.games.neoforge;

import fr.reapxr.games.zombies.ZombieArenaPlan;
import net.minecraft.server.level.ServerPlayer;
import java.io.IOException;
import java.util.*;

/** Candidate adapter composition. Shared tickets instance per dimension; runtime must retain it
 * and retry failed rollbacks even if a session failed before admission. Not registered. */
public final class ZombieArenaInfrastructure implements ZombieMinecraftArena.Infrastructure {
    public interface Cleanup { void clear(UUID session)throws IOException; }
    private final ZombieChunkTickets tickets;
    private final MinecraftModSlotRegistry slots;
    private final Cleanup cleanup;
    public ZombieArenaInfrastructure(ZombieChunkTickets tickets,MinecraftModSlotRegistry slots,Cleanup cleanup){this.tickets=Objects.requireNonNull(tickets);this.slots=Objects.requireNonNull(slots);this.cleanup=Objects.requireNonNull(cleanup);}
    public boolean acquire(UUID session,Set<ZombieArenaPlan.Chunk> chunks)throws IOException{return tickets.acquire(session,chunks);}
    public void clear(UUID session)throws IOException{cleanup.clear(session);}
    public void release(UUID session)throws IOException{tickets.release(session);}
    public void isolateSlots(ServerPlayer p)throws IOException{slots.isolate(p);}
    public void cleanupSlots(ServerPlayer p)throws IOException{slots.isolate(p);}
}
