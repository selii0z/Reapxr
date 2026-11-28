package fr.reapxr.games.core;

import java.util.*;

/** Server-side domain model. One coordinator per Minecraft server. No world mutations here. */
public final class GameCoordinator {
    public enum Mode { ZOMBIES, BATTLE_ROYALE, DOMINATION, MATCH_A_MORT }
    public enum Phase { PREPARING, INTRO, RUNNING, FINISHING, CLEANUP, RECOVERY }
    public record Session(UUID id, Mode mode, Set<UUID> players, Phase phase) {
        public Session { players = Set.copyOf(players); }
    }
    private Session active;
    public synchronized Optional<Session> active() { return Optional.ofNullable(active); }
    public synchronized Session reserve(Mode mode, Set<UUID> players) {
        Objects.requireNonNull(mode); Objects.requireNonNull(players);
        if (players.isEmpty()) throw new IllegalArgumentException("No human players");
        if (active != null) throw new IllegalStateException("A game is already reserved");
        active = new Session(UUID.randomUUID(), mode, players, Phase.PREPARING);
        return active;
    }
    public synchronized Session advance(UUID id, Phase next) {
        Session s = require(id);
        boolean allowed = switch(s.phase()) {
            case PREPARING -> next == Phase.INTRO || next == Phase.CLEANUP || next == Phase.RECOVERY;
            case INTRO -> next == Phase.RUNNING || next == Phase.CLEANUP || next == Phase.RECOVERY;
            case RUNNING -> next == Phase.FINISHING || next == Phase.RECOVERY;
            case FINISHING -> next == Phase.CLEANUP || next == Phase.RECOVERY;
            case CLEANUP -> next == Phase.RECOVERY;
            case RECOVERY -> next == Phase.CLEANUP;
        };
        if (!allowed) throw new IllegalStateException(s.phase()+" -> "+next);
        return active = new Session(s.id(),s.mode(),s.players(),next);
    }
    /** Caller must verify player restoration and world cleanup; never release early. */
    public synchronized void releaseAfterCleanup(UUID id) {
        if(require(id).phase()!=Phase.CLEANUP) throw new IllegalStateException("Cleanup required");
        active=null;
    }
    private Session require(UUID id) {
        if(active==null || !active.id().equals(id)) throw new IllegalStateException("Stale session");
        return active;
    }
}
