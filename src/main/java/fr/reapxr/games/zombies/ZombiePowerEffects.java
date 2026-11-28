package fr.reapxr.games.zombies;

import java.util.*;

/** Server-only bridge for power-ups. One instance per run; call from the authorized commerce port.
 * Physical callbacks must not re-enter the controller. A successful removal must mean the exact
 * registered entity has been removed without firing a normal death reward event. */
public final class ZombiePowerEffects {
    public interface Port {
        boolean refill(UUID player);
        boolean discard(UUID entity,long spawnToken);
    }
    public record Outcome(boolean accepted,int affected,int failed) {}
    private final ZombieRun run;
    private final UUID session;
    private final String world;
    private boolean closed,busy;
    public ZombiePowerEffects(ZombieRun run,UUID session,String world){
        this.run=Objects.requireNonNull(run);this.session=Objects.requireNonNull(session);this.world=Objects.requireNonNull(world);
    }
    /** A validated collection is consumed even if a subset of physical effects fails, to avoid replay.
     * Failures remain visible to the runtime; failed zombie removals stay in the current wave. */
    public Outcome apply(UUID session,String world,UUID collector,ZombieCommerce.Drop drop,Port port){
        if(closed||busy||!this.session.equals(session)||!this.world.equals(world)||collector==null||drop==null||port==null||
            !run.canInteract(collector,false,true)||!run.commerce().drops().contains(drop))return new Outcome(false,0,0);
        busy=true;
        int affected=0,failed=0;
        try {
            switch(drop.power()) {
                case DOUBLE,INSTA -> { /* Commerce commits the timed effect after collection. */ }
                case AMMO -> {
                    for(UUID id:run.combatants()) {
                        try { if(port.refill(id))affected++;else failed++; }
                        catch(RuntimeException|LinkageError ex){failed++;}
                    }
                }
                case NUKE -> {
                    for(var entry:run.activeSpawns().entrySet()) {
                        UUID id=entry.getKey();var spawn=entry.getValue();
                        if(spawn.variant()==ZombieRules.Variant.BOSS||!run.ownsZombie(id,spawn.token()))continue;
                        try {
                            if(port.discard(id,spawn.token())&&run.death(id,spawn.token(),null))affected++;
                            else failed++;
                        }catch(RuntimeException|LinkageError ex){failed++;}
                    }
                }
            }
            return new Outcome(true,affected,failed);
        }finally{busy=false;}
    }
    public void close(){closed=true;}
}
