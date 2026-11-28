package fr.reapxr.games.core;

import java.util.*;

/** Server-owned, match-scoped presentation events. No entities, damage, or block mutations. */
public final class SpatialCombatCues {
    public static final int SMOKE_TICKS=200, SMOKE_INTERVAL=10, MAX_CLOUDS=64;
    public enum Sound { BURST, FLASH, SMOKE, FIRE, IMPACT, DECOY }
    public record Cue(ArenaDefinition.Block at, Optional<CombatFeedback.Cue> particles, Optional<Sound> sound) {
        public Cue { Objects.requireNonNull(at); Objects.requireNonNull(particles); Objects.requireNonNull(sound); }
    }
    private record Cloud(ArenaDefinition.Block at,long expires,long next) {}
    private final UUID session;
    private final ArenaDefinition.Bounds bounds;
    private final List<Cloud> clouds=new ArrayList<>();
    private long clock=-1;
    private boolean closed;
    public SpatialCombatCues(UUID session,ArenaDefinition.Bounds bounds){this.session=Objects.requireNonNull(session);this.bounds=Objects.requireNonNull(bounds);}
    private boolean accept(UUID id,long tick){if(closed||!session.equals(id)||tick<0||tick<clock||tick>Long.MAX_VALUE-SMOKE_TICKS)return false;clock=tick;clouds.removeIf(c->c.expires<=tick);return true;}
    public boolean acceptsLocation(UUID id,ArenaDefinition.Block at){return !closed&&session.equals(id)&&at!=null&&bounds.contains(at);}
    /** Called only after a trusted world command has successfully resolved exactly once. */
    public List<Cue> resolved(UUID id,long tick,ArenaDefinition.Block at,ArenaEffects.WorldAction action){
        Objects.requireNonNull(action);if(!acceptsLocation(id,at)||!accept(id,tick))return List.of();
        if(action==ArenaEffects.WorldAction.SMOKE){if(clouds.size()>=MAX_CLOUDS)clouds.removeFirst();clouds.add(new Cloud(at,tick+SMOKE_TICKS,tick+SMOKE_INTERVAL));}
        var sound=switch(action){
            case FRAG,SEMTEX,CLAYMORE,PROXIMITY_MINE,C4,AIRSTRIKE->Sound.BURST;
            case FLASH,STUN,TROPHY->Sound.FLASH;
            case SMOKE->Sound.SMOKE;
            case MOLOTOV->Sound.FIRE;
            case THROWING_KNIFE->Sound.IMPACT;
            case DECOY->Sound.DECOY;
            case CARE_PACKAGE->null;
        };
        var particles=CombatFeedback.cue(action);
        return particles.isEmpty()&&sound==null?List.of():List.of(new Cue(at,particles,Optional.ofNullable(sound)));
    }
    /** At most one emission per cloud per tick, never replay missed pulses. */
    public List<Cue> tick(UUID id,long tick){
        if(!accept(id,tick))return List.of();var result=new ArrayList<Cue>();
        for(int i=0;i<clouds.size();i++){var c=clouds.get(i);if(tick>=c.next){result.add(new Cue(c.at,Optional.of(new CombatFeedback.Cue(CombatFeedback.Particle.SMOKE,16,1.0,0.015)),Optional.empty()));clouds.set(i,new Cloud(c.at,c.expires,tick+SMOKE_INTERVAL));}}
        return List.copyOf(result);
    }
    /** Read-only visibility query: no clock mutation and no radar interference. */
    public boolean obscures(UUID id,long tick,BotBrain.Pos from,BotBrain.Pos to){
        if(closed||!session.equals(id)||tick<clock||tick<0||from==null||to==null||!bounds.contains(ArenaProjectiles.block(from))||!bounds.contains(ArenaProjectiles.block(to)))return false;
        double dx=to.x()-from.x(),dy=to.y()-from.y(),dz=to.z()-from.z();double len=dx*dx+dy*dy+dz*dz;
        for(var c:clouds){if(tick>=c.expires)continue;double x=c.at.x()+.5-from.x(),y=c.at.y()+.5-from.y(),z=c.at.z()+.5-from.z();double t=len==0?0:Math.max(0,Math.min(1,(x*dx+y*dy+z*dz)/len));
            double a=x-t*dx,b=y-t*dy,d=z-t*dz;if(a*a+b*b+d*d<=9.0)return true;}
        return false;
    }
    public int activeClouds(){return clouds.size();}
    public void close(){closed=true;clouds.clear();}
}
