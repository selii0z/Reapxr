package fr.reapxr.games.core;

import java.io.IOException;
import java.time.*;
import java.util.*;
import static fr.reapxr.games.core.MilitaryChallenges.*;
import static fr.reapxr.games.core.MilitaryProgressService.*;

/** Server-only normalized combat events. One writer, one live session. Never accept these
 * records from a client. The game model is the authority for damage, kills and objectives.
 * In-memory telemetry is not a crash journal; interrupted sessions must not be replayed
 * with fresh sequence numbers. Progress already committed remains durable. */
public final class MilitaryCombatEvents {
    public record Fighter(UUID id, boolean bot, int team, Set<KillstreakTracker.Bonus> bonuses, boolean determination) {
        public Fighter { Objects.requireNonNull(id); bonuses=Set.copyOf(bonuses); new KillstreakTracker(bonuses,determination); }
    }
    public record Gun(String id, boolean aimed, boolean noAccessories, boolean fullAccessories) {
        public Gun { Objects.requireNonNull(id); if(noAccessories&&fullAccessories)throw new IllegalArgumentException("Contradictory attachment state"); }
    }
    public enum Cause { GUN, EQUIPMENT, KILLSTREAK, ENVIRONMENT }
    public enum Objective { ASSIST, CAPTURE, DEFENSE, CONTRACT, REVIVE }
    public sealed interface Action permits Shot, Damage, Elimination, Death, ObjectiveDone, BonusUsed, CareReward, Completed {}
    public record Shot(UUID actor,String gun) implements Action {}
    public record Damage(UUID actor,UUID victim,String gun,int amount) implements Action {}
    public record Elimination(UUID actor,UUID victim,Cause cause,Gun gun,boolean headshot) implements Action {}
    public record Death(UUID victim) implements Action {} // Uncredited death only; not a second death event after Elimination.
    public record ObjectiveDone(UUID actor,Objective objective) implements Action {}
    public record BonusUsed(UUID actor,KillstreakTracker.Bonus bonus) implements Action {}
    public record CareReward(UUID actor,KillstreakTracker.Bonus bonus) implements Action {}
    public record Completed(UUID actor,MilitaryStatistics.Outcome outcome,OptionalInt placement) implements Action {}
    public record Notice(UUID actor,String key,long xp) {}
    public record FeedEntry(long tick,UUID attacker,UUID victim,Cause cause,String gun,boolean headshot) {}
    public record Delivery(boolean fresh,List<Notice> notices) {public Delivery{notices=List.copyOf(notices);}}
    private static final long DOUBLE_WINDOW=60;
    private static final class State {
        final Fighter f; final KillstreakTracker tracker;
        final EnumMap<MilitaryStatistics.Metric,Long> totals=new EnumMap<>(MilitaryStatistics.Metric.class);
        final Map<String,EnumMap<MilitaryStatistics.Metric,Long>> guns=new HashMap<>();
        final Map<String,Integer> weaponStreak=new HashMap<>();
        long sequence, lastKill=-1, streak,best; String lastGun; boolean closed;
        State(Fighter f){this.f=f;tracker=new KillstreakTracker(f.bonuses,f.determination);}
        void count(MilitaryStatistics.Metric m,long n,String gun){totals.merge(m,n,Math::addExact);if(gun!=null)guns.computeIfAbsent(gun,k->new EnumMap<>(MilitaryStatistics.Metric.class)).merge(m,n,Math::addExact);}
        void death(){count(MilitaryStatistics.Metric.DEATHS,1,null);tracker.death();streak=0;lastKill=-1;lastGun=null;weaponStreak.clear();}
    }
    private record Pending(State state,Event event,String notice) {}
    private final long match; private final UUID matchId; private final Mode mode; private final boolean individual;
    private final MilitaryEvents.Kind event; private final int xpPercent; private final BotDifficulty difficulty; private final ArmoryCatalog catalog; private final MilitaryProgressService service;
    private final Map<UUID,State> states=new LinkedHashMap<>(); private final ArrayDeque<Pending> pending=new ArrayDeque<>();
    private final List<Notice> notices=new ArrayList<>();
    private final ArrayDeque<FeedEntry> feed=new ArrayDeque<>();
    private long lastSequence,lastTick; private Action lastAction; private LocalDate lastDate; private boolean delivering;
    public MilitaryCombatEvents(long match,UUID matchId,Mode mode,boolean individual,BotDifficulty difficulty,ArmoryCatalog catalog,MilitaryProgressService service,Collection<Fighter> fighters){
        this(match,matchId,mode,individual,difficulty,catalog,service,fighters,MilitaryEvents.Kind.NONE);
    }
    public MilitaryCombatEvents(long match,UUID matchId,Mode mode,boolean individual,BotDifficulty difficulty,ArmoryCatalog catalog,MilitaryProgressService service,Collection<Fighter> fighters,MilitaryEvents.Kind event){
        this(match,matchId,mode,individual,difficulty,catalog,service,fighters,event,100);
    }
    public MilitaryCombatEvents(long match,UUID matchId,Mode mode,boolean individual,BotDifficulty difficulty,ArmoryCatalog catalog,MilitaryProgressService service,Collection<Fighter> fighters,MilitaryEvents.Kind event,int xpPercent){
        this.event=Objects.requireNonNull(event);if(xpPercent<50||xpPercent>500)throw new IllegalArgumentException("XP multiplier");this.xpPercent=xpPercent;
        if(match<=0||fighters.size()<2||fighters.size()>100||individual&&mode!=Mode.DEATHMATCH)throw new IllegalArgumentException("Session");
        this.match=match;this.matchId=Objects.requireNonNull(matchId);this.mode=Objects.requireNonNull(mode);this.individual=individual;this.difficulty=Objects.requireNonNull(difficulty);this.catalog=Objects.requireNonNull(catalog);this.service=Objects.requireNonNull(service);
        for(Fighter f:fighters)if(states.putIfAbsent(f.id,new State(f))!=null)throw new IllegalArgumentException("Duplicate fighter");
        if(states.values().stream().allMatch(s->s.f.bot))throw new IllegalArgumentException("No human");
    }
    void addReplacement(Fighter f){
        if(mode==Mode.ROYALE||!f.bot()||delivering||states.containsKey(f.id()))throw new IllegalStateException("Replacement events");
        states.put(f.id(),new State(f));
    }
    void removeReplacement(UUID id){
        State s=states.get(id);if(s==null)return;if(!s.f.bot()||delivering)throw new IllegalStateException("Replacement events");states.remove(id);
    }
    private State state(UUID id){State s=states.get(id);if(s==null||s.closed)throw new IllegalArgumentException("Inactive fighter");return s;}
    private State any(UUID id){State s=states.get(id);if(s==null)throw new IllegalArgumentException("Unknown fighter");return s;}
    private void enemies(State a,State b){if(a==b||!individual&&a.f.team==b.f.team)throw new IllegalArgumentException("Not enemies");}
    private void gun(String id){if(id!=null)catalog.weapon(id);}
    private static MilitaryStatistics.Metric stat(String key){return MilitaryStatistics.Metric.valueOf(key);}
    private void award(State s,LocalDate date,Map<Metric,Long> metrics,Map<Medal,Long> medals,long xp,List<WeaponAward> weapons,String notice){
        if(s.f.bot)return;
        var adjusted=weapons.stream().map(w->new WeaponAward(w.weapon(),event.weaponXp(w.xp()),w.counters())).toList();
        pending.add(new Pending(s,new Event(++s.sequence,date,metrics,medals,Math.multiplyExact(event.militaryXp(xp),xpPercent)/100,adjusted),notice));
    }
    /** Global event sequence is contiguous and must come from the trusted game adapter.
     * Retrying the latest event after an I/O failure drains the same pending transactions,
     * rather than applying the combat action twice. Never proceed to a later event until retry completes. */
    public Delivery accept(long sequence,long tick,LocalDate date,Action action)throws IOException{
        Objects.requireNonNull(action);Objects.requireNonNull(date);
        if(sequence<=0||tick<0)throw new IllegalArgumentException("Event identity");
        if(sequence<lastSequence){if(delivering)throw new IllegalStateException("Retry pending event first");return new Delivery(false,List.of());}
        if(sequence==lastSequence){if(!action.equals(lastAction)||tick!=lastTick||!date.equals(lastDate))throw new IllegalArgumentException("Conflicting replay");if(!delivering)return new Delivery(false,List.of());return flush();}
        if(delivering||sequence!=lastSequence+1||tick<lastTick||lastDate!=null&&date.isBefore(lastDate))throw new IllegalStateException("Event order");
        // Each branch validates all externally supplied data before modifying its state.
        switch(action){
            case Shot e -> {State a=state(e.actor);gun(Objects.requireNonNull(e.gun));a.count(stat("SHOTS"),1,e.gun);}
            case Damage e -> {State a=state(e.actor),b=state(e.victim);enemies(a,b);gun(e.gun);if(e.amount<=0)throw new IllegalArgumentException("Damage");a.count(stat("DAMAGE"),e.amount,e.gun);if(e.gun!=null){a.count(stat("HITS"),1,e.gun);}award(a,date,Map.of(Metric.DAMAGE,(long)e.amount),Map.of(),0,List.of(),"hit");}
            case Elimination e -> kill(e,tick,date);
            case Death e -> state(e.victim).death();
            case ObjectiveDone e -> objective(e,date);
            case BonusUsed e -> {State a=state(e.actor);Objects.requireNonNull(e.bonus);if(mode==Mode.ROYALE||!a.tracker.consume(e.bonus))throw new IllegalArgumentException("Bonus not available");if(e.bonus==KillstreakTracker.Bonus.NUKE){a.count(stat("NUKES"),1,null);award(a,date,Map.of(Metric.NUKES,1L),Map.of(Medal.NUCLEAR,1L),0,List.of(),"nuclear");}}
            case CareReward e -> {State a=state(e.actor);if(mode==Mode.ROYALE)throw new IllegalArgumentException("Not arena");a.tracker.grantCareReward(Objects.requireNonNull(e.bonus));if(!a.f.bot)notices.add(new Notice(a.f.id,"care_reward:"+e.bonus.name(),0));}
            case Completed e -> complete(e,date);
        }
        lastSequence=sequence;lastTick=tick;lastDate=date;lastAction=action;delivering=true;return flush();
    }
    private Delivery flush()throws IOException{
        while(!pending.isEmpty()){
            Pending p=pending.getFirst();var result=service.apply(p.state.f.id,match,matchId,p.event);
            // An atomic rename may have succeeded before an exception. Verify exact session/sequence on retry.
            if(!result.applied()&&(result.profile().active()==null||!result.profile().active().id().equals(matchId)||result.profile().challenges().match()!=match||result.profile().challenges().sequence()!=p.event.sequence()))throw new IOException("Combat profile not in expected session");
            if(result.applied()&&p.notice!=null)notices.add(new Notice(p.state.f.id,p.notice,result.militaryXp()));
            pending.removeFirst();
        }
        Delivery result=new Delivery(true,notices);notices.clear();delivering=false;return result;
    }
    private void kill(Elimination e,long tick,LocalDate date){
        State a=state(e.actor),b=state(e.victim);enemies(a,b);Objects.requireNonNull(e.cause);
        if(e.cause==Cause.ENVIRONMENT||e.cause==Cause.GUN!=(e.gun!=null)||e.headshot&&e.gun==null)throw new IllegalArgumentException("Kill cause");
        String gun=e.gun==null?null:e.gun.id;gun(gun);
        feed.addLast(new FeedEntry(tick,e.actor,e.victim,e.cause,gun,e.headshot));if(feed.size()>100)feed.removeFirst();
        b.death();var m=new EnumMap<Metric,Long>(Metric.class);var medals=new EnumMap<Medal,Long>(Medal.class);var wc=new EnumMap<WeaponProgress.Challenge,Long>(WeaponProgress.Challenge.class);
        Metric type=b.f.bot?Metric.BOT_KILLS:Metric.PLAYER_KILLS;m.put(Metric.KILLS,1L);m.put(type,1L);a.count(stat(type.name()),1,gun);
        long xp=100;boolean regular=e.cause!=Cause.KILLSTREAK;
        if(regular){a.streak++;a.best=Math.max(a.best,a.streak);if(a.streak%5==0){m.put(Metric.FIVE_STREAKS,1L);medals.put(Medal.FIVE_STREAK,1L);}if(a.streak==10)medals.put(Medal.TEN_STREAK,1L);
            if(mode!=Mode.ROYALE)for(var bonus:a.tracker.elimination(false))if(!a.f.bot)notices.add(new Notice(a.f.id,"killstreak:"+bonus.name(),0));}
        boolean doubled=regular&&a.lastKill>=0&&tick-a.lastKill<=DOUBLE_WINDOW;
        if(doubled){m.put(Metric.DOUBLE_KILLS,1L);medals.put(Medal.DOUBLE_KILL,1L);xp+=100;}
        if(gun!=null){wc.put(WeaponProgress.Challenge.ELIMINATIONS,1L);int n=a.weaponStreak.merge(gun,1,Integer::sum);if(n%5==0)wc.put(WeaponProgress.Challenge.FIVE_KILL_STREAKS,1L);
            if(doubled&&gun.equals(a.lastGun))wc.put(WeaponProgress.Challenge.DOUBLE_KILLS,1L);
            if(e.gun.aimed)wc.put(WeaponProgress.Challenge.AIMED,1L);if(e.gun.noAccessories)wc.put(WeaponProgress.Challenge.NO_ACCESSORIES,1L);if(e.gun.fullAccessories)wc.put(WeaponProgress.Challenge.FULL_ACCESSORIES,1L);}
        if(e.headshot){a.count(stat("HEADSHOTS"),1,gun);m.put(Metric.HEADSHOTS,1L);medals.put(Medal.HEADSHOT,1L);wc.put(WeaponProgress.Challenge.HEADSHOTS,1L);xp+=50;}
        if(regular){a.lastKill=doubled?-1:tick;a.lastGun=doubled?null:gun;}
        if(!a.f.bot)for(Medal medal:medals.keySet())notices.add(new Notice(a.f.id,"medal:"+medal.name(),0));
        long base=b.f.bot?difficulty.xp(xp):xp;long wx=b.f.bot?difficulty.xp(100):100;
        award(a,date,m,medals,base,gun==null?List.of():List.of(new WeaponAward(gun,wx,wc)),e.headshot?"headshot":"elimination");
    }
    private void objective(ObjectiveDone e,LocalDate date){State a=state(e.actor);Objects.requireNonNull(e.objective);var o=e.objective;
        if((o==Objective.CAPTURE||o==Objective.DEFENSE)&&mode!=Mode.DOMINATION||(o==Objective.CONTRACT||o==Objective.REVIVE)&&mode!=Mode.ROYALE)throw new IllegalArgumentException("Wrong mode for objective");
        Metric metric=switch(o){case ASSIST->Metric.ASSISTS;case CAPTURE->Metric.CAPTURES;case DEFENSE->Metric.DEFENSES;case CONTRACT->Metric.CONTRACTS;case REVIVE->Metric.REVIVES;};
        Medal medal=switch(o){case ASSIST->null;case CAPTURE->Medal.CAPTURE;case DEFENSE->Medal.DEFENSE;case CONTRACT->Medal.CONTRACT;case REVIVE->Medal.REVIVE;};
        long xp=switch(o){case ASSIST->50;case CAPTURE->200;case DEFENSE->100;case CONTRACT->250;case REVIVE->150;};
        a.count(stat(metric.name()),1,null);award(a,date,Map.of(metric,1L),medal==null?Map.of():Map.of(medal,1L),xp,List.of(),o.name().toLowerCase(Locale.ROOT));
    }
    private void complete(Completed e,LocalDate date){State a=state(e.actor);Objects.requireNonNull(e.outcome);Objects.requireNonNull(e.placement);
        if(e.placement.isPresent()&&(mode!=Mode.ROYALE||e.placement.getAsInt()<1||e.placement.getAsInt()>100||e.outcome==MilitaryStatistics.Outcome.LEFT||e.outcome==MilitaryStatistics.Outcome.INTERRUPTED)||mode==Mode.ROYALE&&e.outcome==MilitaryStatistics.Outcome.WIN&&e.placement.orElse(0)!=1||e.outcome==MilitaryStatistics.Outcome.LOSS&&e.placement.orElse(0)==1)throw new IllegalArgumentException("Placement");
        if(e.outcome!=MilitaryStatistics.Outcome.LEFT&&e.outcome!=MilitaryStatistics.Outcome.INTERRUPTED){var m=new EnumMap<Metric,Long>(Metric.class);m.put(Metric.FINISHES,1L);boolean win=e.outcome==MilitaryStatistics.Outcome.WIN;if(win)m.put(Metric.WINS,1L);if(mode==Mode.ROYALE&&e.placement.isPresent()&&e.placement.getAsInt()<=10)m.put(Metric.TOP_TEN,1L);award(a,date,m,win?Map.of(Medal.WIN,1L):Map.of(),win?1000:500,List.of(),"match_complete");}
        a.closed=true;
    }
    void validateRoyaleRoster(List<RoyaleMatch.View> roster){
        if(mode!=Mode.ROYALE||individual||lastSequence!=0||roster.size()!=states.size())throw new IllegalArgumentException("Wrong event session");
        for(var v:roster){var f=any(v.fighter().id()).f;if(f.bot()!=v.fighter().bot()||f.team()!=v.fighter().team())throw new IllegalArgumentException("Roster mismatch");}
    }
    public UUID sessionId(){return matchId;}
    public List<FeedEntry> feed(){return List.copyOf(feed);}
    public void validateGun(String id){gun(Objects.requireNonNull(id));}
    public boolean closed(UUID id){return any(id).closed;}
    void configureLife(UUID id,MatchLoadouts.Kit kit){state(id).tracker.configure(kit.bonuses(),kit.determination(),kit.streaks());}
    public int available(UUID id,KillstreakTracker.Bonus b){return any(id).tracker.available(b);}
    public long streak(UUID id){return any(id).streak;}
    public long bestStreak(UUID id){return any(id).best;}
    public MilitaryStatistics.Counts counts(UUID id){return new MilitaryStatistics.Counts(any(id).totals);}
    public MilitaryReportFactory.Extra extra(UUID id){State a=any(id);var c=counts(id);var w=new HashMap<String,MilitaryStatistics.Counts>();a.guns.forEach((k,v)->w.put(k,new MilitaryStatistics.Counts(v)));return new MilitaryReportFactory.Extra(c.get(stat("HEADSHOTS")),c.get(stat("NUKES")),c.get(stat("SHOTS")),c.get(stat("HITS")),w,0,0);}
}
