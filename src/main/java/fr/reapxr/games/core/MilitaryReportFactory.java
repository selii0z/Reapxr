package fr.reapxr.games.core;
import java.time.Instant;
import java.util.*;
import static fr.reapxr.games.core.MilitaryStatistics.*;
import static fr.reapxr.games.core.MilitaryChallenges.Mode;

/** Bridges final domain scores to statistical reports. Supplemental telemetry and XP must be authoritative.
 * Does not award XP; the totals are informational copies of amounts already credited. */
public final class MilitaryReportFactory {
    public record Extra(long headshots,long nukes,long shots,long hits,Map<String,Counts> weapons,long militaryXp,long weaponXp){
        public Extra {if(headshots<0||nukes<0||shots<0||hits<0||militaryXp<0||weaponXp<0)throw new IllegalArgumentException();weapons=Map.copyOf(weapons);}
        public static Extra empty(){return new Extra(0,0,0,0,Map.of(),0,0);}
    }
    private static EnumMap<Metric,Long> extra(Extra x){var m=new EnumMap<Metric,Long>(Metric.class);m.put(Metric.HEADSHOTS,x.headshots);m.put(Metric.NUKES,x.nukes);m.put(Metric.SHOTS,x.shots);m.put(Metric.HITS,x.hits);return m;}
    public static Report arena(long sequence,UUID matchId,UUID player,String map,Instant ended,boolean eligible,ArenaMatch match,Extra x){
        var r=match.result().orElseThrow(()->new IllegalStateException("Match not finished"));var s=match.scores().stream().filter(v->v.fighter().id().equals(player)).findFirst().orElseThrow();if(s.fighter().bot())throw new IllegalArgumentException("Human reports only");
        Outcome outcome=!s.present()?Outcome.LEFT:r.reason()==ArenaMatch.EndReason.ABORTED||r.reason()==ArenaMatch.EndReason.NO_HUMANS?Outcome.INTERRUPTED:r.draw()?Outcome.DRAW:r.winners().contains(player)?Outcome.WIN:Outcome.LOSS;
        var m=extra(x);m.put(Metric.PLAYER_KILLS,(long)s.playerKills());m.put(Metric.BOT_KILLS,(long)s.botKills());m.put(Metric.DEATHS,(long)s.deaths());m.put(Metric.ASSISTS,(long)s.assists());m.put(Metric.CAPTURES,(long)s.captures());m.put(Metric.DEFENSES,(long)s.defenses());m.put(Metric.DAMAGE,s.damage());
        Mode mode=match.rules().objectives()>0?Mode.DOMINATION:Mode.DEATHMATCH;
        return new Report(sequence,matchId,player,mode,map,ended,s.leftAt()>=0?s.leftAt():r.ticks(),outcome,eligible,OptionalInt.empty(),new Counts(m),s.bestStreak(),x.weapons,x.militaryXp,x.weaponXp);
    }
    public static Report royale(long sequence,UUID matchId,UUID player,String map,Instant ended,boolean eligible,RoyaleMatch match,Extra x){
        var r=match.result().orElseThrow(()->new IllegalStateException("Match not finished"));var s=match.view(player);if(s.fighter().bot())throw new IllegalArgumentException("Human reports only");
        Integer p=r.placements().get(s.fighter().team());boolean left=s.life()==RoyaleMatch.Life.LEFT;Outcome outcome=left?Outcome.LEFT:r.winningTeam().isPresent()&&r.winningTeam().getAsInt()==s.fighter().team()?Outcome.WIN:p!=null&&p>1?Outcome.LOSS:Outcome.INTERRUPTED;
        var m=extra(x);m.put(Metric.PLAYER_KILLS,(long)s.playerKills());m.put(Metric.BOT_KILLS,(long)s.botKills());m.put(Metric.DEATHS,(long)s.deaths());m.put(Metric.REVIVES,(long)s.revives());m.put(Metric.CONTRACTS,(long)s.completedContracts());m.put(Metric.DAMAGE,s.damage());
        OptionalInt placement=left||outcome==Outcome.INTERRUPTED||p==null?OptionalInt.empty():OptionalInt.of(p);
        return new Report(sequence,matchId,player,Mode.ROYALE,map,ended,s.leftAt()>=0?s.leftAt():match.elapsed(),outcome,eligible,placement,new Counts(m),s.bestStreak(),x.weapons,x.militaryXp,x.weaponXp);
    }
    private MilitaryReportFactory(){}
}
