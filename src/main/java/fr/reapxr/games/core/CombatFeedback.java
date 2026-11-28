package fr.reapxr.games.core;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Personal presentation only. Never applies damage, movement modifiers or rewards. */
public final class CombatFeedback {
    private CombatFeedback(){}
    public record Status(int flashTicks,int stunTicks,int fireTicks){
        public static final Status NONE=new Status(0,0,0);
        public Status{if(flashTicks<0||flashTicks>60||stunTicks<0||stunTicks>60||fireTicks<0||fireTicks>80)throw new IllegalArgumentException("Effect duration");}
        public boolean active(){return flashTicks>0||stunTicks>0||fireTicks>0;}
        public Status after(long ticks){if(ticks<0)throw new IllegalArgumentException("Elapsed");return new Status((int)Math.max(0,flashTicks-ticks),(int)Math.max(0,stunTicks-ticks),(int)Math.max(0,fireTicks-ticks));}
        /** Smooth fade, no flicker or repeated full-screen white pulses. */
        public int flashAlpha(){return Math.min(185,flashTicks*185/60);}
    }
    public record Context(Object connection,Object world,UUID player,boolean military){
        boolean valid(){return military&&connection!=null&&world!=null&&player!=null;}
        boolean same(Context other){return other!=null&&connection==other.connection&&world==other.world&&Objects.equals(player,other.player)&&military==other.military;}
    }
    /** Accept only newly received HUDs. Context changes and missing packets fail closed. */
    public static final class Client {
        private Context context;private GamesWire.Hud hud;private long received;
        public void clear(){context=null;hud=null;received=0;}
        public boolean receive(Context c,GamesWire.Hud next,long now){
            Objects.requireNonNull(c);if(!c.valid()||next==null||now<0){clear();return false;}
            if(!c.same(context)){clear();context=c;}
            if(next==hud)return false;
            if(hud!=null&&hud.session().equals(next.session())&&next.view().tick()<hud.view().tick())return false;
            hud=next;received=now;return true;
        }
        public Status view(Context c,long now){
            if(hud==null||!c.valid()||!c.same(context)||now<received||now-received>1000){clear();return Status.NONE;}
            return hud.feedback().after((now-received)/50);
        }
    }
    public enum Particle { BURST, SMOKE, SPARK, FLAME }
    public record Cue(Particle particle,int count,double spread,double speed){}
    /** One decorative burst at an already resolved, trusted game location. */
    public static Optional<Cue> cue(ArenaEffects.WorldAction action){
        return Optional.ofNullable(switch(Objects.requireNonNull(action)){
            case FRAG,SEMTEX,CLAYMORE,PROXIMITY_MINE,C4,AIRSTRIKE -> new Cue(Particle.BURST,8,0.8,0.04);
            case FLASH,STUN,TROPHY -> new Cue(Particle.SPARK,12,0.5,0.05);
            case SMOKE,DECOY -> new Cue(Particle.SMOKE,24,1.0,0.015);
            case MOLOTOV -> new Cue(Particle.FLAME,16,0.8,0.025);
            case THROWING_KNIFE,CARE_PACKAGE -> null;
        });
    }
    public static boolean visibleCue(ArenaDefinition.Bounds bounds,ArenaDefinition.Block at,double x,double y,double z,boolean member,boolean sameWorld){
        if(!member||!sameWorld||!bounds.contains(at)||!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z))return false;
        double dx=x-(at.x()+.5),dy=y-(at.y()+.5),dz=z-(at.z()+.5);
        return dx*dx+dy*dy+dz*dz<=32*32;
    }
    public static Optional<KillstreakTracker.Bonus> earned(String key){
        if(key==null||!key.startsWith("killstreak:"))return Optional.empty();
        try{return Optional.of(KillstreakTracker.Bonus.valueOf(key.substring(11)));}catch(IllegalArgumentException ex){return Optional.empty();}
    }
}
