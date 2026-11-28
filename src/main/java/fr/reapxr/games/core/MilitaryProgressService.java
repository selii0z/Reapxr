package fr.reapxr.games.core;
import java.io.*;
import fr.reapxr.games.zombies.ZombieRun;
import fr.reapxr.games.zombies.ZombieResultRules;
import java.time.*;
import java.util.*;
import java.util.function.IntToLongFunction;
import static fr.reapxr.games.core.MilitaryChallenges.*;
/** Trusted server events only. Not a network handler. One service/store per world.
 * Profile changes are committed together; no separate XP or reward payout. */
public final class MilitaryProgressService {
    public record WeaponAward(String weapon,long xp,Map<WeaponProgress.Challenge,Long> counters){public WeaponAward{Objects.requireNonNull(weapon);counters=Map.copyOf(counters);if(xp<0||counters.values().stream().anyMatch(x->x<0))throw new IllegalArgumentException("Weapon award");}}
    public record Event(long sequence,LocalDate date,Map<Metric,Long> metrics,Map<Medal,Long> medals,long baseXp,List<WeaponAward> weapons){public Event{Objects.requireNonNull(date);metrics=Map.copyOf(metrics);medals=Map.copyOf(medals);weapons=List.copyOf(weapons);if(sequence<=0||baseXp<0)throw new IllegalArgumentException("Event");var seen=new HashSet<String>();for(var w:weapons)if(!seen.add(w.weapon))throw new IllegalArgumentException("Duplicate weapon award");}}
    public record Applied(MilitaryProfile profile,boolean applied,long militaryXp,long weaponXp,List<Challenge> unlocked){public Applied{unlocked=List.copyOf(unlocked);}}
    private final MilitaryProfileStore store;private final ArmoryCatalog catalog;private final IntToLongFunction rankCurve,weaponCurve;
    public MilitaryProgressService(MilitaryProfileStore store,ArmoryCatalog catalog,IntToLongFunction rankCurve,IntToLongFunction weaponCurve){this.store=Objects.requireNonNull(store);this.catalog=Objects.requireNonNull(catalog);this.rankCurve=Objects.requireNonNull(rankCurve);this.weaponCurve=Objects.requireNonNull(weaponCurve);}
    private record Checkpoint(MilitaryProfile before,long sequence){}
    private record Completed(MilitaryProfile before,MilitaryProfile after){}
    private final Map<UUID,Checkpoint> checkpoints=new LinkedHashMap<>();
    private final Map<UUID,Completed> completed=new LinkedHashMap<>();
    private static <T> void remember(Map<UUID,T> map,UUID player,T value,int limit){map.remove(player);map.put(player,value);while(map.size()>limit)map.remove(map.keySet().iterator().next());}
    synchronized Optional<MilitaryDossierViews.ResultView> result(UUID player,long sequence){var pair=completed.get(player);if(pair==null||pair.after.statistics().lastSequence()!=sequence)return Optional.empty();return Optional.of(MilitaryDossierViews.result(pair.before,pair.after,catalog,menuViews()));}
    private List<MilitaryProfile> rankingCache;private long rankingReadNanos;
    synchronized List<MilitaryProfile> leaderboardProfiles()throws IOException{
        long now=System.nanoTime();if(rankingCache==null||now-rankingReadNanos>=60_000_000_000L){rankingCache=store.leaderboardProfiles();rankingReadNanos=now;}return rankingCache;
    }
    MilitaryMenuViews menuViews(){return new MilitaryMenuViews(catalog,rankCurve,weaponCurve);}
    public synchronized MilitaryProfile loadOrCreate(UUID p,LocalDate date,long seed)throws IOException{var old=store.read(p);if(old.isPresent()){MilitaryArmory.restore(catalog,old.get().armory());return old.get();}var next=MilitaryProfile.initial(p,date,seed,catalog,rankCurve);store.commit(old,next);return next;}
    private MilitaryProfile load(UUID p)throws IOException{var v=store.read(p).orElseThrow(()->new IOException("Unknown profile"));MilitaryArmory.restore(catalog,v.armory());return v;}
    private MilitaryChallenges ledger(MilitaryProfile p){return new MilitaryChallenges(p.challenges(),rankCurve);}
    private MilitaryProfile commit(MilitaryProfile old,MilitaryProfile next)throws IOException{store.commit(Optional.of(old),next);return next;}
    public synchronized MilitaryProfile start(UUID player,long match,UUID id,Mode mode,String map,boolean eligible,LocalDate date)throws IOException{
        var old=load(player);if(match<=0||match>store.readCounter())throw new IllegalArgumentException("Unallocated match");var c=ledger(old);c.refresh(date);c.start(match);var next=commit(old,new MilitaryProfile(player,c.snapshot(),old.armory(),old.statistics(),old.cosmetics(),new MilitaryProfile.Active(id,mode,map,eligible,0,0)));remember(checkpoints,player,new Checkpoint(old,match),100);return next;
    }
    public synchronized Applied apply(UUID player,long match,UUID id,Event event)throws IOException{
        var old=load(player);var a=old.active();if(a==null||old.challenges().match()!=match||!a.id().equals(id)||event.sequence()<=old.challenges().sequence())return new Applied(old,false,0,0,List.of());
        if(a.mode()==Mode.ZOMBIES)throw new IllegalArgumentException("Zombies XP is awarded at finish only");
        var c=ledger(old);var result=c.apply(match,event.sequence(),event.date(),a.mode(),event.metrics(),event.medals(),event.baseXp(),a.eligible());var arm=MilitaryArmory.restore(catalog,old.armory());long wx=0;
        if(a.eligible())for(var award:event.weapons()){arm.awardXp(award.weapon(),award.xp(),weaponCurve);for(var e:award.counters().entrySet())arm.countChallenge(award.weapon(),e.getKey(),e.getValue());wx=Math.addExact(wx,award.xp());}
        var next=new MilitaryProfile(player,result.snapshot(),arm.snapshot(),old.statistics(),old.cosmetics(),new MilitaryProfile.Active(id,a.mode(),a.map(),a.eligible(),Math.addExact(a.militaryXp(),result.xp()),Math.addExact(a.weaponXp(),wx)));
        commit(old,next);return new Applied(next,true,result.xp(),wx,result.unlocked());
    }
    /** No second XP payout. Final report comes from the authoritative match accumulator.
     * After restart, close with INTERRUPTED if the adapter cannot resume the match. */
    public synchronized boolean finish(MilitaryStatistics.Report report)throws IOException{
        var old=load(report.player());var a=old.active();if(report.sequence()<=old.statistics().lastSequence())return false;
        if(a==null||report.sequence()!=old.challenges().match()||!a.id().equals(report.matchId())||a.mode()!=report.mode()||!a.map().equals(report.mapId())||a.eligible()!=report.eligible())throw new IllegalArgumentException("Report/session mismatch");
        var r=new MilitaryStatistics.Report(report.sequence(),report.matchId(),report.player(),report.mode(),report.mapId(),report.endedAt(),report.ticks(),report.outcome(),report.eligible(),report.placement(),report.counts(),report.bestStreak(),report.weapons(),a.militaryXp(),a.weaponXp());
        var stats=new MilitaryStatistics(old.statistics());if(!stats.record(r))throw new IllegalStateException("Duplicate report ID");var c=ledger(old);c.close(report.sequence());var next=commit(old,new MilitaryProfile(old.player(),c.snapshot(),old.armory(),stats.snapshot(),old.cosmetics(),null));var checkpoint=checkpoints.remove(old.player());if(checkpoint!=null&&checkpoint.sequence()==report.sequence())remember(completed,old.player(),new Completed(checkpoint.before(),next),100);else completed.remove(old.player());return true;
    }
    /** Trusted server only. Board includes map and solo/group/personal classification. */
    public synchronized MilitaryProfile startZombie(UUID player,long match,UUID id,int board,boolean eligible,LocalDate date)throws IOException{
        return start(player,match,id,Mode.ZOMBIES,zombieBoard(board),eligible,date);
    }
    private static String zombieBoard(int board){if(board<0||board>=12)throw new IllegalArgumentException("Zombie board");return "zombies:board_"+board;}
    /** Commits final XP, rank unlocks, statistics and session closure atomically.
     * A normal endless survival run ends in LOSS. Interrupted/abandoned runs use finish() without XP.
     * Replaying a committed report returns the original report, not another XP award. */
    public synchronized Optional<MilitaryStatistics.Report> finishZombie(long match,UUID id,ZombieRun.Result result,Instant endedAt,LocalDate date)throws IOException{
        Objects.requireNonNull(id);Objects.requireNonNull(result);Objects.requireNonNull(endedAt);Objects.requireNonNull(date);
        if(match<=0||result.ticks()<=0||result.waves()<0||result.kills()<0||result.xp()!=ZombieResultRules.xp(result.waves()))throw new IllegalArgumentException("Zombie result");
        String map=zombieBoard(result.board());var old=load(result.player());
        var counts=new MilitaryStatistics.Counts(Map.of(MilitaryStatistics.Metric.ZOMBIE_KILLS,(long)result.kills(),MilitaryStatistics.Metric.ZOMBIE_WAVES,(long)result.waves()));
        if(match<=old.statistics().lastSequence()){
            return old.statistics().history().stream().filter(r->r.sequence()==match&&r.matchId().equals(id)&&r.mode()==Mode.ZOMBIES&&r.mapId().equals(map)&&r.outcome()==MilitaryStatistics.Outcome.LOSS&&r.ticks()==result.ticks()&&r.counts().equals(counts)).findFirst();
        }
        var a=old.active();if(a==null||old.challenges().match()!=match||!a.id().equals(id)||a.mode()!=Mode.ZOMBIES||!a.map().equals(map)||old.challenges().sequence()!=0)throw new IllegalArgumentException("Zombie session mismatch");
        var c=ledger(old);var award=c.apply(match,1,date,Mode.ZOMBIES,Map.of(),Map.of(),result.xp(),a.eligible());
        var report=new MilitaryStatistics.Report(match,id,old.player(),Mode.ZOMBIES,map,endedAt,result.ticks(),MilitaryStatistics.Outcome.LOSS,a.eligible(),OptionalInt.empty(),counts,0,Map.of(),award.xp(),0);
        var stats=new MilitaryStatistics(old.statistics());if(!stats.record(report))throw new IllegalStateException("Duplicate zombie report");c.close(match);
        var next=commit(old,new MilitaryProfile(old.player(),c.snapshot(),old.armory(),stats.snapshot(),old.cosmetics(),null));
        var checkpoint=checkpoints.remove(old.player());if(checkpoint!=null&&checkpoint.sequence()==match)remember(completed,old.player(),new Completed(checkpoint.before(),next),100);else completed.remove(old.player());
        return Optional.of(report);
    }
    private static void requireIdle(MilitaryProfile profile){if(profile.active()!=null)throw new IllegalStateException("Profile edit during match");}
    public synchronized MilitaryProfile prestige(UUID player)throws IOException{var old=load(player);requireIdle(old);var c=ledger(old);c.prestige();return commit(old,new MilitaryProfile(player,c.snapshot(),old.armory(),old.statistics(),old.cosmetics(),null));}
    public synchronized MilitaryProfile saveClass(UUID player,int slot,MilitaryArmory.Loadout loadout)throws IOException{var old=load(player);requireIdle(old);var arm=MilitaryArmory.restore(catalog,old.armory());arm.save(slot,loadout,old.challenges().rank());return commit(old,new MilitaryProfile(player,old.challenges(),arm.snapshot(),old.statistics(),old.cosmetics(),old.active()));}
    public synchronized MilitaryProfile selectCosmetics(UUID player,String op,String title,String card)throws IOException{var old=load(player);requireIdle(old);var selected=MilitaryCosmetics.select(old.challenges(),op,title,card);return commit(old,new MilitaryProfile(player,old.challenges(),old.armory(),old.statistics(),selected,old.active()));}
}
