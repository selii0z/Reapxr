package fr.reapxr.games.core;
import java.util.*;
import static fr.reapxr.games.core.MilitaryEquipment.*;
public final class ArenaPerkProjectionTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    public static void main(String[] args){
        UUID session=UUID.randomUUID(),fighter=UUID.randomUUID();
        var neutral=ArenaPerkProjection.from(session,fighter,0,Optional.empty());
        check(neutral.movementFactor()==1 && !neutral.infiniteSprint() && neutral.reloadTicks(101)==101 && neutral.regenDelayTicks()==100);
        for(var a:Perk.values())for(var b:Perk.values())for(var c:Perk.values()){
            if(a.category!=Category.MOBILITY||b.category!=Category.PROTECTION||c.category!=Category.SPECIALIZATION)continue;
            var p=ArenaPerkProjection.from(session,fighter,2,Optional.of(new Perks(Set.of(a,b,c))));
            check(p.session().equals(session)&&p.fighter().equals(fighter)&&p.life()==2);
            check(p.movementFactor()==(a==Perk.AGILITY?1.15:1));
            check(p.infiniteSprint()==(a==Perk.MARATHON));
            check(p.reloadTicks(101)==(a==Perk.FAST_RELOAD?76:101));
            check(p.switchTicks(101)==(a==Perk.DEXTERITY?76:101));
            check(p.fallDamageFactor()==(a==Perk.ATHLETE?.5:1));
            check(p.regenDelayTicks()==(b==Perk.REGENERATION?60:100));
            check(p.thermalHidden()==(b==Perk.COLD_BLOODED));
            check(p.footstepVolumeFactor()==(c==Perk.DEAD_SILENCE?.25:1));
            check(p.scavenges()==(c==Perk.SCAVENGER));
            check(p.equipmentDetection()==(c==Perk.ENGINEER));
            check(p.reloadTicks(0)==0&&p.reloadTicks(1)==1&&p.switchTicks(1)==1);
        }
        try{neutral.reloadTicks(-1);throw new AssertionError("negative duration");}catch(IllegalArgumentException ok){check(true);}
        System.out.println("PASS: "+checks+" checks (all 125 perk combinations, neutral values and bounded durations)");
    }
}
