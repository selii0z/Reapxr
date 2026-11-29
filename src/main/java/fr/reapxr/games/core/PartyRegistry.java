package fr.reapxr.games.core;
import java.util.*;
/** Persistent across matches, in-memory across server lifetime; server validates network sender. */
public final class PartyRegistry {
    public record Party(UUID id, UUID leader, List<UUID> members) { public Party { members=List.copyOf(members); } }
    public record Invite(UUID party, UUID inviter, long expiry) {}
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
    public synchronized boolean canJoin(UUID player){return of(player).map(p->p.members().size()==1&&p.leader().equals(player)).orElse(true);}
    public synchronized Optional<Invite> invitation(UUID player,long now){
        var i=invitations.get(player);if(i==null)return Optional.empty();
        var p=parties.get(i.party());
        if(now>=i.expiry()||p==null||!p.leader().equals(i.inviter())||!canJoin(player)){
            invitations.remove(player);return Optional.empty();
        }
        return Optional.of(i);
    }
    public synchronized void decline(UUID target,UUID partyId,long now){
        var i=invitation(target,now).orElseThrow(()->new IllegalStateException("No invitation"));
        if(!i.party().equals(partyId))throw new IllegalStateException("Stale invitation");
        invitations.remove(target);
    }
    public synchronized void invite(UUID leader, UUID target, long now, long ttl) {
        Objects.requireNonNull(target);
        Party p=of(leader).orElseThrow();
        if(!p.leader().equals(leader)||leader.equals(target)||!canJoin(target)||ttl<=0) throw new IllegalStateException("Invalid invitation");
        invitations.put(target,new Invite(p.id(),leader,Math.addExact(now,ttl)));
    }
    public synchronized Party accept(UUID target, UUID partyId, long now, int limit) {
        Invite i=invitations.get(target);
        if(i==null||!i.party().equals(partyId)||now>=i.expiry()||!canJoin(target)) throw new IllegalStateException("Invalid invitation");
        Party p=parties.get(partyId);
        if(p==null||!p.leader().equals(i.inviter())||p.members().size()>=limit) throw new IllegalStateException("Party unavailable/full");
        // A solo lobby is an implicit one-member group, not a reason to block joining.
        if(membership.containsKey(target))leave(target);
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
