package fr.reapxr.nativetest;

import fr.reapxr.games.core.*;
import fr.reapxr.games.neoforge.*;
import com.tacz.guns.api.item.IGun;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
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
public final class RoyaleLifecycleTests {
    @GameTest(template="empty",timeoutTicks=1600)
    public static void royaleLifecycle(GameTestHelper test){
        // Do not share the disposable dimension with the two arena tests.
        test.runAfterDelay(1050,()->{
            var server=test.getLevel().getServer();
            var level=Objects.requireNonNull(server.getLevel(Level.NETHER));
            var map=PvpTrialMaps.definitions().stream().filter(m->m.id().equals("trial-br")).findFirst().orElseThrow();
            var root=server.getWorldPath(LevelResource.ROOT).resolve("reapxr-native-tests").resolve(UUID.randomUUID().toString());
            var workspace=new MultiPvpWorkspace(level,root.resolve("generated"),true);
            try{workspace.warm();}catch(IOException e){throw new UncheckedIOException(e);}
            awaitChunks(test,workspace,map,root,40);
        });
    }
    private static void awaitChunks(GameTestHelper test,MultiPvpWorkspace workspace,ArenaDefinition map,
                                    java.nio.file.Path root,int attempts){
        test.runAfterDelay(10,()->{
            if(!workspace.ready()&&attempts>1){awaitChunks(test,workspace,map,root,attempts-1);return;}
            try{
                if(!workspace.ready())throw new IOException("BR warmup: "+workspace.readiness());
                run(test,workspace,map,root);
                workspace.closeWarmup();test.succeed();
            }catch(IOException|RuntimeException|AssertionError e){
                try{workspace.closeWarmup();}catch(IOException cleanup){e.addSuppressed(cleanup);}
                e.printStackTrace();throw new IllegalStateException("BR native scenario",e);
            }
        });
    }
    private static void run(GameTestHelper test,MultiPvpWorkspace workspace,ArenaDefinition map,java.nio.file.Path root)throws IOException{
        var server=test.getLevel().getServer();var level=Objects.requireNonNull(server.getLevel(Level.NETHER));
        var player=InventoryTests.connectedPlayer(test,"ReapxrRoyale");
        var origin=player.serverLevel();var position=player.position();var mode=player.gameMode.getGameModeForPlayer();
        player.getInventory().clearContent();
        player.getInventory().setItem(7,new ItemStack(Items.EMERALD,9));player.getInventory().selected=7;
        var id=player.getUUID();var snapshots=new SurvivalSnapshotStore(root.resolve("pending"));
        var slots=MinecraftModSlotRegistry.forInstalledMods(Set.of(),Map.of());var dimension=level.dimension().location().toString();
        var maps=new ArenaSessionManager(workspace,dimension,PvpTrialMaps.definitions());var catalog=ArmoryCatalog.base();
        try(var store=new MilitaryProfileStore(root.resolve("profiles"))){
            var progress=new MilitaryProgressService(store,catalog,rank->100,WeaponProgress::proposedCurve);
            var ref=new AtomicReference<MilitaryMatchController>();
            var port=new MinecraftDeathmatchTrialPort(level,maps,ref::get,snapshots,slots,catalog,new DeathmatchTrial.Services(level,maps));
            var controller=new MilitaryMatchController(port,maps,snapshots,store,progress,catalog,dimension,Clock.systemUTC(),new Random(27),2);
            ref.set(controller);controller.recoverBoot();
            var roster=new ArrayList<RoyaleMatch.Fighter>();
            roster.add(new RoyaleMatch.Fighter(id,0,false));
            for(int i=1;i<16;i++)roster.add(new RoyaleMatch.Fighter(UUID.randomUUID(),i,true));
            var settings=new GamesLobby.Settings(MapRotation.Variant.BR,GamesLobby.Preset.CUSTOM,16,1,
                BotDifficulty.NORMAL,true,null,Set.of(),false,false,false);
            var plan=new GamesLobby.Plan(settings,Set.of(id),List.of(),roster,false,map.id());
            try{
                var session=controller.launch(plan);
                test.assertTrue(snapshots.hasPending(id)&&player.serverLevel()==level&&player.getInventory().getItem(7).isEmpty(),"BR entry isolation");
                for(var fighter:roster)if(fighter.bot())
                    test.assertTrue(level.getEntity(fighter.id()) instanceof MilitaryBotEntity mob&&!mob.militaryActive(),"BR bot missing or premature activation");
                controller.tick();controller.tick();
                var hud=controller.hud(id).orElseThrow().view();
                test.assertTrue(hud.mode()==GameCoordinator.Mode.BATTLE_ROYALE&&hud.alive()==16&&hud.teamsAlive()==16&&hud.armor()==100,"BR initial HUD");
                test.assertTrue(hud.gas().isPresent(),"Missing gas");
                var circle=hud.gas().orElseThrow().current();
                test.assertTrue(hud.gas().equals(controller.royaleGas(session)),"Gas projection mismatch");
                var stack=player.getMainHandItem();var gun=IGun.getIGunOrNull(stack);
                test.assertTrue(gun!=null&&gun.getGunId(stack).toString().equals("tacz:glock_17"),"Wrong BR starter");
                for(var fighter:roster)if(fighter.bot()){
                    var bot=(MilitaryBotEntity)level.getEntity(fighter.id());var botGun=IGun.getIGunOrNull(bot.getMainHandItem());
                    test.assertTrue(bot.militaryActive()&&botGun!=null&&botGun.getGunId(bot.getMainHandItem()).toString().equals("tacz:glock_17"),"BR bot kit");
                }
                controller.tick();
                var target=roster.get(1).id();var projectile=UUID.randomUUID();
                var gunId=gun.getGunId(stack).toString();
                test.assertTrue(controller.hit(projectile,id,dimension,target,dimension,gunId,50,false,1)==50,"BR armor damage");
                var member=controller.physicalRoster(session).stream().filter(m->m.fighter().equals(target)).findFirst().orElseThrow();
                test.assertTrue(member.armor()==50&&member.health()==100,"Armor did not absorb damage");
                test.assertTrue(controller.hit(projectile,id,dimension,target,dimension,gunId,50,false,1)==0,"Duplicate BR hit");
                test.assertTrue(controller.hit(UUID.randomUUID(),id,dimension,target,dimension,gunId,150,false,2)==150,"BR elimination");
                test.assertTrue(controller.hud(id).orElseThrow().view().alive()==15,"BR alive count");
                var victim=(MilitaryBotEntity)level.getEntity(target);
                test.assertTrue(!victim.militaryActive()&&victim.isInvisible(),"Eliminated avatar still active");
                var chest=controller.royaleChests(session).stream().sorted(Comparator.comparingInt(ArenaDefinition.Block::x).thenComparingInt(ArenaDefinition.Block::z)).findFirst().orElseThrow();
                var far=map.spawns().stream().max(Comparator.comparingDouble(p->Math.hypot(p.x()-chest.x(),p.z()-chest.z()))).orElseThrow();
                test.assertTrue(player.teleportTo(level,far.x()+.5,far.y(),far.z()+.5,Set.of(),0,0),"Far loot test teleport");
                test.assertTrue(!controller.openRoyaleChest(session,id,chest),"Remote chest accepted");
                test.assertTrue(player.teleportTo(level,chest.x()+.5,chest.y(),chest.z()-1.5,Set.of(),0,0),"Chest test teleport");
                var original=new ArrayList<ItemStack>();for(int i=0;i<36;i++)original.add(player.getInventory().getItem(i).copy());
                for(int i=0;i<36;i++)player.getInventory().setItem(i,new ItemStack(Items.COBBLESTONE,64));
                test.assertTrue(!controller.openRoyaleChest(session,id,chest),"Full inventory consumed chest");
                for(int i=0;i<36;i++)player.getInventory().setItem(i,original.get(i));
                var before=controller.hud(id).orElseThrow().view();
                test.assertTrue(controller.openRoyaleChest(session,id,chest),"Chest loot rejected");
                var after=controller.hud(id).orElseThrow().view();
                test.assertTrue(after.cash()>before.cash()&&after.plates()>before.plates(),"Chest model reward missing");
                int guns=0;for(int i=0;i<36;i++)if(IGun.getIGunOrNull(player.getInventory().getItem(i))!=null)guns++;
                test.assertTrue(guns==2,"Physical chest weapon missing");
                test.assertTrue(!controller.openRoyaleChest(session,id,chest),"Duplicate chest accepted");
                test.assertTrue(controller.hud(id).orElseThrow().view().cash()==after.cash(),"Duplicate cash reward");
                var station=map.stations().stream().findFirst().orElseThrow();
                test.assertTrue(player.teleportTo(level,station.x()+.5,station.y(),station.z()-1.5,Set.of(),0,0),"Station test teleport");
                test.assertTrue(controller.royalePurchase(session,id,station,RoyaleEconomy.Purchase.AMMO),"Ammo purchase refused");
                test.assertTrue(controller.hud(id).orElseThrow().view().cash()==after.cash()-500,"Ammo debit mismatch");
                test.assertTrue(controller.royaleContract(session,id,station,RoyaleEconomy.ContractType.SUPPLY_RUN),"Supply run refused");
                test.assertTrue(!controller.royaleContract(session,id,station,RoyaleEconomy.ContractType.RECON),"Concurrent contract accepted");
                var contract=controller.royaleContractView(session,id).orElseThrow();
                var destination=contract.target().orElseThrow();
                test.assertTrue(!destination.equals(station),"Supply run target is origin");
                test.assertTrue(player.teleportTo(level,destination.x()+.5,destination.y(),destination.z()-1.5,Set.of(),0,0),"Supply run teleport");
                int prior=controller.hud(id).orElseThrow().view().cash();
                controller.tick();
                test.assertTrue(controller.royaleContractView(session,id).isEmpty(),"Supply run not completed");
                var paid=controller.hud(id).orElseThrow().view();
                test.assertTrue(paid.cash()==prior+2000,"Supply run payout mismatch");
                test.assertTrue(controller.royalePurchase(session,id,destination,RoyaleEconomy.Purchase.PLATES),"Plate purchase refused");
                var bought=controller.hud(id).orElseThrow().view();
                test.assertTrue(bought.cash()==paid.cash()-750&&bought.plates()==Math.min(5,paid.plates()+2),"Plate purchase mismatch");
                // Direct trusted adapter probes: the existing core tests exercise
                // drop entitlement and single-claim semantics separately.
                var physicalDrops=new ArrayList<ArenaDefinition.Block>();
                for(var type:RoyaleEconomy.DropType.values()){
                    var drop=new RoyaleMatch.Drop(UUID.randomUUID(),type,type==RoyaleEconomy.DropType.LOADOUT?OptionalInt.of(0):OptionalInt.empty());
                    var location=port.royalePlaceDrop(session,drop).orElseThrow();
                    test.assertTrue(port.royalePlaceDrop(session,drop).orElseThrow().equals(location),"Drop replay moved marker");
                    test.assertTrue(!physicalDrops.contains(location),"Overlapping drops");physicalDrops.add(location);
                    var block=new net.minecraft.core.BlockPos(location.x(),location.y(),location.z());
                    test.assertTrue(!level.getBlockState(block).isAir(),"Missing physical drop marker");
                }
                var kit=new MatchLoadouts.Kit("Test class",List.of(new MilitaryArmory.GunChoice("tacz:glock_17",List.of())),
                    Optional.empty(),Optional.empty(),Optional.empty(),Set.of(),false,false);
                var reward=new RoyaleInteractions.ClassReward(kit);
                test.assertTrue(port.royaleCanDeliver(session,id,reward),"Class stage refused");
                port.royaleDeliver(session,id,reward);
                int equipped=0;for(int i=0;i<36;i++)if(IGun.getIGunOrNull(player.getInventory().getItem(i))!=null)equipped++;
                test.assertTrue(equipped==1,"Class did not replace previous weapons");
                // Full BR victory, offline handoff and buyback remain separate tests.
                controller.recover();
                test.assertTrue(controller.active().isEmpty()&&controller.available()&&maps.idle(),"BR session not released");
                test.assertTrue(player.serverLevel()==origin&&player.position().distanceToSqr(position)<.01&&player.gameMode.getGameModeForPlayer()==mode,"BR survival position/mode");
                test.assertTrue(player.getInventory().selected==7&&player.getInventory().getItem(7).is(Items.EMERALD)&&player.getInventory().getItem(7).getCount()==9&&!snapshots.hasPending(id),"BR survival inventory");
                for(var fighter:roster)if(fighter.bot())test.assertTrue(level.getEntity(fighter.id())==null,"Residual BR bot");
                for(var p:physicalDrops)test.assertTrue(level.getBlockState(new net.minecraft.core.BlockPos(p.x(),p.y(),p.z())).isAir(),"Residual BR drop");
                // Second round: squads, a downed ally, interrupted revive, then a completed revive.
                var duo=new ArrayList<RoyaleMatch.Fighter>();
                duo.add(new RoyaleMatch.Fighter(id,0,false));
                for(int i=1;i<16;i++)duo.add(new RoyaleMatch.Fighter(UUID.randomUUID(),i/2,true));
                var duoSettings=new GamesLobby.Settings(MapRotation.Variant.BR,GamesLobby.Preset.CUSTOM,16,2,
                    BotDifficulty.NORMAL,true,null,Set.of(),false,false,false);
                var second=controller.launch(new GamesLobby.Plan(duoSettings,Set.of(id),List.of(),duo,false,map.id()));
                controller.tick();controller.tick();
                var gas=controller.royaleGas(second).orElseThrow().current();
                var safe=map.spawns().stream().min(Comparator.comparingDouble(p->gas.center().distance(new GasZone.Position(p.x()+.5,p.z()+.5)))).orElseThrow();
                var friend=duo.get(1).id();var enemy=duo.get(2).id();
                var allyBot=(MilitaryBotEntity)level.getEntity(friend);
                var enemyBot=(MilitaryBotEntity)level.getEntity(enemy);
                test.assertTrue(player.teleportTo(level,safe.x()+.5,safe.y(),safe.z()+.5,Set.of(),0,0),"Duo safe teleport");
                allyBot.moveTo(safe.x()+1.5,safe.y(),safe.z()+.5,0,0);
                enemyBot.moveTo(safe.x()+5.5,safe.y(),safe.z()+.5,0,0);
                controller.tick();
                test.assertTrue(controller.hit(UUID.randomUUID(),enemy,dimension,friend,dimension,"tacz:glock_17",200,false,3)==200,"Duo knockdown");
                test.assertTrue(controller.physicalRoster(second).stream().anyMatch(v->v.fighter().equals(friend)&&v.life()==BotBrain.Life.DOWNED),"Ally not downed");
                test.assertTrue(!controller.royaleRevive(second,id,enemy),"Enemy revive accepted");
                test.assertTrue(controller.royaleRevive(second,id,friend),"Ally revive refused");
                allyBot.moveTo(safe.x()+5.5,safe.y(),safe.z()+.5,0,0);controller.tick();
                test.assertTrue(!controller.royaleBusy(second,id),"Out of reach revive not canceled");
                allyBot.moveTo(safe.x()+1.5,safe.y(),safe.z()+.5,0,0);controller.tick();
                test.assertTrue(controller.royaleRevive(second,id,friend),"Revive retry refused");
                for(int i=0;i<100;i++)controller.tick();
                test.assertTrue(controller.physicalRoster(second).stream().anyMatch(v->v.fighter().equals(friend)&&v.life()==BotBrain.Life.ALIVE),"Ally revive not completed");
                test.assertTrue(controller.hit(UUID.randomUUID(),enemy,dimension,friend,dimension,"tacz:glock_17",200,false,4)>0,"Second knockdown failed");
                test.assertTrue(controller.hit(UUID.randomUUID(),enemy,dimension,friend,dimension,"tacz:glock_17",100,false,5)==100,"Downed fighter not targetable");
                test.assertTrue(controller.physicalRoster(second).stream().anyMatch(v->v.fighter().equals(friend)&&v.life()==BotBrain.Life.INACTIVE),"Downed fighter not eliminated");
                var firstStation=map.stations().stream().min(Comparator.comparingDouble(p->gas.center().distance(new GasZone.Position(p.x()+.5,p.z()+.5)))).orElseThrow();
                test.assertTrue(player.teleportTo(level,firstStation.x()+.5,firstStation.y(),firstStation.z()-1.5,Set.of(),0,0),"Buyback station teleport");
                test.assertTrue(!controller.royaleBuyback(second,id,firstStation,friend),"Buyback without funds");
                test.assertTrue(controller.royaleContract(second,id,firstStation,RoyaleEconomy.ContractType.RECON),"Buyback recon contract");
                for(int i=0;i<200;i++)controller.tick();
                test.assertTrue(controller.royaleContractView(second,id).isEmpty(),"Buyback recon not completed");
                var otherStation=map.stations().stream().filter(p->!p.equals(firstStation)).findFirst().orElseThrow();
                test.assertTrue(player.teleportTo(level,otherStation.x()+.5,otherStation.y(),otherStation.z()-1.5,Set.of(),0,0),"Second station teleport");
                test.assertTrue(controller.royaleContract(second,id,otherStation,RoyaleEconomy.ContractType.SUPPLY_RUN),"Buyback supply run");
                test.assertTrue(player.teleportTo(level,firstStation.x()+.5,firstStation.y(),firstStation.z()-1.5,Set.of(),0,0),"Return station teleport");
                controller.tick();
                var cash=controller.hud(id).orElseThrow().view().cash();
                test.assertTrue(cash==4500,"Buyback contract funding mismatch");
                test.assertTrue(!controller.royaleBuyback(second,id,firstStation,enemy),"Enemy buyback accepted");
                test.assertTrue(controller.royaleBuyback(second,id,firstStation,friend),"Allied buyback refused");
                test.assertTrue(controller.hud(id).orElseThrow().view().cash()==cash-4000,"Buyback debit mismatch");
                test.assertTrue(allyBot.militaryActive()&&!allyBot.isInvisible(),"Returned ally inactive");
                test.assertTrue(controller.physicalRoster(second).stream().anyMatch(v->v.fighter().equals(friend)&&v.life()==BotBrain.Life.ALIVE&&v.health()==100&&v.armor()==100),"Buyback life mismatch");
                test.assertTrue(controller.royaleGas(second).orElseThrow().current().contains(new GasZone.Position(allyBot.getX(),allyBot.getZ())),"Buyback outside gas");
                test.assertTrue(!controller.royaleBuyback(second,id,firstStation,friend),"Duplicate buyback accepted");
                controller.recover();
                test.assertTrue(!snapshots.hasPending(id)&&player.getInventory().getItem(7).is(Items.EMERALD),"Duo recovery failed");
                // Two registered humans; simulate logout by moving the absent human
                // out of the arena before the next controller tick, then admit login.
                var partner=InventoryTests.connectedPlayer(test,"ReapxrBRPartner");
                var partnerOrigin=partner.serverLevel();var partnerPos=partner.position();
                var partnerId=partner.getUUID();
                partner.getInventory().clearContent();partner.getInventory().setItem(6,new ItemStack(Items.DIAMOND,3));
                var team=new ArrayList<RoyaleMatch.Fighter>();
                team.add(new RoyaleMatch.Fighter(id,0,false));team.add(new RoyaleMatch.Fighter(partnerId,0,false));
                for(int i=2;i<16;i++)team.add(new RoyaleMatch.Fighter(UUID.randomUUID(),i/2,true));
                var third=controller.launch(new GamesLobby.Plan(duoSettings,Set.of(id,partnerId),List.of(),team,false,map.id()));
                controller.tick();controller.tick();
                var startPos=partner.position();
                var temporary=new ArrayList<ItemStack>();
                for(int i=0;i<partner.getInventory().getContainerSize();i++)temporary.add(partner.getInventory().getItem(i).copy());
                port.captureRoyaleDisconnect(partner);controller.disconnect(partnerId);
                test.assertTrue(partner.teleportTo(partnerOrigin,partnerPos.x,partnerPos.y,partnerPos.z,Set.of(),0,0),"Simulated logout teleport");
                controller.tick();
                var lease=controller.physicalRoster(third).stream().filter(m->m.fighter().equals(partnerId)&&m.kind()==PhysicalMatchFrame.Kind.BODY).findFirst().orElseThrow();
                test.assertTrue(level.getEntity(lease.entity()) instanceof MilitaryBotEntity body&&MinecraftRoyaleBodies.isBody(body),"Offline body missing");
                test.assertTrue(port.physicalRoyaleBodyOwner(third,lease.entity()).filter(partnerId::equals).isPresent(),"Body routing proof missing");
                var attacker=team.get(2).id();
                test.assertTrue(controller.hitPhysical(UUID.randomUUID(),attacker,dimension,lease.entity(),dimension,true,"tacz:glock_17",125,false,6)==125,"Offline body damage rejected");
                test.assertTrue(controller.physicalRoster(third).stream().anyMatch(m->m.fighter().equals(partnerId)&&m.health()==75&&m.armor()==0),"Offline damage state mismatch");
                test.assertTrue(controller.login(partnerId)==ServerMatchLifecycle.LoginDisposition.RESUMED,"Offline handoff rejected");
                test.assertTrue(level.getEntity(lease.entity())==null&&partner.serverLevel()==level&&partner.position().distanceToSqr(startPos)<.01,"Body handoff not consumed");
                test.assertTrue(Math.abs(partner.getHealth()-15)<.1,"Resume health mismatch");
                for(int i=0;i<temporary.size();i++)test.assertTrue(ItemStack.matches(partner.getInventory().getItem(i),temporary.get(i)),"Temporary inventory changed");
                controller.recover();
                test.assertTrue(!snapshots.hasPending(id)&&!snapshots.hasPending(partnerId)&&partner.getInventory().getItem(6).is(Items.DIAMOND),"Two-player survival recovery failed");
                port.enableAerialTrial();
                var fourth=controller.launch(plan);
                var ground=player.getY();var landingX=player.getX();
                controller.tick();
                test.assertTrue(player.getY()==ground+5&&Math.abs(player.getX()-(landingX-4))<.01&&controller.active().orElseThrow().phase()==GameCoordinator.Phase.INTRO,"Descent did not start");
                test.assertTrue(!controller.shot(id,dimension,"tacz:glock_17"),"Combat during descent");
                for(var fighter:roster)if(fighter.bot())
                    test.assertTrue(level.getEntity(fighter.id()) instanceof MilitaryBotEntity mob&&!mob.militaryActive()&&mob.getY()==ground+5,"Bot descent missing");
                for(int i=0;i<30;i++)controller.tick();
                test.assertTrue(Math.abs(player.getY()-ground)<.01&&Math.abs(player.getX()-landingX)<.01&&controller.active().orElseThrow().phase()==GameCoordinator.Phase.INTRO,"Descent landing failed");
                controller.tick();
                test.assertTrue(controller.active().orElseThrow().phase()==GameCoordinator.Phase.RUNNING,"Combat not activated after landing");
                controller.recover();
                test.assertTrue(!snapshots.hasPending(id)&&player.getInventory().getItem(7).is(Items.EMERALD),"Descent recovery failed");
                var interrupted=controller.launch(plan);
                controller.tick();
                controller.recover();
                test.assertTrue(player.serverLevel()==origin&&player.position().distanceToSqr(position)<.01&&!snapshots.hasPending(id),"Mid-air recovery failed");
                var sixtyRoster=new ArrayList<RoyaleMatch.Fighter>();
                sixtyRoster.add(new RoyaleMatch.Fighter(id,0,false));
                for(int i=1;i<60;i++)sixtyRoster.add(new RoyaleMatch.Fighter(UUID.randomUUID(),i/4,true));
                var sixtySettings=GamesLobby.Settings.quick(MapRotation.Variant.BR);
                var sixtySession=controller.launch(new GamesLobby.Plan(sixtySettings,Set.of(id),List.of(),sixtyRoster,false,map.id()));
                for(int i=0;i<32;i++)controller.tick();
                var sixtyHud=controller.hud(id).orElseThrow().view();
                test.assertTrue(sixtyHud.alive()==60&&sixtyHud.teamsAlive()==15,"BR60 initial roster");
                test.assertTrue(controller.physicalRoster(sixtySession).size()==60,"BR60 physical roster");
                for(var fighter:sixtyRoster)if(fighter.bot())
                    test.assertTrue(level.getEntity(fighter.id()) instanceof MilitaryBotEntity mob&&mob.militaryActive()
                        &&IGun.getIGunOrNull(mob.getMainHandItem())!=null,"BR60 bot not equipped");
                for(int i=0;i<5;i++)controller.tick();
                controller.recover();
                for(var fighter:sixtyRoster)if(fighter.bot())test.assertTrue(level.getEntity(fighter.id())==null,"BR60 residual bot");
                test.assertTrue(!snapshots.hasPending(id)&&player.getInventory().getItem(7).is(Items.EMERALD),"BR60 inventory restoration");
                // Exercise the same authenticated runtime/network path as the GUI.
                var parties=new PartyRegistry();
                var lobby=new GamesLobby(parties,catalog,()->new GamesLobby.Policy(Set.of(GameCoordinator.Mode.BATTLE_ROYALE,GameCoordinator.Mode.DOMINATION,GameCoordinator.Mode.MATCH_A_MORT),100,100),
                    controller::catalog,p->server.getPlayerList().getPlayer(p)!=null,controller::available,
                    p->controller.launch(new GamesLobby.Plan(p.settings(),p.humans(),p.arena(),p.royale(),false,p.mapId())));
                var runtime=new MilitaryRuntimeBinding(controller,new GamesNetwork(lobby,controller::active,controller));
                runtime.start();
                var listener=player.connection;
                test.assertTrue(runtime.login(id,listener)==ServerMatchLifecycle.LoginDisposition.NORMAL,"Menu login rejected");
                var state=new GamesNetwork.ClientState();
                var open=GamesWire.encodeRequest(new GamesWire.Open());
                test.assertTrue(runtime.receive(id,new Object(),open).isEmpty(),"Foreign listener admitted");
                state.accept(runtime.receive(id,listener,open).orElseThrow());
                var draft=state.lobby().orElseThrow().draft();
                var configure=new GamesWire.Configure(draft.token(),draft.revision(),GamesLobby.Settings.quick(MapRotation.Variant.BR));
                state.accept(runtime.receive(id,listener,GamesWire.encodeRequest(configure)).orElseThrow());
                var ready=state.lobby().orElseThrow();test.assertTrue(ready.canLaunch(),"Menu BR60 unavailable");
                draft=ready.draft();
                state.accept(runtime.receive(id,listener,GamesWire.encodeRequest(new GamesWire.Launch(draft.token(),draft.revision(),map.id()))).orElseThrow());
                var menuSession=state.started().orElseThrow();
                for(int i=0;i<35;i++)runtime.tick();
                for(var packet:runtime.hud(id,listener))state.accept(packet);
                test.assertTrue(state.hud().orElseThrow().session().equals(menuSession)&&state.hud().orElseThrow().view().alive()==60,"Menu HUD missing");
                test.assertTrue(state.tactical().isPresent(),"Menu tactical update missing");
                runtime.recover();
                for(int i=0;i<5;i++)runtime.tick();
                for(var packet:runtime.hud(id,listener))state.accept(packet);
                test.assertTrue(state.hud().isEmpty()&&state.tactical().isEmpty(),"Menu HUD not cleared");
                for(int i=0;i<20;i++)runtime.tick();
                for(var variantToTest:List.of(MapRotation.Variant.DOMINATION,MapRotation.Variant.INDIVIDUAL,MapRotation.Variant.BR)){
                    state.accept(runtime.receive(id,listener,open).orElseThrow());
                    var d=state.lobby().orElseThrow().draft();
                    state.accept(runtime.receive(id,listener,GamesWire.encodeRequest(new GamesWire.Configure(d.token(),d.revision(),GamesLobby.Settings.quick(variantToTest)))).orElseThrow());
                    d=state.lobby().orElseThrow().draft();
                    if(d.settings().teamMatch()){
                        state.accept(runtime.receive(id,listener,GamesWire.encodeRequest(new GamesWire.ChooseSide(d.token(),d.revision(),ArenaMatch.Side.BLUE))).orElseThrow());
                        d=state.lobby().orElseThrow().draft();
                    }
                    var selected=PvpTrialMaps.definitions().stream().filter(m->m.variants().contains(variantToTest)).findFirst().orElseThrow();
                    test.assertTrue(state.lobby().orElseThrow().canLaunch(),"Map switch lobby unavailable "+variantToTest);
                    state.accept(runtime.receive(id,listener,GamesWire.encodeRequest(new GamesWire.Launch(d.token(),d.revision(),selected.id()))).orElseThrow());
                    var switched=state.started().orElseThrow();
                    for(int i=0;i<35;i++)runtime.tick();
                    for(var packet:runtime.hud(id,listener))state.accept(packet);
                    test.assertTrue(maps.active().orElseThrow().map().equals(selected)&&state.hud().orElseThrow().session().equals(switched),"Wrong switched map");
                    test.assertTrue(selected.bounds().contains(new ArenaDefinition.Block(player.blockPosition().getX(),player.blockPosition().getY(),player.blockPosition().getZ())),"Player outside switched map");
                    var bots=controller.physicalRoster(switched).stream().filter(m->m.kind()==PhysicalMatchFrame.Kind.BOT).map(PhysicalMatchFrame.Member::entity).toList();
                    runtime.recover();
                    for(int i=0;i<25;i++)runtime.tick();
                    for(var packet:runtime.hud(id,listener))state.accept(packet);
                    test.assertTrue(state.hud().isEmpty()&&maps.idle()&&controller.available(),"Map switch cleanup");
                    test.assertTrue(player.serverLevel()==origin&&player.getInventory().getItem(7).is(Items.EMERALD)&&!snapshots.hasPending(id),"Map switch survival restore");
                    for(var bot:bots)test.assertTrue(level.getEntity(bot)==null,"Map switch residual bot");
                }
                // Use both registered physical humans and the new group protocol.
                var partnerListener=partner.connection;
                test.assertTrue(runtime.login(partnerId,partnerListener)==ServerMatchLifecycle.LoginDisposition.NORMAL,"Partner group login");
                var partnerState=new GamesNetwork.ClientState();
                partnerState.accept(runtime.receive(partnerId,partnerListener,open).orElseThrow());
                state.accept(runtime.receive(id,listener,GamesWire.encodeRequest(new GamesWire.GroupRequest(GamesWire.GroupAction.OPEN,null))).orElseThrow());
                var group=state.group().orElseThrow();
                state.accept(runtime.receive(id,listener,GamesWire.encodeRequest(new GamesWire.GroupRequest(GamesWire.GroupAction.INVITE,partnerId))).orElseThrow());
                partnerState.accept(runtime.receive(partnerId,partnerListener,GamesWire.encodeRequest(new GamesWire.GroupRequest(GamesWire.GroupAction.OPEN,null))).orElseThrow());
                test.assertTrue(group.party().equals(partnerState.group().orElseThrow().invitedParty()),"Partner invitation missing");
                partnerState.accept(runtime.receive(partnerId,partnerListener,GamesWire.encodeRequest(new GamesWire.GroupRequest(GamesWire.GroupAction.ACCEPT,group.party()))).orElseThrow());
                test.assertTrue(partnerState.group().orElseThrow().members().equals(List.of(id,partnerId)),"Group roster mismatch");
                state.accept(runtime.receive(id,listener,open).orElseThrow());
                var duoDraft=state.lobby().orElseThrow().draft();
                var duoQuick=new GamesLobby.Settings(MapRotation.Variant.BR,GamesLobby.Preset.CUSTOM,60,2,
                    BotDifficulty.NORMAL,true,null,Set.of(),true,true,true);
                state.accept(runtime.receive(id,listener,GamesWire.encodeRequest(new GamesWire.Configure(duoDraft.token(),duoDraft.revision(),duoQuick))).orElseThrow());
                duoDraft=state.lobby().orElseThrow().draft();
                test.assertTrue(state.lobby().orElseThrow().canLaunch(),"Grouped BR60 not launchable");
                state.accept(runtime.receive(id,listener,GamesWire.encodeRequest(new GamesWire.Launch(duoDraft.token(),duoDraft.revision(),map.id()))).orElseThrow());
                for(int i=0;i<35;i++)runtime.tick();
                for(var packet:runtime.hud(id,listener))state.accept(packet);
                for(var packet:runtime.hud(partnerId,partnerListener))partnerState.accept(packet);
                var grouped=state.hud().orElseThrow().view();
                test.assertTrue(grouped.alive()==60&&grouped.teamsAlive()==30&&grouped.allies().stream().anyMatch(a->a.id().equals(partnerId)),"BR60 duo HUD");
                test.assertTrue(partnerState.hud().orElseThrow().view().allies().stream().anyMatch(a->a.id().equals(id)),"Partner HUD missing ally");
                runtime.recover();
                test.assertTrue(player.serverLevel()==origin&&partner.serverLevel()==partnerOrigin&&!snapshots.hasPending(partnerId)
                    &&partner.getInventory().getItem(6).is(Items.DIAMOND),"Group recovery failed");
                runtime.stop();
                test.assertTrue(!snapshots.hasPending(id),"Menu recovery pending");
            }catch(IOException|RuntimeException|AssertionError e){
                if(controller.active().isPresent())try{controller.recover();}catch(IOException|RuntimeException cleanup){e.addSuppressed(cleanup);}
                throw e;
            }
        }
    }
}
