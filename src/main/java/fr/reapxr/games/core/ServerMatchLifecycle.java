package fr.reapxr.games.core;

import java.io.IOException;
import java.util.*;

/** Server thread only. WorldPort implementations must be idempotent on cleanup and
 * restore (replace, never add inventory); restore returns only after durable player save.
 * No Minecraft types here: the native adapter must implement and test the port. */
public final class ServerMatchLifecycle {
    public enum LoginDisposition { NORMAL, RESUMED, BLOCKED }
    public interface WorldPort {
        boolean legacyGameActive();
        byte[] capture(UUID player) throws IOException;
        void prepare(GameCoordinator.Session session) throws IOException;
        void enter(UUID player, UUID session) throws IOException;
        boolean restoreAndPersist(UUID player, byte[] snapshot) throws IOException;
        /** Stop all session-owned actions and asynchronous effects before any survival restore.
         * Idempotent on partial failure; never alter a player already restored. */
        default void quiesce(UUID session)throws IOException{}
        void cleanup(UUID session) throws IOException;
        void cleanupOrphans() throws IOException;
        /** Idempotent: restore the current match state, never the survival inventory. */
        default boolean resume(UUID player,UUID session)throws IOException{return false;}
        /** Idempotent: close the match participant, preserve earned XP, remove match avatar. */
        default void depart(UUID player,UUID session)throws IOException{throw new IOException("Departure adapter unavailable");}
    }
    private final Thread owner=Thread.currentThread();
    private final GameCoordinator games=new GameCoordinator();
    private final SurvivalSnapshotStore snapshots;
    private final WorldPort world;
    private boolean bootRecovered,quiesced;
    private UUID zombieReservation;
    private Set<UUID> zombieMembers=Set.of();
    private final Set<UUID> leaving=new HashSet<>(), departed=new HashSet<>(), captured=new HashSet<>();
    public ServerMatchLifecycle(SurvivalSnapshotStore snapshots,WorldPort world){this.snapshots=Objects.requireNonNull(snapshots);this.world=Objects.requireNonNull(world);}
    private void thread(){if(Thread.currentThread()!=owner)throw new IllegalStateException("Not server thread");}
    public Optional<GameCoordinator.Session> active(){thread();return games.active();}
    public boolean canStartLegacy(){thread();return bootRecovered&&zombieReservation==null&&games.active().isEmpty()&&!world.legacyGameActive();}
    /** Exclusive external Zombies lease: do not expose it as a PvP session. Same server thread. */
    public boolean reserveZombie(UUID session,Set<UUID> players)throws IOException {
        thread();Objects.requireNonNull(session);players=Set.copyOf(players);
        if(players.isEmpty()||players.size()>4||!canStartLegacy(players))return false;
        zombieReservation=session;zombieMembers=players;return true;
    }
    /** Exact lease and snapshot must both exist before the native Zombies gate may unlock equipment. */
    public boolean zombieEquipmentLease(UUID session,UUID player)throws IOException {
        thread();return bootRecovered&&session!=null&&session.equals(zombieReservation)&&zombieMembers.contains(player)
            &&snapshots.hasPending(player);
    }
    public boolean zombieReserved(){thread();return zombieReservation!=null;}
    /** Only the Zombies runtime calls this after its full physical cleanup and settlement. */
    public void releaseZombie(UUID session)throws IOException {
        thread();Objects.requireNonNull(session);
        if(!session.equals(zombieReservation))throw new IllegalStateException("Stale Zombies reservation");
        for(UUID p:zombieMembers)if(snapshots.hasPending(p))throw new IOException("Zombies recovery pending: "+p);
        zombieReservation=null;zombieMembers=Set.of();
    }
    /** Authorization for ordinary player-originated inventory actions, not trusted
     * restore/kit operations. The native caller must determine physical arena membership. */
    public EquipmentIsolation.State equipmentState(UUID player,UUID physicalSession,boolean militaryWorld)throws IOException{
        thread();Objects.requireNonNull(player);
        if(!bootRecovered||zombieMembers.contains(player))return EquipmentIsolation.State.LOCKED;
        boolean pending=snapshots.hasPending(player);
        var active=games.active().orElse(null);
        boolean member=active!=null&&active.players().contains(player)&&!departed.contains(player);
        if(!pending)return member||militaryWorld||physicalSession!=null?EquipmentIsolation.State.LOCKED:EquipmentIsolation.State.NORMAL;
        if(!member||leaving.contains(player)||!militaryWorld||!active.id().equals(physicalSession))return EquipmentIsolation.State.LOCKED;
        if(active.phase()!=GameCoordinator.Phase.RUNNING)return EquipmentIsolation.State.LOCKED;
        return captured.contains(player)?EquipmentIsolation.State.MATCH:EquipmentIsolation.State.LOCKED;
    }
    /** Legacy start must check the complete roster on the same server thread. */
    public boolean canStartLegacy(Set<UUID> players)throws IOException{
        thread();if(!canStartLegacy())return false;for(UUID p:players)if(snapshots.read(p).isPresent())return false;return true;
    }
    /** Must be called before allowing game starts. Offline restores can be retried on login.
     * Orphan cleanup must not remove any world needed for a restore. */
    public void recoverBoot()throws IOException{
        thread();if(games.active().isPresent()||zombieReserved())throw new IllegalStateException("Live session");
        bootRecovered=false;quiesced=false;leaving.clear();departed.clear();captured.clear();world.cleanupOrphans();
        for(UUID player:snapshots.pending())restore(player,null);
        bootRecovered=true;
    }
    public boolean recoverLogin(UUID player)throws IOException{
        thread();if(zombieMembers.contains(player))return false;var s=snapshots.read(player);if(s.isEmpty())return true;
        if(games.active().filter(g->g.id().equals(s.get().session())).isPresent()&&!departed.contains(player))return false;
        return restore(player,null);
    }
    /** Native login handler must deny normal world access if BLOCKED or an exception occurs. */
    public LoginDisposition admitLogin(UUID player)throws IOException{
        thread();if(!bootRecovered||zombieMembers.contains(player))return LoginDisposition.BLOCKED;
        var snapshot=snapshots.read(player);if(snapshot.isEmpty()){
            if(games.active().filter(g->g.players().contains(player)).isPresent()&&!departed.contains(player))return LoginDisposition.BLOCKED;
            return LoginDisposition.NORMAL;
        }
        var session=games.active().filter(g->g.id().equals(snapshot.get().session()));
        if(session.isEmpty()||departed.contains(player))return restore(player,null)?LoginDisposition.NORMAL:LoginDisposition.BLOCKED;
        var s=session.get();
        if(leaving.contains(player)||!s.players().contains(player))return LoginDisposition.BLOCKED;
        if(s.phase()!=GameCoordinator.Phase.RUNNING&&s.phase()!=GameCoordinator.Phase.INTRO)return LoginDisposition.BLOCKED;
        return world.resume(player,s.id())?LoginDisposition.RESUMED:LoginDisposition.BLOCKED;
    }
    /** Voluntary departure; model departure is committed before survival restoration. A failure
     * blocks reconnect until a retry or full cleanup. Offline restores stay pending. */
    public boolean leave(UUID id,UUID player)throws IOException{
        thread();var s=require(id);
        if(s.phase()!=GameCoordinator.Phase.RUNNING&&s.phase()!=GameCoordinator.Phase.INTRO)throw new IllegalStateException("Departure phase");
        if(!s.players().contains(player))throw new IllegalArgumentException("Not a participant");
        if(!departed.contains(player)){
            leaving.add(player);world.depart(player,id);departed.add(player);leaving.remove(player);
        }
        boolean restored=restore(player,id);
        if(departed.containsAll(s.players()))abort(id);
        return restored;
    }
    public GameCoordinator.Session prepare(GameCoordinator.Mode mode,Set<UUID> players)throws IOException{
        thread();if(!canStartLegacy())throw new IllegalStateException("Server unavailable");
        if(mode==GameCoordinator.Mode.ZOMBIES)throw new IllegalArgumentException("Legacy Zombies uses its own path");
        for(UUID p:players)if(snapshots.read(p).isPresent())throw new IOException("Unrestored player: "+p);
        var session=games.reserve(mode,players);quiesced=false;leaving.clear();departed.clear();captured.clear();
        try{
            // No mutation or teleportation until all durable snapshots are verified.
            for(UUID p:session.players().stream().sorted().toList()){snapshots.saveBeforeEntry(new SurvivalSnapshotStore.Snapshot(p,session.id(),world.capture(p)));captured.add(p);}
            world.prepare(session);
            for(UUID p:session.players().stream().sorted().toList())world.enter(p,session.id());
            return games.advance(session.id(),GameCoordinator.Phase.INTRO);
        }catch(IOException|RuntimeException failure){
            games.advance(session.id(),GameCoordinator.Phase.RECOVERY);
            try{cleanup(session.id());}catch(IOException|RuntimeException recovery){failure.addSuppressed(recovery);}throw failure;
        }
    }
    public void start(UUID id){thread();games.advance(id,GameCoordinator.Phase.RUNNING);}
    public void finish(UUID id)throws IOException{thread();games.advance(id,GameCoordinator.Phase.FINISHING);cleanup(id);}
    public void abort(UUID id)throws IOException{
        thread();var s=require(id);if(s.phase()!=GameCoordinator.Phase.RECOVERY&&s.phase()!=GameCoordinator.Phase.CLEANUP)games.advance(id,GameCoordinator.Phase.RECOVERY);cleanup(id);
    }
    private GameCoordinator.Session require(UUID id){var s=games.active().orElseThrow(()->new IllegalStateException("No session"));if(!s.id().equals(id))throw new IllegalStateException("Stale session");return s;}
    /** Offline snapshots remain pending on disk, preventing that player from starting again.
     * A native implementation must gate normal play on login until recovery succeeds. */
    public void cleanup(UUID id)throws IOException{
        thread();var s=require(id);if(s.phase()!=GameCoordinator.Phase.CLEANUP)games.advance(id,GameCoordinator.Phase.CLEANUP);
        // No restoration while native combat or delayed effects may still modify the player.
        if(!quiesced){world.quiesce(id);quiesced=true;}
        IOException failure=null;
        for(UUID p:s.players()){
            try{restore(p,id);}catch(IOException|RuntimeException e){
                if(failure==null)failure=new IOException("One or more player restorations failed");
                failure.addSuppressed(e);
            }
        }
        // Attempt every independent restoration, but retain the session on any failure.
        if(failure!=null)throw failure;
        world.cleanup(id);games.releaseAfterCleanup(id);quiesced=false;leaving.clear();departed.clear();captured.clear();
    }
    private boolean restore(UUID player,UUID expected)throws IOException{
        var s=snapshots.read(player);if(s.isEmpty())return true;
        if(expected!=null&&!expected.equals(s.get().session()))throw new IOException("Snapshot belongs to another session");
        if(!world.restoreAndPersist(player,s.get().payload()))return false;
        snapshots.acknowledgeRestored(player,s.get().session());captured.remove(player);return true;
    }
}
