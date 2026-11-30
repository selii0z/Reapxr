package fr.reapxr.nativetest;

import fr.reapxr.games.core.*;
import fr.reapxr.games.neoforge.*;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

@GameTestHolder("reapxr_native_tests")
@PrefixGameTestTemplate(false)
public final class DominationLifecycleTests {
    @GameTest(template="empty",timeoutTicks=1000)
    public static void dominationLifecycle(GameTestHelper test){
        // The other PvP scenario owns the disposable Nether for up to 500 ticks.
        test.runAfterDelay(550,()->{
            var server=test.getLevel().getServer();
            var level=Objects.requireNonNull(server.getLevel(Level.NETHER));
            var map=PvpTrialMaps.definitions().stream().filter(m->m.id().equals("trial-domination")).findFirst().orElseThrow();
            var root=server.getWorldPath(LevelResource.ROOT).resolve("reapxr-native-tests").resolve(UUID.randomUUID().toString());
            var workspace=GeneratedPvpWorkspace.forGameTest(level,map,root.resolve("generated"));
            try{workspace.warm();}catch(IOException e){throw new UncheckedIOException(e);}
            awaitChunks(test,workspace,map,root,25);
        });
    }
    private static void awaitChunks(GameTestHelper test,GeneratedPvpWorkspace workspace,ArenaDefinition map,
                                    java.nio.file.Path root,int attempts){
        test.runAfterDelay(10,()->{
            if(!workspace.ready()&&attempts>1){awaitChunks(test,workspace,map,root,attempts-1);return;}
            try{
                if(!workspace.ready())throw new IOException("Domination warmup: "+workspace.readiness());
                run(test,workspace,map,root);
                workspace.closeWarmup();
                test.succeed();
            }catch(IOException|RuntimeException|AssertionError e){
                try{workspace.closeWarmup();}catch(IOException cleanup){e.addSuppressed(cleanup);}
                e.printStackTrace();
                throw new IllegalStateException("Domination native scenario",e);
            }
        });
    }
    private static void run(GameTestHelper test,GeneratedPvpWorkspace workspace,ArenaDefinition map,java.nio.file.Path root)throws IOException{
        var server=test.getLevel().getServer();
        var level=Objects.requireNonNull(server.getLevel(Level.NETHER));
        var player=InventoryTests.connectedPlayer(test,"ReapxrDomination");
        var origin=player.serverLevel();var position=player.position();
        var mode=player.gameMode.getGameModeForPlayer();
        player.getInventory().clearContent();
        player.getInventory().setItem(7,new ItemStack(Items.DIAMOND,4));player.getInventory().selected=7;
        var id=player.getUUID();
        var snapshots=new SurvivalSnapshotStore(root.resolve("pending"));
        var slots=MinecraftModSlotRegistry.forInstalledMods(Set.of(),Map.of());
        var dimension=level.dimension().location().toString();
        var maps=new ArenaSessionManager(workspace,dimension,List.of(map));
        var catalog=ArmoryCatalog.base();
        try(var store=new MilitaryProfileStore(root.resolve("profiles"))){
            var progress=new MilitaryProgressService(store,catalog,rank->100,WeaponProgress::proposedCurve);
            var ref=new AtomicReference<MilitaryMatchController>();
            var port=new MinecraftDeathmatchTrialPort(level,maps,ref::get,snapshots,slots,catalog,new DeathmatchTrial.Services(level,map));
            var controller=new MilitaryMatchController(port,maps,snapshots,store,progress,catalog,dimension,Clock.systemUTC(),new Random(17),2);
            ref.set(controller);controller.recoverBoot();
            try{
                for(var variant:List.of(MapRotation.Variant.DOMINATION,MapRotation.Variant.GRANDE_DOMINATION)){
                    var count=variant==MapRotation.Variant.DOMINATION?3:5;
                    var rules=new ArenaMatch.Rules(ArenaMatch.Variant.valueOf(variant.name()),2,1200,100,false,20);
                    var settings=new GamesLobby.Settings(variant,GamesLobby.Preset.CUSTOM,2,0,
                        BotDifficulty.NORMAL,true,rules,Set.of(),false,false,false);
                    var botId=UUID.randomUUID();
                    var plan=new GamesLobby.Plan(settings,Set.of(id),List.of(
                        new ArenaMatch.Fighter(id,ArenaMatch.Side.BLUE,false),
                        new ArenaMatch.Fighter(botId,ArenaMatch.Side.RED,true)),List.of(),false,map.id());
                    var session=controller.launch(plan);
                    controller.tick();controller.tick();
                    test.assertTrue(controller.active().orElseThrow().phase()==GameCoordinator.Phase.RUNNING,"Domination not running");
                    test.assertTrue(controller.dominationObjectives(session).size()==count,"Wrong objective count");
                    test.assertTrue(level.getEntity(botId) instanceof MilitaryBotEntity,"Missing enemy bot");
                    var bot=(MilitaryBotEntity)level.getEntity(botId);
                    var vest=bot.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
                    var dye=vest.get(net.minecraft.core.component.DataComponents.DYED_COLOR);
                    test.assertTrue(dye!=null&&dye.rgb()==0xB62D36,"Missing red team uniform");
                    // Reproduce the reported Domination spectator deadlock in the
                    // native open arena, with an authenticated enemy and a real kit.
                    var gun=com.tacz.guns.api.item.IGun.getIGunOrNull(bot.getMainHandItem());
                    test.assertTrue(gun!=null,"Missing enemy gun");
                    String gunId=gun.getGunId(bot.getMainHandItem()).toString();
                    test.assertTrue(controller.hit(UUID.randomUUID(),botId,dimension,id,dimension,gunId,100,false,1)==100,
                        "Domination lethal damage rejected");
                    test.assertTrue(player.isSpectator()&&controller.hud(id).orElseThrow().view().health()==0,
                        "Death did not enter respawn spectator");
                    // Reproduce free spectator flight across the arena boundary.
                    var anchor=player.position();
                    test.assertTrue(player.teleportTo(level,map.bounds().max().x()+2.5,anchor.y,anchor.z,Set.of(),0,0),"Spectator boundary fixture failed");
                    test.assertTrue(!PhysicalMatchFrame.inside(map.bounds(),new BotBrain.Pos(player.getX(),player.getY(),player.getZ())),"Spectator fixture still inside");
                    controller.tick();
                    test.assertTrue(player.isSpectator()&&player.position().distanceToSqr(anchor)<.01
                        &&controller.hud(id).orElseThrow().view().health()==0,"Spectator boundary recovery failed");
                    for(int i=0;i<58;i++)controller.tick();
                    test.assertTrue(player.isSpectator(),"Premature Domination respawn");
                    for(int i=0;i<45&&player.isSpectator();i++)controller.tick();
                    test.assertTrue(!player.isSpectator()&&player.gameMode.getGameModeForPlayer()==GameType.ADVENTURE
                        &&controller.hud(id).orElseThrow().view().health()==100,"Domination respawn failed");
                    test.assertTrue(com.tacz.guns.api.item.IGun.getIGunOrNull(player.getMainHandItem())!=null,
                        "Missing kit after respawn");
                    test.assertTrue(controller.hit(UUID.randomUUID(),botId,dimension,id,dimension,gunId,100,false,2)==0,
                        "Respawn protection failed");
                    var a=map.objectives().get("A").center();
                    // Move trusted test entities rather than forge client capture packets.
                    test.assertTrue(player.teleportTo(level,a.x()+.5,a.y(),a.z()+.5,Set.of(),0,0),"Objective teleport refused");
                    bot.moveTo(a.x()+2.5,a.y(),a.z()+.5,0,0);
                    controller.tick();
                    var contested=controller.dominationObjectives(session).getFirst();
                    test.assertTrue(contested.contested()&&contested.owner()==null&&contested.progress()==0,"Contested capture progressed");
                    var away=map.spawns().getLast();
                    bot.moveTo(away.x()+.5,away.y(),away.z()+.5,0,0);
                    for(int i=0;i<200;i++)controller.tick();
                    var captured=controller.dominationObjectives(session).getFirst();
                    test.assertTrue(captured.owner()==DominationPoint.Team.BLUE&&!captured.contested(),"Blue did not capture physical objective");
                    var hud=controller.hud(id).orElseThrow().view();
                    test.assertTrue(hud.objectives().size()==count&&hud.scoreboard().stream().anyMatch(row->row.id().equals(id)&&row.objectives()==1),"Missing capture HUD credit");
                    for(int i=0;i<60&&controller.active().isPresent();i++)controller.tick();
                    test.assertTrue(controller.active().isEmpty()&&maps.idle()&&controller.available(),"Domination score limit did not end match");
                    test.assertTrue(player.serverLevel()==origin&&player.position().distanceToSqr(position)<.01
                        &&player.gameMode.getGameModeForPlayer()==mode,"Survival position/mode not restored");
                    test.assertTrue(player.getInventory().selected==7&&player.getInventory().getItem(7).is(Items.DIAMOND)
                        &&player.getInventory().getItem(7).getCount()==4&&!snapshots.hasPending(id),"Survival inventory not restored");
                    test.assertTrue(bot.isRemoved()&&level.getEntity(botId)==null,"Residual domination bot");
                }
            }catch(IOException|RuntimeException|AssertionError e){
                if(controller.active().isPresent())try{controller.recover();}catch(IOException|RuntimeException cleanup){e.addSuppressed(cleanup);}
                throw e;
            }
        }
    }
}
