package fr.reapxr.nativetest;

import fr.reapxr.games.core.*;
import fr.reapxr.games.neoforge.*;
import fr.reapxr.games.zombies.*;
import fr.reapxr.games.zombies.ZombieCombat.Position;
import net.minecraft.world.level.block.Blocks;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.entity.IGunOperator;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import java.io.IOException;
import java.time.Clock;
import java.util.*;

/** Explicit native-test run only. Real player commands, one controller, fixed generated
 * terrain, isolated profiles. No production gameplay activation or AllTheMons claim. */
public final class DeathmatchTrial {
    private MilitaryMatchController controller;
    private MilitaryProfileStore store;
    private MinecraftDeathmatchTrialPort port;
    private ServerLevel level;
    private ArenaDefinition map;
    private MapRotation.Variant variant;
    private MultiPvpWorkspace workspace;
    private ArenaSessionManager maps;
    private boolean booted;
    private boolean ready;
    private MilitaryRuntimeBinding runtime;
    private ReapxrServerRuntime unified;
    private ZombieNativeFactory zombieFactory;
    private static final int ZOMBIE_OFFSET=352;
    private final ZombieRuntimeHooks zombieHooks=new ZombieRuntimeHooks(s->unified.zombies(),s->unified.parties(),java.time.ZoneOffset.UTC,s->ready&&runtime.ready());
    private final Clock clock=Clock.systemUTC();
    private static final System.Logger LOG=System.getLogger("REAPXR/DeathmatchTrial");

    public void register(){
        var bus=NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.HIGH,this::start);
        bus.addListener(this::commands);bus.addListener(this::tick);
        bus.addListener(this::login);bus.addListener(this::logout);
        bus.addListener(this::stopping);bus.addListener(this::stopped);
        bus.addListener(this::join);
        bus.addListener(EventPriority.HIGH,this::lootClick);
        zombieHooks.registerCommandsOnly(bus);
    }
    private void start(ServerStartedEvent event){
        try {
            var server=event.getServer();
            level=Objects.requireNonNull(server.getLevel(PvpTrialTerrain.DIMENSION));
            variant=MapRotation.Variant.valueOf(System.getProperty("reapxr.pvp.variant","INDIVIDUAL"));
            if(!Set.of(MapRotation.Variant.INDIVIDUAL,MapRotation.Variant.TEAM,
                    MapRotation.Variant.DOMINATION,MapRotation.Variant.GRANDE_DOMINATION,MapRotation.Variant.BR).contains(variant))
                throw new IOException("Unsupported arena trial variant");
            map=PvpTrialMaps.definitions().stream().filter(m->m.variants().contains(variant)).findFirst().orElseThrow();
            // Never change global survival gamerules from the shared arena host.
            var root=server.getWorldPath(LevelResource.ROOT).resolve("reapxr-deathmatch-trial");
            workspace=new MultiPvpWorkspace(level,root.resolve("generated"),false);
            var dimension=level.dimension().location().toString();
            maps=new ArenaSessionManager(workspace,dimension,PvpTrialMaps.definitions());
            var snapshots=new SurvivalSnapshotStore(root.resolve("pending"));
            var slots=MinecraftModSlotRegistry.forInstalledMods(Set.of(),Map.of());
            store=new MilitaryProfileStore(root.resolve("profiles"));
            var catalog=ArmoryCatalog.base();
            var progress=new MilitaryProgressService(store,catalog,rank->100,WeaponProgress::proposedCurve);
            port=new MinecraftDeathmatchTrialPort(level,maps,()->controller,snapshots,slots,catalog,new Services(level,maps));
            port.enableAerialTrial();
            controller=new MilitaryMatchController(port,maps,snapshots,store,progress,catalog,dimension,clock,new Random(),60);
            var bus=NeoForge.EVENT_BUS;
            unified=new ReapxrServerRuntime(controller,catalog,
                ()->new GamesLobby.Policy(EnumSet.allOf(GameCoordinator.Mode.class),100,100),
                id->server.getPlayerList().getPlayer(id)!=null,new ZombieServerRuntime.Factory(){
                    public boolean ready(List<UUID> members,int map){return zombieFactory!=null&&zombieFactory.ready(members,map);}
                    public ZombieSession create(UUID id,UUID leader,List<UUID> members,int map){return zombieFactory.create(id,leader,members,map);}
                },clock,plan->{
                    if(!ready)throw new IOException("Trial mode unavailable");
                    return controller.launch(new GamesLobby.Plan(plan.settings(),plan.humans(),plan.arena(),plan.royale(),false,plan.mapId()));
                });
            runtime=unified.binding();
            var zombiePlan=TrialZombieTerrain.prepareArena(level,ZOMBIE_OFFSET);
            for(var pvp:PvpTrialMaps.definitions())if(pvp.bounds().max().x()>=zombiePlan.bounds().min().x())
                throw new IOException("Overlapping trial layouts");
            var zombies=unified.zombies();
            var authority=new ZombieNativeAuthority(server,controller,zombies,e->zombieFactory.identify(e));
            var life=new ZombieMinecraftLife(server,zombies,new ZombieMinecraftLife.Authority(){
                public boolean owns(ServerPlayer p,UUID id){return zombieFactory.owns(p,id);}
                public void suspendCombat(ServerPlayer p){p.stopUsingItem();var op=IGunOperator.fromLivingEntity(p);op.cancelReload();op.aim(false);}
            });
            var damage=new ZombieMinecraftDamage(zombies,authority,life);
            var profiles=new ZombieProfileLifecycle(store,progress,new ZombieProgress(progress,root.resolve("records")));
            var shop=new ZombieMinecraftShop(level,TrialZombieTerrain.counter(ZOMBIE_OFFSET),Blocks.EMERALD_BLOCK,TrialZombieTerrain.mystery(ZOMBIE_OFFSET),Blocks.GOLD_BLOCK);
            zombieFactory=new ZombieNativeFactory(level,zombiePlan,new ZombieRecovery(snapshots),slots,profiles,bus,
                ()->ready&&runtime.ready(),id->shop.bind(id,p->zombieFactory.owns(p,id)),
                new ZombieMinecraftCombat.Authority(){
                    public boolean fighter(ServerPlayer p,UUID id){return zombieFactory.fighter(p,id);}
                    public void blast(ServerPlayer p,UUID id,Position pos,float amount){damage.blast(p,pos);}
                },life);
            var equipment=new MinecraftEquipmentGate(controller,port::equipmentSession,authority);
            var isolation=new ArenaIsolation(dimension);
            MinecraftInventoryGuard.install(candidate->candidate==server?equipment:null);
            new ArenaProtectionHooks(candidate->isolation,candidate->equipment,
                (player,stack)->IGun.getIGunOrNull(stack)!=null,candidate->candidate==server?damage:null).register(bus);
            bus.register(new CuriosInventoryHooks());
            shop.register(bus,zombieHooks);
            damage.register(bus);
            var combat=new MinecraftTrialCombatBinding(server,controller,clock);
            new TaCZNativeHooks(candidate->candidate==server?combat:null,candidate->candidate==server?damage:null).register(bus);
            ReapxrMod.bindZombieShopServer(zombieHooks);
            runtime.start();
            ReapxrMod.bindMilitaryServer((p,listener,bytes)->p.getServer()==server&&ready
                ?runtime.receive(p.getUUID(),listener,bytes):Optional.empty());
            // The dedicated run must validate its actual custom dimension; the
            // GameTest Nether fallback is deliberately inaccessible here.
            workspace.warm();
            for(var definition:PvpTrialMaps.definitions()){
                PvpTrialTerrain.prepare(level,definition);
                PvpTrialTerrain.verify(level,definition);
            }
            booted=true;
            LOG.log(System.Logger.Level.INFO,"Deathmatch trial terrain verified; awaiting entity chunk readiness");
        }catch(IOException|RuntimeException e){LOG.log(System.Logger.Level.ERROR,"Deathmatch trial boot failed",e);}
    }
    static final class Services implements MinecraftDeathmatchTrialPort.Services {
        private final ServerLevel level;
        private final java.util.function.Supplier<ArenaDefinition> activeMap;
        Services(ServerLevel level,ArenaDefinition map){this(level,()->map);}
        Services(ServerLevel level,ArenaSessionManager maps){this(level,()->maps.active().map(ArenaSessionManager.Active::map).orElse(null));}
        private Services(ServerLevel level,java.util.function.Supplier<ArenaDefinition> activeMap){this.level=Objects.requireNonNull(level);this.activeMap=Objects.requireNonNull(activeMap);}
        public boolean legacyActive(){return false;}
        public MinecraftBotWorld.Binding botBinding(UUID session,ArenaDefinition definition){
            return new MinecraftBotWorld.Binding(){
                public MilitaryBotEntity newBot(ServerLevel target)throws IOException{return MilitaryEntities.create(target);}
                public boolean authorized(UUID id,UUID fighter){return session.equals(id)&&definition.equals(activeMap.get());}
                public boolean canFight(UUID fighter){return false;} // wrapped by native trial perception
                public boolean enemy(UUID actor,UUID target){return false;}
                public Optional<BotMatchRuntime.Senses> senses(PathfinderMob actor,long tick){return Optional.empty();}
                public boolean interact(PathfinderMob actor,String site){return false;}
            };
        }
        public MilitaryCombatEvents.Gun gunForHit(LivingEntity actor,String id){
            var stack=actor.getMainHandItem();var gun=IGun.getIGunOrNull(stack);
            if(gun==null||!id.equals(gun.getGunId(stack).toString()))return null;
            // Do not infer aim/accessory challenge credit from an unverified state.
            return new MilitaryCombatEvents.Gun(id,false,false,false);
        }
        public SafeSpawnSelector.Candidate candidate(UUID session,UUID fighter,String id,ArenaDefinition.Block spawn){
            // The port independently checks physical occupancy, geometry and line of sight.
            return new SafeSpawnSelector.Candidate(id,Double.MAX_VALUE,false,true,false);
        }
        public boolean safeRespawn(UUID session,ServerPlayer player,ArenaDefinition.Block spawn){var map=activeMap.get();return map!=null&&map.spawns().contains(spawn);}
        public void suspendCombat(ServerPlayer p){p.stopUsingItem();var op=IGunOperator.fromLivingEntity(p);op.cancelReload();op.aim(false);}
        public void depart(UUID session,UUID player){
            var p=level.getServer().getPlayerList().getPlayer(player);
            if(p!=null&&p.serverLevel()==level)suspendCombat(p);
            discardProjectiles(player);
        }
        public void quiesce(UUID session){
            for(var p:level.players())suspendCombat(p);
            discardProjectiles(null);
        }
        public void cleanup(UUID session){discardProjectiles(null);}
        public void cleanupOrphans(){discardProjectiles(null);}
        private void discardProjectiles(UUID owner){
            var victims=new ArrayList<Projectile>();
            for(var entity:level.getAllEntities())if(entity instanceof Projectile shot
                &&(owner==null||shot.getOwner()!=null&&owner.equals(shot.getOwner().getUUID())))victims.add(shot);
            victims.forEach(Projectile::discard);
        }
    }
    private boolean runningRoyale(){return ready&&maps!=null&&maps.active().filter(a->a.running()&&a.variant()==MapRotation.Variant.BR).isPresent();}
    private ArenaDefinition activeMap(){return maps.active().orElseThrow().map();}
    private void lootClick(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event){
        if(!runningRoyale()||!(event.getEntity() instanceof ServerPlayer p)||p.serverLevel()!=level
                ||event.getHand()!=net.minecraft.world.InteractionHand.MAIN_HAND)return;
        var pos=event.getPos();var block=new ArenaDefinition.Block(pos.getX(),pos.getY(),pos.getZ());
        var active=controller.active();if(active.isEmpty())return;
        var map=activeMap();
        var drop=controller.royaleDrops(active.get().id(),p.getUUID()).stream().filter(d->d.location().equals(block)).findFirst();
        if(!map.chests().contains(block)&&!map.stations().contains(block)&&drop.isEmpty())return;
        event.setCanceled(true);
        try{
            if(drop.isPresent()){
                if(drop.get().type()==RoyaleEconomy.DropType.LOADOUT){
                    if(port.royaleReach(active.get().id(),p.getUUID(),block))
                        p.sendSystemMessage(Component.literal("Classe : /reapxr_br class preset <1-5> ou custom <1-10> (remplace ton équipement temporaire)"));
                }else{
                    boolean ok=controller.royaleClaimDrop(active.get().id(),p.getUUID(),drop.get().id(),null);
                    p.displayClientMessage(Component.literal(ok?"Largage récupéré":"Largage indisponible ou inventaire plein"),true);
                }
                return;
            }
            if(map.stations().contains(block)){
                if(port.royaleReach(active.get().id(),p.getUUID(),block))
                    p.sendSystemMessage(Component.literal("Station BR : /reapxr_br buy <article> | /reapxr_br contract <type> | /reapxr_br offer <weapon|attachment> <id>"));
                return;
            }
            boolean ok=controller.openRoyaleChest(active.get().id(),p.getUUID(),block);
            p.displayClientMessage(Component.literal(ok?"Butin récupéré":"Coffre indisponible ou inventaire plein"),true);
        }catch(IOException|RuntimeException e){controller.requestRecovery();LOG.log(System.Logger.Level.ERROR,"BR loot failed",e);}
    }
    private static final Set<RoyaleEconomy.Purchase> TRIAL_PURCHASES=Set.of(
        RoyaleEconomy.Purchase.AMMO,RoyaleEconomy.Purchase.PLATES,RoyaleEconomy.Purchase.HEAL,
        RoyaleEconomy.Purchase.SELF_REVIVE,RoyaleEconomy.Purchase.GAS_MASK,RoyaleEconomy.Purchase.LOADOUT);
    @FunctionalInterface private interface StationAction{
        boolean run(UUID session,UUID actor,ArenaDefinition.Block station)throws IOException;
    }
    private int stationAction(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> context,
                              StationAction action)throws com.mojang.brigadier.exceptions.CommandSyntaxException{
        var player=context.getSource().getPlayerOrException();
        try{
            if(!runningRoyale()||player.serverLevel()!=level)
                throw new IllegalStateException("Station BR indisponible");
            var active=controller.active().orElseThrow();
            for(var station:activeMap().stations()){
                if(!port.royaleReach(active.id(),player.getUUID(),station))continue;
                boolean ok=action.run(active.id(),player.getUUID(),station);
                if(ok)context.getSource().sendSuccess(()->Component.literal("Transaction BR validée"),false);
                else context.getSource().sendFailure(Component.literal("Transaction refusée"));
                return ok?1:0;
            }
            context.getSource().sendFailure(Component.literal("Approche-toi d'une station de ravitaillement"));
        }catch(IOException|RuntimeException e){context.getSource().sendFailure(Component.literal("Action BR indisponible : "+e.getMessage()));}
        return 0;
    }
    @FunctionalInterface private interface FieldAction{boolean run(UUID session,UUID player)throws IOException;}
    private int fieldAction(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> context,
                            FieldAction action)throws com.mojang.brigadier.exceptions.CommandSyntaxException{
        var player=context.getSource().getPlayerOrException();
        try{
            if(!runningRoyale()||player.serverLevel()!=level)return 0;
            var active=controller.active().orElseThrow();
            boolean ok=action.run(active.id(),player.getUUID());
            player.displayClientMessage(Component.literal(ok?"Action commencée":"Action indisponible"),true);
            return ok?1:0;
        }catch(IOException|RuntimeException e){LOG.log(System.Logger.Level.ERROR,"BR action failed",e);return 0;}
    }
    private void registerRoyaleCommands(RegisterCommandsEvent event){
        var buy=Commands.literal("buy");
        for(var item:TRIAL_PURCHASES.stream().sorted().toList())
            buy.then(Commands.literal(item.name().toLowerCase(Locale.ROOT)).executes(c->
                stationAction(c,(s,p,b)->controller.royalePurchase(s,p,b,item))));
        var contracts=Commands.literal("contract");
        for(var type:RoyaleEconomy.ContractType.values())
            contracts.then(Commands.literal(type.name().toLowerCase(Locale.ROOT)).executes(c->
                stationAction(c,(s,p,b)->controller.royaleContract(s,p,b,type))));
        var offers=Commands.literal("offer");
        for(var kind:List.of("weapon","attachment"))
            offers.then(Commands.literal(kind).then(Commands.argument("id",com.mojang.brigadier.arguments.StringArgumentType.string())
                .executes(c->stationAction(c,(s,p,b)->controller.royaleOffer(s,p,b,
                    com.mojang.brigadier.arguments.StringArgumentType.getString(c,"id"),kind.equals("attachment"))))));
        // Unlike the operator-only match launch, normal participants can use these commands.
        // Physical authority, reach and session membership are checked for each request.
        var classes=Commands.literal("class");
        for(var kind:List.of("preset","custom")){
            boolean custom=kind.equals("custom");
            classes.then(Commands.literal(kind).then(Commands.argument("slot",com.mojang.brigadier.arguments.IntegerArgumentType.integer(1,custom?10:5))
                .executes(c->{
                    var player=c.getSource().getPlayerOrException();
                    try{
                        if(!runningRoyale()||player.serverLevel()!=level)return 0;
                        var active=controller.active().orElseThrow();
                        var choice=new MatchLoadouts.Selection(custom,com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"slot")-1);
                        for(var d:controller.royaleDrops(active.id(),player.getUUID())){
                            if(d.type()!=RoyaleEconomy.DropType.LOADOUT||!port.royaleReach(active.id(),player.getUUID(),d.location()))continue;
                            boolean ok=controller.royaleClaimDrop(active.id(),player.getUUID(),d.id(),choice);
                            player.displayClientMessage(Component.literal(ok?"Classe équipée":"Classe indisponible"),true);return ok?1:0;
                        }
                    }catch(IOException|RuntimeException e){LOG.log(System.Logger.Level.ERROR,"BR class claim failed",e);}
                    return 0;
                })));
        }
        var revive=Commands.literal("revive");
        revive.then(Commands.literal("self").executes(c->fieldAction(c,(s,p)->controller.royaleRevive(s,p,p))));
        revive.then(Commands.argument("target",net.minecraft.commands.arguments.UuidArgument.uuid()).executes(c->
            fieldAction(c,(s,p)->controller.royaleRevive(s,p,net.minecraft.commands.arguments.UuidArgument.getUuid(c,"target")))));
        var buyback=Commands.literal("buyback").then(Commands.argument("target",net.minecraft.commands.arguments.UuidArgument.uuid())
            .executes(c->stationAction(c,(s,p,b)->controller.royaleBuyback(s,p,b,net.minecraft.commands.arguments.UuidArgument.getUuid(c,"target")))));
        event.getDispatcher().register(Commands.literal("reapxr_br").then(buy).then(contracts).then(offers).then(classes).then(buyback)
            .then(revive).then(Commands.literal("plate").executes(c->fieldAction(c,(s,p)->controller.royalePlate(s,p)))));
    }
    private void commands(RegisterCommandsEvent event){
        registerRoyaleCommands(event);
        // Advertise the actual trial endpoint independently of OP permissions.
        // On the diagnostic-only server this command is absent and the UI remains locked.
        event.getDispatcher().register(Commands.literal("reapxr_trial_menu").executes(c->{
            c.getSource().sendSuccess(()->Component.literal(ready?"REAPXR : ouvre /reapxr":"REAPXR : préparation de l'arène"),false);
            return ready?1:0;
        }));
        event.getDispatcher().register(Commands.literal("reapxr_pvp_trial").requires(s->s.hasPermission(2))
            .then(Commands.literal("start").executes(c->{
                var player=c.getSource().getPlayerOrException();
                try{
                    if(!ready||!controller.available()||player.serverLevel()==level)throw new IOException("Trial unavailable");
                    var quick=GamesLobby.Settings.quick(variant);
                    var br=variant==MapRotation.Variant.BR;
                    int count=br?Integer.getInteger("reapxr.pvp.fighters",60):2;
                    int squad=br?Integer.getInteger("reapxr.pvp.squad",4):0;
                    if(br&&(!RoyaleFormats.supports(count)||squad<1||squad>4))throw new IOException("Invalid BR trial format");
                    var settings=new GamesLobby.Settings(quick.variant(),GamesLobby.Preset.CUSTOM,count,squad,
                        quick.difficulty(),true,quick.rules(),Set.of(),br,br,br);
                    var arena=new ArrayList<ArenaMatch.Fighter>();var royale=new ArrayList<RoyaleMatch.Fighter>();
                    if(br){
                        royale.add(new RoyaleMatch.Fighter(player.getUUID(),0,false));
                        for(int i=1;i<count;i++)royale.add(new RoyaleMatch.Fighter(UUID.randomUUID(),i/squad,true));
                    }else{
                        arena.add(new ArenaMatch.Fighter(player.getUUID(),settings.teamMatch()?ArenaMatch.Side.BLUE:null,false));
                        arena.add(new ArenaMatch.Fighter(UUID.randomUUID(),settings.teamMatch()?ArenaMatch.Side.RED:null,true));
                    }
                    var id=controller.launch(new GamesLobby.Plan(settings,Set.of(player.getUUID()),arena,royale,false,map.id()));
                    c.getSource().sendSuccess(()->Component.literal("REAPXR trial: "+id),false);return 1;
                }catch(Exception e){c.getSource().sendFailure(Component.literal(e.toString()));return 0;}
            }))
            .then(Commands.literal("stop").executes(c->{
                try{if(!ready)throw new IOException("Trial unavailable");runtime.recover();return 1;}
                catch(Exception e){c.getSource().sendFailure(Component.literal(e.toString()));return 0;}
            })));
    }
    private void tick(ServerTickEvent.Post event){
        if(!booted)return;
        if(!ready&&workspace.ready()){
            ready=true;
            LOG.log(System.Logger.Level.INFO,"Arena trial "+variant+" ready for /reapxr_pvp_trial start (all PvP maps available)");
        }
        if(!ready)return;
        try{
            runtime.tick();
            for(var p:level.getServer().getPlayerList().getPlayers()){
                if(!net.neoforged.neoforge.network.registration.NetworkRegistry.hasChannel(p.connection,MilitaryPayloads.Response.TYPE.id()))continue;
                for(byte[] packet:runtime.hud(p.getUUID(),p.connection))
                    net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p,new MilitaryPayloads.Response(packet));
            }
        }catch(Exception e){controller.requestRecovery();LOG.log(System.Logger.Level.ERROR,"Trial tick failed",e);}
    }
    private void login(PlayerEvent.PlayerLoggedInEvent event){
        if(!(event.getEntity() instanceof ServerPlayer p))return;
        try{if(booted&&runtime.login(p.getUUID(),p.connection)!=ServerMatchLifecycle.LoginDisposition.BLOCKED)return;}
        catch(Exception e){LOG.log(System.Logger.Level.ERROR,"Trial login recovery failed",e);}
        p.connection.disconnect(Component.literal("REAPXR trial: recovery required"));
    }
    private void logout(PlayerEvent.PlayerLoggedOutEvent event){
        if(booted&&event.getEntity() instanceof ServerPlayer p){
            try{port.captureRoyaleDisconnect(p);runtime.logout(p.getUUID(),p.connection);}
            catch(IOException|RuntimeException e){controller.requestRecovery();LOG.log(System.Logger.Level.ERROR,"BR logout capture failed",e);}
        }
    }
    private void join(EntityJoinLevelEvent event){
        if(!event.getLevel().dimension().equals(PvpTrialTerrain.DIMENSION)||event.getEntity() instanceof ServerPlayer)return;
        var entity=event.getEntity();
        // This dimension is exclusively owned by REAPXR, not a survival biome.
        // Allow only our temporary combatants and projectiles fired by those combatants.
        if(!event.loadedFromDisk()){
            if(entity instanceof MilitaryBotEntity && (entity.getTags().contains("reapxr.military_bot")||MinecraftRoyaleBodies.isBody(entity)))return;
            if(entity instanceof net.minecraft.world.entity.monster.Zombie && entity.getTags().contains("reapxr.zombie"))return;
            if(entity instanceof Projectile projectile){
                var owner=projectile.getOwner();
                if(owner!=null&&owner.level()==event.getLevel()&&(owner instanceof ServerPlayer||owner instanceof MilitaryBotEntity))return;
            }
        }
        event.setCanceled(true);
    }
    private void stopping(ServerStoppingEvent event){
        ReapxrMod.bindMilitaryServer((p,l,b)->Optional.empty());
        ReapxrMod.bindZombieShopServer((p,l,b)->Optional.empty());
        boolean clean=booted&&ready&&runtime!=null;
        if(runtime!=null)try{runtime.stop();}catch(Exception e){clean=false;LOG.log(System.Logger.Level.ERROR,"Trial shutdown recovery failed",e);}
        ready=false;booted=false;
        if(workspace!=null)try{workspace.closeWarmup();}catch(IOException e){clean=false;LOG.log(System.Logger.Level.ERROR,"Trial warmup release failed",e);}
        if(clean)LOG.log(System.Logger.Level.INFO,"REAPXR unified trial shutdown complete");
    }
    private void stopped(ServerStoppedEvent event){
        if(store!=null)try{store.close();}catch(IOException e){LOG.log(System.Logger.Level.ERROR,"Trial store close failed",e);}
    }
}
