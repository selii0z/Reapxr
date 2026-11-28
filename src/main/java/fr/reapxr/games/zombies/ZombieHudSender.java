package fr.reapxr.games.zombies;
import java.util.*;
/** One sender for the lifetime of a server, shared by every run. Global monotonic sequence
 * is also monotonic on each connection. Never reset on match close or reuse a sequence after failure. */
public final class ZombieHudSender {
    private long sequence;
    public ZombieHudWire.Packet next(UUID session,UUID player,Optional<ZombieHud.View> view){
        Objects.requireNonNull(view);sequence=Math.incrementExact(sequence);
        return new ZombieHudWire.Packet(sequence,session,player,view.orElse(null));
    }
}
