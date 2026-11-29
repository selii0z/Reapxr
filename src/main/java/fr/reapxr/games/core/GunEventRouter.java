package fr.reapxr.games.core;

import java.io.IOException;
import java.time.LocalDate;
import java.util.*;
import static fr.reapxr.games.core.MilitaryCombatEvents.*;

/** Trusted server events only. Caller cancels native Pre damage BEFORE invoking hit
 * for a scoped event. A failed operation requires match recovery, never vanilla fallback.
 * Model owns game HP; native world must project that HP and suppress duplicate damage. */
public final class GunEventRouter {
    public interface Port {
        boolean running();
        boolean alive(UUID actor);
        /** Downed BR fighters may be targets, but never shooters. */
        default boolean targetable(UUID victim){return alive(victim);}
        Gun gunForHit(UUID actor,String gun);
        boolean defending(UUID actor,UUID victim);
        void notices(List<Notice> notices);
        default void enemyGunElimination(UUID actor,String gun)throws IOException {}
    }
    private final Thread owner=Thread.currentThread();
    private final Set<UUID> roster;private final String world;private final Port port;private final ArmoryCatalog catalogue;
    private final ArenaCombatBridge arena;private final RoyaleCombatBridge royale;
    private final Map<UUID,Set<UUID>> projectileTargets=new HashMap<>();private long tick=-1;
    public GunEventRouter(Set<UUID> roster,String world,Port port,ArmoryCatalog catalogue,ArenaCombatBridge arena,RoyaleCombatBridge royale){
        this.roster=new HashSet<>(roster);this.world=Objects.requireNonNull(world);this.port=Objects.requireNonNull(port);this.catalogue=Objects.requireNonNull(catalogue);this.arena=arena;this.royale=royale;
        if(roster.size()<2||world.isBlank()||(arena==null)==(royale==null))throw new IllegalArgumentException("Invalid combat scope");
    }
    private void thread(){if(Thread.currentThread()!=owner)throw new IllegalStateException("Not server thread");}
    void addReplacement(UUID id){thread();if(arena==null||!arena.replacement(id)||!roster.add(id))throw new IllegalArgumentException("Replacement router");}
    void removeReplacement(UUID id){thread();roster.remove(id);}
    public boolean scoped(UUID id,String dimension){thread();return (id!=null&&roster.contains(id))||world.equals(dimension);}
    public boolean intercept(UUID attacker,String attackerWorld,UUID target,String targetWorld){thread();return scoped(attacker,attackerWorld)||scoped(target,targetWorld);}
    private boolean valid(UUID id,String dim){return id!=null&&roster.contains(id)&&world.equals(dim)&&port.running()&&port.alive(id);}
    public boolean shot(UUID actor,String dim,String gun,LocalDate date)throws IOException{
        thread();if(!valid(actor,dim)||!known(gun))return false;
        port.notices(arena!=null?arena.shot(actor,gun,date):royale.shot(actor,gun,date));return true;
    }
    private boolean known(String gun){if(gun==null)return false;try{catalogue.weapon(gun);return true;}catch(IllegalArgumentException e){return false;}}
    /** Returns model damage in military HP. TaCZ amount must already be converted by the
     * server policy. Duplicate Pre notifications for a projectile/target/tick are ignored.
     * No trust in client-supplied weapon metadata, position, damage or headshot flags. */
    public int hit(UUID projectile,UUID actor,String actorWorld,UUID victim,String victimWorld,String gun,int amount,boolean headshot,long serverTick,LocalDate date)throws IOException{
        thread();Objects.requireNonNull(projectile);if(serverTick<tick)throw new IllegalArgumentException("Tick moved backward");if(serverTick!=tick){projectileTargets.clear();tick=serverTick;}
        if(actor==null||victim==null||actor.equals(victim)||!valid(actor,actorWorld)||!roster.contains(victim)||!world.equals(victimWorld)||!port.targetable(victim)||!known(gun)||amount<=0)return 0;
        Gun meta=port.gunForHit(actor,gun);if(meta==null||!gun.equals(meta.id()))return 0;
        if(!projectileTargets.computeIfAbsent(projectile,x->new HashSet<>()).add(victim))return 0;
        if(arena!=null){var h=arena.hit(actor,victim,amount,port.defending(actor,victim),Cause.GUN,meta,headshot,date);port.notices(h.notices());if(h.hit().killed()&&!h.hit().friendly()&&port.running())port.enemyGunElimination(actor,gun);return h.hit().dealt();}
        var h=royale.hit(actor,victim,amount,Cause.GUN,meta,headshot,date);port.notices(h.notices());return h.dealt();
    }
}
