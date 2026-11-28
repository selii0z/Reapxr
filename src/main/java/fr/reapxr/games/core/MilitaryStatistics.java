package fr.reapxr.games.core;

import java.time.Instant;
import java.util.*;
import static fr.reapxr.games.core.MilitaryChallenges.Mode;

/** Server-authoritative final match reports. One book per human UUID.
 * Match sequence must be allocated durably by the server, not a client.
 * Immutable snapshots permit atomic persistence with XP and inventory recovery. */
public final class MilitaryStatistics {
    public static final int HISTORY_LIMIT=100;
    public enum Outcome { WIN, LOSS, DRAW, LEFT, INTERRUPTED }
    public enum Metric { PLAYER_KILLS, BOT_KILLS, DEATHS, ASSISTS, HEADSHOTS, DAMAGE, CAPTURES, DEFENSES, CONTRACTS, REVIVES, NUKES, SHOTS, HITS, ZOMBIE_KILLS, ZOMBIE_WAVES }
    public record Counts(Map<Metric,Long> values) {
        public Counts {
            values=Map.copyOf(values);
            if(values.values().stream().anyMatch(x->x<0))throw new IllegalArgumentException("Negative statistic");
            if(values.getOrDefault(Metric.HEADSHOTS,0L)>Math.addExact(values.getOrDefault(Metric.PLAYER_KILLS,0L),values.getOrDefault(Metric.BOT_KILLS,0L)))throw new IllegalArgumentException("Headshot kills exceed kills");
        }
        public static Counts empty(){return new Counts(Map.of());}
        public long get(Metric m){return values.getOrDefault(m,0L);}
        public long kills(){return Math.addExact(get(Metric.PLAYER_KILLS),get(Metric.BOT_KILLS));}
        public double ratio(){return (double)kills()/Math.max(1,get(Metric.DEATHS));}
        public Counts plus(Counts other){var out=new EnumMap<Metric,Long>(Metric.class);out.putAll(values);other.values.forEach((m,v)->out.merge(m,v,Math::addExact));return new Counts(out);}
    }
    public record MapKey(Mode mode,String mapId){public MapKey{Objects.requireNonNull(mode);id(mapId);}}
    public record Report(long sequence,UUID matchId,UUID player,Mode mode,String mapId,Instant endedAt,long ticks,
                         Outcome outcome,boolean eligible,OptionalInt placement,Counts counts,long bestStreak,
                         Map<String,Counts> weapons,long militaryXp,long weaponXp){
        public Report {
            if(sequence<=0||ticks<0||bestStreak<0||militaryXp<0||weaponXp<0)throw new IllegalArgumentException("Invalid report");
            Objects.requireNonNull(matchId);Objects.requireNonNull(player);Objects.requireNonNull(mode);id(mapId);Objects.requireNonNull(endedAt);Objects.requireNonNull(outcome);Objects.requireNonNull(placement);Objects.requireNonNull(counts);weapons=Map.copyOf(weapons);
            if(bestStreak>counts.kills())throw new IllegalArgumentException("Streak exceeds kills");
            if(placement.isPresent()&&(mode!=Mode.ROYALE||placement.getAsInt()<1||placement.getAsInt()>100))throw new IllegalArgumentException("Placement");
            if(mode==Mode.ROYALE&&outcome==Outcome.WIN&&placement.orElse(0)!=1)throw new IllegalArgumentException("Winning placement");
            if(mode==Mode.ROYALE&&outcome==Outcome.LOSS&&placement.isPresent()&&placement.getAsInt()==1)throw new IllegalArgumentException("Losing placement");
            Counts weaponTotal=Counts.empty();for(var e:weapons.entrySet()){id(e.getKey());weaponTotal=weaponTotal.plus(e.getValue());}
            for(var m:Metric.values())if(weaponTotal.get(m)>counts.get(m))throw new IllegalArgumentException("Weapon totals exceed match: "+m);
        }
    }
    public record Summary(long played,long wins,long losses,long draws,long left,long interrupted,long ticks,Counts counts,
                          long bestKills,long bestStreak,long bestDamage,OptionalInt bestPlacement,long militaryXp,long weaponXp){
        public Summary {
            if(played<0||wins<0||losses<0||draws<0||left<0||interrupted<0||ticks<0||bestKills<0||bestStreak<0||bestDamage<0||militaryXp<0||weaponXp<0)throw new IllegalArgumentException("Negative summary");
            Objects.requireNonNull(counts);Objects.requireNonNull(bestPlacement);
            long sum=0;for(long n:new long[]{wins,losses,draws,left,interrupted})sum=Math.addExact(sum,n);
            if(sum!=played||bestStreak>bestKills||bestKills>counts.kills()||bestDamage>counts.get(Metric.DAMAGE)||bestPlacement.isPresent()&&(bestPlacement.getAsInt()<1||bestPlacement.getAsInt()>100))throw new IllegalArgumentException("Inconsistent summary");
        }
        public static Summary empty(){return new Summary(0,0,0,0,0,0,0,Counts.empty(),0,0,0,OptionalInt.empty(),0,0);}
        /** Abandons and interruptions are not counted as defeats or as completed matches. */
        public double winRate(){long completed=played-left-interrupted;return completed==0?0:(double)wins/completed;}
        public Summary add(Report r){
            OptionalInt place=bestPlacement;if(r.placement.isPresent())place=OptionalInt.of(Math.min(place.orElse(Integer.MAX_VALUE),r.placement.getAsInt()));
            return new Summary(Math.addExact(played,1),inc(wins,r.outcome==Outcome.WIN),inc(losses,r.outcome==Outcome.LOSS),inc(draws,r.outcome==Outcome.DRAW),inc(left,r.outcome==Outcome.LEFT),inc(interrupted,r.outcome==Outcome.INTERRUPTED),Math.addExact(ticks,r.ticks),counts.plus(r.counts),Math.max(bestKills,r.counts.kills()),Math.max(bestStreak,r.bestStreak),Math.max(bestDamage,r.counts.get(Metric.DAMAGE)),place,Math.addExact(militaryXp,r.militaryXp),Math.addExact(weaponXp,r.weaponXp));
        }
    }
    private static long inc(long n,boolean yes){return yes?Math.addExact(n,1):n;}
    private static void id(String s){if(s==null||s.isBlank()||s.length()>160)throw new IllegalArgumentException("Invalid ID");}
    public record Snapshot(UUID player,long lastSequence,Summary global,Map<Mode,Summary> modes,Map<MapKey,Summary> maps,Map<String,Counts> weapons,List<Report> history){
        public Snapshot {
            Objects.requireNonNull(player);Objects.requireNonNull(global);modes=Map.copyOf(modes);maps=Map.copyOf(maps);weapons=Map.copyOf(weapons);history=List.copyOf(history);
            if(lastSequence<0||history.size()>HISTORY_LIMIT)throw new IllegalArgumentException("Invalid history");
            long previous=0;Set<UUID> seen=new HashSet<>();for(Report r:history){if(!r.player.equals(player)||r.sequence<=previous||r.sequence>lastSequence||!seen.add(r.matchId))throw new IllegalArgumentException("History order/identity");previous=r.sequence;}
            if(!history.isEmpty()&&previous!=lastSequence)throw new IllegalArgumentException("History watermark");
        }
        public Summary mode(Mode mode){return modes.getOrDefault(mode,Summary.empty());}
        public Summary map(Mode mode,String mapId){return maps.getOrDefault(new MapKey(mode,mapId),Summary.empty());}
        public Counts weapon(String id){return weapons.getOrDefault(id,Counts.empty());}
        public List<Report> recent(Optional<Mode> filter){var result=new ArrayList<Report>();for(int i=history.size()-1;i>=0;i--){Report r=history.get(i);if(filter.isEmpty()||filter.get()==r.mode)result.add(r);}return List.copyOf(result);}
    }
    private Snapshot state;
    public MilitaryStatistics(UUID player){this(new Snapshot(player,0,Summary.empty(),Map.of(),Map.of(),Map.of(),List.of()));}
    public MilitaryStatistics(Snapshot snapshot){state=Objects.requireNonNull(snapshot);}
    public Snapshot snapshot(){return state;}
    /** Ineligible custom matches appear in history but do not inflate tracked totals or leaderboards. */
    public boolean record(Report r){
        if(!state.player.equals(r.player))throw new IllegalArgumentException("Wrong player");
        if(r.sequence<=state.lastSequence||state.history.stream().anyMatch(x->x.matchId.equals(r.matchId)))return false;
        var modes=new EnumMap<Mode,Summary>(Mode.class);modes.putAll(state.modes);var maps=new HashMap<>(state.maps);var weapons=new HashMap<>(state.weapons);Summary global=state.global;
        if(r.eligible){global=global.add(r);modes.put(r.mode,modes.getOrDefault(r.mode,Summary.empty()).add(r));MapKey key=new MapKey(r.mode,r.mapId);maps.put(key,maps.getOrDefault(key,Summary.empty()).add(r));r.weapons.forEach((id,c)->weapons.merge(id,c,Counts::plus));}
        var history=new ArrayList<>(state.history);history.add(r);if(history.size()>HISTORY_LIMIT)history.removeFirst();
        state=new Snapshot(state.player,r.sequence,global,modes,maps,weapons,history);return true;
    }
}
