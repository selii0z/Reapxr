package fr.reapxr.games.core;
import java.util.*;
import static fr.reapxr.games.core.ArenaEffects.WorldAction.*;
public final class SpatialCombatCuesTest {
    private static int checks;
    private static void check(boolean b){if(!b)throw new AssertionError("check "+(checks+1));checks++;}
    public static void main(String[] args){
        var id=UUID.randomUUID();var other=UUID.randomUUID();var pos=new ArenaDefinition.Block(0,70,0);var outside=new ArenaDefinition.Block(100,70,0);
        var bounds=new ArenaDefinition.Bounds(new ArenaDefinition.Block(-40,60,-40),new ArenaDefinition.Block(40,100,40));
        var c=new SpatialCombatCues(id,bounds);
        check(c.resolved(other,0,pos,SMOKE).isEmpty());check(c.resolved(id,0,outside,SMOKE).isEmpty());check(c.activeClouds()==0);
        var initial=c.resolved(id,0,pos,SMOKE);check(initial.size()==1);check(initial.getFirst().sound().orElseThrow()==SpatialCombatCues.Sound.SMOKE);check(c.activeClouds()==1);
        for(int t=1;t<200;t++){var pulses=c.tick(id,t);check(pulses.size()==(t%10==0?1:0));for(var pulse:pulses){check(pulse.sound().isEmpty());check(pulse.at().equals(pos));check(pulse.particles().orElseThrow().particle()==CombatFeedback.Particle.SMOKE);}check(c.tick(id,t).isEmpty());}
        check(c.tick(id,200).isEmpty());check(c.activeClouds()==0);check(c.tick(id,10).isEmpty());
        for(var action:ArenaEffects.WorldAction.values()){var cues=c.resolved(id,201,pos,action);check(cues.size()==(action==CARE_PACKAGE?0:1));if(!cues.isEmpty()){check(cues.getFirst().sound().isPresent());check(cues.getFirst().at().equals(pos));}}
        for(int n=0;n<100;n++)c.resolved(id,202,pos,SMOKE);check(c.activeClouds()==64);check(c.tick(other,250).isEmpty());check(c.tick(id,250).size()==64);check(c.tick(id,250).isEmpty());check(c.tick(id,402).isEmpty());check(c.activeClouds()==0);
        c.resolved(id,403,pos,SMOKE);c.close();check(c.activeClouds()==0);check(c.tick(id,420).isEmpty());check(c.resolved(id,421,pos,SMOKE).isEmpty());
        System.out.println("PASS: "+checks+" checks (match-scoped spatial cues, persistent smoke, sound, cleanup and bounds)");
    }
}
