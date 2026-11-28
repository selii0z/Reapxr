package fr.reapxr.games.core;

import java.util.*;
import static fr.reapxr.games.core.MilitaryStatistics.*;
import static fr.reapxr.games.core.MilitaryChallenges.Mode;
import static fr.reapxr.games.core.MilitaryChallenges.Medal;
import static fr.reapxr.games.core.MilitaryCosmetics.Kind;

/** Read-only server-side menu projections. The caller authenticates the viewer and supplies trusted profiles. */
public final class MilitaryDossierViews {
    private MilitaryDossierViews() {}
    public record MapRow(Mode mode,String map,Summary summary) {}
    public record WeaponRow(String id,Counts counts,int level) {}
    public record Dossier(MilitaryRank rank,Summary summary,List<MapRow> maps,List<WeaponRow> weapons,List<Report> history,Map<Medal,Long> medals) {
        public Dossier { maps=List.copyOf(maps);weapons=List.copyOf(weapons);history=List.copyOf(history);medals=Map.copyOf(medals); }
    }
    public record CosmeticRow(String id,Kind kind,String name,MilitaryCosmetics.Requirement requirement,Medal medal,long current,long target,boolean unlocked,boolean selected) {}
    public record CollectionView(List<CosmeticRow> items,Map<Kind,Long> owned,Map<Kind,Long> total) {
        public CollectionView { items=List.copyOf(items);owned=Map.copyOf(owned);total=Map.copyOf(total); }
    }
    public record WeaponChange(String id,WeaponProgress before,WeaponProgress after,List<String> newAccessories,Set<WeaponProgress.Challenge> newCamouflages) {
        public WeaponChange { newAccessories=List.copyOf(newAccessories);newCamouflages=Set.copyOf(newCamouflages); }
    }
    public record ResultView(Report report,MilitaryRank rankBefore,MilitaryRank rankAfter,List<WeaponChange> weapons,Map<Medal,Long> medals,Map<MilitaryChallenges.Period,Long> completedChallenges,List<String> newCosmetics,List<MilitaryMenuViews.UnlockRow> newRankUnlocks) {
        public ResultView { weapons=List.copyOf(weapons);medals=Map.copyOf(medals);completedChallenges=Map.copyOf(completedChallenges);newCosmetics=List.copyOf(newCosmetics);newRankUnlocks=List.copyOf(newRankUnlocks); }
    }
    public static Dossier dossier(MilitaryProfile profile,Optional<Mode> filter) {
        var s=profile.statistics();var maps=s.maps().entrySet().stream().filter(e->filter.isEmpty()||e.getKey().mode()==filter.get()).map(e->new MapRow(e.getKey().mode(),e.getKey().mapId(),e.getValue())).sorted(Comparator.comparing((MapRow r)->r.mode().name()).thenComparing(MapRow::map)).toList();
        // Per-weapon lifetime totals are global; mode-specific totals are not persisted by the current schema.
        var weapons=filter.isPresent()?List.<WeaponRow>of():s.weapons().entrySet().stream().map(e->new WeaponRow(e.getKey(),e.getValue(),profile.armory().progress().getOrDefault(e.getKey(),WeaponProgress.initial()).level())).sorted(Comparator.comparingLong((WeaponRow w)->w.counts().kills()).reversed().thenComparing(WeaponRow::id)).toList();
        return new Dossier(profile.challenges().rank(),filter.map(s::mode).orElse(s.global()),maps,weapons,s.recent(filter),filter.isPresent()?Map.of():profile.challenges().medals());
    }
    public static CollectionView collection(MilitaryProfile p) {
        var s=p.challenges();var rows=new ArrayList<CosmeticRow>();var owned=new EnumMap<Kind,Long>(Kind.class);var total=new EnumMap<Kind,Long>(Kind.class);
        for(var c:MilitaryCosmetics.CATALOG){long current=switch(c.requirement()){case RANK->s.highestRank();case PERMANENT_CHALLENGES->s.completed().getOrDefault(MilitaryChallenges.Period.PERMANENT,0L);case MEDAL->s.medals().getOrDefault(c.medal(),0L);};String selected=switch(c.kind()){case OPERATOR->p.cosmetics().operator();case TITLE->p.cosmetics().title();case CALLING_CARD->p.cosmetics().callingCard();};boolean unlocked=c.unlocked(s);rows.add(new CosmeticRow(c.id(),c.kind(),c.name(),c.requirement(),c.medal(),Math.min(current,c.target()),c.target(),unlocked,c.id().equals(selected)));total.merge(c.kind(),1L,Long::sum);if(unlocked)owned.merge(c.kind(),1L,Long::sum);}
        return new CollectionView(rows,owned,total);
    }
    public static List<MilitaryLeaderboards.Entry> leaderboard(Collection<MilitaryProfile> profiles,MilitaryLeaderboards.Category category,Optional<Mode> mode,Optional<Set<UUID>> friends,int limit){
        var rows=profiles.stream().map(p->new MilitaryLeaderboards.Profile(p.statistics(),p.challenges().rank(),p.armory().progress().values().stream().filter(w->w.level()==50).count(),p.challenges().completed().values().stream().reduce(0L,Math::addExact))).toList();
        return MilitaryLeaderboards.rank(rows,category,mode,friends,limit);
    }
    /** Requires a trusted pre-start checkpoint and the just-committed finished profile. Never use arbitrary historical snapshots. */
    public static ResultView result(MilitaryProfile before,MilitaryProfile after,ArmoryCatalog catalog,MilitaryMenuViews views) {
        if(!before.player().equals(after.player())||before.active()!=null||after.active()!=null)throw new IllegalArgumentException("Result profile/session");
        var report=after.statistics().history().stream().reduce((a,b)->b).orElseThrow(()->new IllegalArgumentException("No report"));
        if(report.sequence()!=after.challenges().match()||report.sequence()<=before.challenges().match()||before.statistics().lastSequence()>=report.sequence())throw new IllegalArgumentException("Result sequence");
        // An intervening match would be visible in the history watermark, even if it is ineligible.
        var history=after.statistics().history();long previous=history.size()>1?history.get(history.size()-2).sequence():0;
        if(previous!=before.statistics().lastSequence())throw new IllegalArgumentException("Intervening report");
        var oldArm=MilitaryArmory.restore(catalog,before.armory());var newArm=MilitaryArmory.restore(catalog,after.armory());var changes=new ArrayList<WeaponChange>();
        for(String id:new TreeSet<>(after.armory().progress().keySet())){var old=oldArm.progress(id);var next=newArm.progress(id);if(old.equals(next))continue;var accessories=new TreeSet<>(newArm.unlockedAccessories(id));accessories.removeAll(oldArm.unlockedAccessories(id));var cam=new HashSet<>(next.unlockedCamouflages());cam.removeAll(old.unlockedCamouflages());changes.add(new WeaponChange(id,old,next,new ArrayList<>(accessories),cam));}
        var medals=new EnumMap<Medal,Long>(Medal.class);for(var m:Medal.values()){long diff=after.challenges().medals().getOrDefault(m,0L)-before.challenges().medals().getOrDefault(m,0L);if(diff<0)throw new IllegalArgumentException("Medal rollback");if(diff>0)medals.put(m,diff);}
        var completed=new EnumMap<MilitaryChallenges.Period,Long>(MilitaryChallenges.Period.class);for(var period:MilitaryChallenges.Period.values()){long diff=after.challenges().completed().getOrDefault(period,0L)-before.challenges().completed().getOrDefault(period,0L);if(diff<0)throw new IllegalArgumentException("Challenge rollback");if(diff>0)completed.put(period,diff);}
        var newCosmetics=new TreeSet<>(MilitaryCosmetics.owned(after.challenges()));newCosmetics.removeAll(MilitaryCosmetics.owned(before.challenges()));
        var oldRank=before.challenges().rank();var unlocks=views.home(after,after.challenges().date()).rank().unlocks().stream().filter(u->u.unlocked()&&!oldRank.unlocked(u.rank())).toList();
        return new ResultView(report,oldRank,after.challenges().rank(),changes,medals,completed,new ArrayList<>(newCosmetics),unlocks);
    }
}
