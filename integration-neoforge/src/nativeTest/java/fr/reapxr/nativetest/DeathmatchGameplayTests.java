package fr.reapxr.nativetest;

import fr.reapxr.games.core.*;
import fr.reapxr.games.neoforge.*;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/** Unlike the lifecycle fixtures, this test waits for actual entity, navigation,
 * TaCZ operator and projectile ticks. No synthetic controller.hit calls. */
@GameTestHolder("reapxr_native_tests")
@PrefixGameTestTemplate(false)
public final class DeathmatchGameplayTests {
    @GameTest(template="empty",timeoutTicks=3400)
    public static void realBotCombat(GameTestHelper test){
        // The other scenarios use the same disposable Nether and finish by tick 1600.
        test.runAfterDelay(1750,()->{
            var server=test.getLevel().getServer();
            var level=Objects.requireNonNull(server.getLevel(Level.NETHER));
            var map=PvpTrialMaps.definitions().stream().filter(m->m.id().equals("trial-deathmatch")).findFirst().orElseThrow();
            var root=server.getWorldPath(LevelResource.ROOT).resolve("reapxr-native-tests").resolve(UUID.randomUUID().toString());
            var workspace=GeneratedPvpWorkspace.forGameTest(level,map,root.resolve("generated"));
            try{workspace.warm();awaitChunks(test,level,map,root,workspace,20);}
            catch(IOException e){throw new UncheckedIOException(e);}
        });
    }
    private static void awaitChunks(GameTestHelper test,ServerLevel level,ArenaDefinition map,java.nio.file.Path root,
                                    GeneratedPvpWorkspace workspace,int attempts){
        test.runAfterDelay(10,()->{
            if(!workspace.ready()&&attempts>1){awaitChunks(test,level,map,root,workspace,attempts-1);return;}
            try{
                if(!workspace.ready())throw new IOException("Real combat chunks not ready: "+workspace.readiness());
                new Trial(test,level,map,root,workspace).start();
            }catch(IOException|RuntimeException e){
                try{workspace.closeWarmup();}catch(IOException cleanup){e.addSuppressed(cleanup);}
                throw new IllegalStateException("Real combat setup failed",e);
            }
        });
    }
    private static final class Trial {
        final GameTestHelper test;
        final ServerLevel level;
        final ArenaDefinition map;
        final GeneratedPvpWorkspace workspace;
        final ServerPlayer player;
        final UUID id,botId=UUID.randomUUID();
        final ServerLevel origin;
        final net.minecraft.world.phys.Vec3 originPos;
        final SurvivalSnapshotStore snapshots;
        final MilitaryProfileStore store;
        final MilitaryMatchController controller;
        final TaCZNativeHooks hooks;
        MilitaryBotEntity bot;
        UUID skirmish,firstBot,secondBot;
        int skirmishTicks;
        boolean skirmishPlaced;
        UUID eliminatedBot;
        int eliminatedAt=-1;
        net.minecraft.world.phys.Vec3 startPos;
        int magazine,steps,initialDeaths;
        boolean moved,shot,hit,dead,respawned,registered,closed,duel;
        Trial(GameTestHelper test,ServerLevel level,ArenaDefinition map,java.nio.file.Path root,GeneratedPvpWorkspace workspace)throws IOException{
            this.test=test;this.level=level;this.map=map;this.workspace=workspace;
            player=InventoryTests.connectedPlayer(test,"ReapxrRealCombat");
            id=player.getUUID();origin=player.serverLevel();originPos=player.position();
            player.getInventory().clearContent();player.getInventory().setItem(7,new ItemStack(Items.EMERALD,17));player.getInventory().selected=7;
            snapshots=new SurvivalSnapshotStore(root.resolve("pending"));
            var slots=MinecraftModSlotRegistry.forInstalledMods(Set.of(),Map.of());
            var maps=new ArenaSessionManager(workspace,level.dimension().location().toString(),List.of(map));
            var catalog=ArmoryCatalog.base();
            store=new MilitaryProfileStore(root.resolve("profiles"));
            var progress=new MilitaryProgressService(store,catalog,rank->100,WeaponProgress::proposedCurve);
            var ref=new AtomicReference<MilitaryMatchController>();
            var port=new MinecraftDeathmatchTrialPort(level,maps,ref::get,snapshots,slots,catalog,new DeathmatchTrial.Services(level,map));
            controller=new MilitaryMatchController(port,maps,snapshots,store,progress,catalog,level.dimension().location().toString(),Clock.systemUTC(),new Random(7),2);
            ref.set(controller);
            var binding=new MinecraftTrialCombatBinding(level.getServer(),controller,Clock.systemUTC());
            hooks=new TaCZNativeHooks(s->s==level.getServer()?binding:null);
        }
        void start()throws IOException{
            try{
                controller.recoverBoot();
                hooks.register(NeoForge.EVENT_BUS);registered=true;
                var rules=new ArenaMatch.Rules(ArenaMatch.Variant.INDIVIDUAL,30,12000,100,false,100);
                var settings=new GamesLobby.Settings(MapRotation.Variant.INDIVIDUAL,GamesLobby.Preset.CUSTOM,2,0,
                    BotDifficulty.ELITE,true,rules,Set.of(),false,false,false);
                controller.launch(new GamesLobby.Plan(settings,Set.of(id),List.of(new ArenaMatch.Fighter(id,null,false),
                    new ArenaMatch.Fighter(botId,null,true)),List.of(),false,map.id()));
                bot=(MilitaryBotEntity)level.getEntity(botId);
                if(bot==null)throw new IOException("Missing native bot");
                // The kit is installed when the introduction transitions to RUNNING,
                // not at launch. Never inspect TaCZ ammo before this transition.
                next();
            }catch(IOException|RuntimeException failure){
                try{close();}catch(IOException cleanup){failure.addSuppressed(cleanup);}
                throw failure;
            }
        }
        void next(){
            test.runAfterDelay(1,()->{
                try{
                    controller.tick();steps++;
                    if(controller.faulty()||controller.active().isEmpty())throw new IOException("Unexpected end of combat trial");
                    if(startPos==null){
                        if(controller.active().orElseThrow().phase()!=GameCoordinator.Phase.RUNNING){
                            if(steps>20)throw new IOException("Introduction never completed");
                            next();return;
                        }
                        if(!bot.militaryActive())throw new IOException("Bot did not become active");
                        // Isolate patrol from combat: put opponents on opposite sides
                        // of the existing full-height cover at x = map.min.x + 8.
                        var p=map.spawns().getFirst();
                        bot.moveTo(p.x()+.5,p.y(),p.z()+.5,0,0);
                        bot.getNavigation().stop();
                        if(!player.teleportTo(level,p.x()+7.5,p.y(),p.z()+.5,Set.of(),0,0))
                            throw new IOException("Could not place hidden patrol target");
                        if(bot.hasLineOfSight(player))throw new IOException("Patrol fixture has no cover");
                        startPos=bot.position();
                        magazine=TaCZBotWeapons.ammo(bot).magazine();
                        if(magazine<=0)throw new IOException("Empty initial bot magazine");
                        initialDeaths=controller.hud(id).orElseThrow().view().deaths();
                    }
                    // Only count actual movement after setup and before any duel teleport.
                    if(!duel&&bot.position().distanceToSqr(startPos)>1)moved=true;
                    if(!duel&&steps>=120&&!moved)
                        throw new IOException("Patrol failed: position="+bot.position()+", LOS="+bot.hasLineOfSight(player)
                            +", navigation done="+bot.getNavigation().isDone()+", ammo="+TaCZBotWeapons.ammo(bot)
                            +", draw cooldown="+com.tacz.guns.api.entity.IGunOperator.fromLivingEntity(bot).getSynDrawCoolDown()
                            +", bolt="+com.tacz.guns.api.entity.IGunOperator.fromLivingEntity(bot).getSynIsBolting());
                    // As soon as genuine patrol movement has been proven, exercise an
                    // unobstructed encounter. Do not demand movement while already firing.
                    if(!duel&&moved){
                        var p=map.spawns().getFirst();
                        bot.moveTo(p.x()+.5,p.y(),p.z()+.5,0,0);
                        bot.getNavigation().stop();
                        if(!player.teleportTo(level,p.x()+.5,p.y(),p.z()+4.5,Set.of(),0,0))
                            throw new IOException("Could not place native combat target");
                        magazine=TaCZBotWeapons.ammo(bot).magazine();
                        if(player.isSpectator())throw new IOException("Player died during isolated patrol setup");
                        initialDeaths=controller.hud(id).orElseThrow().view().deaths();
                        duel=true;
                    }
                    if(duel){
                        var view=controller.hud(id).orElseThrow().view();
                        if(TaCZBotWeapons.ammo(bot).magazine()<magazine)shot=true;
                        if(view.health()<view.maxHealth()||view.deaths()>initialDeaths)hit=true;
                        if(view.deaths()>initialDeaths)dead=true;
                        if(dead&&view.health()>0&&!player.isSpectator())respawned=true;
                        if(moved&&shot&&hit&&dead&&respawned){
                            controller.recover();
                            verifyRestored();
                            test.assertTrue(bot.isRemoved(),"Duel left an orphan bot");
                            launchSkirmish();return;
                        }
                    }
                    if(steps>=350){
                        var view=controller.hud(id).orElseThrow().view();
                        throw new IOException("Native gameplay incomplete: moved="+moved+", fired="+shot+", hit="+hit+", died="+dead+", respawned="+respawned
                            +", bot position="+bot.position()+", player position="+player.position()
                            +", distance="+bot.distanceTo(player)+", LOS="+bot.hasLineOfSight(player)
                            +", ammo="+TaCZBotWeapons.ammo(bot)+", player HP="+view.health()+", deaths="+view.deaths()
                            +", spectator="+player.isSpectator()+", navigation done="+bot.getNavigation().isDone());
                    }
                    next();
                }catch(IOException|RuntimeException|AssertionError failure){
                    try{close();}catch(IOException cleanup){failure.addSuppressed(cleanup);}
                    throw new IllegalStateException("Real bot combat at tick "+steps+": "+failure,failure);
                }
            });
        }
        void verifyRestored()throws IOException{
            test.assertTrue(player.serverLevel()==origin&&player.position().distanceToSqr(originPos)<.01
                &&player.getInventory().getItem(7).is(Items.EMERALD)&&player.getInventory().getItem(7).getCount()==17
                &&!snapshots.hasPending(id),"Real combat recovery failed");
        }
        void launchSkirmish()throws IOException{
            firstBot=UUID.randomUUID();secondBot=UUID.randomUUID();
            var rules=new ArenaMatch.Rules(ArenaMatch.Variant.INDIVIDUAL,30,12000,100,false,100);
            var settings=new GamesLobby.Settings(MapRotation.Variant.INDIVIDUAL,GamesLobby.Preset.CUSTOM,3,0,
                BotDifficulty.ELITE,true,rules,Set.of(),false,false,false);
            skirmish=controller.launch(new GamesLobby.Plan(settings,Set.of(id),List.of(
                new ArenaMatch.Fighter(id,null,false),new ArenaMatch.Fighter(firstBot,null,true),
                new ArenaMatch.Fighter(secondBot,null,true)),List.of(),false,map.id()));
            nextSkirmish();
        }
        void nextSkirmish(){
            test.runAfterDelay(1,()->{
                try{
                    controller.tick();skirmishTicks++;
                    if(controller.faulty()||controller.active().isEmpty())throw new IOException("Skirmish terminated");
                    if(!skirmishPlaced&&controller.active().orElseThrow().phase()==GameCoordinator.Phase.RUNNING){
                        var a=(MilitaryBotEntity)level.getEntity(firstBot);
                        var b=(MilitaryBotEntity)level.getEntity(secondBot);
                        if(a==null||b==null||!a.militaryActive()||!b.militaryActive())throw new IOException("Missing skirmish bots");
                        var p=map.spawns().getFirst();
                        a.moveTo(p.x()+.5,p.y(),p.z()+.5,0,0);
                        b.moveTo(p.x()+.5,p.y(),p.z()+4.5,0,0);
                        a.getNavigation().stop();b.getNavigation().stop();
                        if(!player.teleportTo(level,p.x()+7.5,p.y(),p.z()+.5,Set.of(),0,0))
                            throw new IOException("Could not place skirmish observer");
                        if(!a.hasLineOfSight(b)||a.hasLineOfSight(player))throw new IOException("Invalid skirmish fixture");
                        skirmishPlaced=true;
                    }
                    if(skirmishPlaced){
                        var view=controller.hud(id).orElseThrow().view();
                        // Require a genuine bot-vs-bot elimination credited to the
                        // attacker, followed by physical respawn of the victim.
                        for(var entry:view.feed()){
                            if((entry.attacker().equals(firstBot)&&entry.victim().equals(secondBot)
                                ||entry.attacker().equals(secondBot)&&entry.victim().equals(firstBot))
                                &&entry.gun()!=null&&eliminatedBot==null){
                                eliminatedBot=entry.victim();eliminatedAt=skirmishTicks;
                            }
                        }
                        if(eliminatedBot!=null){
                            var victim=eliminatedBot;
                            var attacker=victim.equals(firstBot)?secondBot:firstBot;
                            var row=view.scoreboard().stream().filter(r->r.id().equals(attacker)).findFirst().orElseThrow();
                            var member=controller.physicalRoster(skirmish).stream().filter(m->m.fighter().equals(victim)).findFirst().orElseThrow();
                            var entity=level.getEntity(victim);
                            if(row.kills()>0&&member.active()&&entity instanceof MilitaryBotEntity respawned
                                &&respawned.militaryActive()&&!respawned.isInvisible()&&TaCZBotWeapons.ammo(respawned).magazine()>0){
                                close();verifyRestored();
                                test.assertTrue(level.getEntity(firstBot)==null&&level.getEntity(secondBot)==null,"Skirmish left residual bots");
                                test.succeed();return;
                            }
                        }
                    }
                    // Allow actual retreat/regeneration and reacquisition, but keep
                    // a separate strict deadline for the respawn after a proven kill.
                    if(eliminatedAt<0?skirmishTicks>=600:skirmishTicks-eliminatedAt>=140){
                        var details=new StringJoiner("; ");
                        for(UUID fighter:List.of(firstBot,secondBot)){
                            var nativeEntity=level.getEntity(fighter);
                            var life=controller.physicalRoster(skirmish).stream().filter(m->m.fighter().equals(fighter)).findFirst().orElse(null);
                            if(nativeEntity instanceof MilitaryBotEntity mob)
                                details.add(fighter+" life="+life+" pos="+mob.position()+" active="+mob.militaryActive()
                                    +" invisible="+mob.isInvisible()+" navigationDone="+mob.getNavigation().isDone()
                                    +" ammo="+TaCZBotWeapons.ammo(mob));
                            else details.add(fighter+" missing entity; life="+life);
                        }
                        // GameTest writes the exception into a book with a 1024-character
                        // page limit. Keep the full diagnostics in the server log instead.
                        System.getLogger(DeathmatchGameplayTests.class.getName()).log(System.Logger.Level.ERROR,
                            "Skirmish diagnostics: "+details+", scoreboard="+controller.hud(id).orElseThrow().view().scoreboard());
                        throw new IOException("Skirmish did not complete: placed="+skirmishPlaced+", eliminated="+eliminatedBot
                            +", eliminatedAt="+eliminatedAt+", elapsed="+skirmishTicks+"; see server diagnostics");
                    }
                    nextSkirmish();
                }catch(IOException|RuntimeException|AssertionError failure){
                    try{close();}catch(IOException cleanup){failure.addSuppressed(cleanup);}
                    throw new IllegalStateException("Real bot skirmish at tick "+skirmishTicks+": "+failure,failure);
                }
            });
        }
        void close()throws IOException{
            if(closed)return;closed=true;
            if(registered)NeoForge.EVENT_BUS.unregister(hooks);
            try{if(controller.active().isPresent())controller.recover();}
            finally{try{store.close();}finally{workspace.closeWarmup();}}
        }
    }
}
