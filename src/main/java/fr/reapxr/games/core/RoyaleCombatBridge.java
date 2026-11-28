package fr.reapxr.games.core;
import java.io.IOException;
import java.time.*;
import java.util.*;
import static fr.reapxr.games.core.MilitaryCombatEvents.*;

/** Server-thread bridge. All combat mutations go through this instance. Never replay a
 * mutation after an I/O failure: flush the queued events first. No client authority. */
public final class RoyaleCombatBridge {
    private record Queued(long sequence,long tick,LocalDate date,Action action){}
    private final RoyaleMatch match;private final MilitaryCombatEvents events;
    private final ArrayDeque<Queued> queue=new ArrayDeque<>();private long sequence;private LocalDate lastDate;
    public RoyaleCombatBridge(RoyaleMatch match,MilitaryCombatEvents events){this.match=Objects.requireNonNull(match);this.events=Objects.requireNonNull(events);events.validateRoyaleRoster(match.scores());match.attachCombatJournal();}
    private void ready(LocalDate date){Objects.requireNonNull(date);if(!queue.isEmpty())throw new IllegalStateException("Flush pending events first");if(lastDate!=null&&date.isBefore(lastDate))throw new IllegalArgumentException("Date moved backward");lastDate=date;}
    private void add(LocalDate date,Action a){queue.add(new Queued(++sequence,match.elapsed(),date,a));}
    private void collect(LocalDate date){for(Action a:match.drainCombatJournal())add(date,a);}
    public List<Notice> flush()throws IOException{var out=new ArrayList<Notice>();while(!queue.isEmpty()){var q=queue.getFirst();out.addAll(events.accept(q.sequence,q.tick,q.date,q.action).notices());queue.removeFirst();}return List.copyOf(out);}
    public List<Notice> shot(UUID actor,String gun,LocalDate date)throws IOException{ready(date);events.validateGun(gun);if(match.status()!=RoyaleMatch.Status.RUNNING||match.view(actor).life()!=RoyaleMatch.Life.ALIVE)throw new IllegalArgumentException("Fighter not alive");add(date,new Shot(actor,gun));return flush();}
    public record HitResult(int dealt,List<Notice> notices){public HitResult{notices=List.copyOf(notices);}}
    public HitResult hit(UUID actor,UUID victim,int amount,Cause cause,Gun gun,boolean headshot,LocalDate date)throws IOException{
        ready(date);if(gun!=null)events.validateGun(gun.id());int dealt=match.hit(actor,victim,amount,cause,gun,headshot);collect(date);return new HitResult(dealt,flush());
    }
    public List<Notice> tick(LocalDate date)throws IOException{ready(date);match.tick();collect(date);return flush();}
    public List<Notice> leave(UUID actor,LocalDate date)throws IOException{ready(date);match.leave(actor);collect(date);return flush();}
    public record ContractResult(boolean accepted,List<Notice> notices){public ContractResult{notices=List.copyOf(notices);}}
    public ContractResult contractProgress(UUID actor,UUID id,int units,LocalDate date)throws IOException{ready(date);boolean ok=match.contractProgress(actor,id,units);collect(date);return new ContractResult(ok,flush());}
    public List<Notice> finishRewards(LocalDate date)throws IOException{
        ready(date);match.result().orElseThrow(()->new IllegalStateException("Match unfinished"));collect(date);
        for(var s:match.scores())if(!s.fighter().bot()&&!events.closed(s.fighter().id())){var r=MilitaryReportFactory.royale(1,new UUID(0,0),s.fighter().id(),"pending",Instant.EPOCH,true,match,MilitaryReportFactory.Extra.empty());add(date,new Completed(s.fighter().id(),r.outcome(),r.placement()));}return flush();
    }
    public MilitaryStatistics.Report report(long session,UUID matchId,UUID player,String map,Instant ended,boolean eligible){
        if(!queue.isEmpty()||!events.closed(player))throw new IllegalStateException("Completion pending");var r=MilitaryReportFactory.royale(session,matchId,player,map,ended,eligible,match,events.extra(player));
        for(var m:MilitaryStatistics.Metric.values())if(r.counts().get(m)!=events.counts(player).get(m))throw new IllegalStateException("Combat and royale totals diverged: "+m);
        if(r.bestStreak()!=events.bestStreak(player))throw new IllegalStateException("Streak mismatch");return r;
    }
}
