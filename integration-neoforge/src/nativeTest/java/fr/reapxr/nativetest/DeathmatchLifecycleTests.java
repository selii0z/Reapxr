package fr.reapxr.nativetest;

import fr.reapxr.games.core.*;
import fr.reapxr.games.neoforge.*;
import com.tacz.guns.api.item.IGun;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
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
public final class DeathmatchLifecycleTests {
    @GameTest(template="empty",timeoutTicks=500)
    public static void deathmatchLifecycle(GameTestHelper test){
        // Other tests use shared inventory and gun event guards. Run after their
        // asynchronous scenarios complete; use the isolated disposable Nether.
        test.runAfterDelay(120,()->{
            var server=test.getLevel().getServer();
            var level=Objects.requireNonNull(server.getLevel(Level.NETHER));
            var map=PvpTrialMaps.definitions().stream().filter(m->m.id().equals("trial-deathmatch")).findFirst().orElseThrow();
            var root=server.getWorldPath(LevelResource.ROOT).resolve("reapxr-native-tests").resolve(UUID.randomUUID().toString());
            var workspace=GeneratedPvpWorkspace.forGameTest(level,map,root.resolve("generated"));
            try{workspace.warm();}catch(IOException e){throw new UncheckedIOException(e);}
            // Real Minecraft ticks allow ticket levels and entity tracking to settle.
            waitForChunks(test,workspace,map,root,20);
        });
    }
    private static void waitForChunks(GameTestHelper test,GeneratedPvpWorkspace workspace,ArenaDefinition map,
                                      java.nio.file.Path root,int attempts){
        test.runAfterDelay(10,()->{
            if(!workspace.ready()&&attempts>1){waitForChunks(test,workspace,map,root,attempts-1);return;}
            try{
                if(!workspace.ready())throw new IOException("Warmup incomplete: "+workspace.readiness());
                run(test,workspace,map,root);
            }catch(IOException e){throw new UncheckedIOException(e);}
            finally{try{workspace.closeWarmup();}catch(IOException e){throw new UncheckedIOException(e);}}
        });
    }
    private static void run(GameTestHelper test,GeneratedPvpWorkspace workspace,ArenaDefinition map,java.nio.file.Path root)throws IOException{
        var server=test.getLevel().getServer();
        var level=Objects.requireNonNull(server.getLevel(Level.NETHER));
        var player=InventoryTests.connectedPlayer(test,"ReapxrPvPDuel");
        var origin=player.serverLevel();
        var position=player.position();
        var mode=player.gameMode.getGameModeForPlayer();
        player.getInventory().clearContent();
        player.getInventory().setItem(7,new ItemStack(Items.EMERALD,13));
        player.getInventory().selected=7;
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
            var controller=new MilitaryMatchController(port,maps,snapshots,store,progress,catalog,dimension,Clock.systemUTC(),new Random(7),2);
            ref.set(controller);controller.recoverBoot();
            var rules=new ArenaMatch.Rules(ArenaMatch.Variant.INDIVIDUAL,1,1200,100,false,100);
            var settings=new GamesLobby.Settings(MapRotation.Variant.INDIVIDUAL,GamesLobby.Preset.CUSTOM,2,0,
                    BotDifficulty.NORMAL,true,rules,Set.of(),false,false,false);
            String stage="before launch";
            try{
                for(int round=0;round<2;round++){
                    stage="round "+round+" launch";
                    var botId=UUID.randomUUID();
                    var plan=new GamesLobby.Plan(settings,Set.of(id),List.of(new ArenaMatch.Fighter(id,null,false),
                        new ArenaMatch.Fighter(botId,null,true)),List.of(),false,map.id());
                    var session=controller.launch(plan);
                    test.assertTrue(player.serverLevel()==level&&snapshots.hasPending(id),"Missing isolated entry");
                    test.assertTrue(player.getInventory().getItem(7).isEmpty(),"Survival stack leaked");
                    test.assertTrue(level.getEntity(botId) instanceof MilitaryBotEntity,"Missing registered bot");
                    var bot=(MilitaryBotEntity)level.getEntity(botId);
                    test.assertTrue(!bot.militaryActive(),"Bot active during introduction");
                    stage="round "+round+" introduction";
                    if(round==0){stage="abort introduction";controller.recover();}
                    else{
                        stage="start running";controller.tick();controller.tick();
                        test.assertTrue(controller.active().orElseThrow().phase()==GameCoordinator.Phase.RUNNING,"Match not running");
                        test.assertTrue(bot.militaryActive()&&port.alive(botId)&&port.alive(id),"Physical roster unavailable");
                        var stack=player.getMainHandItem();var gun=IGun.getIGunOrNull(stack);
                        test.assertTrue(gun!=null&&IGun.getIGunOrNull(bot.getMainHandItem())!=null,"Missing TaCZ kits");
                        var gunId=gun.getGunId(stack).toString();
                        stage="first running tick";controller.tick(); // native frame, bot perception and life projection
                        stage="first hit";var projectile=UUID.randomUUID();
                        test.assertTrue(controller.hit(projectile,id,dimension,botId,dimension,gunId,20,false,1)==20,"Model damage rejected");
                        test.assertTrue(Math.abs(bot.getHealth()-16)<.1,"Bot health projection mismatch");
                        test.assertTrue(controller.hit(projectile,id,dimension,botId,dimension,gunId,20,false,1)==0,"Duplicate hit applied");
                        stage="elimination";
                        test.assertTrue(controller.hit(UUID.randomUUID(),id,dimension,botId,dimension,gunId,100,false,2)>0,"Elimination rejected");
                        stage="normal score-limit completion";controller.tick(); // normal score-limit completion
                    }
                    stage="round "+round+" restored state";
                    test.assertTrue(controller.active().isEmpty()&&controller.available()&&maps.idle(),"Session not released");
                    test.assertTrue(player.serverLevel()==origin&&player.position().distanceToSqr(position)<.01
                            &&player.gameMode.getGameModeForPlayer()==mode,"Survival position/mode not restored");
                    test.assertTrue(player.getInventory().selected==7&&player.getInventory().getItem(7).is(Items.EMERALD)
                            &&player.getInventory().getItem(7).getCount()==13&&!snapshots.hasPending(id),"Survival inventory not restored");
                    test.assertTrue(bot.isRemoved()&&level.getEntity(botId)==null,"Residual military bot");
                }
            }catch(IOException|RuntimeException|AssertionError failure){
                var diagnostic=new IOException("Deathmatch lifecycle failed at "+stage+": "+failure,failure);
                if(controller.active().isPresent())try{controller.recover();}
                catch(IOException|RuntimeException recovery){diagnostic.addSuppressed(recovery);}
                diagnostic.printStackTrace();
                throw diagnostic;
            }
        }
        test.succeed();
    }
}
