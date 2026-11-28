package fr.reapxr.games.core;

import java.util.*;

/** Server-only projection: match identity and model life are authoritative. */
public final class PhysicalMatchFrame {
    private PhysicalMatchFrame() {}
    public enum Kind { PLAYER, BOT, BODY }
    public record Member(UUID fighter, UUID entity, Kind kind, BotBrain.Life life, int health, int maxHealth, int armor) {
        public Member {
            Objects.requireNonNull(fighter); Objects.requireNonNull(entity); Objects.requireNonNull(kind); Objects.requireNonNull(life);
            if ((kind==Kind.BODY)==fighter.equals(entity) || maxHealth<1 || health<0 || health>maxHealth || armor<0 || armor>150 || (life==BotBrain.Life.INACTIVE)!=(health==0)) throw new IllegalArgumentException("Invalid member");
        }
        public boolean active(){return life!=BotBrain.Life.INACTIVE;}
        public boolean captures(){return kind!=Kind.BODY&&life==BotBrain.Life.ALIVE;}
        /** Keep the physical avatar alive for the model-managed death/respawn/spectator transition. */
        public float nativeHealth(float nativeMax){if(!Float.isFinite(nativeMax)||nativeMax<1)throw new IllegalArgumentException("Native max health");return Math.max(1f,(float)((double)health/maxHealth*nativeMax));}
    }
    public record Observation(UUID session, UUID entity, String dimension, BotBrain.Pos position) {
        public Observation { Objects.requireNonNull(session);Objects.requireNonNull(entity);Objects.requireNonNull(dimension);Objects.requireNonNull(position); }
    }
    /** Only supply observations from authenticated, loaded, server-owned entities. No packet data. */
    public static MilitaryMatchController.Frame project(UUID session,String dimension,ArenaDefinition map,int objectives,Collection<Member> members,Collection<Observation> observations){
        Objects.requireNonNull(session);Objects.requireNonNull(dimension);Objects.requireNonNull(map);
        if(!Set.of(0,3,5).contains(objectives))throw new IllegalArgumentException("Objectives");
        var byEntity=new HashMap<UUID,Member>();var fighters=new HashSet<UUID>();
        for(var member:members)if(byEntity.putIfAbsent(member.entity(),member)!=null||!fighters.add(member.fighter()))throw new IllegalArgumentException("Duplicate roster identity");
        var zones=new ArrayList<ArenaDefinition.Zone>();var occupancy=new ArrayList<Set<UUID>>();
        for(int i=0;i<objectives;i++){zones.add(Objects.requireNonNull(map.objectives().get(String.valueOf((char)('A'+i))),"Missing objective"));occupancy.add(new HashSet<>());}
        var positions=new HashMap<UUID,GasZone.Position>();var seen=new HashSet<UUID>();
        for(var o:observations){
            if(!session.equals(o.session())||!dimension.equals(o.dimension()))continue;
            var m=byEntity.get(o.entity());if(m==null||!m.active())continue;
            if(!seen.add(o.entity()))throw new IllegalArgumentException("Duplicate physical observation");
            var p=o.position();if(!inside(map.bounds(),p))continue;
            positions.put(m.fighter(),new GasZone.Position(p.x(),p.z()));
            if(!m.captures())continue;
            int best=-1;double distance=Double.POSITIVE_INFINITY;
            for(int i=0;i<zones.size();i++){var z=zones.get(i);var c=z.center();double d=p.distance(new BotBrain.Pos(c.x()+.5,c.y()+.5,c.z()+.5));if(d<=z.radius()&&d<distance){best=i;distance=d;}}
            if(best>=0)occupancy.get(best).add(m.fighter());
        }
        return new MilitaryMatchController.Frame(occupancy,positions);
    }
    public static boolean inside(ArenaDefinition.Bounds bounds,BotBrain.Pos p){
        return p.x()>=bounds.min().x()&&p.x()<bounds.max().x()+1.0&&p.y()>=bounds.min().y()&&p.y()<bounds.max().y()+1.0&&p.z()>=bounds.min().z()&&p.z()<bounds.max().z()+1.0;
    }
}
