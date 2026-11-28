package fr.reapxr.games.core;

import java.io.IOException;
import java.time.LocalDate;
import java.util.*;
import static fr.reapxr.games.core.MilitaryEquipment.*;
import static fr.reapxr.games.core.KillstreakTracker.Bonus;

/** Server-thread virtual arena rules. No native entities, real-world equipment or block edits.
 * Trusted adapter resolves spatial interactions and renders the returned commands. */
public final class ArenaEffects {
    public enum Effect { FLASH, STUN, SMOKE, DECOY, TROPHY, FIRE, RECON, JAMMER, ADVANCED_RECON, JUGGERNAUT }
    public enum WorldAction { FRAG, SEMTEX, MOLOTOV, THROWING_KNIFE, CLAYMORE, PROXIMITY_MINE, C4, FLASH, STUN, SMOKE, DECOY, TROPHY, AIRSTRIKE, CARE_PACKAGE }
    public record Command(UUID owner, WorldAction action, UUID token,long expiresAt) {}
    public record Radar(boolean jammed,Set<UUID> enemies,boolean advanced){public Radar{enemies=Set.copyOf(enemies);}}
    private static final class State {
        final MatchLoadouts.Kit loadout; final long life;
        boolean offensive=true,tactical=true; long heartbeatReady; int trophyCharges; ArenaDefinition.Block trophyAt;
        final EnumMap<Effect,Long> active=new EnumMap<>(Effect.class);
        State(MatchLoadouts.Kit l,long life){loadout=l;this.life=life;offensive=l.offensive().isPresent();tactical=l.tactical().isPresent();}
        double explosive(){return loadout.perks().map(Perks::explosiveDamageFactor).orElse(1.0);}
        double impairment(){return loadout.perks().map(Perks::impairmentTimeFactor).orElse(1.0);}
        boolean ghost(){return loadout.perks().map(Perks::ordinaryReconHidden).orElse(false);}
    }
    private final ArenaMatch arena;private final ArenaCombatBridge bridge;
    private final Map<UUID,State> states=new HashMap<>();private final Map<UUID,Command> pending=new HashMap<>();
    private final Thread owner=Thread.currentThread();
    public ArenaEffects(ArenaMatch arena,ArenaCombatBridge bridge,MilitaryCombatEvents events){this.arena=Objects.requireNonNull(arena);this.bridge=Objects.requireNonNull(bridge);Objects.requireNonNull(events);}
    private void thread(){if(Thread.currentThread()!=owner)throw new IllegalStateException("Not server thread");}
    private ArenaMatch.Score score(UUID id){return arena.scores().stream().filter(s->s.fighter().id().equals(id)).findFirst().orElseThrow(()->new IllegalArgumentException("Unknown fighter"));}
    private boolean alive(ArenaMatch.Score s){return s.present()&&s.health()>0&&!arena.suspended(s.fighter().id());}
    private boolean allied(ArenaMatch.Score a,ArenaMatch.Score b){return a.fighter().id().equals(b.fighter().id())||!arena.rules().individual()&&a.fighter().side()==b.fighter().side();}
    private State current(UUID id){thread();if(arena.status()!=ArenaMatch.Status.RUNNING)throw new IllegalStateException("Not running");var s=score(id);State e=states.get(id);if(!alive(s)||e==null||e.life!=s.deaths())throw new IllegalStateException("No active loadout");return e;}
    /** Must be called after armory/rank and salon restriction validation, once per life. */
    public void equip(UUID id,MilitaryArmory.Loadout loadout){equip(id,new MatchLoadouts.Kit(loadout.name(),List.of(loadout.primary(),loadout.secondary()),Optional.of(loadout.perks()),Optional.of(loadout.offensive()),Optional.of(loadout.tactical()),loadout.bonuses(),true,false));}
    void equip(UUID id,MatchLoadouts.Kit loadout){thread();Objects.requireNonNull(loadout);var s=score(id);if(arena.status()!=ArenaMatch.Status.RUNNING||!alive(s))throw new IllegalStateException("Inactive fighter");if(states.containsKey(id)&&states.get(id).life==s.deaths())throw new IllegalStateException("Already equipped this life");states.put(id,new State(loadout,s.deaths()));pending.values().removeIf(c->c.owner.equals(id));arena.regenerationDelay(id,loadout.perks().map(Perks::regenDelayTicks).orElse(100));}
    Optional<ArenaPerkProjection> perkProjection(UUID session,UUID id){
        thread();if(arena.status()!=ArenaMatch.Status.RUNNING)return Optional.empty();
        var state=states.get(id);if(state==null)return Optional.empty();
        var s=score(id);if(!alive(s)||state.life!=s.deaths())return Optional.empty();
        return Optional.of(ArenaPerkProjection.from(session,id,s.deaths(),state.loadout.perks()));
    }
    public Perks perks(UUID id){return current(id).loadout.perks().orElseThrow(()->new IllegalStateException("Perks disabled"));}
    /** Only still-valid commands can be resolved by the physical adapter. */
    Optional<Command> pendingCommand(UUID token){thread();cleanup();return Optional.ofNullable(pending.get(token));}
    public boolean offensiveReady(UUID id){return current(id).offensive;}
    public boolean tacticalReady(UUID id){return current(id).tactical;}
    private Command command(UUID id,WorldAction a){var c=new Command(id,a,UUID.randomUUID(),arena.elapsed()+600);pending.put(c.token,c);return c;}
    public Command offensive(UUID id){var s=current(id);if(!s.offensive)throw new IllegalStateException("Already used");s.offensive=false;arena.attack(id);return command(id,WorldAction.valueOf(s.loadout.offensive().orElseThrow().name()));}
    public Optional<Command> tactical(UUID id){var s=current(id);if(!s.tactical)throw new IllegalStateException("Already used");var type=s.loadout.tactical().orElseThrow();if(type==Tactical.HEARTBEAT)throw new IllegalStateException("Use scan");s.tactical=false;
        if(type==Tactical.STIM){arena.heal(id,40);return Optional.empty();}
        if(type==Tactical.FLASH||type==Tactical.STUN)arena.attack(id);
        return Optional.of(command(id,WorldAction.valueOf(type.name())));
    }
    private void activate(State s,Effect e,int duration){s.active.merge(e,arena.elapsed()+duration,Math::max);}
    private boolean active(State s,Effect e){return s.active.getOrDefault(e,0L)>arena.elapsed();}
    public boolean active(UUID id,Effect e){return active(current(id),e);}
    /** Personal presentation state; dead, absent and unequipped fighters have no effects. */
    public CombatFeedback.Status feedback(UUID id){
        thread();var fighter=score(id);var state=states.get(id);
        if(arena.status()!=ArenaMatch.Status.RUNNING||!alive(fighter)||state==null||state.life!=fighter.deaths())return CombatFeedback.Status.NONE;
        return new CombatFeedback.Status(remaining(state,Effect.FLASH),remaining(state,Effect.STUN),remaining(state,Effect.FIRE));
    }
    private int remaining(State s,Effect e){return (int)Math.max(0,s.active.getOrDefault(e,0L)-arena.elapsed());}

    /** A world command is resolved once by the trusted adapter. Invalid target lists do not consume it. */
    public List<MilitaryCombatEvents.Notice> resolve(UUID token,Set<UUID> targets,LocalDate date)throws IOException{
        return resolve(token,targets,date,null).notices();
    }
    public record Resolution(List<MilitaryCombatEvents.Notice> notices,boolean intercepted){public Resolution{notices=List.copyOf(notices);}}
    /** Location is derived from the trusted arena callback, never from a client request. */
    public Resolution resolve(UUID token,Set<UUID> targets,LocalDate date,ArenaDefinition.Block location)throws IOException{
        thread();Objects.requireNonNull(date);targets=Set.copyOf(targets);Command c=pending.get(token);if(c==null||c.expiresAt<=arena.elapsed()||c.action==WorldAction.CARE_PACKAGE)throw new IllegalArgumentException("Unknown or resolved command");var owner=current(c.owner);if(c.action==WorldAction.TROPHY&&location==null)throw new IllegalArgumentException("Missing trophy placement");if(targets.size()>64)throw new IllegalArgumentException("Targets");for(UUID id:targets){var t=score(id);if(alive(t)&&!allied(score(c.owner),t))current(id);}pending.remove(token);var out=new ArrayList<MilitaryCombatEvents.Notice>();var actor=score(c.owner);
        if(c.action==WorldAction.TROPHY){owner.trophyAt=location;owner.trophyCharges=3;activate(owner,Effect.TROPHY,400);return new Resolution(List.of(),false);}
        if(location!=null&&ArenaProjectiles.supported(c.action)&&interceptAt(actor,location))return new Resolution(List.of(),true);
        for(UUID id:targets.stream().sorted().toList()){
            if(arena.status()!=ArenaMatch.Status.RUNNING||!alive(score(c.owner)))break;
            var target=score(id);if(!alive(target)||allied(actor,target)||arena.elapsed()<target.protectedUntil())continue;
            var victim=current(id);
            switch(c.action){
                case FLASH,STUN -> activate(victim,c.action==WorldAction.FLASH?Effect.FLASH:Effect.STUN,(int)(60*victim.impairment()));
                case MOLOTOV -> {activate(victim,Effect.FIRE,80);out.addAll(bridge.hit(c.owner,id,20,false,MilitaryCombatEvents.Cause.EQUIPMENT,null,false,date).notices());}
                case FRAG,SEMTEX,CLAYMORE,PROXIMITY_MINE,C4,AIRSTRIKE,THROWING_KNIFE -> {int amount=c.action==WorldAction.THROWING_KNIFE?100:(int)Math.round(80*victim.explosive());out.addAll(bridge.hit(c.owner,id,amount,false,c.action==WorldAction.AIRSTRIKE?MilitaryCombatEvents.Cause.KILLSTREAK:MilitaryCombatEvents.Cause.EQUIPMENT,null,false,date).notices());}
                default -> {} // Spatial smoke, decoy, trophy and crate are rendered/resolved by native adapter.
            }
        }return new Resolution(out,false);
    }
    public record CareResult(Bonus reward,List<MilitaryCombatEvents.Notice> notices){public CareResult{notices=List.copyOf(notices);}}
    /** Native adapter validates the actual crate, claimant and proximity before invoking this method. */
    public CareResult claimCarePackage(UUID id,UUID token,Random random,LocalDate date)throws IOException{current(id);Objects.requireNonNull(random);Objects.requireNonNull(date);var c=pending.get(token);if(c==null||c.action!=WorldAction.CARE_PACKAGE||!c.owner.equals(id)||c.expiresAt<=arena.elapsed())throw new IllegalArgumentException("Invalid crate");var options=List.of(Bonus.RECON,Bonus.JAMMER,Bonus.AIRSTRIKE,Bonus.ADVANCED_RECON,Bonus.JUGGERNAUT);var reward=options.get(random.nextInt(options.size()));pending.remove(token);return new CareResult(reward,bridge.careReward(id,reward,date));}
    /** Intercept only hostile virtual projectiles at their validated impact location. */
    private boolean interceptAt(ArenaMatch.Score actor,ArenaDefinition.Block location){
        UUID best=null;double bestDistance=25; // provisional 5-block radius, 3 charges, 400 ticks
        for(var target:arena.scores()){
            UUID id=target.fighter().id();var state=liveState(target);
            if(state==null||allied(actor,target)||state.trophyAt==null||state.trophyCharges<=0||!active(state,Effect.TROPHY))continue;
            double dx=(double)location.x()-state.trophyAt.x(),dy=(double)location.y()-state.trophyAt.y(),dz=(double)location.z()-state.trophyAt.z();
            double distance=dx*dx+dy*dy+dz*dz;
            if(distance<=bestDistance&&(best==null||distance<bestDistance||id.compareTo(best)<0)){best=id;bestDistance=distance;}
        }
        if(best==null)return false;
        var state=states.get(best);if(--state.trophyCharges==0){state.trophyAt=null;state.active.remove(Effect.TROPHY);}return true;
    }
    private State liveState(ArenaMatch.Score score){var s=states.get(score.fighter().id());return alive(score)&&s!=null&&s.life==score.deaths()?s:null;}
    /** Candidate positions and range/visibility must be filtered by the trusted adapter. */
    public boolean heartbeatReady(UUID id){var s=current(id);return s.loadout.tactical().orElse(null)==Tactical.HEARTBEAT&&arena.elapsed()>=s.heartbeatReady;}
    public Set<UUID> heartbeat(UUID id,Set<UUID> nearby){var s=current(id);if(!heartbeatReady(id))throw new IllegalStateException("Scanner unavailable");var actor=score(id);var out=new HashSet<UUID>();for(UUID t:Set.copyOf(nearby)){var v=score(t);var target=liveState(v);if(target!=null&&!allied(actor,v)&&!target.ghost())out.add(t);}s.heartbeatReady=arena.elapsed()+100;return Set.copyOf(out);}
    public record BonusResult(Optional<Command> command,List<MilitaryCombatEvents.Notice> notices){public BonusResult{notices=List.copyOf(notices);}}
    public BonusResult bonus(UUID id,Bonus bonus,LocalDate date)throws IOException{var s=current(id);if(!s.loadout.streaks())throw new IllegalStateException("Streaks disabled");var notices=bridge.bonus(id,bonus,date);Optional<Command> c=Optional.empty();switch(bonus){case RECON->activate(s,Effect.RECON,600);case JAMMER->activate(s,Effect.JAMMER,400);case ADVANCED_RECON->activate(s,Effect.ADVANCED_RECON,600);case JUGGERNAUT->{activate(s,Effect.JUGGERNAUT,600);arena.juggernaut(id,600); }case AIRSTRIKE->c=Optional.of(command(id,WorldAction.AIRSTRIKE));case CARE_PACKAGE->c=Optional.of(command(id,WorldAction.CARE_PACKAGE));case NUKE->pending.clear();}return new BonusResult(c,notices);}
    public Radar radar(UUID viewer){var me=score(viewer);current(viewer);boolean jam=false,recon=false,advanced=false;for(var s:arena.scores())if(alive(s)&&states.containsKey(s.fighter().id())&&states.get(s.fighter().id()).life==s.deaths()){var e=states.get(s.fighter().id());if(allied(me,s)){recon|=active(e,Effect.RECON);advanced|=active(e,Effect.ADVANCED_RECON);}else jam|=active(e,Effect.JAMMER);}
        Set<UUID> seen=new HashSet<>();if(!jam&&(recon||advanced))for(var s:arena.scores())if(liveState(s)!=null&&!allied(me,s)&&(advanced||!liveState(s).ghost()))seen.add(s.fighter().id());return new Radar(jam,seen,advanced&&!jam);}
    /** Disconnect is not a new life: keep spent charges and cooldowns, but revoke outstanding world commands. */
    void disconnect(UUID player){thread();pending.values().removeIf(c->c.owner.equals(player));var state=states.get(player);if(state!=null){state.trophyAt=null;state.trophyCharges=0;state.active.remove(Effect.TROPHY);}}
    void removeReplacement(UUID bot){thread();disconnect(bot);states.remove(bot);}
    /** Cleanup on actual server ticks; stale commands never survive their owner's life. */
    public void cleanup(){thread();if(arena.status()!=ArenaMatch.Status.RUNNING){states.clear();pending.clear();return;}pending.values().removeIf(c->{var s=score(c.owner);return c.expiresAt<=arena.elapsed()||liveState(s)==null;});for(var s:states.values())s.active.values().removeIf(t->t<=arena.elapsed());}
}
