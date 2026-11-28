package fr.reapxr.games.core;

import java.util.*;

/** Tick-driven circular zone. All distances are horizontal blocks. */
public final class GasZone {
    public record Position(double x,double z) {
        public Position { if(!Double.isFinite(x)||!Double.isFinite(z))throw new IllegalArgumentException("Position"); }
        public double distance(Position p){return Math.hypot(x-p.x,z-p.z);}
    }
    public record Circle(Position center,double radius) {
        public Circle { Objects.requireNonNull(center);if(!Double.isFinite(radius)||radius<=0)throw new IllegalArgumentException("Radius"); }
        public boolean contains(Position p){return center.distance(p)<=radius;}
    }
    public record Phase(Circle target,int waitTicks,int shrinkTicks,int damagePerSecond) {
        public Phase {Objects.requireNonNull(target);if(waitTicks<0||shrinkTicks<=0||damagePerSecond<=0)throw new IllegalArgumentException("Phase");}
    }
    public record View(Circle current,Circle next,int phase,int ticksRemaining,boolean closing,int damagePerSecond,boolean closed){
        public View(Circle current,Circle next,int phase,int ticksRemaining,boolean closing,int damagePerSecond){this(current,next,phase,ticksRemaining,closing,damagePerSecond,false);}
    }
    private final Circle initial; private final List<Phase> phases;
    private int index,elapsed; private final boolean closeAtEnd; private Circle from,current;
    public GasZone(Circle initial,List<Phase> phases){
        this(initial,phases,false);
    }
    private GasZone(Circle initial,List<Phase> phases,boolean closeAtEnd){
        this.closeAtEnd=closeAtEnd;this.initial=Objects.requireNonNull(initial);this.phases=List.copyOf(phases);if(phases.isEmpty())throw new IllegalArgumentException("No phases");
        Circle previous=initial; int damage=0;
        for(int i=0;i<phases.size();i++){Phase p=phases.get(i);if(p.target.radius>previous.radius||p.damagePerSecond<damage)throw new IllegalArgumentException("Zone progression");
            // Every circle except the last (moving final) is nested. Final remains in initial bounds.
            if(i<phases.size()-(closeAtEnd?2:1)&&previous.center.distance(p.target.center)+p.target.radius>previous.radius+1e-8)throw new IllegalArgumentException("Not nested");
            if(initial.center.distance(p.target.center)+p.target.radius>initial.radius+1e-8)throw new IllegalArgumentException("Outside initial");
            previous=p.target;damage=p.damagePerSecond;
        }
        current=from=initial;
    }
    /** Provisional pace: six phases scaled by format; final circle moves. */
    public static GasZone standard(int size,int fighters,Random rng){return standard(size,fighters,rng,new Position(0,0));}
    public static GasZone standard(int size,int fighters,Random rng,Position origin){
        Objects.requireNonNull(origin);
        Objects.requireNonNull(rng);if(size<100||!Set.of(16,32,64,100).contains(fighters))throw new IllegalArgumentException("Format");
        int seconds=switch(fighters){case 16->65;case 32->110;case 64->150;default->180;};
        double r=size*.43,margin=size/2.0-r;
        Circle first=new Circle(new Position(origin.x+(rng.nextDouble()*2-1)*margin,origin.z+(rng.nextDouble()*2-1)*margin),r);
        Circle prev=first;List<Phase> list=new ArrayList<>();double[] ratios={.72,.49,.30,.15,.035,.02};int[] damage={2,4,7,10,15,25};
        for(int i=0;i<ratios.length;i++){double nr=r*ratios[i];double max=prev.radius-nr;double angle=rng.nextDouble()*Math.PI*2;double offset=max*(.2+.65*rng.nextDouble());
            if(i==ratios.length-1)offset=prev.radius*1.3;
            Position candidate=new Position(prev.center.x+Math.cos(angle)*offset,prev.center.z+Math.sin(angle)*offset);
            if(first.center.distance(candidate)+nr>r)candidate=prev.center;
            Circle next=new Circle(candidate,nr);list.add(new Phase(next,seconds*20,seconds*20,damage[i]));prev=next;
        }list.add(new Phase(new Circle(prev.center,.001),0,1200,35));return new GasZone(first,list,true);
    }
    public View view(){Phase p=phases.get(Math.min(index,phases.size()-1));boolean done=index>=phases.size();return new View(current,done?current:p.target,Math.min(index+1,phases.size()),done?0:p.waitTicks+p.shrinkTicks-elapsed,!done&&elapsed>=p.waitTicks,done&&closeAtEnd?100:p.damagePerSecond,done&&closeAtEnd);}
    public void tick(){if(index>=phases.size())return;Phase p=phases.get(index);elapsed++;double f=Math.max(0,Math.min(1,(elapsed-p.waitTicks)/(double)p.shrinkTicks));current=new Circle(new Position(from.center.x+(p.target.center.x-from.center.x)*f,from.center.z+(p.target.center.z-from.center.z)*f),from.radius+(p.target.radius-from.radius)*f);if(elapsed>=p.waitTicks+p.shrinkTicks){current=from=p.target;index++;elapsed=0;}}
    public boolean outside(Position p){return (closeAtEnd&&index>=phases.size())||!current.contains(p);}
}
