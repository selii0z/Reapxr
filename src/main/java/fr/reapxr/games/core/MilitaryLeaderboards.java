package fr.reapxr.games.core;
import java.util.*;
import static fr.reapxr.games.core.MilitaryStatistics.*;
import static fr.reapxr.games.core.MilitaryChallenges.Mode;

/** Informational server leaderboards, not a competitive matchmaking rank. */
public final class MilitaryLeaderboards {
    public enum Category { PRESTIGE, WINS, KILLS, PLAYER_KILLS, BOT_KILLS, BEST_STREAK, CAPTURES, MASTERED_WEAPONS, CHALLENGES, NUKES, ZOMBIE_KILLS, ZOMBIE_WAVES }
    public record Profile(Snapshot statistics,MilitaryRank rank,long masteredWeapons,long challenges){public Profile{Objects.requireNonNull(statistics);Objects.requireNonNull(rank);if(masteredWeapons<0||challenges<0)throw new IllegalArgumentException();}}
    public record Entry(int position,UUID player,long value){}
    public static boolean supports(Category category,Optional<Mode> filter){
        Objects.requireNonNull(category);Objects.requireNonNull(filter);
        if(filter.isEmpty())return true;
        return switch(category){
            case PRESTIGE, MASTERED_WEAPONS, CHALLENGES -> false;
            case ZOMBIE_KILLS, ZOMBIE_WAVES -> filter.get()==Mode.ZOMBIES;
            default -> true;
        };
    }
    public static long value(Profile p,Category category,Optional<Mode> filter){
        if(!supports(category,filter))throw new IllegalArgumentException("Incompatible ranking scope");
        Summary s=filter.map(p.statistics::mode).orElse(p.statistics.global());return switch(category){
            case PRESTIGE->p.rank.prestige()*55L+p.rank.level();case WINS->s.wins();case KILLS->s.counts().kills();case PLAYER_KILLS->s.counts().get(Metric.PLAYER_KILLS);case BOT_KILLS->s.counts().get(Metric.BOT_KILLS);case BEST_STREAK->s.bestStreak();case CAPTURES->s.counts().get(Metric.CAPTURES);case MASTERED_WEAPONS->p.masteredWeapons;case CHALLENGES->p.challenges;case NUKES->s.counts().get(Metric.NUKES);case ZOMBIE_KILLS->s.counts().get(Metric.ZOMBIE_KILLS);case ZOMBIE_WAVES->s.counts().get(Metric.ZOMBIE_WAVES);
        };}
    /** Caller passes human profiles only; friend filtering is by authoritative UUIDs. Ties share rank. */
    public static List<Entry> rank(Collection<Profile> profiles,Category category,Optional<Mode> mode,Optional<Set<UUID>> friends,int limit){
        if(limit<1||limit>1000)throw new IllegalArgumentException("Limit");if(!supports(category,mode))throw new IllegalArgumentException("Incompatible ranking scope");var seen=new HashSet<UUID>();var rows=new ArrayList<Entry>();
        for(Profile p:profiles){UUID id=p.statistics.player();if(!seen.add(id))throw new IllegalArgumentException("Duplicate player");if(friends.isEmpty()||friends.get().contains(id))rows.add(new Entry(0,id,value(p,category,mode)));}
        rows.sort(Comparator.comparingLong(Entry::value).reversed().thenComparing(Entry::player));var out=new ArrayList<Entry>();long previous=Long.MIN_VALUE;int place=0;for(int i=0;i<Math.min(limit,rows.size());i++){Entry e=rows.get(i);if(e.value!=previous)place=i+1;out.add(new Entry(place,e.player,e.value));previous=e.value;}return List.copyOf(out);
    }
    private MilitaryLeaderboards(){}
}
