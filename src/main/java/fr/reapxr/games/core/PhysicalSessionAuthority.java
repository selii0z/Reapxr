package fr.reapxr.games.core;

import java.util.*;

/** Immutable server-thread view for one physical frame. Model membership and native registration
 * are independent requirements. Never construct evidence from a client packet or entity tags. */
public final class PhysicalSessionAuthority {
    private final UUID session;
    private final String dimension;
    private final Map<UUID,PhysicalMatchFrame.Member> members;
    public PhysicalSessionAuthority(UUID session,String dimension,Collection<PhysicalMatchFrame.Member> roster){
        this.session=Objects.requireNonNull(session);this.dimension=Objects.requireNonNull(dimension);
        if(dimension.isBlank())throw new IllegalArgumentException("Empty dimension");
        var entries=new HashMap<UUID,PhysicalMatchFrame.Member>();var fighters=new HashSet<UUID>();
        for(var member:roster)if(entries.putIfAbsent(member.entity(),member)!=null||!fighters.add(member.fighter()))throw new IllegalArgumentException("Duplicate member");
        members=Map.copyOf(entries);
    }
    public boolean owns(GameCoordinator.Session active,UUID requested,String physicalDimension){
        return active!=null&&active.phase()==GameCoordinator.Phase.RUNNING&&active.mode()!=GameCoordinator.Mode.ZOMBIES&&session.equals(active.id())&&session.equals(requested)&&dimension.equals(physicalDimension);
    }
    /** The registration proof is obtained from the online player list or the physical entity bridge. */
    public boolean authorized(GameCoordinator.Session active,UUID requested,String physicalDimension,PhysicalMatchFrame.Member claimed,UUID nativeEntity,PhysicalMatchFrame.Kind nativeKind,UUID registeredFighter){
        if(!owns(active,requested,physicalDimension)||claimed==null||nativeEntity==null||nativeKind==null||!claimed.equals(members.get(nativeEntity))||claimed.kind()!=nativeKind||!claimed.fighter().equals(registeredFighter))return false;
        if(nativeKind==PhysicalMatchFrame.Kind.BODY&&active.mode()!=GameCoordinator.Mode.BATTLE_ROYALE)return false;
        return nativeKind==PhysicalMatchFrame.Kind.PLAYER||nativeKind==PhysicalMatchFrame.Kind.BODY?active.players().contains(registeredFighter):!active.players().contains(registeredFighter);
    }
    public Optional<PhysicalMatchFrame.Member> member(UUID entity){return Optional.ofNullable(members.get(Objects.requireNonNull(entity)));}
    public static int objectives(GamesLobby.Settings settings){return switch(settings.variant()){
        case DOMINATION,GRANDE_DOMINATION->settings.rules().objectives();
        case TEAM,INDIVIDUAL,BR->0;
        case ZOMBIES->throw new IllegalArgumentException("Legacy mode");
    };}
}
