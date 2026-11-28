package fr.reapxr.games.core;
import java.util.*;
/** Persistent across matches, in-memory across server lifetime; server validates network sender. */
public final class PartyRegistry {
    public record Party(UUID id, UUID leader, List<UUID> members) { public Party { members=List.copyOf(members); } }
    private record Invite(UUID party, UUID inviter, long expiry) {}
    private final Map<UUID,Party> parties=new HashMap<>();
    private final Map<UUID,UUID> membership=new HashMap<>();
    private final Map<UUID,Invite> invitations=new HashMap<>();
    public synchronized Party create(UUID leader) {
        Objects.requireNonNull(leader);
        if(membership.containsKey(leader)) throw new IllegalStateException("Already grouped");
        Party p=new Party(UUID.randomUUID(),leader,List.of(leader));
        parties.put(p.id(),p); membership.put(leader,p.id()); return p;
    }
    public synchronized Optional<Party> of(UUID player) { return Optional.ofNullable(parties.get(membership.get(player))); }
    public synchronized void invite(UUID leader, UUID target, long now, long ttl) {
        Objects.requireNonNull(target);
        Party p=of(leader).orElseThrow();
        if(!p.leader().equals(leader)||membership.containsKey(target)||ttl<=0) throw new IllegalStateException("Invalid invitation");
        invitations.put(target,new Invite(p.id(),leader,Math.addExact(now,ttl)));
    }
    public synchronized Party accept(UUID target, UUID partyId, long now, int limit) {
        Invite i=invitations.get(target);
        if(i==null||!i.party().equals(partyId)||now>=i.expiry()||membership.containsKey(target)) throw new IllegalStateException("Invalid invitation");
        Party p=parties.get(partyId);
        if(p==null||!p.leader().equals(i.inviter())||p.members().size()>=limit) throw new IllegalStateException("Party unavailable/full");
        var members=new ArrayList<>(p.members()); members.add(target);
        Party result=new Party(p.id(),p.leader(),members);
        parties.put(p.id(),result); membership.put(target,p.id()); invitations.remove(target); return result;
    }
    public synchronized void leave(UUID player) {
        Party p=of(player).orElseThrow(); membership.remove(player);
        var members=new ArrayList<>(p.members()); members.remove(player);
        if(members.isEmpty()) parties.remove(p.id());
        else parties.put(p.id(),new Party(p.id(),p.leader().equals(player)?members.getFirst():p.leader(),members));
    }
}
