package fr.reapxr.games.zombies;

import fr.reapxr.games.core.ArenaDefinition;
import java.util.*;
import static fr.reapxr.games.zombies.ZombieSpawnBridge.Identity;

/** Server thread only, one instance per isolated run. Physical identities must be authenticated by the port. */
public final class ZombieCombat {
    public record Position(double x,double y,double z) {
        public Position { if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||Math.abs(x)>30000000||Math.abs(z)>30000000||y< -64||y>=320)throw new IllegalArgumentException("position"); }
        double distance2(Position p){double dx=x-p.x,dy=y-p.y,dz=z-p.z;return dx*dx+dy*dy+dz*dz;}
        boolean inside(ArenaDefinition.Bounds b){return b.contains(new ArenaDefinition.Block((int)Math.floor(x),(int)Math.floor(y),(int)Math.floor(z)));}
    }
    public interface Port {
        /** Empty for offline, dead, creative, spectator, outside arena or not physically in this session. */
        Optional<Position> player(UUID id);
        /** Empty if not an authenticated, living entity belonging to this session. */
        Optional<Position> zombie(Identity id);
        /** Empty target stops attack and movement. Must not re-enter controller. */
        void target(Identity id,Optional<UUID> target);
        void visual(Position p);
        /** Validated scoped game damage, no block damage. May trigger normal player fatal-hit handling. */
        void blast(UUID player,Position origin,float damage);
        /** Opt-in native pickup adapter; no collection when it is absent. */
        default Optional<ZombiePowerEffects.Port> powerPort(){return Optional.empty();}
        default boolean powerVisible(UUID player,Position origin){return false;}
        default void powerVisual(ZombieRules.Power power,Position origin){}
    }
    private record Blast(int wave,Position origin){}
    public static final float BLAST_DAMAGE=4;
    private final ZombieRun run;
    private final ZombieSpawnBridge bridge;
    private final ArenaDefinition.Bounds bounds;
    private final Port port;
    private final ArrayDeque<Blast> blasts=new ArrayDeque<>();
    private record LocatedDrop(Identity identity, Position origin){}
    private final Map<Long,LocatedDrop> locations=new HashMap<>();
    public static final double PICKUP_RADIUS=1.5;
    private boolean closed;
    public ZombieCombat(ZombieRun run,ZombieSpawnBridge bridge,ArenaDefinition.Bounds bounds,Port port){
        this.run=Objects.requireNonNull(run);this.bridge=Objects.requireNonNull(bridge);this.bounds=Objects.requireNonNull(bounds);this.port=Objects.requireNonNull(port);
    }
    private Optional<Position> player(UUID id){return id!=null&&!closed&&run.canInteract(id,false,true)?port.player(id).filter(p->p.inside(bounds)):Optional.empty();}
    private boolean owned(Identity id){return !closed&&id!=null&&bridge.identity(id.entity()).filter(id::equals).isPresent();}
    public boolean mayTarget(Identity id,UUID player){return owned(id)&&port.zombie(id).filter(p->p.inside(bounds)).isPresent()&&player(player).isPresent();}
    public Optional<UUID> choose(Identity id){
        if(!owned(id))return Optional.empty();
        var p=port.zombie(id).filter(v->v.inside(bounds));if(p.isEmpty())return Optional.empty();
        UUID best=null;double distance=Double.POSITIVE_INFINITY;
        for(UUID candidate:run.combatants()){
            var pos=player(candidate);if(pos.isEmpty())continue;double d=p.get().distance2(pos.get());
            if(d<distance||d==distance&&(best==null||candidate.compareTo(best)<0)){distance=d;best=candidate;}
        }
        return Optional.ofNullable(best);
    }
    /** Called after a genuine, non-canceled native death. No blast for administrative removal or Nuke. */
    public boolean death(Identity id,UUID killer,Position origin){
        if(!owned(id))return false;
        var spawn=run.activeSpawns().get(id.entity());
        if(!bridge.death(id,player(killer).isPresent()?killer:null))return false;
        if(origin!=null&&origin.inside(bounds))for(var drop:run.commerce().drops())
            if(drop.origin().equals(id.entity()))locations.putIfAbsent(drop.id(),new LocatedDrop(id,origin));
        if(spawn.variant()==ZombieRules.Variant.EXPLOSIVE&&origin!=null&&origin.inside(bounds))blasts.addLast(new Blast(spawn.wave(),origin));
        return true;
    }
    public static boolean blastRange(Position origin,Position target){return origin.distance2(target)<=9;}
    /** Call once each server tick. Blasts never carry into the next wave. */
    public void tick(){
        if(closed)return;
        while(!blasts.isEmpty()){
            Blast b=blasts.removeFirst();
            if(!run.fighting()||run.shopWave()!=b.wave())continue;
            port.visual(b.origin());
            for(UUID id:run.combatants())if(run.fighting()&&run.shopWave()==b.wave()&&player(id).filter(p->blastRange(b.origin(),p)).isPresent())port.blast(id,b.origin(),BLAST_DAMAGE);
        }
        for(UUID entity:run.activeSpawns().keySet())bridge.identity(entity).ifPresent(id->port.target(id,choose(id)));
    }
    /** Tick variant with opt-in physical bonus collection. Server positions only, no client packet. */
    public void tick(ZombiePowerEffects powers){
        tick();if(closed)return;
        var drops=run.commerce().drops();var live=new HashSet<Long>();for(var d:drops)live.add(d.id());
        locations.keySet().retainAll(live);
        if(!run.fighting())return;
        var adapter=port.powerPort().orElse(null);if(adapter==null)return;
        for(var drop:drops){
            if(!run.fighting())break;
            var located=locations.get(drop.id());if(located==null)continue;
            if(run.clock()%5==0)port.powerVisual(drop.power(),located.origin());
            UUID best=null;double distance=PICKUP_RADIUS*PICKUP_RADIUS;
            for(UUID candidate:run.combatants()){
                var pos=player(candidate);if(pos.isEmpty())continue;
                double d=pos.get().distance2(located.origin());
                if(d<=distance&&(best==null||d<distance||candidate.compareTo(best)<0)&&port.powerVisible(candidate,located.origin())){
                    best=candidate;distance=d;
                }
            }
            if(best!=null){
                UUID collector=best;var identity=located.identity();
                var status=run.commerce().collectPhysical(collector,drop.id(),d->powers.apply(identity.session(),identity.world(),collector,d,adapter).accepted());
                if(status==ZombieCommerce.Status.OK)locations.remove(drop.id());
            }
        }
    }
    public void close(){closed=true;blasts.clear();locations.clear();}
}
