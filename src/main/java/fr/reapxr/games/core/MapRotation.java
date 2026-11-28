package fr.reapxr.games.core;
import java.util.*;
import java.util.random.RandomGenerator;
/** Selects only maps already validated and installed by the server adapter. */
public final class MapRotation {
    public enum Variant { ZOMBIES, BR, DOMINATION, GRANDE_DOMINATION, INDIVIDUAL, TEAM }
    public record Arena(String id, Set<Variant> variants, int min, int max, boolean available) {
        public Arena { if(id==null||id.isBlank()||min<1||max<min)throw new IllegalArgumentException(); variants=Set.copyOf(variants); }
    }
    private final Map<Variant,String> last=new EnumMap<>(Variant.class);
    public synchronized Arena select(Variant variant,int fighters,List<Arena> arenas,Set<String> featured,RandomGenerator random) {
        if(fighters<1)throw new IllegalArgumentException();
        var valid=arenas.stream().filter(a->a.available()&&a.variants().contains(variant)&&fighters>=a.min()&&fighters<=a.max()).toList();
        if(valid.isEmpty())throw new IllegalStateException("No compatible installed map");
        if(valid.size()>1)valid=valid.stream().filter(a->!a.id().equals(last.get(variant))).toList();
        var promoted=valid.stream().filter(a->featured.contains(a.id())).toList();
        if(!promoted.isEmpty())valid=promoted;
        return valid.get(random.nextInt(valid.size()));
    }
    /** Record only after actual game launch succeeds. */
    public synchronized void markPlayed(Variant variant,Arena arena) { last.put(variant,arena.id()); }
}
