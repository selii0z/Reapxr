package fr.reapxr.games.core;

import java.util.*;

/** Server tick grace period. Identity and timestamps are never supplied by a client. */
final class MatchPresence {
    static final long GRACE_TICKS=5*60*20;
    private final Set<UUID> humans;
    private final Map<UUID,Long> absent=new HashMap<>();
    private long tick;
    MatchPresence(Set<UUID> humans){this.humans=Set.copyOf(humans);}
    void advance(){tick=Math.incrementExact(tick);}
    boolean disconnect(UUID player){return humans.contains(player)&&absent.putIfAbsent(player,Math.addExact(tick,GRACE_TICKS))==null;}
    boolean offline(UUID player){return absent.containsKey(player);}
    void reconnect(UUID player){absent.remove(player);}
    boolean hasConnected(Set<UUID> left){return humans.stream().anyMatch(p->!left.contains(p)&&!offline(p));}
    boolean waiting(Set<UUID> left){return absent.keySet().stream().anyMatch(p->!left.contains(p));}
    List<UUID> expired(Set<UUID> left){return absent.entrySet().stream().filter(e->e.getValue()<=tick&&!left.contains(e.getKey())).map(Map.Entry::getKey).sorted().toList();}
}
