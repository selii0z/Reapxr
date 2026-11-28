package fr.reapxr.games.zombies;

import fr.reapxr.games.core.ArenaDefinition.Bounds;
import java.io.IOException;
import java.time.*;
import java.util.*;
import static fr.reapxr.games.zombies.ZombieSpawnBridge.Identity;

/** Server-thread lifecycle for one arena. Native host must enforce exclusive reservation,
 * freeze mutations during entry/exit, authenticate events and retain the session until CLOSED.
 * No automatic re-entry after a disconnect. Native callbacks must not re-enter except fatalHit
 * from a combat damage event. Profile operations must be idempotent by sequence/session/player. */
public final class ZombieSession {
    public enum State { NEW, READY, RUNNING, CLOSING, CLOSED }
    public enum Presence { ARENA, SHOP, ABSENT }
    public interface Host extends ZombieRecovery.Port, ZombieRun.LifePort {
        /** Atomically reserve arena and ALL players; false/exception leaves no reservation. */
        boolean reserve(UUID session,List<UUID> members) throws IOException;
        /** Called only after every survival snapshot is saved. Starts profile session and enters arena. */
        void enter(UUID player,UUID session,long sequence,int board,LocalDate date) throws IOException;
        Presence presence(UUID player);
        /** Send using the connection's monotonic sequence. Empty explicitly closes the HUD. */
        void hud(UUID player,UUID session,Optional<ZombieHud.View> view) throws IOException;
        /** Project native life/perks after model tick, before cleanup; no re-entry. */
        default void project(UUID player,UUID session,ZombieRun.Life life)throws IOException{}
        /** Close the profile with a result or abort if empty (including failed entry). */
        void settle(UUID player,UUID session,long sequence,Optional<ZombieRun.Result> result,Instant end,LocalDate date) throws IOException;
        /** Idempotent removal of other session-owned objects, drops, machines and temporary effects. */
        void clearArena(UUID session) throws IOException;
        /** Idempotent release, only after restoration and settlement have succeeded. */
        void release(UUID session) throws IOException;
    }
    private final UUID session,leader;
    private final String world;
    private final Bounds bounds;
    @FunctionalInterface
    public interface Sequence { long allocate() throws IOException; }
    private final Sequence sequenceSource;
    private long sequence;
    private final int board;
    private final List<UUID> members;
    private final Host host;
    private final ZombieRecovery recovery;
    private final ZombieRun run;
    private final ZombieSpawnBridge spawns;
    private final ZombieCombat combat;
    private final ZombieEffects effects;
    private final ZombiePowerEffects powers;
    private final ZombieInteractions interactions;
    private final ZombieShopSession shop;
    private final Set<UUID> saved=new LinkedHashSet<>(),attempted=new LinkedHashSet<>(),settled=new HashSet<>(),restored=new HashSet<>(),hudClosed=new HashSet<>();
    private Map<UUID,ZombieRun.Result> results=Map.of();
    private State state=State.NEW;
    private boolean reserved,busy,arenaCleared,stopRequested,admitted;
    private Instant ended;private LocalDate date;
    private String failure="";
    public ZombieSession(UUID session,long sequence,UUID leader,Collection<UUID> members,int map,boolean personal,long seed,
                         String world,Bounds bounds,ZombieRecovery recovery,Host host,ZombieSpawnBridge.Port spawnPort,
                         ZombieCombat.Port combatPort,ZombieInteractions.World interactionPort){
        this(session, fixedSequence(sequence), leader, members, map, personal, seed, world, bounds,
                recovery, host, spawnPort, combatPort, interactionPort);
    }

    private static Sequence fixedSequence(long sequence) {
        if (sequence <= 0) throw new IllegalArgumentException("session");
        return () -> sequence;
    }

    public ZombieSession(UUID session, Sequence sequence, UUID leader, Collection<UUID> members,
                         int map, boolean personal, long seed, String world, Bounds bounds,
                         ZombieRecovery recovery, Host host, ZombieSpawnBridge.Port spawnPort,
                         ZombieCombat.Port combatPort, ZombieInteractions.World interactionPort) {
        this.session=Objects.requireNonNull(session);this.leader=Objects.requireNonNull(leader);
        this.members=List.copyOf(members);if(!this.members.contains(leader))throw new IllegalArgumentException("session");
        this.world=Objects.requireNonNull(world);this.bounds=Objects.requireNonNull(bounds);
        this.sequenceSource=Objects.requireNonNull(sequence);this.host=Objects.requireNonNull(host);this.recovery=Objects.requireNonNull(recovery);
        run=new ZombieRun(this.members,map,personal,seed);board=ZombieResultRules.board(map,personal,this.members.size()>1);
        spawns=new ZombieSpawnBridge(run,session,world,spawnPort);combat=new ZombieCombat(run,spawns,bounds,combatPort);
        effects=new ZombieEffects(run,session,world);powers=new ZombiePowerEffects(run,session,world);
        interactions=new ZombieInteractions(session,world,run,interactionPort);shop=new ZombieShopSession(run,interactions);
    }
    public State state(){return state;}
    public String failure(){return failure;}
    public UUID id(){return session;}
    public List<UUID> members(){return members;}
    /** Native-only effect services, scoped internally by session. */
    public ZombieEffects effects(){return effects;}
    public ZombiePowerEffects powers(){return powers;}
    public Optional<Identity> identity(UUID entity){return active()?spawns.identity(entity):Optional.empty();}
    public Optional<ZombieHud.View> hud(UUID player){return active()?run.hud(player):Optional.empty();}
    /** Native-only: world and position must be read from the current registered physical player.
     * Host presence must independently confirm the exact mounted arena or shop. */
    public boolean equipmentAllowed(UUID player,String dimension,ZombieCombat.Position position){
        if(!active()||busy||stopRequested||!saved.contains(player)||!world.equals(dimension)||position==null||!position.inside(bounds))return false;
        var v=run.hud(player).orElse(null);if(v==null||v.life()!=ZombieRun.Life.ACTIVE)return false;
        var actual=host.presence(player);
        return actual!=null&&actual==(v.shop()?Presence.SHOP:Presence.ARENA)&&(!v.shop()||v.wave().phase()!=ZombieRun.Phase.FIGHT);
    }
    /** Combat can run synchronously during tick (e.g. blast); no shop, downed or foreign player. */
    public boolean fighter(UUID player,String dimension,ZombieCombat.Position position){
        return active()&&!stopRequested&&saved.contains(player)&&world.equals(dimension)&&position!=null&&position.inside(bounds)
            &&run.canInteract(player,false,true)&&host.presence(player)==Presence.ARENA;
    }
    public boolean ownsCombatZombie(Identity id,ZombieCombat.Position position){
        return active()&&!stopRequested&&id!=null&&session.equals(id.session())&&world.equals(id.world())&&position!=null&&position.inside(bounds)
            &&spawns.identity(id.entity()).filter(id::equals).isPresent();
    }
    public boolean mayZombieAttack(Identity id,UUID player,String dimension,ZombieCombat.Position playerPosition,ZombieCombat.Position zombiePosition){
        return fighter(player,dimension,playerPosition)&&ownsCombatZombie(id,zombiePosition)&&combat.mayTarget(id,player);
    }
    public boolean mayTarget(Identity id, UUID player) {
        return active() && !stopRequested && combat.mayTarget(id, player);
    }
    private boolean active(){return state==State.READY||state==State.RUNNING;}
    private void fail(Exception ex){failure=ex.getClass().getSimpleName()+": "+Objects.toString(ex.getMessage(),"");}
    /** A partial admission is rolled back; no profile rewards from an admission failure. */
    public boolean start(Instant now,LocalDate today){
        Objects.requireNonNull(now);Objects.requireNonNull(today);
        if(state!=State.NEW||busy)return false;busy=true;
        try{
            if(!host.reserve(session,members)){state=State.CLOSED;return false;}reserved=true;
            sequence = sequenceSource.allocate();
            if (sequence <= 0) throw new IOException("Invalid Zombies match sequence");
            for(UUID p:members)if(recovery.pending(p))throw new IOException("Unrestored survival snapshot: "+p);
            for(UUID p:members){saved.add(p);recovery.beforeEntry(p,session,host);}
            for(UUID p:members){attempted.add(p);host.enter(p,session,sequence,board,today);if(host.presence(p)!=Presence.ARENA)throw new IOException("Entry not confirmed");}
            admitted=true;state=State.READY;return true;
        }catch(IOException|RuntimeException ex){fail(ex);closeInternal(now,today);return false;}finally{busy=false;}
    }
    /** Explicit leader start, including between waves. Do not start before the existing 100-tick delay. */
    public boolean nextWave(UUID player){
        if(!active()||busy||!leader.equals(player)||!run.canInteract(player,false,false))return false;
        var v=run.view(leader);if(v.phase()==ZombieRun.Phase.FIGHT||v.phase()==ZombieRun.Phase.FINISHED||v.breakTicks()>0)return false;
        busy=true;
        try{
            shop.clear();
            for(UUID p:members)if(run.canInteract(p,false,false)&&!run.travel(p,false,host))return false;
            if(!run.begin())return false;state=State.RUNNING;return true;
        }catch(RuntimeException ex){fail(ex);stopRequested=true;return false;}finally{busy=false;}
    }
    public boolean travel(UUID player,boolean toShop){
        if(!active()||busy||!members.contains(player))return false;
        busy=true;try{if(!toShop)shop.close(player);return run.travel(player,toShop,host);}catch(RuntimeException ex){fail(ex);stopRequested=true;return false;}finally{busy=false;}
    }
    /** Native life projection must also see eliminated members after a team wipe, before cleanup. */
    public Optional<ZombieRun.Life> life(UUID player){return active()&&members.contains(player)?Optional.of(run.life(player)):Optional.empty();}
    public void requestRecovery(RuntimeException ex){fail(ex);stopRequested=true;}
    /** Range is provisional, physical line of sight and safe standing space remain the Host's responsibility. */
    public boolean reviveAllowed(UUID helper,String helperWorld,ZombieCombat.Position hp,UUID target,String targetWorld,ZombieCombat.Position tp){
        if(!active()||busy||stopRequested||helper==null||target==null||helper.equals(target)||!saved.contains(helper)||!saved.contains(target)||!world.equals(helperWorld)||!world.equals(targetWorld)||hp==null||tp==null||!hp.inside(bounds)||!tp.inside(bounds)||hp.distance2(tp)>9)return false;
        var h=run.hud(helper).orElse(null);var t=run.hud(target).orElse(null);
        return h!=null&&t!=null&&h.life()==ZombieRun.Life.ACTIVE&&t.life()==ZombieRun.Life.DOWNED&&!h.shop()&&!t.shop()&&host.presence(helper)==Presence.ARENA&&host.presence(target)==Presence.ARENA;
    }
    public boolean revive(UUID helper,UUID target){return active()&&!busy&&!stopRequested&&run.revive(helper,target,host);}
    public ZombieRun.FatalResult fatalHit(UUID player){return active()&&!stopRequested?run.fatalHit(player):ZombieRun.FatalResult.DENIED;}
    public boolean death(Identity id,UUID killer,ZombieCombat.Position origin){return active()&&!busy&&combat.death(id,killer,origin);}
    public Optional<ZombieShopProtocol.Response> openShop(UUID player,Object connection){return active()&&!busy?shop.open(player,connection):Optional.empty();}
    public Optional<ZombieShopProtocol.Response> buy(UUID player,Object connection,ZombieShopProtocol.Request request){return active()&&!busy?shop.handle(player,connection,request):Optional.empty();}
    public ZombieCommerce.Status use(UUID player,ZombieCommerce.Access access,long target){return active()&&!busy?interactions.use(player,access,target):ZombieCommerce.Status.DENIED;}
    /** One call per server tick. A lost participant ends this first version of the team session safely. */
    public void tick(Instant now,LocalDate today){
        Objects.requireNonNull(now);Objects.requireNonNull(today);if(busy||state==State.NEW||state==State.CLOSED)return;
        busy=true;
        try{
            if(active()){
                for(UUID p:members){Presence actual=host.presence(p);if(actual==null||actual==Presence.ABSENT){shop.close(p);stopRequested=true;break;}
                    if(actual==Presence.SHOP&&run.fighting()){stopRequested=true;break;}
                    if(run.hud(p).isPresent()&&run.hud(p).orElseThrow().shop()!=(actual==Presence.SHOP)){stopRequested=true;break;}}
                if(!stopRequested){
                    run.tick();
                    if(run.view(leader).phase()!=ZombieRun.Phase.FINISHED){spawns.step();combat.tick(powers);}
                    for(UUID p:members)host.project(p,session,run.life(p));
                    if(run.view(leader).phase()!=ZombieRun.Phase.FINISHED&&run.clock()%10==0)for(UUID p:members)host.hud(p,session,run.hud(p));
                }
                if(stopRequested||run.view(leader).phase()==ZombieRun.Phase.FINISHED)closeInternal(now,today);
            }
        }catch(IOException|RuntimeException ex){fail(ex);stopRequested=true;closeInternal(now,today);}finally{busy=false;}
        if(state==State.CLOSING)retryClose();
    }
    public void stop(Instant now,LocalDate today){Objects.requireNonNull(now);Objects.requireNonNull(today);if(busy){stopRequested=true;return;}if(state==State.NEW){state=State.CLOSED;return;}if(active()){stopRequested=true;closeInternal(now,today);}if(state==State.CLOSING)retryClose();}
    private void closeInternal(Instant now,LocalDate today){
        if(state==State.CLOSING||state==State.CLOSED)return;
        ended=now;date=today;state=State.CLOSING;
        var finalResults=new LinkedHashMap<UUID,ZombieRun.Result>();boolean normal=admitted&&!stopRequested&&run.view(leader).phase()==ZombieRun.Phase.FINISHED;for(var r:run.finish())if(normal)finalResults.put(r.player(),r);
        results=Map.copyOf(finalResults);shop.clear();interactions.close();combat.close();effects.close();powers.close();
    }
    /** Retains ownership and pending snapshots on error. Retry with original settlement date/result. */
    public boolean retryClose(){
        if(state==State.CLOSED)return true;if(state!=State.CLOSING||busy)return false;busy=true;
        try{
            for(UUID p:attempted)if(!hudClosed.contains(p)){try{host.hud(p,session,Optional.empty());hudClosed.add(p);}catch(IOException|RuntimeException ex){fail(ex);}}
            if(!spawns.close())return false;
            if(reserved&&!arenaCleared){host.clearArena(session);arenaCleared=true;}
            for(UUID p:attempted)if(!settled.contains(p)){try{host.settle(p,session,sequence,Optional.ofNullable(results.get(p)),ended,date);settled.add(p);}catch(IOException|RuntimeException ex){fail(ex);}}
            for(UUID p:saved)if(!restored.contains(p)){try{if(!recovery.recover(p,session,host)&&recovery.pending(p))throw new IOException("Recovery still pending");restored.add(p);}catch(IOException|RuntimeException ex){fail(ex);}}
            if(!settled.containsAll(attempted)||!restored.containsAll(saved)||!hudClosed.containsAll(attempted))return false;
            if(reserved){host.release(session);reserved=false;}state=State.CLOSED;return true;
        }catch(IOException|RuntimeException ex){fail(ex);return false;}finally{busy=false;}
    }
}
