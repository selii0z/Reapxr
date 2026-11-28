package fr.reapxr.nativetest;

import fr.reapxr.games.core.PvpTrialMaps;
import fr.reapxr.games.neoforge.MinecraftPvpTrialTerrain;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("reapxr_native_tests")
@PrefixGameTestTemplate(false)
public final class PvpTerrainTests {
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void physicalTrialTerrain(GameTestHelper test) throws IOException {
        var key=ResourceKey.create(Registries.DIMENSION,ResourceLocation.fromNamespaceAndPath("reapxr_native_tests","pvp_trial"));
        var level=test.getLevel().getServer().getLevel(key);
        if(level==null){test.fail("Missing PvP test dimension");return;}
        try {
            MinecraftPvpTrialTerrain.prepare(test.getLevel());
            test.fail("Allowed terrain generation outside the trial dimension");
        } catch(IOException expected) {
            // Expected: the ordinary GameTest world must never be modified.
        }
        MinecraftPvpTrialTerrain.prepare(level);
        var probe=EntityType.ZOMBIE.create(level);
        if(probe==null){test.fail("Could not create spawn probe");return;}
        int count=0;
        try {
            for(var map:PvpTrialMaps.definitions()){
                for(var p:map.spawns()){
                    var id=probe.getUUID();
                    MinecraftPvpTrialTerrain.destination(level,map,Map.of(id,p),id,probe);
                    count++;
                }
                var p=map.spawns().getFirst();
                var pos=new BlockPos(p.x(),p.y(),p.z());
                var id=probe.getUUID();
                try {
                    MinecraftPvpTrialTerrain.destination(level,map,Map.of(id,p),UUID.randomUUID(),probe);
                    test.fail("Accepted another fighter's identity");
                } catch(IOException expected) {}
                level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
                try {
                    MinecraftPvpTrialTerrain.destination(level,map,Map.of(id,p),id,probe);
                    test.fail("Accepted obstructed spawn");
                } catch(IOException expected) {
                } finally {
                    level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
                }
            }
            test.assertTrue(count==228,"Expected 228 physical spawn positions");
        } finally {
            probe.discard();
        }
        test.succeed();
    }
}
