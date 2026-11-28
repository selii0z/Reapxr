package fr.reapxr.games.core;

import java.io.IOException;
import java.util.*;

/** Server-thread bridge for stationary BR bodies. The model, not native damage, owns life. */
public final class RoyaleBodyBridge<E> {
    public record Lease(UUID session, UUID owner, UUID entity) {
        public Lease { Objects.requireNonNull(session); Objects.requireNonNull(owner); Objects.requireNonNull(entity); if(owner.equals(entity))throw new IllegalArgumentException("Identity"); }
    }
    public record Projection(RoyaleMatch.Life life,int health,int armor) {
        public Projection { Objects.requireNonNull(life); if(health<0||health>100||armor<0||armor>150)throw new IllegalArgumentException("Body state"); }
        public boolean active(){return life==RoyaleMatch.Life.ALIVE||life==RoyaleMatch.Life.DOWNED;}
        public float nativeHealth(float max){if(!Float.isFinite(max)||max<=0)throw new IllegalArgumentException("Max health");return Math.max(1f,Math.min(max,max*health/100f));}
    }
    public interface World<E> {
        /** Empty means no side effects; if an exception occurs the exact lease must be removable. */
        Optional<E> create(Lease lease,Projection projection)throws IOException;
        boolean valid(Lease lease,E entity);
        /** Presence check independent of bounds, used to confirm native removal. */
        default boolean present(Lease lease,E entity){return valid(lease,entity);}
        void project(Lease lease,E entity,Projection projection)throws IOException;
        /** False leaves the body and player unchanged; true consumes the body and restores the
         * authenticated player, or puts the eliminated player in spectator mode, without a kit. */
        boolean resume(Lease lease,Optional<E> body,Projection projection)throws IOException;
        /** Remove even partially created bodies by exact lease, no drops. Idempotent. */
        void discard(Lease lease)throws IOException;
    }
    private static final class Entry<E>{final Lease lease; E entity; boolean routable; Entry(Lease lease){this.lease=lease;}}
    private final UUID session; private final World<E> world; private final Map<UUID,Entry<E>> owners=new HashMap<>();
    private final Set<UUID> issued=new HashSet<>(); private final Thread thread=Thread.currentThread();
    public RoyaleBodyBridge(UUID session,World<E> world){this.session=Objects.requireNonNull(session);this.world=Objects.requireNonNull(world);}
    private void check(UUID s){if(Thread.currentThread()!=thread)throw new IllegalStateException("Not server thread");if(!session.equals(s))throw new IllegalArgumentException("Foreign session");}
    private static Projection state(UUID p,RoyaleMatch.View view){if(!p.equals(view.fighter().id())||view.fighter().bot())throw new IllegalArgumentException("Foreign fighter");return new Projection(view.life(),view.health(),view.armor());}
    private Entry<E> entry(UUID s,UUID p,UUID id){check(s);var e=owners.get(p);if(e==null||!e.lease.entity().equals(id))throw new IllegalArgumentException("Foreign lease");return e;}
    public boolean park(UUID s,UUID p,UUID id,RoyaleMatch.View view)throws IOException{
        check(s);var projection=state(p,view);if(!projection.active())return false;
        if(owners.containsKey(p)||issued.contains(id))throw new IllegalArgumentException("Duplicate body");
        var e=new Entry<E>(new Lease(s,p,id));issued.add(id);owners.put(p,e);
        var body=world.create(e.lease,projection);if(body.isEmpty()){owners.remove(p);return false;}
        e.entity=body.get();if(!world.valid(e.lease,e.entity))throw new IOException("Body identity unconfirmed");
        world.project(e.lease,e.entity,projection);e.routable=true;return true;
    }
    public void project(UUID s,UUID p,UUID id,RoyaleMatch.View view)throws IOException{
        var e=entry(s,p,id);var projection=state(p,view);e.routable=false;
        if(!projection.active()){if(e.entity!=null){world.discard(e.lease);e.entity=null;}return;}
        if(e.entity==null||!world.valid(e.lease,e.entity))throw new IOException("Missing live body");
        world.project(e.lease,e.entity,projection);e.routable=true;
    }
    public Optional<UUID> owner(UUID s,UUID id){check(s);return owners.values().stream().filter(e->e.routable&&e.lease.entity().equals(id)&&world.valid(e.lease,e.entity)).map(e->e.lease.owner()).findFirst();}
    public boolean resume(UUID s,UUID p,UUID id,RoyaleMatch.View view)throws IOException{
        var e=entry(s,p,id);var projection=state(p,view);project(s,p,id,view);boolean was=e.routable;e.routable=false;
        if(!world.resume(e.lease,Optional.ofNullable(e.entity),projection)){e.routable=was;return false;}
        if(e.entity!=null&&world.present(e.lease,e.entity))throw new IOException("Body still present after resume");
        owners.remove(p);return true;
    }
    public void discard(UUID s,UUID p,UUID id)throws IOException{
        check(s);var e=owners.get(p);if(e==null)return;if(!e.lease.entity().equals(id))throw new IllegalArgumentException("Foreign lease");
        e.routable=false;world.discard(e.lease);owners.remove(p);
    }
}
