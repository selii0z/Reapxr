package fr.reapxr.games.core;

import java.util.*;
import static fr.reapxr.games.core.MilitaryEquipment.*;

/** Server-authoritative class projection. No item creation or world mutation. */
public final class MatchLoadouts {
    private MatchLoadouts() {}
    public record Selection(boolean custom,int slot) {
        public Selection { if(slot<0||slot>=(custom?10:5))throw new IllegalArgumentException("Class slot"); }
    }
    public record Kit(String name,List<MilitaryArmory.GunChoice> guns,Optional<Perks> perks,
                      Optional<Offensive> offensive,Optional<Tactical> tactical,Set<KillstreakTracker.Bonus> bonuses,
                      boolean streaks,boolean royaleStarter) {
        public Kit {guns=List.copyOf(guns);bonuses=Set.copyOf(bonuses);if(guns.isEmpty())throw new IllegalArgumentException("Empty kit");}
        public boolean allows(String id){return guns.stream().anyMatch(g->g.id().equals(id));}
        public boolean determination(){return perks.map(p->p.has(Perk.DETERMINATION)).orElse(false);}
    }
    public static Kit starter(ArmoryCatalog catalog){catalog.weapon("tacz:glock_17");return new Kit("Départ Battle Royale",List.of(new MilitaryArmory.GunChoice("tacz:glock_17",List.of())),Optional.empty(),Optional.empty(),Optional.empty(),Set.of(),false,true);}
    public static MilitaryArmory.Loadout resolve(MilitaryArmory arm,MilitaryRank rank,Selection selection){
        var l=selection.custom()?arm.select(selection.slot(),rank):arm.presets().get(selection.slot());arm.validate(l,rank);return l;
    }
    public static Kit project(MilitaryArmory.Loadout l,GamesLobby.Settings rules,ArmoryCatalog cat,MilitaryRank rank){
        var allowed=rules.allowedWeapons();var guns=new ArrayList<MilitaryArmory.GunChoice>();
        for(var gun:List.of(l.primary(),l.secondary()))if(allowed.isEmpty()||allowed.contains(gun.id())){
            if(!rules.perks()&&!guns.isEmpty()&&!cat.weapon(gun.id()).secondary())continue;
            guns.add(gun);
        }
        // Restricted private match: only unlocked weapons, no attachments on a fallback.
        if(guns.isEmpty())allowed.stream().sorted().filter(id->rank.unlocked(cat.weapon(id).rank())).findFirst().ifPresent(id->guns.add(new MilitaryArmory.GunChoice(id,List.of())));
        if(guns.isEmpty())throw new IllegalArgumentException("No unlocked weapon allowed by salon");
        return new Kit(l.name(),guns,rules.perks()?Optional.of(l.perks()):Optional.empty(),rules.equipment()?Optional.of(l.offensive()):Optional.empty(),rules.equipment()?Optional.of(l.tactical()):Optional.empty(),rules.streaks()?l.bonuses():Set.of(),rules.streaks(),false);
    }
}
