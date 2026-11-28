package fr.reapxr.games.core;
import java.util.*;
/** Game-only reward bookkeeping, no weapon/effect implementation. */
public final class KillstreakTracker {
    public enum Bonus {
        RECON(3), JAMMER(4), CARE_PACKAGE(5), AIRSTRIKE(6), ADVANCED_RECON(10), JUGGERNAUT(12), NUKE(30);
        private final int threshold; Bonus(int n){threshold=n;} public int threshold(){return threshold;}
    }
    private Set<Bonus> selected;
    private final Map<Bonus,Integer> pending=new EnumMap<>(Bonus.class);
    private boolean determination; private boolean enabled=true;
    private int streak;
    public KillstreakTracker(Set<Bonus> selected,boolean determination){
        if(selected.size()>3||selected.contains(Bonus.NUKE))throw new IllegalArgumentException("Three regular bonuses max");
        this.selected=Set.copyOf(selected);this.determination=determination;
    }
    void configure(Set<Bonus> selection,boolean determination,boolean enabled){if(streak!=0)throw new IllegalStateException("Change between lives only");if(selection.size()>3||selection.contains(Bonus.NUKE))throw new IllegalArgumentException("Bonuses");this.selected=Set.copyOf(selection);this.determination=determination;this.enabled=enabled;if(!enabled)pending.clear();}
    public int streak(){return streak;}
    public List<Bonus> elimination(boolean byBonus){
        if(byBonus||!enabled)return List.of();
        streak++;
        List<Bonus> earned=new ArrayList<>();
        for(Bonus b:Bonus.values())if((selected.contains(b)||b==Bonus.NUKE)&&streak==b.threshold()-(determination&&b!=Bonus.NUKE?1:0)){
            pending.merge(b,1,Integer::sum);earned.add(b);
        }
        return List.copyOf(earned);
    }
    void grantCareReward(Bonus b){if(b==Bonus.NUKE||b==Bonus.CARE_PACKAGE)throw new IllegalArgumentException("Invalid care reward");pending.merge(b,1,Math::addExact);}
    public void death(){streak=0;pending.remove(Bonus.NUKE);}
    public int available(Bonus b){return pending.getOrDefault(b,0);}
    public boolean consume(Bonus b){int count=available(b);if(count==0)return false;if(count==1)pending.remove(b);else pending.put(b,count-1);return true;}
}
