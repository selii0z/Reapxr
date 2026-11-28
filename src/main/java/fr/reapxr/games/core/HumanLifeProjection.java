package fr.reapxr.games.core;

import java.util.Objects;
import java.util.UUID;

/** Server-authoritative human presentation; does not allocate a kit or advance the match. */
public record HumanLifeProjection(UUID session, UUID fighter, State state, int health, int maxHealth, boolean respawnReady) {
    public enum State { FIGHTING, DOWNED, WAITING_RESPAWN, SPECTATOR }
    public HumanLifeProjection {
        Objects.requireNonNull(session); Objects.requireNonNull(fighter); Objects.requireNonNull(state);
        if(maxHealth<1||health<0||health>maxHealth||((state==State.WAITING_RESPAWN||state==State.SPECTATOR)!=(health==0))||respawnReady&&state!=State.WAITING_RESPAWN)throw new IllegalArgumentException("Invalid human life");
    }
    public static HumanLifeProjection from(UUID session,GameCoordinator.Mode mode,PhysicalMatchFrame.Member member,boolean ready){
        Objects.requireNonNull(mode);Objects.requireNonNull(member);
        if(member.kind()!=PhysicalMatchFrame.Kind.PLAYER||mode==GameCoordinator.Mode.ZOMBIES)throw new IllegalArgumentException("Not a military human");
        boolean royale=mode==GameCoordinator.Mode.BATTLE_ROYALE;
        State state=switch(member.life()){
            case ALIVE -> State.FIGHTING;
            case DOWNED -> {if(!royale)throw new IllegalArgumentException("Downed outside BR");yield State.DOWNED;}
            case INACTIVE -> royale?State.SPECTATOR:State.WAITING_RESPAWN;
        };
        return new HumanLifeProjection(session,member.fighter(),state,member.health(),member.maxHealth(),ready);
    }
    public boolean spectator(){return state==State.WAITING_RESPAWN||state==State.SPECTATOR;}
    public boolean canFight(){return state==State.FIGHTING;}
    public boolean downed(){return state==State.DOWNED;}
    public float nativeHealth(float nativeMax){if(!Float.isFinite(nativeMax)||nativeMax<1)throw new IllegalArgumentException("Native max health");return Math.max(1f,(float)((double)health/maxHealth*nativeMax));}
}
