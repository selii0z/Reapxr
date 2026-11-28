package fr.reapxr.games.zombies;

import java.util.*;
import static fr.reapxr.games.zombies.ZombieArenaAccess.*;

/** Server thread. Caller supplies authenticated physical objects, never packet identities.
 * Ordinary non-managed combat remains with the existing PvP/vanilla guards. */
public final class ZombieDamageRouter {
    public enum Route { OTHER, DENY, PLAYER_TO_ZOMBIE, ZOMBIE_TO_PLAYER }
    public record Damage(double amount,ZombieRun.FatalResult fatal) {
        public Damage {if(!Double.isFinite(amount)||amount<0)throw new IllegalArgumentException("damage");Objects.requireNonNull(fatal);}
    }
    private final ZombieServerRuntime runtime;
    private final ZombieArenaAccess gate;
    public ZombieDamageRouter(ZombieServerRuntime runtime,ZombieArenaAccess gate){this.runtime=Objects.requireNonNull(runtime);this.gate=Objects.requireNonNull(gate);}
    public Route route(boolean managed,Player attacker,Zombie attackerZombie,Player victim,Zombie victimZombie,boolean sourceVerified){
        if(!managed)return Route.OTHER;
        if(!sourceVerified)return Route.DENY;
        if(attacker!=null&&victimZombie!=null&&attackerZombie==null&&victim==null&&gate.playerHitsZombie(attacker,victimZombie))return Route.PLAYER_TO_ZOMBIE;
        if(attackerZombie!=null&&victim!=null&&attacker==null&&victimZombie==null&&gate.zombieHitsPlayer(attackerZombie,victim))return Route.ZOMBIE_TO_PLAYER;
        return Route.DENY;
    }
    public OptionalDouble gun(Player shooter,Zombie victim,String gun,double base){
        if(route(true,shooter,null,null,victim,true)!=Route.PLAYER_TO_ZOMBIE)return OptionalDouble.empty();
        var s=runtime.session(shooter.id()).orElseThrow();
        return s.effects().outgoing(s.id(),shooter.world(),shooter.id(),victim.id().entity(),victim.id().token(),gun,base);
    }
    /** Called once after native armor and potion reductions, before absorption.
     * A denied or lethal hit must never reach vanilla health subtraction. */
    public Damage incoming(Zombie attacker,Player victim,double health,double amount){
        return incoming(attacker,victim,health,0,amount);
    }
    public Damage incoming(Zombie attacker,Player victim,double health,double absorption,double amount){
        if(route(true,null,attacker,victim,null,true)!=Route.ZOMBIE_TO_PLAYER)return new Damage(0,ZombieRun.FatalResult.DENIED);
        return finalDamage(victim,health,absorption,amount);
    }
    private Damage finalDamage(Player victim,double health,double absorption,double amount){
        if(!Double.isFinite(health)||!Double.isFinite(amount)||!Double.isFinite(absorption)||absorption<0||health<=0||amount<=0||!gate.fighter(victim))return new Damage(0,ZombieRun.FatalResult.DENIED);
        var s=runtime.session(victim.id()).orElseThrow();
        double reduced=amount*s.effects().perks(s.id(),victim.world(),victim.id()).reducibleDamageFactor();
        if(Math.max(0,reduced-absorption)<health)return new Damage(reduced,ZombieRun.FatalResult.DENIED);
        return new Damage(0,s.fatalHit(victim.id()));
    }
    /** Private runtime blast callback only, never for a client or ordinary magic damage event. */
    public Damage blast(Player victim,ZombieCombat.Position origin,double health){
        return blast(victim,origin,health,0);
    }
    public Damage blast(Player victim,ZombieCombat.Position origin,double health,double absorption){
        if(victim==null||origin==null||!ZombieCombat.blastRange(origin,victim.position()))return new Damage(0,ZombieRun.FatalResult.DENIED);
        return finalDamage(victim,health,absorption,ZombieCombat.BLAST_DAMAGE);
    }
    public boolean revive(Player helper,Player target){
        if(!gate.revive(helper,target))return false;
        return runtime.session(helper.id()).orElseThrow().revive(helper.id(),target.id());
    }
}
