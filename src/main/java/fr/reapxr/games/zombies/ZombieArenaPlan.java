package fr.reapxr.games.zombies;

import fr.reapxr.games.core.ArenaDefinition.Block;
import fr.reapxr.games.core.ArenaDefinition.Bounds;
import java.util.*;

/** Server-authored geometry only. No chunk loads or world mutations during validation. */
public record ZombieArenaPlan(Bounds bounds, Bounds field, Bounds shop, List<Block> entry, List<Block> safe, List<Block> enemies) {
    public record Chunk(int x,int z) {}
    public ZombieArenaPlan {
        Objects.requireNonNull(bounds);Objects.requireNonNull(field);Objects.requireNonNull(shop);
        entry=List.copyOf(entry);safe=List.copyOf(safe);enemies=List.copyOf(enemies);
        if(!inside(bounds,field)||!inside(bounds,shop)||overlap(field,shop))throw new IllegalArgumentException("Arena zones");
        if(entry.size()!=4||safe.size()!=4||enemies.isEmpty()||enemies.size()>128)throw new IllegalArgumentException("Spawn counts");
        validate(field,entry);validate(shop,safe);validate(field,enemies);
        var all=new HashSet<Block>();for(var group:List.of(entry,safe,enemies))for(var p:group)if(!all.add(p))throw new IllegalArgumentException("Duplicate spawn");
        long nx=(long)Math.floorDiv(bounds.max().x(),16)-Math.floorDiv(bounds.min().x(),16)+1;
        long nz=(long)Math.floorDiv(bounds.max().z(),16)-Math.floorDiv(bounds.min().z(),16)+1;
        if(nx*nz>256)throw new IllegalArgumentException("Arena chunk limit");
    }
    private static boolean inside(Bounds a,Bounds b){return a.contains(b.min())&&a.contains(b.max());}
    private static boolean overlap(Bounds a,Bounds b){return a.min().x()<=b.max().x()&&b.min().x()<=a.max().x()&&a.min().y()<=b.max().y()&&b.min().y()<=a.max().y()&&a.min().z()<=b.max().z()&&b.min().z()<=a.max().z();}
    private static void validate(Bounds b,List<Block> points){for(var p:points)if(!b.contains(p)||p.y()<=b.min().y()||p.y()>=b.max().y())throw new IllegalArgumentException("Spawn lacks floor/headroom");}
    public ZombieSession.Presence zone(Block feet,Block head){
        if(feet==null||head==null)return ZombieSession.Presence.ABSENT;
        if(field.contains(feet)&&field.contains(head))return ZombieSession.Presence.ARENA;
        if(shop.contains(feet)&&shop.contains(head))return ZombieSession.Presence.SHOP;
        return ZombieSession.Presence.ABSENT;
    }
    public Map<UUID,Integer> roster(List<UUID> members){
        var copy=List.copyOf(members);if(copy.isEmpty()||copy.size()>4||new HashSet<>(copy).size()!=copy.size())throw new IllegalArgumentException("Roster");
        var out=new LinkedHashMap<UUID,Integer>();for(int i=0;i<copy.size();i++)out.put(copy.get(i),i);return Collections.unmodifiableMap(out);
    }
    public Block destination(int slot,boolean toShop){return (toShop?safe:entry).get(slot);}
    public Set<Chunk> chunks(){var out=new LinkedHashSet<Chunk>();for(int x=Math.floorDiv(bounds.min().x(),16);x<=Math.floorDiv(bounds.max().x(),16);x++)for(int z=Math.floorDiv(bounds.min().z(),16);z<=Math.floorDiv(bounds.max().z(),16);z++)out.add(new Chunk(x,z));return Collections.unmodifiableSet(out);}
}
