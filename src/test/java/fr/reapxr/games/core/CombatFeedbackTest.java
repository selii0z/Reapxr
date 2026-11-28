package fr.reapxr.games.core;
import java.util.*;
public final class CombatFeedbackTest {
    private static int checks;
    private static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    private static void rejects(Runnable action){checks++;try{action.run();}catch(IllegalArgumentException ex){return;}throw new AssertionError("expected rejection");}
    public static void main(String[] args){
        var s=new CombatFeedback.Status(60,30,80);check(s.active());check(s.flashAlpha()==185);check(s.after(30).equals(new CombatFeedback.Status(30,0,50)));check(s.after(80).equals(CombatFeedback.Status.NONE));check(s.after(Long.MAX_VALUE).equals(CombatFeedback.Status.NONE));check(s.after(30).flashAlpha()<s.flashAlpha());check(!CombatFeedback.Status.NONE.active());
        rejects(()->new CombatFeedback.Status(61,0,0));rejects(()->new CombatFeedback.Status(0,61,0));rejects(()->new CombatFeedback.Status(0,0,81));rejects(()->new CombatFeedback.Status(-1,0,0));rejects(()->s.after(-1));
        for(var b:KillstreakTracker.Bonus.values())check(CombatFeedback.earned("killstreak:"+b.name()).orElseThrow()==b);
        for(String k:List.of("killstreak:","killstreak:UNKNOWN","hit","care_reward:RECON","killstreak:RECON extra"))check(CombatFeedback.earned(k).isEmpty());check(CombatFeedback.earned(null).isEmpty());
        for(var action:ArenaEffects.WorldAction.values()){
            var cue=CombatFeedback.cue(action);
            check(cue.isPresent()==(action!=ArenaEffects.WorldAction.THROWING_KNIFE&&action!=ArenaEffects.WorldAction.CARE_PACKAGE));
            cue.ifPresent(c->check(c.count()>0&&c.count()<=24&&c.spread()<=1&&c.speed()<=.05));
        }
        var at=new ArenaDefinition.Block(0,70,0);var bounds=new ArenaDefinition.Bounds(new ArenaDefinition.Block(-40,60,-40),new ArenaDefinition.Block(40,100,40));
        check(CombatFeedback.visibleCue(bounds,at,.5,70.5,.5,true,true));check(CombatFeedback.visibleCue(bounds,at,32.5,70.5,.5,true,true));
        check(!CombatFeedback.visibleCue(bounds,at,32.6,70.5,.5,true,true));check(!CombatFeedback.visibleCue(bounds,at,.5,70.5,.5,false,true));check(!CombatFeedback.visibleCue(bounds,at,.5,70.5,.5,true,false));
        check(!CombatFeedback.visibleCue(bounds,at,Double.NaN,70.5,.5,true,true));check(!CombatFeedback.visibleCue(bounds,new ArenaDefinition.Block(41,70,0),41.5,70.5,.5,true,true));
        System.out.println("PASS: "+checks+" checks (bounded personal combat feedback, fade, notifications)");
    }
}
