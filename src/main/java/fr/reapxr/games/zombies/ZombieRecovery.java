package fr.reapxr.games.zombies;

import fr.reapxr.games.core.SurvivalSnapshotStore;
import java.io.IOException;
import java.util.Objects;
import java.util.UUID;
import java.util.Arrays;

/** Server-thread coordinator. The native port must freeze inventory mutations throughout recovery. */
public final class ZombieRecovery {
    private final SurvivalSnapshotStore store;
    public ZombieRecovery(SurvivalSnapshotStore store){this.store=Objects.requireNonNull(store);}
    public interface Port {
        byte[] capture(UUID player) throws IOException;
        /** Idempotent: stop all game effects and clear temporary entities/items before restore. */
        void cleanup(UUID player,UUID session) throws IOException;
        void restore(UUID player,byte[] payload) throws IOException;
        void persist(UUID player) throws IOException;
        byte[] readPersisted(UUID player) throws IOException;
        /** Default for byte-exact ports; native NBT ports may verify semantic tags instead. */
        default void restoreVerified(UUID player,byte[] expected)throws IOException{
            restore(player,expected.clone());
            verify(expected,capture(player));
            persist(player);
            verify(expected,readPersisted(player));
            verify(expected,capture(player));
        }
    }
    /** Native port performs one verified, durable restore. Do not call the legacy split methods. */
    public interface VerifiedPort extends Port {
        @Override void restoreVerified(UUID player,byte[] expected)throws IOException;
        @Override default void restore(UUID player,byte[] payload)throws IOException{throw new IOException("Use verified restore");}
        @Override default void persist(UUID player)throws IOException{throw new IOException("Use verified restore");}
        @Override default byte[] readPersisted(UUID player)throws IOException{throw new IOException("Use verified restore");}
    }
    public void beforeEntry(UUID player,UUID session,Port port) throws IOException {
        store.saveBeforeEntry(new SurvivalSnapshotStore.Snapshot(player,session,port.capture(player)));
    }
    public boolean pending(UUID player) throws IOException {return store.hasPending(player);}
    /** A failed cleanup, write, or verification leaves the snapshot pending for retry. */
    public boolean recover(UUID player,UUID session,Port port) throws IOException {
        var snapshot=store.read(player);
        if(snapshot.isEmpty())return false;
        var s=snapshot.get();
        if(!s.session().equals(session))throw new IOException("Wrong session");
        byte[] expected=s.payload();
        port.cleanup(player,session);
        port.restoreVerified(player,expected.clone());
        store.acknowledgeRestored(player,session);
        return true;
    }
    private static void verify(byte[] expected,byte[] actual) throws IOException {
        if(!Arrays.equals(expected,actual))throw new IOException("Zombie inventory restore mismatch");
    }
}
