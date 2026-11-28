package fr.reapxr.games.core;

import java.util.*;

/** Authoritative, single-server-thread combat rules for multiplayer arenas.
 * Adapter supplies validated damage, positions/occupancy and safe spawn confirmation.
 * No Minecraft side effects or persistent XP writes occur in this class. */
public final class ArenaMatch {
    public enum Variant { INDIVIDUAL, TEAM, DOMINATION, GRANDE_DOMINATION }
    public enum Side { BLUE, RED }
    public enum Status { READY, RUNNING, FINISHED }
    public enum EndReason { SCORE, TIME, NO_HUMANS, ABORTED, NUKE }
    public record Rules(Variant variant, int scoreLimit, int durationTicks, int maxHealth,
                        boolean friendlyFire, int scoreIntervalTicks) {
        public Rules {
            Objects.requireNonNull(variant);
            if(scoreLimit<1||durationTicks<1||maxHealth<1||scoreIntervalTicks<1)throw new IllegalArgumentException("Invalid rules");
        }
        public static Rules standard(Variant v){return switch(v){
            case INDIVIDUAL -> new Rules(v,30,12000,100,false,100);
            case TEAM -> new Rules(v,100,18000,100,false,100);
            case DOMINATION -> new Rules(v,200,18000,100,false,100);
            case GRANDE_DOMINATION -> new Rules(v,500,36000,100,false,100);
        };}
        public boolean individual(){return variant==Variant.INDIVIDUAL;}
        public int objectives(){return switch(variant){case DOMINATION->3;case GRANDE_DOMINATION->5;default->0;};}
    }
    public record Fighter(UUID id, Side side, boolean bot) {public Fighter{Objects.requireNonNull(id);}}
    public record Score(Fighter fighter, int health, boolean present, int kills, int playerKills, int botKills,
                        int deaths, int assists, int captures, int defenses, long respawnAt, long protectedUntil, long damage, int bestStreak, long leftAt) {}
    public record Hit(int dealt, boolean killed, boolean friendly, Set<UUID> assists) {public Hit{assists=Set.copyOf(assists);}}
    public record Result(EndReason reason, Set<UUID> winners, boolean draw, int blue, int red, long ticks) {public Result{winners=Set.copyOf(winners);}}
    private static final int RESPAWN=60, PROTECTION=60, REGEN_DELAY=100, ASSIST_WINDOW=200;
    private static final class State {
        final Fighter fighter; int hp,kills,playerKills,botKills,deaths,assists,captures,defenses;
        int streak,bestStreak; int regenDelay=REGEN_DELAY; long damage,leftAt=-1; boolean present=true;long respawnAt=-1,protectedUntil,lastDamage,juggernautUntil; final Map<UUID,Long> damageBy=new HashMap<>();
        State(Fighter f,int max){fighter=f;hp=max;}
        Score snapshot(){return new Score(fighter,hp,present,kills,playerKills,botKills,deaths,assists,captures,defenses,respawnAt,protectedUntil,damage,bestStreak,leftAt);}
    }
    private final Rules rules; private final Map<UUID,State> roster=new LinkedHashMap<>();
    private final List<DominationPoint> points=new ArrayList<>();
    private final Map<Side,Integer> teamScore=new EnumMap<>(Side.class);
    private final Map<UUID,UUID> replacements=new HashMap<>();
    private final Set<UUID> suspended=new HashSet<>();
    private long tick;private Status status=Status.READY;private Result result;
    public ArenaMatch(Rules rules,Collection<Fighter> fighters){
        this.rules=Objects.requireNonNull(rules);
        for(Fighter f:fighters){if(rules.individual()!=(f.side()==null)||roster.putIfAbsent(f.id(),new State(f,rules.maxHealth()))!=null)throw new IllegalArgumentException("Invalid roster");}
        if(roster.size()<2||roster.size()>64||fighters.stream().noneMatch(f->!f.bot()))throw new IllegalArgumentException("Roster size or humans");
        if(!rules.individual())for(Side s:Side.values())if(fighters.stream().noneMatch(f->f.side()==s))throw new IllegalArgumentException("Missing team");
        for(int i=0;i<rules.objectives();i++)points.add(new DominationPoint());
        for(Side s:Side.values())teamScore.put(s,0);
    }
    public Rules rules(){return rules;} public Status status(){return status;} public long elapsed(){return tick;}
    public Optional<Result> result(){return Optional.ofNullable(result);}
    public List<Score> scores(){return roster.values().stream().map(State::snapshot).toList();}
    public List<DominationPoint.State> objectives(){return points.stream().map(DominationPoint::state).toList();}
    public int score(Side side){return teamScore.get(side);}
    public void start(){if(status!=Status.READY)throw new IllegalStateException("Already started");status=Status.RUNNING;}
    private State require(UUID id){State s=roster.get(id);if(s==null)throw new IllegalArgumentException("Unknown fighter");return s;}
    private void running(){if(status!=Status.RUNNING)throw new IllegalStateException("Not running");}
    private boolean alive(State s){return s.present&&s.hp>0&&!suspended.contains(s.fighter.id());}
    boolean suspended(UUID id){return suspended.contains(id);}
    boolean replacement(UUID id){return replacements.containsKey(id);}
    boolean contains(UUID id){return roster.containsKey(id);}
    void addReplacement(UUID player,UUID bot){
        running();State human=require(player);
        if(human.fighter.bot()||!human.present||suspended.contains(player)||roster.containsKey(bot)||roster.size()>=100)throw new IllegalArgumentException("Replacement");
        roster.put(bot,new State(new Fighter(bot,human.fighter.side(),true),rules.maxHealth()));replacements.put(bot,player);suspended.add(player);
    }
    void removeReplacement(UUID player,UUID bot){
        if(!replacements.remove(bot,player))return;
        roster.remove(bot);suspended.remove(player);
        for(State s:roster.values())s.damageBy.remove(bot);
    }
    private boolean ally(State a,State b){return !rules.individual()&&a.fighter.side()==b.fighter.side();}
    /** Call for any validated offensive action, even a missed shot. */
    public void attack(UUID id){running();State s=require(id);if(alive(s))s.protectedUntil=tick;}
    /** defendingObjective is supplied only by the server's objective spatial check. */
    public Hit damage(UUID attacker,UUID target,int amount,boolean defendingObjective){
        running(); if(amount<=0)throw new IllegalArgumentException("Damage must be positive");
        State a=require(attacker), b=require(target);
        if(a==b||!alive(a)||!alive(b))return new Hit(0,false,false,Set.of());
        attack(attacker); boolean friendly=ally(a,b);
        if((friendly&&!rules.friendlyFire())||tick<b.protectedUntil)return new Hit(0,false,friendly,Set.of());
        int dealt=Math.min(tick<b.juggernautUntil?Math.max(1,(int)Math.ceil(amount*.5)):amount,b.hp);b.hp-=dealt;b.lastDamage=tick;
        if(!friendly){b.damageBy.put(attacker,tick);a.damage+=dealt;}
        if(b.hp>0)return new Hit(dealt,false,friendly,Set.of());
        b.deaths++;b.streak=0;b.juggernautUntil=0;b.respawnAt=tick+RESPAWN;b.protectedUntil=0;
        Set<UUID> assists=new HashSet<>();
        if(!friendly){
            a.kills++;a.bestStreak=Math.max(a.bestStreak,++a.streak);if(b.fighter.bot())a.botKills++;else a.playerKills++;
            if(defendingObjective&&rules.objectives()>0)a.defenses++;
            b.damageBy.forEach((id,at)->{State helper=require(id);if(!id.equals(attacker)&&helper.present&&tick-at<=ASSIST_WINDOW){helper.assists++;assists.add(id);}});
            if(rules.variant()==Variant.TEAM)teamScore.merge(a.fighter.side(),1,Integer::sum);
        }
        b.damageBy.clear();checkScore();return new Hit(dealt,true,friendly,assists);
    }
    /** Adapter has already selected and verified a safe spawn. No respawn when abandoned. */
    public boolean respawn(UUID id,boolean safeSpawnReady){running();State s=require(id);if(!s.present||suspended.contains(id)||s.hp>0||tick<s.respawnAt||!safeSpawnReady)return false;
        s.hp=rules.maxHealth();s.respawnAt=-1;s.lastDamage=tick;s.protectedUntil=tick+PROTECTION;s.damageBy.clear();return true;}
    public void abandon(UUID id){running();State s=require(id);if(!s.present)return;s.leftAt=tick;s.present=false;s.hp=0;s.damageBy.clear();if(roster.values().stream().noneMatch(p->p.present&&!p.fighter.bot()))finish(EndReason.NO_HUMANS);}
    /** Trusted loadout projection, not a client request. */
    void regenerationDelay(UUID id,int ticks){running();if(ticks<1||ticks>REGEN_DELAY)throw new IllegalArgumentException("Regen delay");require(id).regenDelay=ticks;}
    void juggernaut(UUID id,int duration){running();if(duration<1||duration>1200)throw new IllegalArgumentException("Duration");State s=require(id);if(!alive(s))throw new IllegalStateException("Inactive fighter");s.juggernautUntil=tick+duration;}
    int heal(UUID id,int amount){running();if(amount<1)throw new IllegalArgumentException("Healing");State s=require(id);if(!alive(s))return 0;int delta=Math.min(amount,rules.maxHealth()-s.hp);s.hp+=delta;return delta;}
    void nuclearVictory(UUID id){running();State actor=require(id);if(!alive(actor))throw new IllegalArgumentException("Inactive fighter");Set<UUID> winners=new HashSet<>();for(State s:roster.values())if(s.present&&(s==actor||ally(actor,s)))winners.add(s.fighter.id());result=new Result(EndReason.NUKE,winners,false,score(Side.BLUE),score(Side.RED),tick);status=Status.FINISHED;}
    public void abort(){running();finish(EndReason.ABORTED);}
    /** One actual server tick. Occupancy comes from server-side world queries, never client claims. */
    public void tick(List<? extends Set<UUID>> occupancy){
        running();if(occupancy.size()!=points.size())throw new IllegalArgumentException("Objective count");
        Set<UUID> seen=new HashSet<>();for(var zone:occupancy)for(UUID id:zone){require(id);if(!seen.add(id))throw new IllegalArgumentException("Overlapping objective occupancy");}
        tick++;
        for(State s:roster.values())if(alive(s)&&s.hp<rules.maxHealth()&&tick-s.lastDamage>=s.regenDelay&&tick%4==0)s.hp=(int)Math.min(rules.maxHealth(),(long)s.hp+5);
        for(int i=0;i<points.size();i++){
            var point=points.get(i);var before=point.state().owner();int blue=0,red=0;
            for(UUID id:occupancy.get(i)){State s=require(id);if(alive(s)){if(s.fighter.side()==Side.BLUE)blue++;else red++;}}
            var after=point.tick(blue,red).owner();
            if(after!=null&&after!=before)for(UUID id:occupancy.get(i)){State s=require(id);if(alive(s)&&s.fighter.side().name().equals(after.name()))s.captures++;}
        }
        if(!points.isEmpty()&&tick%rules.scoreIntervalTicks()==0)for(var point:points){var owner=point.state().owner();if(owner!=null)teamScore.merge(Side.valueOf(owner.name()),1,Integer::sum);}
        checkScore();if(status==Status.RUNNING&&tick>=rules.durationTicks())finish(EndReason.TIME);
    }
    private void checkScore(){if(rules.individual()?roster.values().stream().anyMatch(s->s.kills>=rules.scoreLimit()):teamScore.values().stream().anyMatch(s->s>=rules.scoreLimit()))finish(EndReason.SCORE);}
    private void finish(EndReason reason){
        Set<UUID> winners=new HashSet<>();boolean draw=false;
        if(reason==EndReason.SCORE||reason==EndReason.TIME){
            if(rules.individual()){
                int top=roster.values().stream().filter(s->s.present).mapToInt(s->s.kills).max().orElse(0);
                roster.values().stream().filter(s->s.present&&s.kills==top).forEach(s->winners.add(s.fighter.id()));draw=winners.size()!=1;
            }else{int blue=score(Side.BLUE),red=score(Side.RED);draw=blue==red;if(!draw){Side winner=blue>red?Side.BLUE:Side.RED;roster.values().stream().filter(s->s.present&&s.fighter.side()==winner).forEach(s->winners.add(s.fighter.id()));}}
        }
        if(draw)winners.clear();result=new Result(reason,winners,draw,score(Side.BLUE),score(Side.RED),tick);status=Status.FINISHED;
    }
}
