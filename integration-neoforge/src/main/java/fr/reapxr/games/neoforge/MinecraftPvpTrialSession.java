package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import java.io.IOException;
import java.util.*;
import java.util.function.Supplier;

/** Composes initial PvP placement, temporary equipment and bots for the trial layouts.
 * A central MilitaryMatchController.Port still has to delegate here and provide the
 * workspace loader, entity registration, combat routing and world cleanup. Do not
 * install this adapter by itself. One instance per server runtime. */
public final class MinecraftPvpTrialSession implements MinecraftWorldPort.Arena, BotMatchRuntime.Port {
    public interface Hooks {
        boolean legacyActive();
        /** Only the mounted trial session may create a bot. */
        MinecraftBotWorld.Binding botBinding(UUID session,ArenaDefinition map)throws IOException;
        /** Freeze all other native actions, including projectiles, before any restore. */
        void quiesce(UUID session)throws IOException;
        void cleanup(UUID session)throws IOException;
        void cleanupOrphans()throws IOException;
        /** Must cancel per-player combat, without restoring or granting items. */
        void depart(UUID session,UUID player)throws IOException;
    }
    private final ServerLevel level;
    private final ArenaSessionManager maps;
    private final Supplier<Optional<GameCoordinator.Session>> active;
    private final SurvivalSnapshotStore snapshots;
    private final MinecraftPvpEntry entry;
    private final PhysicalKitInstaller<List<net.minecraft.world.item.ItemStack>> kits;
    private final Hooks hooks;
    private final Set<UUID> entered=new HashSet<>(),departed=new HashSet<>();
    private UUID session;
    private ArenaDefinition map;
    private GamesLobby.Plan plan;
    private MinecraftPvpTrialSpawns spawns;
    private MinecraftPvpTrialBots bots;
    private boolean prepared,started,frozen;

    public MinecraftPvpTrialSession(ServerLevel level,ArenaSessionManager maps,
            Supplier<Optional<GameCoordinator.Session>> active,SurvivalSnapshotStore snapshots,
            MinecraftModSlotRegistry slots,ArmoryCatalog catalog,Hooks hooks) {
        this.level=Objects.requireNonNull(level);this.maps=Objects.requireNonNull(maps);
        this.active=Objects.requireNonNull(active);this.snapshots=Objects.requireNonNull(snapshots);
        this.hooks=Objects.requireNonNull(hooks);
        entry=new MinecraftPvpEntry(level.getServer(),snapshots,slots,active);
        kits=new PhysicalKitInstaller<>(snapshots,catalog,new MinecraftKitPort(level.getServer(),
            (id,player)->kitAllowed(id,player)));
    }
    private void thread()throws IOException {
        if(!level.getServer().isSameThread())throw new IOException("Foreign server thread");
    }
    private void scope(UUID id)throws IOException {
        thread();if(!Objects.equals(session,id)||id==null)throw new IOException("Foreign PvP session");
    }
    private GameCoordinator.Session phase(UUID id,GameCoordinator.Phase... allowed)throws IOException {
        scope(id);
        var s=active.get().orElseThrow(()->new IOException("No active session"));
        if(!id.equals(s.id())||!Arrays.asList(allowed).contains(s.phase()))
            throw new IOException("Wrong PvP phase");
        return s;
    }
    /** Delegate from Port.configure immediately after ArenaSessionManager.prepare. */
    public void configure(UUID id,GamesLobby.Plan next,ArenaDefinition definition)throws IOException {
        configure(id,next,definition,binding->binding);
    }
    void configure(UUID id,GamesLobby.Plan next,ArenaDefinition definition,
            java.util.function.UnaryOperator<MinecraftBotWorld.Binding> bindingWrapper)throws IOException {
        thread();
        if(session!=null)throw new IOException("Previous PvP session pending cleanup");
        var current=active.get().orElseThrow(()->new IOException("No reserved session"));
        if(!id.equals(current.id())||current.phase()!=GameCoordinator.Phase.PREPARING
                ||current.mode()!=next.settings().mode()||!current.players().equals(next.humans()))
            throw new IOException("Wrong trial plan");
        session=id;map=definition;plan=next;
        spawns=new MinecraftPvpTrialSpawns(level,maps,id,map,plan);
        bots=new MinecraftPvpTrialBots(id,new MinecraftBotWorld(level,map.bounds(),bindingWrapper.apply(hooks.botBinding(id,map)),next.settings().teamMatch()));
    }
    @Override public boolean legacyActive(){return hooks.legacyActive();}
    @Override public void prepare(GameCoordinator.Session current)throws IOException {
        phase(current.id(),GameCoordinator.Phase.PREPARING);
        if(prepared||frozen||spawns==null||bots==null)throw new IOException("Invalid trial preparation");
        bots.prepare(plan,spawns);prepared=true;
    }
    @Override public MinecraftWorldPort.Destination spawn(UUID id,UUID player)throws IOException {
        phase(id,GameCoordinator.Phase.PREPARING);
        if(!prepared||frozen||entered.contains(player))throw new IOException("Invalid spawn request");
        return spawns.human(player);
    }
    @Override public void initialize(ServerPlayer player,UUID id)throws IOException {
        phase(id,GameCoordinator.Phase.PREPARING);
        if(!prepared||frozen||entered.contains(player.getUUID()))throw new IOException("Invalid initialization");
        entry.initialize(player,id);
    }
    @Override public void entered(ServerPlayer player,UUID id)throws IOException {
        phase(id,GameCoordinator.Phase.PREPARING);
        if(!prepared||frozen||!registeredInside(player)||!plan.humans().contains(player.getUUID())
                ||!entered.add(player.getUUID()))throw new IOException("Unconfirmed PvP arrival");
    }
    private boolean registeredInside(ServerPlayer p) {
        return p!=null&&p.serverLevel()==level&&!p.isRemoved()&&p.isAlive()
            &&level.getServer().getPlayerList().getPlayer(p.getUUID())==p
            &&PhysicalMatchFrame.inside(map.bounds(),new BotBrain.Pos(p.getX(),p.getY(),p.getZ()));
    }
    /** Used by the equipment gate; never infer membership from a dimension alone. */
    public UUID physicalSession(ServerPlayer player)throws IOException {
        thread();
        if(session==null||frozen||!entered.contains(player.getUUID())||departed.contains(player.getUUID())
                ||!registeredInside(player))return null;
        return active.get().filter(s->session.equals(s.id())&&s.players().contains(player.getUUID())
                &&(s.phase()==GameCoordinator.Phase.INTRO||s.phase()==GameCoordinator.Phase.RUNNING))
                .map(GameCoordinator.Session::id).orElse(null);
    }
    private boolean kitAllowed(UUID id,ServerPlayer player)throws IOException {
        return id.equals(physicalSession(player));
    }
    public Map<UUID,GasZone.Position> royaleSpawns(UUID id)throws IOException {
        phase(id,GameCoordinator.Phase.PREPARING);
        if(!prepared||frozen)throw new IOException("Trial not prepared");
        return spawns.royale();
    }
    /** Delegate from Port.equipLife. Initial kits are distributed during INTRO. */
    public void equipLife(UUID id,UUID fighter,MatchLoadouts.Kit kit)throws IOException {
        phase(id,GameCoordinator.Phase.INTRO,GameCoordinator.Phase.RUNNING);
        if(!prepared||frozen||departed.contains(fighter))throw new IOException("Equipment unavailable");
        if(plan.humans().contains(fighter))kits.install(id,fighter,kit);
        else {
            var entity=bots.entity(id,fighter).orElseThrow(()->new IOException("Missing bot"));
            if(!(entity instanceof MilitaryBotEntity bot)||bot.level()!=level||bot.isRemoved()
                    ||level.getEntity(fighter)!=bot||!bot.isAlive())throw new IOException("Invalid bot kit target");
            TaCZBotWeapons.equip(bot,kit,plan.settings().variant()!=MapRotation.Variant.BR);
        }
    }
    public void onStart(UUID id)throws IOException {
        phase(id,GameCoordinator.Phase.RUNNING);
        var expected=new HashSet<>(plan.humans());expected.removeAll(departed);
        if(!prepared||started||frozen||!entered.containsAll(expected))throw new IOException("Incomplete PvP entry");
        bots.start(id);started=true;
    }
    BotEntityBridge<PathfinderMob> botBridge(UUID id)throws IOException {
        scope(id);if(bots==null)throw new IOException("Missing bot bridge");return bots.bridge(id);
    }
    public Optional<PathfinderMob> bot(UUID id,UUID fighter)throws IOException {
        scope(id);return bots==null?Optional.empty():bots.entity(id,fighter);
    }
    @Override public Optional<BotMatchRuntime.Senses> observeBot(UUID id,UUID bot,long tick)throws IOException {
        phase(id,GameCoordinator.Phase.RUNNING);
        return started&&!frozen?bots.observeBot(id,bot,tick):Optional.empty();
    }
    @Override public void executeBot(UUID id,BotScheduler.Plan p)throws IOException {
        phase(id,GameCoordinator.Phase.RUNNING);if(started&&!frozen)bots.executeBot(id,p);
    }
    @Override public void idleBot(UUID id,UUID bot)throws IOException {
        phase(id,GameCoordinator.Phase.RUNNING);if(started&&!frozen)bots.idleBot(id,bot);
    }
    @Override public void projectBotLife(UUID id,UUID bot,BotMatchRuntime.LifeProjection life)throws IOException {
        phase(id,GameCoordinator.Phase.RUNNING);
        if(!started||frozen)throw new IOException("Bot projection unavailable");bots.projectBotLife(id,bot,life);
    }
    @Override public boolean resume(ServerPlayer p,UUID id)throws IOException {
        // A safe reconnect needs a separate model-authoritative native resume path.
        scope(id);return false;
    }
    @Override public void depart(UUID player,UUID id)throws IOException {
        phase(id,GameCoordinator.Phase.INTRO,GameCoordinator.Phase.RUNNING);
        if(!plan.humans().contains(player))throw new IOException("Foreign departure");
        if(departed.contains(player))return;
        hooks.depart(id,player);
        clearHuman(id,player);departed.add(player);
    }
    private void clearHuman(UUID id,UUID player)throws IOException {
        var p=level.getServer().getPlayerList().getPlayer(player);
        if(p==null||p.serverLevel()!=level||!entered.contains(player))return;
        var snapshot=snapshots.read(player).orElse(null);
        if(snapshot==null||!id.equals(snapshot.session()))return;
        p.stopUsingItem();p.setSprinting(false);p.setForcedPose(null);p.setCamera(p);
    }
    @Override public void quiesce(UUID id)throws IOException {
        thread();if(session==null)return;scope(id);frozen=true;
        hooks.quiesce(id);
        if(bots!=null)bots.freeze(id);
        for(UUID player:entered)if(!departed.contains(player))clearHuman(id,player);
    }
    @Override public void cleanup(UUID id)throws IOException {
        thread();if(session==null)return;
        phase(id,GameCoordinator.Phase.CLEANUP);
        if(!frozen)throw new IOException("Freeze before cleanup");
        if(bots!=null)bots.cleanup(id);
        hooks.cleanup(id);entry.release(id);
        session=null;map=null;plan=null;spawns=null;bots=null;
        entered.clear();departed.clear();prepared=false;started=false;frozen=false;
    }
    @Override public void cleanupOrphans()throws IOException {
        thread();if(session!=null)throw new IOException("Active trial session");hooks.cleanupOrphans();
    }
}
