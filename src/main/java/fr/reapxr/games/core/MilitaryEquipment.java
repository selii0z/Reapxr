package fr.reapxr.games.core;
import java.util.*;
/** Virtual game rules and provisional unlock ranks. Runtime effects belong to the arena adapter. */
public final class MilitaryEquipment {
    private MilitaryEquipment(){}
    public enum Category { MOBILITY, PROTECTION, SPECIALIZATION }
    public enum Perk {
        MARATHON(Category.MOBILITY,1), FAST_RELOAD(Category.MOBILITY,8), AGILITY(Category.MOBILITY,15), DEXTERITY(Category.MOBILITY,26), ATHLETE(Category.MOBILITY,38),
        BLAST_SHIELD(Category.PROTECTION,1), GHOST(Category.PROTECTION,12), REGENERATION(Category.PROTECTION,20), COLD_BLOODED(Category.PROTECTION,32), RESISTANCE(Category.PROTECTION,44),
        SCAVENGER(Category.SPECIALIZATION,1), DEAD_SILENCE(Category.SPECIALIZATION,10), ENGINEER(Category.SPECIALIZATION,18), DETERMINATION(Category.SPECIALIZATION,35), OVERKILL(Category.SPECIALIZATION,48);
        public final Category category;public final int rank;Perk(Category c,int r){category=c;rank=r;}
    }
    public enum Offensive { FRAG(1), SEMTEX(7), MOLOTOV(14), THROWING_KNIFE(21), CLAYMORE(28), PROXIMITY_MINE(42), C4(50);public final int rank;Offensive(int r){rank=r;} }
    public enum Tactical { FLASH(1), STUN(6), SMOKE(11), STIM(19), HEARTBEAT(30), DECOY(40), TROPHY(52);public final int rank;Tactical(int r){rank=r;} }
    public static int bonusRank(KillstreakTracker.Bonus b){return switch(b){case RECON->1;case JAMMER->8;case CARE_PACKAGE->15;case AIRSTRIKE->23;case ADVANCED_RECON->35;case JUGGERNAUT->49;case NUKE->1;};}
    public record Perks(Set<Perk> selected) {
        public Perks {selected=Set.copyOf(selected);var cats=EnumSet.noneOf(Category.class);for(Perk p:selected)if(!cats.add(p.category))throw new IllegalArgumentException("One perk per category");if(cats.size()!=3)throw new IllegalArgumentException("Three perks required");}
        public boolean has(Perk p){return selected.contains(p);}
        public double reloadTimeFactor(){return has(Perk.FAST_RELOAD)?.75:1;}
        public double movementFactor(){return has(Perk.AGILITY)?1.15:1;}
        public boolean infiniteSprint(){return has(Perk.MARATHON);}
        public boolean ordinaryReconHidden(){return has(Perk.GHOST);}
        public boolean thermalHidden(){return has(Perk.COLD_BLOODED);}
        public boolean doublePrimary(){return has(Perk.OVERKILL);}
        public double switchTimeFactor(){return has(Perk.DEXTERITY)?.75:1;}
        public double fallDamageFactor(){return has(Perk.ATHLETE)?.5:1;}
        public double explosiveDamageFactor(){return has(Perk.BLAST_SHIELD)?.65:1;}
        public int regenDelayTicks(){return has(Perk.REGENERATION)?60:100;}
        public double impairmentTimeFactor(){return has(Perk.RESISTANCE)?.5:1;}
        public boolean scavenges(){return has(Perk.SCAVENGER);}
        public double footstepVolumeFactor(){return has(Perk.DEAD_SILENCE)?.25:1;}
        public boolean equipmentDetection(){return has(Perk.ENGINEER);}
        public int threshold(KillstreakTracker.Bonus b){return b.threshold()-(has(Perk.DETERMINATION)&&b!=KillstreakTracker.Bonus.NUKE?1:0);}
    }
}
