package fr.reapxr.games.core;

import java.util.*;
import java.util.random.RandomGenerator;

/** Server-side game decision model. All perceptions must be filtered by the world adapter.
 * Actions are requests, not world effects. Revalidate every action, especially FIRE and interactions. */
public final class BotBrain {
    public enum Personality { AGGRESSIF, PRUDENT, PRECISION, BUTIN, SOUTIEN }
    public enum Mode { DEATHMATCH, DOMINATION, ROYALE }
    public enum Life { ALIVE, DOWNED, INACTIVE }
    public enum SiteKind { CAPTURE, DEFEND, COVER, LOOT, BUY, CONTRACT, DROP, PATROL, REGROUP, GAS_SAFE }
    public enum Action { WAIT, MOVE, FIRE, RELOAD, PLATE, REVIVE, SELF_REVIVE, INTERACT }
    public record Pos(double x,double y,double z) {
        public Pos { if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z))throw new IllegalArgumentException("position"); }
        public double distance(Pos b){return Math.hypot(Math.hypot(x-b.x,y-b.y),z-b.z);}
        public double horizontal(Pos b){return Math.hypot(x-b.x,z-b.z);}
    }
    /** Visible AND unobstructed target; allies are supplied separately. No global enemy roster. */
    public record Enemy(UUID id,Pos pos,boolean clearShot) {public Enemy{Objects.requireNonNull(id);Objects.requireNonNull(pos);}}
    public record Ally(UUID id,Pos pos,boolean downed) {public Ally{Objects.requireNonNull(id);Objects.requireNonNull(pos);}}
    /** Reachable or locally navigable site offered by adapter; available includes affordability, ownership, etc. */
    public record Site(String id,SiteKind kind,Pos pos,boolean available) {
        public Site{if(id==null||id.isBlank())throw new IllegalArgumentException("site id");Objects.requireNonNull(kind);Objects.requireNonNull(pos);}
    }
    public record Gas(Pos center,double radius,boolean closingSoon) {
        public Gas{Objects.requireNonNull(center);if(!Double.isFinite(radius)||radius<=0)throw new IllegalArgumentException("radius");}
        public boolean safe(Pos p){return center.horizontal(p)<=radius;}
    }
    public record Perception(UUID id,long tick,Mode mode,Life life,Pos pos,int hp,int maxHp,int armor,int plates,
                             int ammo,int reserve,boolean selfRevive,boolean busy,boolean recentlyHit,
                             List<Enemy> enemies,List<Ally> allies,List<Site> sites,Optional<Gas> gas,boolean weaponBusy) {
        public Perception(UUID id,long tick,Mode mode,Life life,Pos pos,int hp,int maxHp,int armor,int plates,
                          int ammo,int reserve,boolean selfRevive,boolean busy,boolean recentlyHit,
                          List<Enemy> enemies,List<Ally> allies,List<Site> sites,Optional<Gas> gas){
            this(id,tick,mode,life,pos,hp,maxHp,armor,plates,ammo,reserve,selfRevive,busy,recentlyHit,enemies,allies,sites,gas,false);
        }
        public Perception {
            Objects.requireNonNull(id);Objects.requireNonNull(mode);Objects.requireNonNull(life);Objects.requireNonNull(pos);
            if(tick<0||maxHp<=0||hp<0||hp>maxHp||armor<0||armor>150||plates<0||ammo<0||reserve<0)throw new IllegalArgumentException("state");
            enemies=List.copyOf(enemies);allies=List.copyOf(allies);sites=List.copyOf(sites);Objects.requireNonNull(gas);
            if(mode!=Mode.ROYALE&&gas.isPresent())throw new IllegalArgumentException("gas outside royale");
            if(enemies.stream().anyMatch(e->e.id.equals(id))||allies.stream().anyMatch(a->a.id.equals(id)))throw new IllegalArgumentException("self perception");
            Set<UUID> friends=new HashSet<>();for(Ally a:allies)friends.add(a.id);if(enemies.stream().anyMatch(e->friends.contains(e.id)))throw new IllegalArgumentException("ally marked enemy");
        }
    }
    public record Decision(Action action,Optional<UUID> target,Optional<Pos> destination,Optional<String> site,
                           double aimErrorDegrees,String reason) {
        public Decision{Objects.requireNonNull(action);Objects.requireNonNull(target);Objects.requireNonNull(destination);Objects.requireNonNull(site);Objects.requireNonNull(reason);}
    }
    public record Tuning(int reactionTicks,double minAimError,double maxAimError,double range,int memoryTicks) {}
    public static Tuning tuning(BotDifficulty d){return switch(d){
        case DEBUTANT->new Tuning(18,5,14,24,40);case NORMAL->new Tuning(12,3,9,36,60);
        case CONFIRME->new Tuning(9,2,7,48,80);case VETERAN->new Tuning(6,1.5,5,60,100);
        case ELITE->new Tuning(4,1,3.5,72,120);};}
    private final Personality personality;private final Tuning tuning;private final RandomGenerator rng;
    private UUID tracking;private long acquiredAt,lastSeen=-1,lastTick=-1;private Pos lastKnown;
    private String patrolTarget;private long patrolUntil;
    private String objectiveTarget;private SiteKind objectiveKind;
    private double objectiveCost(Perception p,Site s){
        var preferred=personality==Personality.SOUTIEN?SiteKind.DEFEND:SiteKind.CAPTURE;
        // Only observed allies contribute to congestion; no hidden enemy positions.
        long nearby=p.allies.stream().filter(a->!a.downed&&a.pos.distance(s.pos)<=7).count();
        double congestion=12.0*Math.max(0,nearby-1);
        double role=s.kind==preferred?0:18;
        double continuity=s.id.equals(objectiveTarget)&&s.kind==objectiveKind?6:0;
        return p.pos.distance(s.pos)+congestion+role-continuity;
    }
    private Pos retreatDestination,retreatProgress;
    private long retreatUntil,retreatCheckedAt,retreatRetryAt;
    private boolean retreatArrived;
    private Pos pursuitProgress;
    private long pursuitCheckedAt;
    private void clearRetreat(){retreatDestination=null;retreatProgress=null;retreatArrived=false;}
    private void startRetreat(Perception p,Pos dest){
        retreatDestination=dest;retreatProgress=p.pos;retreatCheckedAt=p.tick;
        retreatUntil=p.tick+100;retreatArrived=false;
    }
    // Small bounded history prevents the nearest two points becoming a permanent loop.
    private final ArrayDeque<String> recentPatrol=new ArrayDeque<>();
    private void rememberPatrol(String id){
        recentPatrol.remove(id);recentPatrol.addLast(id);
        while(recentPatrol.size()>4)recentPatrol.removeFirst();
    }
    public BotBrain(Personality p,BotDifficulty d,RandomGenerator rng){personality=Objects.requireNonNull(p);tuning=tuning(Objects.requireNonNull(d));this.rng=Objects.requireNonNull(rng);}
    private Decision action(Action a,String reason){return new Decision(a,Optional.empty(),Optional.empty(),Optional.empty(),0,reason);}
    private Decision move(Pos p,String reason){return new Decision(Action.MOVE,Optional.empty(),Optional.of(p),Optional.empty(),0,reason);}
    private Decision site(Site s,Pos from){return new Decision(from.distance(s.pos)<=2 && s.kind!=SiteKind.CAPTURE&&s.kind!=SiteKind.DEFEND&&s.kind!=SiteKind.COVER&&s.kind!=SiteKind.PATROL&&s.kind!=SiteKind.GAS_SAFE&&s.kind!=SiteKind.REGROUP?Action.INTERACT:Action.MOVE,Optional.empty(),Optional.of(s.pos),Optional.of(s.id),0,s.kind.name());}
    private boolean safe(Perception p,Pos pos){return p.gas.map(g->g.safe(pos)).orElse(true);}
    private Optional<Site> closest(Perception p,SiteKind k){return p.sites.stream().filter(s->s.available&&s.kind==k&&safe(p,s.pos)).min(Comparator.comparingDouble(s->p.pos.distance(s.pos)));}
    private Optional<Enemy> threat(Perception p){double range=tuning.range*(personality==Personality.PRECISION?1.25:1);var visible=p.enemies.stream().filter(e->p.pos.distance(e.pos)<=range).toList();
        var locked=visible.stream().filter(e->e.id.equals(tracking)).findFirst();
        return locked.isPresent()?locked:visible.stream().min(Comparator.comparingDouble(e->p.pos.distance(e.pos)));}
    public Decision decide(Perception p){
        if(p.tick<lastTick)throw new IllegalArgumentException("out of order perception");lastTick=p.tick;
        if(p.life!=Life.ALIVE){tracking=null;lastKnown=null;lastSeen=-1;patrolTarget=null;objectiveTarget=null;objectiveKind=null;recentPatrol.clear();clearRetreat();retreatUntil=retreatRetryAt=0;pursuitProgress=null;return p.life==Life.DOWNED&&p.mode==Mode.ROYALE&&p.selfRevive&&!p.busy?action(Action.SELF_REVIVE,"self revive"):action(Action.WAIT,"inactive/downed");}
        var enemy=threat(p);if(enemy.isPresent()){
            Enemy e=enemy.get();if(!e.id.equals(tracking)||lastSeen<0||p.tick-lastSeen>20){tracking=e.id;acquiredAt=p.tick;}lastSeen=p.tick;lastKnown=e.pos;pursuitProgress=null;
        }else tracking=null;
        if(p.busy)return action(Action.WAIT,"action in progress");
        if(p.mode==Mode.ROYALE&&p.gas.isPresent()){
            Gas g=p.gas.get();if(!g.safe(p.pos)||(g.closingSoon&&g.center.horizontal(p.pos)>g.radius*.88)){
                var safeSite=closest(p,SiteKind.GAS_SAFE);return safeSite.map(s->site(s,p.pos)).orElseGet(()->action(Action.WAIT,"no validated safe route"));
            }
        }
        // In a close, visible encounter, do not repeatedly turn away from a
        // pursuer while wounded. Fight back if the current magazine allows it.
        boolean closeFight=p.mode==Mode.DEATHMATCH&&p.ammo>0&&enemy
            .filter(e->e.clearShot&&p.pos.distance(e.pos)<=6).isPresent();
        if(closeFight&&retreatDestination!=null){
            clearRetreat();retreatRetryAt=p.tick+100;
        }
        if(p.mode==Mode.DEATHMATCH&&retreatDestination!=null){
            double distance=p.pos.distance(retreatDestination);
            if(p.tick>=retreatUntil||p.hp*100L>=p.maxHp*60L){
                clearRetreat();retreatRetryAt=p.tick+20;
            }else if(retreatArrived&&enemy.isPresent()){
                // The old shelter is exposed again: fight or find a new route.
                clearRetreat();retreatRetryAt=p.tick+100;
            }else if(distance>2&&!retreatArrived){
                if(p.tick-retreatCheckedAt>=30&&p.pos.horizontal(retreatProgress)<.75){
                    clearRetreat();retreatRetryAt=p.tick+40;
                }else{
                    if(p.tick-retreatCheckedAt>=30){retreatProgress=p.pos;retreatCheckedAt=p.tick;}
                    // Keep the original route rather than switching cover every tick.
                    return move(retreatDestination,"complete cover retreat");
                }
            }else if(enemy.isEmpty()){
                if(!retreatArrived){retreatArrived=true;retreatUntil=p.tick+140;}
                if(!p.weaponBusy&&p.ammo<5&&p.reserve>0)return action(Action.RELOAD,"reload in cover");
                return action(Action.WAIT,"recover in cover");
            }else {clearRetreat();retreatRetryAt=p.tick+100;}
        }
        if(!closeFight&&(p.mode!=Mode.DEATHMATCH||p.tick>=retreatRetryAt)&&(p.hp*100L/p.maxHp<35||p.recentlyHit&&personality==Personality.PRUDENT)){
            var cover=closest(p,SiteKind.COVER);
            if(cover.isPresent()&&p.pos.distance(cover.get().pos)>2){
                if(p.mode==Mode.DEATHMATCH)startRetreat(p,cover.get().pos);
                return site(cover.get(),p.pos);
            }
        }
        if(p.ammo==0&&p.reserve>0&&!p.weaponBusy)return action(Action.RELOAD,"empty magazine");
        if(p.mode==Mode.ROYALE){
            var down=p.allies.stream().filter(a->a.downed&&safe(p,a.pos)).min(Comparator.comparingDouble(a->p.pos.distance(a.pos)));
            if(down.isPresent()&&(enemy.isEmpty()||personality==Personality.SOUTIEN&&p.pos.distance(down.get().pos)<=2)){
                Ally a=down.get();if(p.pos.distance(a.pos)<=2)return new Decision(Action.REVIVE,Optional.of(a.id),Optional.of(a.pos),Optional.empty(),0,"revive ally");
                // Regroup route supplied by adapter; no movement toward an unverified path.
                var regroup=closest(p,SiteKind.REGROUP);if(regroup.isPresent())return site(regroup.get(),p.pos);
            }
            if(enemy.isEmpty()&&p.armor<=100&&p.plates>0)return action(Action.PLATE,"restore armor");
        }
        if(enemy.isPresent()&&p.ammo>0){Enemy e=enemy.get();if(!p.weaponBusy&&e.clearShot&&p.tick-acquiredAt>=tuning.reactionTicks){double error=tuning.minAimError+rng.nextDouble()*(tuning.maxAimError-tuning.minAimError);return new Decision(Action.FIRE,Optional.of(e.id),Optional.empty(),Optional.empty(),error,"visible target");}
            if(!closeFight&&(p.mode!=Mode.DEATHMATCH||p.tick>=retreatRetryAt)&&(personality!=Personality.AGGRESSIF||!e.clearShot)){var cover=closest(p,SiteKind.COVER);if(cover.isPresent()&&p.pos.distance(cover.get().pos)>2)return site(cover.get(),p.pos);}
            return action(Action.WAIT,"observe visible opponent");
        }
        if(p.mode==Mode.DOMINATION){
            // Refill before reaching the next fight, including while holding a point.
            if(enemy.isEmpty()&&!p.weaponBusy&&p.ammo<5&&p.reserve>0)return action(Action.RELOAD,"reload between objectives");
            var objective=p.sites.stream().filter(s->s.available&&(s.kind==SiteKind.CAPTURE||s.kind==SiteKind.DEFEND))
                .min(Comparator.comparingDouble((Site s)->objectiveCost(p,s)).thenComparing(Site::id));
            if(objective.isPresent()){
                var point=objective.get();objectiveTarget=point.id;objectiveKind=point.kind;
                if(p.pos.distance(point.pos)<=1.5)return action(Action.WAIT,"hold "+point.id);
                return site(point,p.pos);
            }
        }
        if(p.mode==Mode.ROYALE){List<SiteKind> order=switch(personality){case BUTIN->List.of(SiteKind.LOOT,SiteKind.DROP,SiteKind.BUY,SiteKind.CONTRACT);case SOUTIEN->List.of(SiteKind.REGROUP,SiteKind.BUY,SiteKind.CONTRACT,SiteKind.LOOT,SiteKind.DROP);case AGGRESSIF->List.of(SiteKind.CONTRACT,SiteKind.DROP,SiteKind.LOOT,SiteKind.BUY);case PRUDENT,PRECISION->List.of(SiteKind.BUY,SiteKind.LOOT,SiteKind.CONTRACT,SiteKind.DROP);};for(var k:order){var s=closest(p,k);if(s.isPresent())return site(s.get(),p.pos);}}
        if(!p.weaponBusy&&p.ammo<p.reserve/4&&p.ammo<5&&p.reserve>0)return action(Action.RELOAD,"low magazine");
        // Visible opponents beyond the weapon's effective range are not invisible.
        // In arena modes, approach a supplied nearby patrol waypoint instead of
        // endlessly pacing the original spawn column. Never fire beyond the range.
        if(p.mode==Mode.DEATHMATCH&&p.ammo>0&&enemy.isEmpty()){
            var distant=p.enemies.stream().min(Comparator.comparingDouble(e->p.pos.distance(e.pos)));
            if(distant.isPresent()){
                var target=distant.get().pos;
                var advance=p.sites.stream().filter(s->s.kind==SiteKind.PATROL&&s.available&&p.pos.distance(s.pos)>2&&s.pos.distance(target)+3<p.pos.distance(target))
                    .min(Comparator.comparingDouble(s->s.pos.distance(target)));
                if(advance.isPresent())return site(advance.get(),p.pos);
            }
        }
        // Investigate only a remembered observation, never shoot a hidden target. Adapter must validate path.
        if(lastKnown!=null&&p.tick-lastSeen<=tuning.memoryTicks&&personality==Personality.AGGRESSIF&&safe(p,lastKnown)&&p.pos.distance(lastKnown)>2){
            if(p.mode!=Mode.DEATHMATCH)return move(lastKnown,"last observed position");
            if(pursuitProgress==null){pursuitProgress=p.pos;pursuitCheckedAt=p.tick;}
            if(p.tick-pursuitCheckedAt>=30&&p.pos.horizontal(pursuitProgress)<.75){
                lastKnown=null;pursuitProgress=null;
            }else{
                if(p.tick-pursuitCheckedAt>=30){pursuitProgress=p.pos;pursuitCheckedAt=p.tick;}
                return move(lastKnown,"last observed position");
            }
        }
        var patrol=p.sites.stream().filter(s->s.kind==SiteKind.PATROL&&s.available&&safe(p,s.pos)&&p.pos.distance(s.pos)>2).toList();
        var retained=patrol.stream().filter(s->s.id.equals(patrolTarget)&&p.tick<patrolUntil).findFirst();
        if(retained.isPresent())return site(retained.get(),p.pos);
        if(patrolTarget!=null)rememberPatrol(patrolTarget);
        var next=patrol.stream().filter(s->!recentPatrol.contains(s.id))
            .min(Comparator.comparingDouble(s->p.pos.distance(s.pos)));
        // If only recent destinations remain, revisit the least recently chosen
        // one rather than freezing or picking the same destination repeatedly.
        if(next.isEmpty())for(String previous:recentPatrol){
            next=patrol.stream().filter(s->s.id.equals(previous)&&!s.id.equals(patrolTarget)).findFirst();
            if(next.isPresent())break;
        }
        if(next.isEmpty())next=patrol.stream().findFirst();
        if(next.isEmpty())return action(Action.WAIT,"no validated site");
        patrolTarget=next.get().id;patrolUntil=p.tick+100;
        return site(next.get(),p.pos);
    }
}
