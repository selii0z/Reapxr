package fr.reapxr.games.core;
import java.io.IOException;
import java.time.*;
import java.util.*;
import static fr.reapxr.games.core.MilitaryCombatEvents.*;

/** Arena model -> normalized events. Call instead of mutating the arena directly for
 * shots, damage and ticks. On IO failure the model already advanced: call flush(),
 * never repeat the action. Server thread only; no Minecraft or network API here. */
public final class ArenaCombatBridge {
    private record Queued(long sequence,long tick,LocalDate date,Action action){}
    private final ArenaMatch arena;private final MilitaryCombatEvents events;
    private final ArrayDeque<Queued> queue=new ArrayDeque<>();private long sequence;
    public ArenaCombatBridge(ArenaMatch arena,MilitaryCombatEvents events){this.arena=Objects.requireNonNull(arena);this.events=Objects.requireNonNull(events);}
    boolean replacement(UUID id){return arena.replacement(id);}
    private boolean living(UUID id){return arena.scores().stream().anyMatch(s->s.fighter().id().equals(id)&&s.present()&&s.health()>0&&!arena.suspended(id));}
    private void ready(){if(!queue.isEmpty())throw new IllegalStateException("Flush pending combat first");}
    private void add(LocalDate date,Action a){queue.add(new Queued(++sequence,arena.elapsed(),date,a));}
    public List<Notice> flush()throws IOException{var out=new ArrayList<Notice>();while(!queue.isEmpty()){var q=queue.getFirst();out.addAll(events.accept(q.sequence,q.tick,q.date,q.action).notices());queue.removeFirst();}return List.copyOf(out);}
    public List<Notice> shot(UUID actor,String gun,LocalDate date)throws IOException{ready();Objects.requireNonNull(date);events.validateGun(gun);if(!living(actor))throw new IllegalArgumentException("Fighter not alive");arena.attack(actor);add(date,new Shot(actor,gun));return flush();}
    public record HitResult(ArenaMatch.Hit hit,List<Notice> notices){public HitResult{notices=List.copyOf(notices);}}
    public HitResult hit(UUID attacker,UUID victim,int amount,boolean defending,Cause cause,Gun gun,boolean headshot,LocalDate date)throws IOException{
        ready();Objects.requireNonNull(date);Objects.requireNonNull(cause);if(cause==Cause.ENVIRONMENT||(cause==Cause.GUN)!=(gun!=null)||headshot&&gun==null)throw new IllegalArgumentException("Cause");if(gun!=null)events.validateGun(gun.id());
        var result=arena.damage(attacker,victim,amount,defending);
        if(result.dealt()>0&&!result.friendly())add(date,new Damage(attacker,victim,gun==null?null:gun.id(),result.dealt()));
        if(result.killed()){
            if(result.friendly())add(date,new Death(victim));else{
                add(date,new Elimination(attacker,victim,cause,gun,headshot));
                if(defending&&arena.rules().objectives()>0)add(date,new ObjectiveDone(attacker,Objective.DEFENSE));
                for(UUID id:result.assists().stream().sorted().toList())add(date,new ObjectiveDone(id,Objective.ASSIST));
            }
        }
        var notices=new ArrayList<>(flush());
        // The 30th eligible elimination triggers victory on the server, not a client key.
        if(result.killed()&&!result.friendly()&&arena.status()==ArenaMatch.Status.RUNNING
                &&living(attacker)&&events.available(attacker,KillstreakTracker.Bonus.NUKE)>0){
            notices.addAll(bonus(attacker,KillstreakTracker.Bonus.NUKE,date));
        }
        return new HitResult(result,notices);
    }
    public List<Notice> tick(List<? extends Set<UUID>> occupancy,LocalDate date)throws IOException{
        ready();Objects.requireNonNull(date);var before=new HashMap<UUID,Integer>();for(var s:arena.scores())before.put(s.fighter().id(),s.captures());arena.tick(occupancy);
        for(var s:arena.scores())for(int i=before.get(s.fighter().id());i<s.captures();i++)add(date,new ObjectiveDone(s.fighter().id(),Objective.CAPTURE));return flush();
    }
    public List<Notice> bonus(UUID actor,KillstreakTracker.Bonus bonus,LocalDate date)throws IOException{ready();Objects.requireNonNull(date);if(!living(actor)||events.available(actor,bonus)==0||arena.status()!=ArenaMatch.Status.RUNNING)throw new IllegalArgumentException("Bonus not available");add(date,new BonusUsed(actor,bonus));if(bonus==KillstreakTracker.Bonus.NUKE)arena.nuclearVictory(actor);return flush();}
    List<Notice> careReward(UUID actor,KillstreakTracker.Bonus bonus,LocalDate date)throws IOException{ready();Objects.requireNonNull(date);if(!living(actor)||arena.status()!=ArenaMatch.Status.RUNNING||bonus==null||bonus==KillstreakTracker.Bonus.NUKE||bonus==KillstreakTracker.Bonus.CARE_PACKAGE)throw new IllegalArgumentException("Invalid care reward");add(date,new CareReward(actor,bonus));return flush();}
    public List<Notice> finishRewards(LocalDate date)throws IOException{
        ready();Objects.requireNonNull(date);var r=arena.result().orElseThrow(()->new IllegalStateException("Match unfinished"));
        for(var s:arena.scores())if(!s.fighter().bot()&&!events.closed(s.fighter().id())){var outcome=!s.present()?MilitaryStatistics.Outcome.LEFT:r.reason()==ArenaMatch.EndReason.ABORTED||r.reason()==ArenaMatch.EndReason.NO_HUMANS?MilitaryStatistics.Outcome.INTERRUPTED:r.draw()?MilitaryStatistics.Outcome.DRAW:r.winners().contains(s.fighter().id())?MilitaryStatistics.Outcome.WIN:MilitaryStatistics.Outcome.LOSS;add(date,new Completed(s.fighter().id(),outcome,OptionalInt.empty()));}return flush();
    }
    public MilitaryStatistics.Report report(long session,UUID matchId,UUID player,String map,Instant ended,boolean eligible){
        ready();if(!events.closed(player))throw new IllegalStateException("Completion pending");var r=MilitaryReportFactory.arena(session,matchId,player,map,ended,eligible,arena,events.extra(player));
        // Arena score includes all kills; competitive streak excludes kills by earned bonuses.
        for(var m:MilitaryStatistics.Metric.values())if(r.counts().get(m)!=events.counts(player).get(m))throw new IllegalStateException("Combat and arena totals diverged: "+m);
        return new MilitaryStatistics.Report(r.sequence(),r.matchId(),r.player(),r.mode(),r.mapId(),r.endedAt(),r.ticks(),r.outcome(),r.eligible(),r.placement(),r.counts(),events.bestStreak(player),r.weapons(),r.militaryXp(),r.weaponXp());
    }
}
