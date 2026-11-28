package fr.reapxr.games.core;
import java.time.LocalDate;
import java.util.*;
import java.util.function.IntToLongFunction;
import static fr.reapxr.games.core.MilitaryChallenges.*;
import static fr.reapxr.games.core.MilitaryEquipment.*;
/** Immutable, player-scoped projections for future server-to-client menu packets.
 * No client supplied rank, progress or identity is trusted. Use MilitaryProgressService for mutations. */
public final class MilitaryMenuViews {
    public record AccessoryRow(String id,String slot,int level,boolean unlocked){}
    public record CamoRow(WeaponProgress.Challenge challenge,long current,long target,boolean unlocked){}
    public record WeaponRow(String id,String type,boolean secondary,int requiredRank,boolean unlocked,int level,long xp,long requiredXp,int unlockedAccessories,int totalAccessories){}
    public record WeaponDetail(WeaponRow weapon,List<AccessoryRow> accessories,List<CamoRow> camouflages){public WeaponDetail{accessories=List.copyOf(accessories);camouflages=List.copyOf(camouflages);}}
    public record ClassRow(int slot,MilitaryArmory.Loadout loadout,boolean selectable,String reason){}
    public record UnlockRow(String id,String category,int rank,boolean unlocked){}
    public record RankView(MilitaryRank rank,long requiredXp,boolean canPrestige,boolean customClasses,int highestRank,List<UnlockRow> unlocks){public RankView{unlocks=List.copyOf(unlocks);}}
    public record ChallengeRow(Challenge challenge,long current,boolean complete){}
    public record ChallengeView(LocalDate date,LocalDate nextDaily,LocalDate nextWeekly,List<ChallengeRow> daily,List<ChallengeRow> weekly,List<ChallengeRow> permanent){public ChallengeView{daily=List.copyOf(daily);weekly=List.copyOf(weekly);permanent=List.copyOf(permanent);}}
    public record Home(RankView rank,List<WeaponRow> weapons,List<MilitaryArmory.Loadout> presets,List<ClassRow> classes,ChallengeView challenges){public Home{weapons=List.copyOf(weapons);presets=List.copyOf(presets);classes=List.copyOf(classes);}}
    private final ArmoryCatalog catalog;private final IntToLongFunction rankCurve,weaponCurve;
    public MilitaryMenuViews(ArmoryCatalog catalog,IntToLongFunction rankCurve,IntToLongFunction weaponCurve){this.catalog=Objects.requireNonNull(catalog);this.rankCurve=Objects.requireNonNull(rankCurve);this.weaponCurve=Objects.requireNonNull(weaponCurve);}
    private static long threshold(IntToLongFunction curve,int level){long n=curve.applyAsLong(level);if(n<=0)throw new IllegalArgumentException("XP curve");return n;}
    private WeaponRow row(ArmoryCatalog.Weapon w,MilitaryArmory arm,MilitaryRank rank){var p=arm.progress(w.id());return new WeaponRow(w.id(),w.type(),w.secondary(),w.rank(),rank.unlocked(w.rank()),p.level(),p.xp(),threshold(weaponCurve,p.level()),arm.unlockedAccessories(w.id()).size(),w.accessories().size());}
    public WeaponDetail weapon(MilitaryProfile profile,String id){var arm=MilitaryArmory.restore(catalog,profile.armory());var w=catalog.weapon(id);var p=arm.progress(id);var accessories=w.accessories().entrySet().stream().map(e->new AccessoryRow(e.getKey(),catalog.accessory(e.getKey()).slot(),e.getValue(),p.level()>=e.getValue())).sorted(Comparator.comparingInt(AccessoryRow::level).thenComparing(AccessoryRow::id)).toList();var cam=Arrays.stream(WeaponProgress.Challenge.values()).map(c->new CamoRow(c,p.counters().getOrDefault(c,0L),c.target,p.camouflageUnlocked(c))).toList();return new WeaponDetail(row(w,arm,profile.challenges().rank()),accessories,cam);}
    public Home home(MilitaryProfile profile,LocalDate serverDate){var arm=MilitaryArmory.restore(catalog,profile.armory());var rank=profile.challenges().rank();var weapons=catalog.weapons().values().stream().map(w->row(w,arm,rank)).sorted(Comparator.comparingInt(WeaponRow::requiredRank).thenComparing(WeaponRow::id)).toList();var classes=new ArrayList<ClassRow>();for(int i=0;i<10;i++){var l=arm.saved(i).orElse(null);String reason=!rank.customClasses()?"CUSTOM_LOCKED":l==null?"EMPTY":null;if(reason==null)try{arm.validate(l,rank);}catch(IllegalArgumentException ex){reason="LOADOUT_LOCKED";}classes.add(new ClassRow(i,l,reason==null,reason));}
        var unlocks=new ArrayList<UnlockRow>();for(var w:weapons)unlocks.add(new UnlockRow(w.id(),"WEAPON",w.requiredRank(),w.unlocked()));for(var p:Perk.values())unlocks.add(new UnlockRow(p.name(),p.category.name(),p.rank,rank.unlocked(p.rank)));for(var p:Offensive.values())unlocks.add(new UnlockRow(p.name(),"OFFENSIVE",p.rank,rank.unlocked(p.rank)));for(var p:Tactical.values())unlocks.add(new UnlockRow(p.name(),"TACTICAL",p.rank,rank.unlocked(p.rank)));for(var b:KillstreakTracker.Bonus.values())if(b!=KillstreakTracker.Bonus.NUKE)unlocks.add(new UnlockRow(b.name(),"KILLSTREAK",bonusRank(b),rank.unlocked(bonusRank(b))));unlocks.sort(Comparator.comparingInt(UnlockRow::rank).thenComparing(UnlockRow::category).thenComparing(UnlockRow::id));
        var rv=new RankView(rank,threshold(rankCurve,rank.level()),profile.active()==null&&rank.canPrestige(rankCurve),rank.customClasses(),profile.challenges().highestRank(),unlocks);return new Home(rv,weapons,arm.presets(),classes,challenges(profile,serverDate));}
    public ChallengeView challenges(MilitaryProfile profile,LocalDate serverDate){var ledger=new MilitaryChallenges(profile.challenges(),rankCurve);ledger.refresh(serverDate);var s=ledger.snapshot();return new ChallengeView(s.date(),s.date().plusDays(1),week(s.date()).plusWeeks(1),rows(ledger,Period.DAILY),rows(ledger,Period.WEEKLY),rows(ledger,Period.PERMANENT));}
    private static List<ChallengeRow> rows(MilitaryChallenges ledger,Period p){var s=ledger.snapshot();return ledger.active(p).stream().map(c->{long n=s.progress().getOrDefault(c.id(),0L);return new ChallengeRow(c,n,n==c.target());}).toList();}
}
