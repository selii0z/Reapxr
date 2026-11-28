package fr.reapxr.games.zombies;

import java.util.*;

/** Server-owned interaction registry, one instance per arena. No client-supplied locations. */
public final class ZombieInteractions implements ZombieCommerce.Port {
    public record Position(double x,double y,double z) {
        public Position { if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z))throw new IllegalArgumentException("position"); }
        boolean near(Position p){double dx=x-p.x,dy=y-p.y,dz=z-p.z;return dx*dx+dy*dy+dz*dz<=25;}
    }
    public record Actor(UUID session,String world,Position position) {
        public Actor {Objects.requireNonNull(session);Objects.requireNonNull(world);Objects.requireNonNull(position);}
    }
    public record Target(ZombieCommerce.Access access,long id,UUID session,String world,Position position) {
        public Target {Objects.requireNonNull(access);Objects.requireNonNull(session);Objects.requireNonNull(world);Objects.requireNonNull(position);if(id<0)throw new IllegalArgumentException("id");}
    }
    /** Resolve fresh physical identities and line of sight; mutations must be atomic, without re-entry. */
    public interface World extends ZombieCommerce.Port {
        Optional<Actor> actor(UUID player);
        Optional<Target> target(ZombieCommerce.Access access,long id);
        boolean visible(UUID player,Target target);
    }
    private final UUID session; private final String world; private final ZombieRun run; private final World nativeWorld;
    private boolean closed;
    private final Map<UUID,Long> lastMachineClick=new HashMap<>();
    public ZombieInteractions(UUID session,String world,ZombieRun run,World nativeWorld){this.session=Objects.requireNonNull(session);this.world=Objects.requireNonNull(world);this.run=Objects.requireNonNull(run);this.nativeWorld=Objects.requireNonNull(nativeWorld);}
    public void close(){closed=true;lastMachineClick.clear();}
    @Override public boolean authorize(UUID player,ZombieCommerce.Access access,long id){
        if(closed||player==null||access==null||!run.canInteract(player,access==ZombieCommerce.Access.SHOP,access==ZombieCommerce.Access.PICKUP))return false;
        if(id<0||!valid(access,id))return false;
        long physicalId=access==ZombieCommerce.Access.SHOP?0:id;
        var a=nativeWorld.actor(player).orElse(null);var t=nativeWorld.target(access,physicalId).orElse(null);
        return a!=null&&t!=null&&t.access()==access&&t.id()==physicalId&&session.equals(a.session())&&session.equals(t.session())&&world.equals(a.world())&&world.equals(t.world())&&a.position().near(t.position())&&nativeWorld.visible(player,t)&&nativeWorld.authorize(player,access,id);
    }
    private static boolean valid(ZombieCommerce.Access a,long id){return switch(a){
        case SHOP -> id==0||id<=Integer.MAX_VALUE&&ZombieShopRules.find((int)id)!=null;
        case MACHINE -> ZombieShopRules.MACHINES.stream().anyMatch(m->m.id()==id);
        case GATE -> ZombieShopRules.ZONES.stream().anyMatch(z->z.id()==id);
        case PICKUP -> id>0;
    };}
    /** Invoke only from a server event that resolves the exact clicked block to a registered target. */
    public ZombieCommerce.Status use(UUID player,ZombieCommerce.Access access,long id){
        if(!authorize(player,access,id))return ZombieCommerce.Status.DENIED;
        // A second click in the same run tick must not start a new draw after a claim.
        if(access==ZombieCommerce.Access.MACHINE&&Objects.equals(lastMachineClick.put(player,run.clock()),run.clock()))return ZombieCommerce.Status.DENIED;
        var c=run.commerce();
        return switch(access){
            case SHOP -> ZombieCommerce.Status.DENIED; // opening is handled by ZombieShopSession
            case MACHINE -> switch((int)id){case 300 -> c.mystery(player).isPresent()?c.claimMystery(player,this):c.startMystery(player,this);case 301 -> c.pack(player,this);default -> c.buyPerk(player,(int)id,this);};
            case GATE -> c.openZone(player,(int)id,this);
            case PICKUP -> c.collect(player,id,this);
        };
    }
    @Override public boolean available(ZombieShopRules.Offer o){return !closed&&ZombieShopRules.OFFERS.contains(o)&&nativeWorld.available(o);}
    @Override public boolean give(UUID p,ZombieShopRules.Offer o,int units){return !closed&&ZombieShopRules.OFFERS.contains(o)&&units>0&&nativeWorld.give(p,o,units);}
    @Override public boolean pack(UUID p,float m){return authorize(p,ZombieCommerce.Access.MACHINE,301)&&nativeWorld.pack(p,m);}
    @Override public boolean perk(UUID p,ZombieRules.Perk k){return k!=null&&authorize(p,ZombieCommerce.Access.MACHINE,k.id())&&nativeWorld.perk(p,k);}
    @Override public boolean openZone(UUID p,ZombieShopRules.Zone z){return z!=null&&authorize(p,ZombieCommerce.Access.GATE,z.id())&&nativeWorld.openZone(p,z);}
    @Override public boolean power(UUID p,ZombieCommerce.Drop d){return d!=null&&authorize(p,ZombieCommerce.Access.PICKUP,d.id())&&nativeWorld.power(p,d);}
}
