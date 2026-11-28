package fr.reapxr.games.core;

import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.function.IntToLongFunction;

/** Server-side challenge ledger. One profile, single writer, immutable snapshots.
 * Match numbers and event sequences must be assigned by the trusted server and persisted.
 * A checkpoint includes XP and counters together; no external XP payout is needed. */
public final class MilitaryChallenges {
    public enum Period { DAILY, WEEKLY, PERMANENT }
    public enum Mode { ROYALE, DOMINATION, DEATHMATCH, ZOMBIES }
    public enum Scope { ALL, ROYALE, DOMINATION, DEATHMATCH;
        boolean matches(Mode m){return this==ALL||name().equals(m.name());}}
    public enum Metric { KILLS, HEADSHOTS, ASSISTS, DAMAGE, WINS, FINISHES, CAPTURES, DEFENSES, CONTRACTS, REVIVES, DOUBLE_KILLS, FIVE_STREAKS, NUKES, PLAYER_KILLS, BOT_KILLS, TOP_TEN }
    public enum Medal { DOUBLE_KILL, FIVE_STREAK, TEN_STREAK, HEADSHOT, CAPTURE, DEFENSE, REVIVE, NUCLEAR, WIN, CONTRACT }
    public record Challenge(String id,Period period,Scope scope,Metric metric,long target,long xp) {}
    private record Template(Scope scope,Metric metric,long base) {}
    private static Template t(Scope s,Metric m,long b){return new Template(s,m,b);}
    private static final List<Template> TEMPLATES=List.of(
        t(Scope.ALL,Metric.KILLS,10),t(Scope.ALL,Metric.HEADSHOTS,5),t(Scope.ALL,Metric.ASSISTS,5),t(Scope.ALL,Metric.DAMAGE,1000),
        t(Scope.ALL,Metric.WINS,1),t(Scope.ALL,Metric.FINISHES,1),t(Scope.ALL,Metric.DOUBLE_KILLS,2),t(Scope.ALL,Metric.FIVE_STREAKS,1),
        t(Scope.DOMINATION,Metric.CAPTURES,3),t(Scope.DOMINATION,Metric.DEFENSES,3),t(Scope.DOMINATION,Metric.KILLS,10),t(Scope.DOMINATION,Metric.WINS,1),
        t(Scope.DEATHMATCH,Metric.KILLS,10),t(Scope.DEATHMATCH,Metric.WINS,1),t(Scope.DEATHMATCH,Metric.HEADSHOTS,5),t(Scope.DEATHMATCH,Metric.FINISHES,1),
        t(Scope.ROYALE,Metric.KILLS,3),t(Scope.ROYALE,Metric.CONTRACTS,1),t(Scope.ROYALE,Metric.REVIVES,1),t(Scope.ROYALE,Metric.TOP_TEN,1));
    public static final List<Challenge> CATALOG=createCatalog();
    private static final Map<String,Challenge> BY_ID=index();
    private static List<Challenge> createCatalog(){
        var out=new ArrayList<Challenge>();
        for(Period p:Period.values()){
            int count=switch(p){case DAILY->100;case WEEKLY->50;case PERMANENT->200;};
            // Permanent tiers include bot/player kills and nuclear medals. Weekly uses 10 broad templates.
            var ts=new ArrayList<>(TEMPLATES);
            if(p==Period.PERMANENT){ts.set(6,t(Scope.ALL,Metric.PLAYER_KILLS,5));ts.set(7,t(Scope.ALL,Metric.BOT_KILLS,20));ts.set(15,t(Scope.DEATHMATCH,Metric.NUKES,1));}
            if(p==Period.WEEKLY)ts=new ArrayList<>(List.of(ts.get(0),ts.get(1),ts.get(4),ts.get(5),ts.get(8),ts.get(9),ts.get(12),ts.get(13),ts.get(17),ts.get(19)));
            for(int i=0;i<count;i++){
                var template=ts.get(i%ts.size());int tier=i/ts.size()+1;
                long factor=switch(p){case DAILY->tier;case WEEKLY->5L*tier;case PERMANENT->(long)tier*tier;};
                long xp=switch(p){case DAILY->500L+250L*tier;case WEEKLY->2500L+1000L*tier;case PERMANENT->1000L+1000L*tier;};
                out.add(new Challenge(p.name().toLowerCase(Locale.ROOT)+String.format(Locale.ROOT,"_%03d",i+1),p,template.scope,template.metric,template.base*factor,xp));
            }
        }return List.copyOf(out);
    }
    private static Map<String,Challenge> index(){var m=new HashMap<String,Challenge>();for(var c:CATALOG)if(m.put(c.id,c)!=null)throw new IllegalStateException("Duplicate challenge");return Map.copyOf(m);}
    public static Challenge challenge(String id){return Objects.requireNonNull(BY_ID.get(id),"Unknown challenge");}
    public static LocalDate week(LocalDate date){return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));}
    public static List<Challenge> rotation(Period period,LocalDate date,long seed){
        var list=new ArrayList<>(CATALOG.stream().filter(c->c.period==period).toList());
        if(period==Period.PERMANENT)return List.copyOf(list);
        LocalDate anchor=period==Period.WEEKLY?week(date):date;
        Collections.shuffle(list,new Random(seed ^ Long.rotateLeft(anchor.toEpochDay(),17) ^ period.ordinal()*0x9E3779B97F4A7C15L));
        // Avoid offering multiple tiers of the same objective at once.
        var seen=new HashSet<String>();return list.stream().filter(c->seen.add(c.scope+":"+c.metric)).limit(period==Period.DAILY?3:5).toList();
    }
    public record Snapshot(LocalDate date,long seed,MilitaryRank rank,Map<String,Long> progress,Map<Period,Long> completed,
                           Map<Medal,Long> medals,long match,long sequence,boolean open,int highestRank) {
        public Snapshot{Objects.requireNonNull(date);Objects.requireNonNull(rank);progress=Map.copyOf(progress);completed=Map.copyOf(completed);medals=Map.copyOf(medals);
            if(match<0||sequence<0||highestRank<ordinal(rank)||highestRank>1605)throw new IllegalArgumentException("Invalid checkpoint");
            for(var e:progress.entrySet()){var c=challenge(e.getKey());if(e.getValue()<0||e.getValue()>c.target)throw new IllegalArgumentException("Progress");}
            if(completed.values().stream().anyMatch(x->x<0)||medals.values().stream().anyMatch(x->x<0))throw new IllegalArgumentException("Counter");
        }
    }
    public record Outcome(Snapshot snapshot,List<Challenge> unlocked,long xp,boolean applied){public Outcome{unlocked=List.copyOf(unlocked);}}
    private Snapshot s;
    private final IntToLongFunction curve;
    public MilitaryChallenges(LocalDate date,long seed,IntToLongFunction curve){this(new Snapshot(date,seed,MilitaryRank.initial(),Map.of(),Map.of(),Map.of(),0,0,false,1),curve);}
    public MilitaryChallenges(Snapshot snapshot,IntToLongFunction curve){s=Objects.requireNonNull(snapshot);this.curve=Objects.requireNonNull(curve);}
    public Snapshot snapshot(){return s;}
    public static int ordinal(MilitaryRank r){return r.prestige()*55+r.level();}
    public void start(long match){if(s.open||match<=s.match)throw new IllegalStateException("Match already active or obsolete");s=new Snapshot(s.date,s.seed,s.rank,s.progress,s.completed,s.medals,match,0,true,s.highestRank);}
    public void close(long match){if(!s.open||match!=s.match)throw new IllegalStateException("Not active");s=new Snapshot(s.date,s.seed,s.rank,s.progress,s.completed,s.medals,match,s.sequence,false,s.highestRank);}
    public void prestige(){if(s.open)throw new IllegalStateException("Prestige during match");var rank=s.rank.nextPrestige(curve);s=new Snapshot(s.date,s.seed,rank,s.progress,s.completed,s.medals,s.match,s.sequence,s.open,Math.max(s.highestRank,ordinal(rank)));}
    public List<Challenge> active(Period p){return rotation(p,s.date,s.seed);}
    public void refresh(LocalDate date){if(date.isBefore(s.date))throw new IllegalArgumentException("Clock moved backwards");if(date.equals(s.date))return;
        var progress=new HashMap<>(s.progress);boolean newWeek=!week(date).equals(week(s.date));progress.keySet().removeIf(id->{var p=challenge(id).period;return p==Period.DAILY||(newWeek&&p==Period.WEEKLY);});
        s=new Snapshot(date,s.seed,s.rank,progress,s.completed,s.medals,s.match,s.sequence,s.open,s.highestRank);
    }
    /** Single authoritative event, contiguous sequence. Eligible=false consumes sequence without rewards.
     * Base XP already adjusted for bot difficulty by the adapter. Challenge bonuses are fixed.
     * Metrics/medals must be derived from verified combat, not received from clients. */
    public Outcome apply(long match,long sequence,LocalDate date,Mode mode,Map<Metric,Long> metrics,Map<Medal,Long> medals,long baseXp,boolean eligible){
        Objects.requireNonNull(mode);metrics=Map.copyOf(metrics);medals=Map.copyOf(medals);
        if(!s.open||match!=s.match||sequence<=s.sequence)return new Outcome(s,List.of(),0,false);
        if(sequence!=Math.addExact(s.sequence,1))throw new IllegalArgumentException("Event gap");
        if(baseXp<0||metrics.values().stream().anyMatch(x->x<0)||medals.values().stream().anyMatch(x->x<0))throw new IllegalArgumentException("Negative event");
        // Prepare everything locally; no partial mutation on invalid event or overflow.
        Snapshot before=s;try{refresh(date);
            var progress=new HashMap<>(s.progress);var completed=new EnumMap<Period,Long>(Period.class);completed.putAll(s.completed);
            var med=new EnumMap<Medal,Long>(Medal.class);med.putAll(s.medals);var unlocked=new ArrayList<Challenge>();long xp=eligible?baseXp:0;
            if(eligible){for(var p:Period.values())for(var c:active(p))if(c.scope.matches(mode)){
                long old=progress.getOrDefault(c.id,0L), add=metrics.getOrDefault(c.metric,0L);if(old==c.target||add==0)continue;
                long next=old+Math.min(add,c.target-old);progress.put(c.id,next);
                if(next==c.target){unlocked.add(c);completed.merge(p,1L,Math::addExact);xp=Math.addExact(xp,c.xp);}
            }for(var e:medals.entrySet())med.merge(e.getKey(),e.getValue(),Math::addExact);}
            MilitaryRank rank=s.rank.addXp(xp,curve);s=new Snapshot(s.date,s.seed,rank,progress,completed,med,s.match,sequence,true,Math.max(s.highestRank,ordinal(rank)));
            return new Outcome(s,unlocked,xp,true);
        }catch(RuntimeException ex){s=before;throw ex;}
    }
}
