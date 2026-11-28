package fr.reapxr.games.zombies;

import java.util.Objects;
import java.util.UUID;
import fr.reapxr.games.zombies.ZombieSpawnBridge.Identity;
import fr.reapxr.games.zombies.ZombieCombat.Position;

/** Read-only server authority for native combat and inventory events. No identity from client packets.
 * All calls on the server thread. A successful decision is not a permanent permission. */
public final class ZombieArenaAccess {
    public interface Lease { boolean current(UUID session,UUID player,String world) throws Exception; }
    public record Player(UUID id,String world,Position position) {
        public Player {Objects.requireNonNull(id);Objects.requireNonNull(world);Objects.requireNonNull(position);}
    }
    public record Zombie(Identity id,Position position) {
        public Zombie {Objects.requireNonNull(id);Objects.requireNonNull(position);}
    }
    private final ZombieServerRuntime runtime;
    private final Lease lease;
    public ZombieArenaAccess(ZombieServerRuntime runtime,Lease lease){this.runtime=Objects.requireNonNull(runtime);this.lease=Objects.requireNonNull(lease);}
    public boolean member(UUID player){return runtime.session(player).isPresent();}
    private ZombieSession authorized(Player p)throws Exception{
        if(p==null||!runtime.hasSharedReservation())return null;
        var s=runtime.session(p.id()).orElse(null);
        return s!=null&&lease.current(s.id(),p.id(),p.world())?s:null;
    }
    /** Physical authorization only; the session remains the source of truth. */
    public boolean fighter(Player p){try{var s=authorized(p);return s!=null&&s.fighter(p.id(),p.world(),p.position());}catch(Exception ex){return false;}}
    public boolean revive(Player helper,Player target){try{
        var a=authorized(helper);var b=authorized(target);
        return a!=null&&a==b&&a.reviveAllowed(helper.id(),helper.world(),helper.position(),target.id(),target.world(),target.position());
    }catch(Exception ex){return false;}}
    public boolean equipment(Player p){try{var s=authorized(p);return s!=null&&s.equipmentAllowed(p.id(),p.world(),p.position());}catch(Exception ex){return false;}}
    /** Only an active fighter and a registered live zombie in the same session and bounds. */
    public boolean playerHitsZombie(Player p,Zombie z){try{var s=authorized(p);return s!=null&&z!=null&&s.fighter(p.id(),p.world(),p.position())&&s.ownsCombatZombie(z.id(),z.position());}catch(Exception ex){return false;}}
    public boolean zombieHitsPlayer(Zombie z,Player p){try{var s=authorized(p);return s!=null&&z!=null&&s.mayZombieAttack(z.id(),p.id(),p.world(),p.position(),z.position());}catch(Exception ex){return false;}}
}
