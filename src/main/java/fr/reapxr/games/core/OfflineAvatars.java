package fr.reapxr.games.core;

import java.io.IOException;
import java.util.*;

/** Server-only handoff leases. Arena replacements have separate identities and are not
 * admitted to combat until a trusted physical spawn and roster registration succeeds. BR bodies retain
 * their original model identity, but may never initiate actions while offline. */
final class OfflineAvatars {
    enum Kind { ARENA_RESERVATION, ROYALE_BODY }
    record Lease(UUID session, UUID player, UUID entity, Kind kind) {}
    interface Port {
        /** Atomically replace the disconnected entity with a stationary, non-lootable body.
         * False guarantees no entity was created. Exceptions require discard/recovery. */
        default boolean parkRoyaleBody(UUID session,UUID player,UUID entity,RoyaleMatch.View view)throws IOException{return false;}
        /** Replace the body with the authenticated player at its current state, no new kit.
         * False leaves the body intact and the player blocked. */
        default boolean resumeRoyaleBody(UUID session,UUID player,UUID entity,RoyaleMatch.View view)throws IOException{return false;}
        /** Project the authoritative life after damage/ticks. Eliminated bodies must cease to be targets. */
        default void projectRoyaleBody(UUID session,UUID player,UUID entity,RoyaleMatch.View view)throws IOException{}
        /** Idempotent removal of the exact lease, including partially created bodies.
         * Must prevent drops and revoke routing before returning. */
        default void discardRoyaleBody(UUID session,UUID player,UUID entity)throws IOException{throw new IOException("Body cleanup not implemented");}
    }
    private final UUID session;
    private final Set<UUID> humans,roster;
    private final Map<UUID,Lease> leases=new HashMap<>();
    private final Set<UUID> parked=new HashSet<>();
    private final Set<UUID> issued=new HashSet<>();
    OfflineAvatars(UUID session,Set<UUID> humans,Set<UUID> roster){this.session=Objects.requireNonNull(session);this.humans=Set.copyOf(humans);this.roster=Set.copyOf(roster);if(!roster.containsAll(humans))throw new IllegalArgumentException("Roster");}
    Optional<Lease> get(UUID player){return Optional.ofNullable(leases.get(player));}
    boolean body(UUID player){return parked.contains(player);}
    void reserve(UUID player,Kind kind){
        Objects.requireNonNull(kind);if(!humans.contains(player)||leases.containsKey(player))return;
        UUID entity;do{entity=UUID.randomUUID();}while(roster.contains(entity)||!issued.add(entity));
        leases.put(player,new Lease(session,player,entity,Objects.requireNonNull(kind)));
    }
    void park(UUID player,RoyaleMatch.View view,Port port)throws IOException{
        Lease l=leases.get(player);if(l==null||l.kind()!=Kind.ROYALE_BODY||parked.contains(player))return;
        if(!player.equals(view.fighter().id())||view.fighter().bot())throw new IllegalArgumentException("Foreign body");
        if(view.life()!=RoyaleMatch.Life.ALIVE&&view.life()!=RoyaleMatch.Life.DOWNED){leases.remove(player);return;}
        // Mark before external mutation so partial failure is recoverable. False means no side effects.
        parked.add(player);
        if(!port.parkRoyaleBody(session,player,l.entity(),view)){parked.remove(player);leases.remove(player);}
    }
    void project(UUID player,RoyaleMatch.View view,Port port)throws IOException{
        Lease l=leases.get(player);if(l==null||!parked.contains(player))return;
        if(!player.equals(view.fighter().id())||view.fighter().bot())throw new IllegalArgumentException("Foreign body");
        port.projectRoyaleBody(session,player,l.entity(),view);
    }
    boolean resume(UUID player,RoyaleMatch.View view,Port port)throws IOException{
        Lease l=leases.get(player);if(l==null||!parked.contains(player))return false;
        if(!player.equals(view.fighter().id())||view.fighter().bot())throw new IllegalArgumentException("Foreign body");
        if(!port.resumeRoyaleBody(session,player,l.entity(),view))return false;
        parked.remove(player);leases.remove(player);return true;
    }
    void discard(UUID player,Port port)throws IOException{
        Lease l=leases.get(player);if(l==null)return;
        if(parked.contains(player))port.discardRoyaleBody(session,player,l.entity());
        parked.remove(player);leases.remove(player);
    }
}
