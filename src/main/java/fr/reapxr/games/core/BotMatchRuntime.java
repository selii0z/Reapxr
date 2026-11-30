package fr.reapxr.games.core;

import java.io.*;
import java.util.*;

/** Server-thread bridge between the decision scheduler and match models. Native geometry,
 * navigation, gun firing and item interactions remain the responsibility of the trusted port. */
public final class BotMatchRuntime {
    public interface Port {
        default Optional<Senses> observeBot(UUID session, UUID bot, long tick) throws IOException {return Optional.empty();}
        default void executeBot(UUID session, BotScheduler.Plan plan) throws IOException {}
        default void idleBot(UUID session, UUID bot) throws IOException {}
        /** Model-authoritative projection. Must not cause vanilla death or grant a kit. */
        default void projectBotLife(UUID session, UUID bot, LifeProjection life) throws IOException {}
        default List<SafeSpawnSelector.Candidate> spawnCandidates(UUID session, UUID fighter) throws IOException {return List.of();}
        default boolean allowsExposedRespawn(){return false;}
        /** Revalidate candidate and move the fighter while still unable to fight. Return false on unsafe spawn. */
        default boolean placeRespawn(UUID session, UUID fighter, String candidate) throws IOException {return false;}
    }
    public record Senses(BotBrain.Pos position,int ammo,int reserve,boolean busy,boolean recentlyHit,
                  List<BotBrain.Enemy> enemies,List<BotBrain.Ally> allies,List<BotBrain.Site> sites,boolean weaponBusy) {
        public Senses(BotBrain.Pos position,int ammo,int reserve,boolean busy,boolean recentlyHit,
                      List<BotBrain.Enemy> enemies,List<BotBrain.Ally> allies,List<BotBrain.Site> sites){
            this(position,ammo,reserve,busy,recentlyHit,enemies,allies,sites,false);
        }
        public Senses {Objects.requireNonNull(position);if(ammo<0||reserve<0)throw new IllegalArgumentException("ammo");enemies=List.copyOf(enemies);allies=List.copyOf(allies);sites=List.copyOf(sites);}
    }
    public record LifeProjection(BotBrain.Life life,int health,int maxHealth,int armor) {
        public LifeProjection {Objects.requireNonNull(life);if(maxHealth<1||health<0||health>maxHealth||armor<0||armor>150|| (life==BotBrain.Life.INACTIVE)!=(health==0))throw new IllegalArgumentException("Invalid life projection");}
        public boolean canFight(){return life==BotBrain.Life.ALIVE;}
        public boolean visible(){return life!=BotBrain.Life.INACTIVE;}
        public float nativeHealth(float nativeMax){if(!Float.isFinite(nativeMax)||nativeMax<1)throw new IllegalArgumentException("Native health");return Math.max(1f,(float)((double)health/maxHealth*nativeMax));}
    }
    private record State(boolean bot,int team,BotBrain.Life life,int hp,int maxHp,int armor,int plates,boolean self){}
    @FunctionalInterface interface RespawnHook {void equip(UUID fighter)throws IOException;}
    private RespawnHook respawnHook=id->{};
    private java.util.function.Predicate<UUID> respawnAllowed=id->true;
    void respawnAllowed(java.util.function.Predicate<UUID> check){respawnAllowed=Objects.requireNonNull(check);}
    private java.util.function.BiPredicate<BotBrain.Pos,BotBrain.Pos> smoke=(a,b)->false;
    void smokeVisibility(java.util.function.BiPredicate<BotBrain.Pos,BotBrain.Pos> check){smoke=Objects.requireNonNull(check);}
    void onRespawn(RespawnHook hook){respawnHook=Objects.requireNonNull(hook);}
    private final UUID session; private final ArenaMatch arena;private final RoyaleMatch royale;private final Port port;
    private final BotScheduler scheduler=new BotScheduler();private final Random random;private final BotDifficulty difficulty;
    private static final int BUDGET=10;private static final double SPAWN_DISTANCE=8;
    BotMatchRuntime(UUID session,ArenaMatch arena,RoyaleMatch royale,BotDifficulty difficulty,Port port,Random random){
        this.session=Objects.requireNonNull(session);this.arena=arena;this.royale=royale;this.port=Objects.requireNonNull(port);this.random=Objects.requireNonNull(random);this.difficulty=Objects.requireNonNull(difficulty);
        if((arena==null)==(royale==null))throw new IllegalArgumentException("match");
        int i=0;for(var e:states().entrySet().stream().sorted(Map.Entry.comparingByKey()).toList())if(e.getValue().bot){
            scheduler.add(e.getKey(),new BotBrain(BotBrain.Personality.values()[i++%BotBrain.Personality.values().length],difficulty,new Random(random.nextLong())));
        }
    }
    void addReplacement(UUID id){if(arena==null||!arena.replacement(id))throw new IllegalArgumentException("Replacement scheduler");scheduler.add(id,new BotBrain(BotBrain.Personality.values()[random.nextInt(BotBrain.Personality.values().length)],difficulty,new Random(random.nextLong())));}
    void removeReplacement(UUID id){scheduler.remove(id);}
    private boolean running(){return arena!=null?arena.status()==ArenaMatch.Status.RUNNING:royale.status()==RoyaleMatch.Status.RUNNING;}
    private long tick(){return arena!=null?arena.elapsed():royale.elapsed();}
    private Map<UUID,State> states(){var out=new HashMap<UUID,State>();if(arena!=null){for(var s:arena.scores())out.put(s.fighter().id(),new State(s.fighter().bot(),s.fighter().side()==null?-1:s.fighter().side().ordinal(),s.present()&&s.health()>0&&respawnAllowed.test(s.fighter().id())?BotBrain.Life.ALIVE:BotBrain.Life.INACTIVE,s.health(),arena.rules().maxHealth(),0,0,false));}
        else for(var s:royale.scores())out.put(s.fighter().id(),new State(s.fighter().bot(),s.fighter().team(),switch(s.life()){case ALIVE->BotBrain.Life.ALIVE;case DOWNED->BotBrain.Life.DOWNED;default->BotBrain.Life.INACTIVE;},s.health(),100,s.armor(),s.reserve(),s.selfRevive()));return out;}
    private boolean allies(State a,State b){return a.team>=0&&a.team==b.team;}
    private BotBrain.Perception perception(UUID id,long tick,State state,Senses s,Map<UUID,State> roster){
        var enemies=s.enemies.stream().filter(e->{var v=roster.get(e.id());return v!=null&&!id.equals(e.id())&&!allies(state,v)&&v.life!=BotBrain.Life.INACTIVE&&!smoke.test(s.position,e.pos());}).toList();
        var allies=s.allies.stream().filter(a->{var v=roster.get(a.id());return v!=null&&!id.equals(a.id())&&allies(state,v)&&v.life!=BotBrain.Life.INACTIVE;}).map(a->new BotBrain.Ally(a.id(),a.pos(),roster.get(a.id()).life==BotBrain.Life.DOWNED)).toList();
        var mode=royale!=null?BotBrain.Mode.ROYALE:arena.rules().objectives()>0?BotBrain.Mode.DOMINATION:BotBrain.Mode.DEATHMATCH;
        Optional<BotBrain.Gas> gas=Optional.empty();if(royale!=null){var g=royale.gas();var c=g.current();gas=Optional.of(new BotBrain.Gas(new BotBrain.Pos(c.center().x(),s.position.y(),c.center().z()),c.radius(),g.closing()||g.ticksRemaining()<200));}
        return new BotBrain.Perception(id,tick,mode,state.life,s.position,state.hp,state.maxHp,state.armor,state.plates,s.ammo,s.reserve,state.self,s.busy,s.recentlyHit,enemies,allies,s.sites,gas,s.weaponBusy);
    }
    void projectLives() throws IOException {
        for(var e:states().entrySet())projectLife(e.getKey(),e.getValue());
    }
    void projectLife(UUID id)throws IOException{projectLife(id,states().get(id));}
    private void projectLife(UUID id,State s)throws IOException{
        if(s!=null&&s.bot)port.projectBotLife(session,id,new LifeProjection(s.life,s.life==BotBrain.Life.INACTIVE?0:s.hp,s.maxHp,s.armor));
    }
    void advance() throws IOException {
        if(!running())return;long now=tick();
        if(arena!=null)for(var s:arena.scores())if(s.present()&&s.health()==0&&s.respawnAt()>=0&&now>=s.respawnAt()){
            UUID id=s.fighter().id();if(!respawnAllowed.test(id))continue;var candidates=port.spawnCandidates(session,id);
            var candidate=SafeSpawnSelector.select(candidates,SPAWN_DISTANCE,random);
            if(candidate.isEmpty()&&port.allowsExposedRespawn()&&now-s.respawnAt()>=40)
                candidate=SafeSpawnSelector.fallback(candidates);
            if(candidate.isPresent()&&port.placeRespawn(session,id,candidate.get().id())){if(arena.respawn(id,true))respawnHook.equip(id);}
        }
        projectLives();
        var roster=states();for(var e:roster.entrySet())if(e.getValue().bot&&e.getValue().life!=BotBrain.Life.ALIVE)port.idleBot(session,e.getKey());List<BotScheduler.Plan> plans;
        try{plans=scheduler.tick(now,BUDGET,id->{State s=roster.get(id);if(s==null)return Optional.empty();
            // Feed inactive observations to clear remembered targets between lives.
            if(s.life==BotBrain.Life.INACTIVE)return Optional.of(perception(id,now,s,new Senses(new BotBrain.Pos(0,0,0),0,0,false,false,List.of(),List.of(),List.of()),roster));
            try{return port.observeBot(session,id,now).map(v->perception(id,now,s,v,roster));}catch(IOException e){throw new UncheckedIOException(e);}});}catch(UncheckedIOException e){throw e.getCause();}
        for(var p:plans){if(!running())break;var current=states();State actor=current.get(p.bot());if(actor==null||!actor.bot||actor.life==BotBrain.Life.INACTIVE)continue;
            var d=p.decision();if(actor.life!=BotBrain.Life.ALIVE&&d.action()!=BotBrain.Action.SELF_REVIVE)continue;
            switch(d.action()){
                case WAIT -> port.idleBot(session,p.bot());
                case PLATE -> {port.idleBot(session,p.bot());if(royale!=null)royale.startPlate(p.bot());}
                case SELF_REVIVE -> {port.idleBot(session,p.bot());if(royale!=null)royale.beginRevive(p.bot(),p.bot());}
                case REVIVE -> {port.idleBot(session,p.bot());if(royale!=null&&d.target().isPresent()){var target=current.get(d.target().get());if(target!=null&&allies(actor,target)&&target.life==BotBrain.Life.DOWNED)royale.beginRevive(p.bot(),d.target().get());}}
                case FIRE -> {var target=d.target().map(current::get).orElse(null);if(target!=null&&!allies(actor,target)&&target.life!=BotBrain.Life.INACTIVE)port.executeBot(session,p);}
                case MOVE,RELOAD,INTERACT -> port.executeBot(session,p);
            }
        }
    }
}
