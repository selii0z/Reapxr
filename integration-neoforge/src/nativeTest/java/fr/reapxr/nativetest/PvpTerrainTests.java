package fr.reapxr.nativetest;

import fr.reapxr.games.core.PvpTrialMaps;
import fr.reapxr.games.neoforge.MinecraftPvpTrialTerrain;
import fr.reapxr.games.neoforge.ZombieChunkTickets;
import fr.reapxr.games.zombies.ZombieArenaPlan;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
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
            var chunks=new HashSet<ZombieArenaPlan.Chunk>();
            for(var map:PvpTrialMaps.definitions()){
                var b=map.bounds();
                for(int x=Math.floorDiv(b.min().x(),16);x<=Math.floorDiv(b.max().x(),16);x++)
                    for(int z=Math.floorDiv(b.min().z(),16);z<=Math.floorDiv(b.max().z(),16);z++)
                        chunks.add(new ZombieArenaPlan.Chunk(x,z));
            }
            var owner=UUID.randomUUID();
            var tickets=new ZombieChunkTickets(level);
            if(!tickets.acquire(owner,chunks))throw new IOException("PvP chunk reservation failed");
            int count=0;
            try {
                MinecraftPvpTrialTerrain.prepare(level);
                var probe=EntityType.ZOMBIE.create(level);
                if(probe==null)throw new IOException("Could not create spawn probe");
                try{
                    for(var map:PvpTrialMaps.definitions()){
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
                    }
                }finally{probe.discard();}
            }finally{tickets.release(owner);}
            if(tickets.blocked()||count!=228)throw new IOException("Incomplete PvP terrain check");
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
