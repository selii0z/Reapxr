package fr.reapxr.nativetest;

import fr.reapxr.games.core.PvpTrialMaps;
import fr.reapxr.games.core.ArenaSessionManager;
import fr.reapxr.games.core.GameCoordinator;
import fr.reapxr.games.core.MapRotation;
import fr.reapxr.games.neoforge.MinecraftPvpTrialTerrain;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import java.util.Set;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Opt-in dedicated server smoke test. Vanilla GameTestServer creates only its overworld. */
public final class PvpTerrainTests {
    private static final Path RESULT=Path.of("pvp-terrain-pass.txt");

    void register(){NeoForge.EVENT_BUS.addListener(this::started);}

    private void started(ServerStartedEvent event){
        var server=event.getServer();
        try {
            Files.deleteIfExists(RESULT);
            var key=ResourceKey.create(Registries.DIMENSION,ResourceLocation.fromNamespaceAndPath("reapxr_native_tests","pvp_trial"));
            var level=server.getLevel(key);
            if(level==null)throw new IOException("Missing PvP test dimension");
            rejects(()->MinecraftPvpTrialTerrain.prepare(server.overworld()),"Allowed generation outside the test dimension");
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,server);
            var workspace=new PvpTrialWorkspace(level);
            var manager=new ArenaSessionManager(workspace,level.dimension().location().toString(),PvpTrialMaps.definitions());
            if(manager.catalog().stream().anyMatch(MapRotation.Arena::available))throw new IOException("Maps published before boot cleanup");
            manager.cleanupOrphans();
            if(manager.catalog().stream().filter(MapRotation.Arena::available).count()!=3||!workspace.idle())throw new IOException("Boot recovery incomplete");
            var human=UUID.randomUUID();
            int count=0,mounts=0;
            for(var map:PvpTrialMaps.definitions()){
                var variant=map.variants().contains(MapRotation.Variant.BR)?MapRotation.Variant.BR:map.variants().contains(MapRotation.Variant.DOMINATION)?MapRotation.Variant.DOMINATION:MapRotation.Variant.TEAM;
                var mode=switch(variant){
                    case BR->GameCoordinator.Mode.BATTLE_ROYALE;
                    case DOMINATION,GRANDE_DOMINATION->GameCoordinator.Mode.DOMINATION;
                    case TEAM,INDIVIDUAL->GameCoordinator.Mode.MATCH_A_MORT;
                    case ZOMBIES->throw new IllegalArgumentException("Not a PvP mode");
                };
                var session=new GameCoordinator.Session(UUID.randomUUID(),mode,Set.of(human),GameCoordinator.Phase.PREPARING);
                var dimension=level.dimension().location().toString();
                if(manager.allowsEntry(dimension,human))throw new IOException("Entry before reservation");
                var mounted=manager.prepare(session,variant,variant==MapRotation.Variant.BR?16:2,Set.of(),new Random(7),map.id());
                if(!mounted.map().equals(map)||!manager.allowsEntry(dimension,human)||manager.allowsEntry(dimension,UUID.randomUUID()))throw new IOException("Wrong reservation");
                manager.start(session.id());
                var probe=EntityType.ZOMBIE.create(level);
                if(probe==null)throw new IOException("Could not create spawn probe");
                try{
                    for(var p:map.spawns()){
                        var id=probe.getUUID();
                        MinecraftPvpTrialTerrain.destination(level,map,Map.of(id,p),id,probe);
                        count++;
                    }
                    var p=map.spawns().getFirst();
                    var pos=new BlockPos(p.x(),p.y(),p.z());
                    var id=probe.getUUID();
                    rejects(()->MinecraftPvpTrialTerrain.destination(level,map,Map.of(id,p),UUID.randomUUID(),probe),"Accepted another fighter's identity");
                    level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
                    try{
                        rejects(()->MinecraftPvpTrialTerrain.destination(level,map,Map.of(id,p),id,probe),"Accepted obstructed spawn");
                    }finally{level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());}
                    PvpFighterTests.exercise(level,manager,session,map,variant,human);
                    // Register a real native entity and verify that the workspace removes it
                    // before releasing the selected map and its chunk tickets.
                    probe.setPos(p.x()+.5,p.y(),p.z()+.5);probe.setNoAi(true);
                    if(!level.addFreshEntity(probe))throw new IOException("Could not insert arena entity");
                    manager.freeze(session.id());manager.releasePlayer(session.id(),human);
                    manager.cleanup(session.id());
                    if(!probe.isRemoved()||!workspace.idle()||!manager.idle()||manager.allowsEntry(dimension,human))throw new IOException("Arena cleanup not confirmed");
                    mounts++;
                }finally{
                    if(!probe.isRemoved())probe.discard();
                    if(!manager.idle())manager.cleanup(session.id());
                }
            }
            if(count!=228||mounts!=3)throw new IOException("Incomplete PvP terrain check");
            Files.writeString(RESULT,"PASS: 228 physical spawn positions");
            System.getLogger("REAPXR/PvP").log(System.Logger.Level.INFO,"PASS: 228 physical spawn positions");
        }catch(IOException|RuntimeException ex){
            throw new IllegalStateException("PvP dedicated server smoke failed",ex);
        }finally{
            server.halt(false);
        }
    }

    @FunctionalInterface private interface Check{void run()throws IOException;}
    private static void rejects(Check check,String failure)throws IOException{
        try{check.run();}catch(IOException expected){return;}
        throw new IOException(failure);
    }
}
