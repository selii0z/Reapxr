package fr.reapxr.games.core;
import java.util.*;
import static fr.reapxr.games.core.GasZone.Position;
/** Assigns prevalidated ground spawn clusters, never teleports or generates chunks. */
public final class RoyaleSpawnPlanner {
    public record Cluster(String id,List<Position> spots){public Cluster{Objects.requireNonNull(id);spots=List.copyOf(spots);if(spots.isEmpty()||new HashSet<>(spots).size()!=spots.size())throw new IllegalArgumentException("Cluster spots");}}
    public static Optional<Map<UUID,Position>> assign(List<RoyaleMatch.Fighter> roster,List<Cluster> clusters,double separation,double allyRadius,Random rng){
        if(!Double.isFinite(separation)||!Double.isFinite(allyRadius)||separation<0||allyRadius<0)throw new IllegalArgumentException("Distances");
        Map<Integer,List<UUID>> teams=new LinkedHashMap<>();Set<UUID> ids=new HashSet<>();for(var f:roster){if(!ids.add(f.id()))throw new IllegalArgumentException("Duplicate fighter");teams.computeIfAbsent(f.team(),k->new ArrayList<>()).add(f.id());}
        var ordered=new ArrayList<>(teams.values());Collections.shuffle(ordered,rng);ordered.sort(Comparator.comparingInt((List<UUID> x)->x.size()).reversed());
        // Bounded attempts: failure is explicit; do not silently reduce safe separation.
        for(int attempt=0;attempt<32;attempt++){
            var candidates=new ArrayList<>(clusters);Collections.shuffle(candidates,rng);var used=new ArrayList<Position>();var result=new HashMap<UUID,Position>();
            for(var team:ordered){boolean found=false;for(var it=candidates.iterator();it.hasNext();){var c=it.next();if(c.spots.size()<team.size())continue;var spots=new ArrayList<>(c.spots);Collections.shuffle(spots,rng);var group=spots.subList(0,team.size());boolean close=group.stream().allMatch(a->group.stream().allMatch(b->a.distance(b)<=allyRadius));boolean safe=group.stream().allMatch(a->used.stream().allMatch(b->!a.equals(b)&&a.distance(b)>=separation));if(!close||!safe)continue;for(int i=0;i<team.size();i++)result.put(team.get(i),group.get(i));used.addAll(group);it.remove();found=true;break;}if(!found)break;}
            if(result.size()==roster.size())return Optional.of(Map.copyOf(result));
        }return Optional.empty();
    }
}
