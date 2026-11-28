package fr.reapxr.games.core;

import java.io.IOException;
import java.util.Objects;

/** A verified, durable restore is required before the snapshot owner may acknowledge it.
 * Call on the authoritative server thread, with inventory mutations frozen. */
public final class RestorationVerifier {
    private RestorationVerifier() {}
    public interface Port<T> {
        T readLive() throws IOException;
        void persist() throws IOException;
        T readPersisted() throws IOException;
    }
    public static <T> void verifyAndPersist(T expected, Port<T> port) throws IOException {
        Objects.requireNonNull(expected); Objects.requireNonNull(port);
        requireEqual(expected,port.readLive(),"live state before persistence");
        port.persist();
        requireEqual(expected,port.readPersisted(),"persisted state");
        requireEqual(expected,port.readLive(),"live state after persistence");
    }
    private static <T> void requireEqual(T expected,T actual,String stage) throws IOException {
        if(!expected.equals(actual)) throw new IOException("Restoration mismatch: "+stage);
    }
}
