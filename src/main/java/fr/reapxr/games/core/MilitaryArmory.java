package fr.reapxr.games.core;
import java.util.*;
import java.util.function.IntToLongFunction;
import static fr.reapxr.games.core.MilitaryEquipment.*;
/** Player-scoped armory; server thread only. Immutable snapshots for a future persistent codec. */
public final class MilitaryArmory {
    public record GunChoice(String id,List<String> attachments){public GunChoice{Objects.requireNonNull(id);attachments=List.copyOf(attachments);}}
    public record Loadout(String name,GunChoice primary,GunChoice secondary,Perks perks,Offensive offensive,Tactical tactical,Set<KillstreakTracker.Bonus> bonuses){
        public Loadout{Objects.requireNonNull(name);name=name.strip();if(name.isEmpty()||name.length()>48)throw new IllegalArgumentException("Name");Objects.requireNonNull(primary);Objects.requireNonNull(secondary);Objects.requireNonNull(perks);Objects.requireNonNull(offensive);Objects.requireNonNull(tactical);bonuses=Set.copyOf(bonuses);if(bonuses.size()>3||bonuses.contains(KillstreakTracker.Bonus.NUKE))throw new IllegalArgumentException("Killstreaks");}
    }
    public record Snapshot(Map<String,WeaponProgress> progress,Map<Integer,Loadout> classes){public Snapshot{progress=Map.copyOf(progress);classes=Map.copyOf(classes);}}
    private final ArmoryCatalog catalog;
    private final Map<String,WeaponProgress> progress=new HashMap<>();
    private final Map<Integer,Loadout> classes=new HashMap<>();
    private final List<Loadout> presets;
    public MilitaryArmory(ArmoryCatalog catalog){this.catalog=Objects.requireNonNull(catalog);this.presets=List.of(preset("Assaut","m4a1"),preset("Reconnaissance","hk_mp5a5"),preset("Soutien","m249"),preset("Précision","m700"),preset("Intervention","m870"));for(var c:presets)validate(c,MilitaryRank.initial());}
    private static Loadout preset(String name,String primary){return new Loadout(name,new GunChoice("tacz:"+primary,List.of()),new GunChoice("tacz:glock_17",List.of()),new Perks(Set.of(Perk.MARATHON,Perk.BLAST_SHIELD,Perk.SCAVENGER)),Offensive.FRAG,Tactical.FLASH,Set.of(KillstreakTracker.Bonus.RECON));}
    public List<Loadout> presets(){return presets;}
    public WeaponProgress progress(String id){catalog.weapon(id);return progress.getOrDefault(id,WeaponProgress.initial());}
    public void awardXp(String id,long xp,IntToLongFunction curve){progress.put(id,progress(id).gain(xp,curve));}
    public void countChallenge(String id,WeaponProgress.Challenge c,long amount){progress.put(id,progress(id).count(c,amount));}
    public Set<String> unlockedAccessories(String id){int level=progress(id).level();var set=new TreeSet<String>();catalog.weapon(id).accessories().forEach((a,l)->{if(l<=level)set.add(a);});return Set.copyOf(set);}
    public void save(int slot,Loadout loadout,MilitaryRank rank){checkSlot(slot);if(!rank.customClasses())throw new IllegalStateException("Custom classes locked");validate(loadout,rank);classes.put(slot,loadout);}
    public Optional<Loadout> saved(int slot){checkSlot(slot);return Optional.ofNullable(classes.get(slot));}
    public Loadout select(int slot,MilitaryRank rank){if(!rank.customClasses())throw new IllegalStateException("Custom classes locked");var loadout=saved(slot).orElseThrow(()->new IllegalStateException("Empty class"));validate(loadout,rank);return loadout;}
    public KillstreakTracker tracker(Loadout loadout,MilitaryRank rank){validate(loadout,rank);return new KillstreakTracker(loadout.bonuses(),loadout.perks().has(Perk.DETERMINATION));}
    private static void checkSlot(int slot){if(slot<0||slot>=10)throw new IllegalArgumentException("Class slot");}
    private void validateStructure(Loadout l){
        var a=catalog.weapon(l.primary.id());var b=catalog.weapon(l.secondary.id());
        if(a.secondary()||(!b.secondary()&&!l.perks.doublePrimary())||a.id().equals(b.id()))throw new IllegalArgumentException("Weapon slots");
        catalog.validate(a.id(),l.primary.attachments(),progress(a.id()).level());catalog.validate(b.id(),l.secondary.attachments(),progress(b.id()).level());
    }
    public void validate(Loadout l,MilitaryRank rank){
        validateStructure(l);if(!rank.unlocked(catalog.weapon(l.primary.id()).rank())||!rank.unlocked(catalog.weapon(l.secondary.id()).rank()))throw new IllegalArgumentException("Weapon locked");
        for(var p:l.perks.selected())if(!rank.unlocked(p.rank))throw new IllegalArgumentException("Perk locked");
        if(!rank.unlocked(l.offensive.rank)||!rank.unlocked(l.tactical.rank))throw new IllegalArgumentException("Equipment locked");
        for(var b:l.bonuses)if(!rank.unlocked(bonusRank(b)))throw new IllegalArgumentException("Bonus locked");
    }
    public Snapshot snapshot(){return new Snapshot(progress,classes);}
    public static MilitaryArmory restore(ArmoryCatalog catalog,Snapshot snapshot){var a=new MilitaryArmory(catalog);for(var e:snapshot.progress.entrySet()){catalog.weapon(e.getKey());a.progress.put(e.getKey(),e.getValue());}for(var e:snapshot.classes.entrySet()){checkSlot(e.getKey());a.validateStructure(e.getValue());a.classes.put(e.getKey(),e.getValue());}return a;}
}
