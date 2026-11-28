package fr.reapxr.games.core;
import java.util.*;
import java.util.function.Function;

/** Round-robin budget on the server thread. No asynchronous access to Minecraft world objects. */
public final class BotScheduler {
    public record Plan(UUID bot,BotBrain.Decision decision,long observedTick) {}
    private final LinkedHashMap<UUID,BotBrain> brains=new LinkedHashMap<>();
    private final ArrayDeque<UUID> queue=new ArrayDeque<>();private long lastTick=-1;
    public void add(UUID id,BotBrain brain){Objects.requireNonNull(id);Objects.requireNonNull(brain);if(brains.putIfAbsent(id,brain)!=null)throw new IllegalArgumentException("duplicate bot");queue.addLast(id);}
    public void remove(UUID id){brains.remove(id);queue.remove(id);}
    public int size(){return brains.size();}
    public List<Plan> tick(long tick,int budget,Function<UUID,Optional<BotBrain.Perception>> observe){
        Objects.requireNonNull(observe);if(tick<0||tick<=lastTick||budget<0)throw new IllegalArgumentException("tick/budget");lastTick=tick;
        List<Plan> plans=new ArrayList<>();int n=Math.min(budget,queue.size());
        for(int i=0;i<n;i++){UUID id=queue.removeFirst();queue.addLast(id);var p=Objects.requireNonNull(observe.apply(id));if(p.isEmpty())continue;var v=p.get();if(v.tick()!=tick||!id.equals(v.id()))throw new IllegalArgumentException("stale or foreign perception");plans.add(new Plan(id,brains.get(id).decide(v),tick));}
        return List.copyOf(plans);
    }
}
