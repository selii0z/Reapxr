package fr.reapxr.games.core;

import java.io.IOException;
import java.util.*;

/** Session-bound physical entity ownership. Model UUID == entity UUID. Server thread only.
 * The native world is responsible for collision, path and visibility checks at action time. */
public final class BotEntityBridge<E> implements BotMatchRuntime.Port {
    public record Member(UUID id,int team,boolean bot) {public Member{Objects.requireNonNull(id);}}
    public interface World<E> {
        E create(UUID session,UUID id,int team,BotBrain.Pos spawn)throws IOException;
        boolean valid(E entity,UUID session,UUID id);
        void remove(E entity,UUID session,UUID id)throws IOException;
        Optional<BotMatchRuntime.Senses> observe(E entity,long tick)throws IOException;
        boolean canFight(E entity);
        default void project(E entity,BotMatchRuntime.LifeProjection life)throws IOException {}
        default boolean place(E entity,BotBrain.Pos destination)throws IOException{return false;}
        boolean visibleEnemy(E entity,UUID target);
        boolean navigate(E entity,BotBrain.Pos destination)throws IOException;
        void stop(E entity);
        /** Freeze navigation and weapon activity before cleanup; retry-safe. */
        default void deactivate(E entity)throws IOException {stop(entity);}
        /** Freeze a tracked handle during recovery; a native adapter may confirm an already
         * removed owned entity, but must never accept a foreign replacement. */
        default void freezeOwned(E entity,UUID session,UUID id)throws IOException {
            if(!valid(entity,session,id))throw new IOException("Lost or foreign bot "+id);
            deactivate(entity);
        }
        void fire(E entity,UUID target,double error)throws IOException;
        void reload(E entity)throws IOException;
        boolean interact(E entity,String site)throws IOException;
    }
    private final Thread owner=Thread.currentThread();
    private final World<E> world;
    private UUID session;
    private Map<UUID,Member> roster=Map.of();
    private final Map<UUID,E> entities=new LinkedHashMap<>();
    private final Map<UUID,UUID> replacements=new HashMap<>(); // bot -> absent human
    private final Set<UUID> retired=new HashSet<>();
    private boolean arena;
    private final Map<UUID,Long> observed=new HashMap<>();
    private final Map<UUID,Long> lastObserved=new HashMap<>();
    private final Map<UUID,BotMatchRuntime.LifeProjection> lives=new HashMap<>();
    private boolean running,started;
    public BotEntityBridge(World<E> world){this.world=Objects.requireNonNull(world);}
    private void thread(){if(Thread.currentThread()!=owner)throw new IllegalStateException("Not server thread");}
    private void require(UUID s){thread();if(session==null||!session.equals(s))throw new IllegalStateException("Stale bot session");}
    public void prepare(UUID s,GamesLobby.Plan plan){
        thread();Objects.requireNonNull(s);Objects.requireNonNull(plan);if(session!=null)throw new IllegalStateException("Bot cleanup pending");
        var members=new HashMap<UUID,Member>();
        for(var f:plan.arena())put(members,new Member(f.id(),f.side()==null?-1:f.side().ordinal(),f.bot()));
        for(var f:plan.royale())put(members,new Member(f.id(),f.team(),f.bot()));
        session=s;roster=Map.copyOf(members);arena=!plan.arena().isEmpty();
    }
    private static void put(Map<UUID,Member> m,Member f){if(m.putIfAbsent(f.id,f)!=null)throw new IllegalArgumentException("Duplicate member");}
    public void spawn(UUID s,UUID id,BotBrain.Pos position)throws IOException{
        require(s);var member=roster.get(id);if(started||member==null||!member.bot||entities.containsKey(id))throw new IllegalStateException("Invalid bot spawn");
        E entity=Objects.requireNonNull(world.create(s,id,member.team,Objects.requireNonNull(position)));
        // Track the handle before verification so an invalid spawn still gets a cleanup attempt.
        entities.put(id,entity);if(!world.valid(entity,s,id))throw new IOException("Bot identity or world mismatch");
    }
    /** Deploy the complete initial bot roster before any kit is installed. Positions are
     * server-authored and must exactly match the bots, never the human roster.
     * On partial failure retain registered handles for the ordinary recovery path. */
    public void spawnInitial(UUID s,Map<UUID,BotBrain.Pos> positions)throws IOException{
        require(s);
        if(started||!entities.isEmpty())throw new IllegalStateException("Initial deployment already attempted");
        var copy=Map.copyOf(positions);
        var expected=new HashSet<UUID>();
        for(var member:roster.values())if(member.bot)expected.add(member.id);
        if(!copy.keySet().equals(expected)||new HashSet<>(copy.values()).size()!=copy.size())
            throw new IllegalArgumentException("Invalid initial bot positions");
        for(UUID id:expected.stream().sorted().toList())spawn(s,id,copy.get(id));
    }
    /** Create an unarmed, inactive replacement in the same team. A successful call
     * registers the entity before the controller installs its kit and projects life.
     * World.create must roll back a failed creation before throwing without a handle. */
    public void spawnReplacement(UUID s,UUID absent,UUID id,int team,BotBrain.Pos position)throws IOException{
        require(s);Objects.requireNonNull(id);Objects.requireNonNull(position);
        var human=roster.get(absent);
        if(!arena||!running||human==null||human.bot||human.team!=team||roster.containsKey(id)||retired.contains(id)||replacements.containsValue(absent)||replacements.containsKey(id)||entities.containsKey(id))throw new IllegalStateException("Invalid replacement spawn");
        replacements.put(id,absent);
        E entity=Objects.requireNonNull(world.create(s,id,team,position));entities.put(id,entity);
        if(!world.valid(entity,s,id))throw new IOException("Replacement identity or world mismatch");
        var members=new HashMap<>(roster);members.put(id,new Member(id,team,true));roster=Map.copyOf(members);
    }
    /** Revoke routing before removal. Failed removal keeps its handle for retry. */
    public void discardReplacement(UUID s,UUID absent,UUID id)throws IOException{
        require(s);Objects.requireNonNull(absent);Objects.requireNonNull(id);
        if(!replacements.containsKey(id)){if(roster.containsKey(id)||entities.containsKey(id))throw new IllegalStateException("Not a replacement");return;}
        if(!absent.equals(replacements.get(id)))throw new IllegalStateException("Foreign replacement");
        var members=new HashMap<>(roster);members.remove(id);roster=Map.copyOf(members);
        retired.add(id);observed.remove(id);lastObserved.remove(id);lives.remove(id);
        E entity=entities.get(id);if(entity!=null){world.deactivate(entity);world.remove(entity,s,id);entities.remove(id);}
        replacements.remove(id);
    }
    public void start(UUID s){
        require(s);if(started||entities.size()!=roster.values().stream().filter(Member::bot).count())throw new IllegalStateException("Incomplete bots");
        for(var member:roster.values())if(member.bot){E e=entities.get(member.id);if(e==null||!world.valid(e,s,member.id))throw new IllegalStateException("Unverified bot at start");}
        started=true;running=true;
    }
    public Optional<E> entity(UUID s,UUID id){require(s);return roster.containsKey(id)?Optional.ofNullable(entities.get(id)):Optional.empty();}
    private E checked(UUID id)throws IOException{E e=entities.get(id);if(e!=null&&!world.valid(e,session,id))throw new IOException("Lost or foreign bot "+id);return e;}
    private boolean enemy(UUID actor,UUID other)throws IOException{
        var a=roster.get(actor);var b=roster.get(other);
        if(a==null||b==null||actor.equals(other)||(a.team>=0&&a.team==b.team))return false;
        if(!b.bot)return true; // Native visibility verifies current human identity and life.
        var life=lives.get(other);return life!=null&&life.visible()&&checked(other)!=null;
    }
    @Override public void projectBotLife(UUID s,UUID id,BotMatchRuntime.LifeProjection life)throws IOException{
        require(s);Objects.requireNonNull(life);if(!running||!roster.containsKey(id))throw new IllegalStateException("Bot session inactive");E e=checked(id);if(e==null)throw new IOException("Missing bot");
        if(!life.equals(lives.get(id))){observed.remove(id);lives.remove(id);if(!life.canFight())world.deactivate(e);world.project(e,life);lives.put(id,life);}
    }
    /** Only inactive arena bots can move to a separately validated spawn candidate. */
    public boolean placeBot(UUID s,UUID id,BotBrain.Pos destination)throws IOException{
        require(s);var life=lives.get(id);if(!running||life==null||life.life()!=BotBrain.Life.INACTIVE)return false;E e=checked(id);if(e==null)return false;
        observed.remove(id);world.stop(e);return world.place(e,Objects.requireNonNull(destination));
    }
    @Override public Optional<BotMatchRuntime.Senses> observeBot(UUID s,UUID id,long tick)throws IOException{
        require(s);if(!running||!lives.containsKey(id)||!lives.get(id).visible()||tick<0||tick<=lastObserved.getOrDefault(id,-1L))return Optional.empty();E e=checked(id);if(e==null)return Optional.empty();
        lastObserved.put(id,tick);observed.remove(id);var sensed=world.observe(e,tick);if(sensed.isPresent())observed.put(id,tick);else observed.remove(id);return sensed;
    }
    @Override public void executeBot(UUID s,BotScheduler.Plan plan)throws IOException{
        require(s);if(!running)return;UUID id=plan.bot();if(!Objects.equals(observed.get(id),plan.observedTick()))return;
        observed.remove(id);E e=checked(id);if(e==null||!lives.containsKey(id)||!lives.get(id).canFight()||!world.canFight(e))return;
        var d=plan.decision();switch(d.action()){
            case MOVE -> {if(d.destination().isEmpty()||!world.navigate(e,d.destination().get()))world.stop(e);}
            case FIRE -> {world.stop(e);var target=d.target();double error=d.aimErrorDegrees();if(target.isPresent()&&enemy(id,target.get())&&Double.isFinite(error)&&error>=1&&error<=14&&world.visibleEnemy(e,target.get()))world.fire(e,target.get(),error);}
            case RELOAD -> {world.stop(e);world.reload(e);}
            case INTERACT -> {world.stop(e);if(d.site().isPresent())world.interact(e,d.site().get());}
            default -> world.stop(e);
        }
    }
    @Override public void idleBot(UUID s,UUID id) throws IOException {suspend(s,id);}
    public void suspend(UUID s,UUID id)throws IOException{require(s);observed.remove(id);E e=checked(id);if(e!=null)world.stop(e);}
    public void freeze(UUID s)throws IOException{require(s);running=false;observed.clear();IOException failure=null;for(UUID id:entities.keySet()){try{world.freezeOwned(entities.get(id),s,id);}catch(IOException ex){if(failure==null)failure=ex;else failure.addSuppressed(ex);}}if(failure!=null)throw failure;}
    /** Idempotent retry: retain only handles whose removal was not confirmed. */
    public void cleanup(UUID s)throws IOException{
        thread();if(session==null)return;require(s);running=false;observed.clear();IOException failure=null;
        for(var it=entities.entrySet().iterator();it.hasNext();){var entry=it.next();try{world.remove(entry.getValue(),s,entry.getKey());it.remove();}catch(IOException ex){if(failure==null)failure=ex;else failure.addSuppressed(ex);}}
        if(failure!=null)throw failure;session=null;roster=Map.of();started=false;arena=false;lastObserved.clear();lives.clear();replacements.clear();retired.clear();
    }
}
