package fr.reapxr.games.zombies;
import java.util.*;

/** Pure insertion planning: does not mutate live slots; callers commit the entire plan or none. */
public final class ZombieInventoryPlan {
    private ZombieInventoryPlan(){}
    public record Slot(boolean empty,boolean compatible,int count,int limit){
        public Slot{if(count<0||limit<1||count>limit||empty!=(count==0)||empty&&compatible)throw new IllegalArgumentException("slot");}
    }
    public record Addition(int index,int units){}
    public static Optional<List<Addition>> insert(List<Slot> slots,int units,int stackLimit){
        Objects.requireNonNull(slots);if(slots.size()>36||units<=0||stackLimit<1)throw new IllegalArgumentException("inventory");
        var out=new ArrayList<Addition>();int remaining=units;
        for(int pass=0;pass<2;pass++)for(int i=0;i<slots.size()&&remaining>0;i++){
            var s=slots.get(i);if(pass==0?!s.compatible():!s.empty())continue;
            int n=Math.min(remaining,Math.max(0,Math.min(s.limit(),stackLimit)-s.count()));if(n>0){out.add(new Addition(i,n));remaining-=n;}
        }
        return remaining==0?Optional.of(List.copyOf(out)):Optional.empty();
    }
}
