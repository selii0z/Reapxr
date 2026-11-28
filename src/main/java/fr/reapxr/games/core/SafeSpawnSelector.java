package fr.reapxr.games.core;
import java.util.*;
import java.util.random.RandomGenerator;
/** Ranks only server-validated clear, supported and in-bounds spawn candidates.
 * Adapter must check collisions, chunks, geometry and line of sight before supplying candidates. */
public final class SafeSpawnSelector {
    private SafeSpawnSelector(){}
    public record Candidate(String id,double nearestEnemyDistance,boolean enemyLineOfSight,boolean safeGeometry,boolean occupied){
        public Candidate{if(id==null||id.isBlank()||!Double.isFinite(nearestEnemyDistance)||nearestEnemyDistance<0)throw new IllegalArgumentException();}
    }
    public static Optional<Candidate> select(Collection<Candidate> candidates,double minimumDistance,RandomGenerator rng){
        if(!Double.isFinite(minimumDistance)||minimumDistance<0)throw new IllegalArgumentException();
        var safe=candidates.stream().filter(c->c.safeGeometry()&&!c.occupied()&&!c.enemyLineOfSight()&&c.nearestEnemyDistance()>=minimumDistance).toList();
        if(safe.isEmpty())return Optional.empty(); // postpone, do not force an unsafe spawn
        double best=safe.stream().mapToDouble(Candidate::nearestEnemyDistance).max().orElseThrow();
        var finalists=safe.stream().filter(c->c.nearestEnemyDistance()>=best*.85).toList();
        return Optional.of(finalists.get(rng.nextInt(finalists.size())));
    }
}
