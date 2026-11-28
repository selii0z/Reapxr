package fr.reapxr.games.core;

import java.util.*;

/** Server-authored map manifest. Coordinates are absolute within the dedicated arena dimension. */
public record ArenaDefinition(String id, Set<MapRotation.Variant> variants, int min, int max,
                              Bounds bounds, List<Block> spawns, Map<String,Zone> objectives,
                              Set<Block> chests, Set<Block> stations, Set<Block> doors) {
    public record Block(int x,int y,int z) {}
    public record Bounds(Block min,Block max) {
        public Bounds { Objects.requireNonNull(min);Objects.requireNonNull(max);
            if(min.x>max.x||min.y>max.y||min.z>max.z||min.y< -64||max.y>319||
               Math.abs((long)min.x)>29999984||Math.abs((long)max.x)>29999984||
               Math.abs((long)min.z)>29999984||Math.abs((long)max.z)>29999984)throw new IllegalArgumentException("Invalid bounds"); }
        public boolean contains(Block p){return p.x>=min.x&&p.x<=max.x&&p.y>=min.y&&p.y<=max.y&&p.z>=min.z&&p.z<=max.z;}
    }
    public record Zone(Block center,int radius){public Zone{Objects.requireNonNull(center);if(radius<1||radius>64)throw new IllegalArgumentException("Objective radius");}}
    public ArenaDefinition {
        if(id==null||!id.matches("[a-z0-9][a-z0-9_-]{0,63}")||min<1||max<min||max>100)throw new IllegalArgumentException("Invalid map identity/capacity");
        variants=Set.copyOf(variants);Objects.requireNonNull(bounds);spawns=List.copyOf(spawns);objectives=Map.copyOf(objectives);chests=Set.copyOf(chests);stations=Set.copyOf(stations);doors=Set.copyOf(doors);
        if(variants.isEmpty()||variants.contains(MapRotation.Variant.ZOMBIES)||spawns.size()<max||new HashSet<>(spawns).size()!=spawns.size())throw new IllegalArgumentException("Missing distinct spawn candidates or legacy variant");
        for(var p:spawns)if(!bounds.contains(p)||p.y>=bounds.max.y)throw new IllegalArgumentException("Spawn outside bounds");
        for(var locations:List.of(chests,stations,doors))for(var p:locations)if(!bounds.contains(p))throw new IllegalArgumentException("Interaction outside bounds");
        var all=new HashSet<Block>();for(var locations:List.of(chests,stations,doors))for(var p:locations)if(!all.add(p))throw new IllegalArgumentException("Overlapping interaction types");
        for(var e:objectives.entrySet()){
            if(!Set.of("A","B","C","D","E").contains(e.getKey()))throw new IllegalArgumentException("Invalid objective name");
            var p=e.getValue().center;int r=e.getValue().radius;
            if(!bounds.contains(new Block(p.x-r,p.y,p.z-r))||!bounds.contains(new Block(p.x+r,p.y,p.z+r)))throw new IllegalArgumentException("Objective outside bounds");
        }
        if(variants.contains(MapRotation.Variant.DOMINATION)&&!objectives.keySet().containsAll(Set.of("A","B","C")))throw new IllegalArgumentException("Missing classic objectives");
        if(variants.contains(MapRotation.Variant.GRANDE_DOMINATION)&&!objectives.keySet().containsAll(Set.of("A","B","C","D","E")))throw new IllegalArgumentException("Missing large objectives");
        if(variants.contains(MapRotation.Variant.BR)&&(chests.isEmpty()||stations.isEmpty()))throw new IllegalArgumentException("Missing BR interactions");
        if(variants.stream().anyMatch(v->v!=MapRotation.Variant.BR)&&max>64)throw new IllegalArgumentException("Arena capacity exceeds 64");
    }
    public MapRotation.Arena rotationEntry(boolean ready){return new MapRotation.Arena(id,variants,min,max,ready);}
}
