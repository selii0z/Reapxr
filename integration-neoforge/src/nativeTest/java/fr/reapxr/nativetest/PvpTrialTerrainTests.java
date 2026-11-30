package fr.reapxr.nativetest;

import fr.reapxr.games.core.PvpTrialMaps;
import java.io.IOException;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("reapxr_native_tests")
@PrefixGameTestTemplate(false)
public final class PvpTrialTerrainTests {
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void dedicatedTrialTerrain(GameTestHelper helper) throws IOException {
        var maps=PvpTrialMaps.definitions();
        var level=helper.getLevel().getServer().getLevel(Level.NETHER);
        helper.assertTrue(level!=null && level!=helper.getLevel(),"Missing disposable GameTest Nether");
        try {
            PvpTrialTerrain.prepare(helper.getLevel(),maps.getFirst());
            helper.fail("Accepted a non-trial dimension");
        } catch (IOException expected) {}
        try {
            PvpTrialTerrain.prepare(level,maps.getFirst());
            helper.fail("Dedicated terrain API accepted the GameTest Nether");
        } catch (IOException expected) {}
        try {
            PvpTrialTerrain.prepareGameTest(helper.getLevel(),maps.getFirst());
            helper.fail("GameTest terrain API accepted the overworld");
        } catch(IOException expected) {}
        for (var map:maps) {
            PvpTrialTerrain.prepareGameTest(level,map);
            for (var spawn:map.spawns()) {
                var p=PvpTrialTerrain.pos(spawn);
                helper.assertTrue(level.getBlockState(p).isAir()&&level.getBlockState(p.above()).isAir()
                        &&!level.getBlockState(p.below()).isAir(),"Obstructed trial spawn");
            }
            for (var chest:map.chests())
                helper.assertTrue(level.getBlockState(PvpTrialTerrain.pos(chest)).is(Blocks.GOLD_BLOCK),"Missing loot marker");
            for (var station:map.stations())
                helper.assertTrue(level.getBlockState(PvpTrialTerrain.pos(station)).is(Blocks.EMERALD_BLOCK),"Missing station marker");
            if(map.id().equals("trial-domination")){
                var min=PvpTrialTerrain.pos(map.bounds().min());
                helper.assertTrue(level.getBlockState(min.offset(22,1,10)).is(Blocks.STONE_BRICKS),"Missing domination wall");
                helper.assertTrue(level.getBlockState(min.offset(15,1,23)).is(Blocks.DARK_OAK_PLANKS),"Missing domination crate");
                for(var zone:map.objectives().values()){
                    var center=PvpTrialTerrain.pos(zone.center());
                    helper.assertTrue(level.getBlockState(center).isAir()&&level.getBlockState(center.above()).isAir()
                        &&level.getBlockState(center.below()).is(Blocks.YELLOW_CONCRETE),"Obstructed domination objective");
                }
            }
            if(map.id().equals("trial-deathmatch")){
                var min=PvpTrialTerrain.pos(map.bounds().min());
                helper.assertTrue(level.getBlockState(min.offset(24,1,24)).is(Blocks.DARK_OAK_PLANKS),"Missing crate cover");
                helper.assertTrue(level.getBlockState(min.offset(31,1,31)).isAir(),"Central courtyard obstructed");
            }
            // Damage a known cell and check that rebuilding restores the exact layout.
            var damaged=PvpTrialTerrain.pos(map.bounds().min());
            level.setBlock(damaged,Blocks.AIR.defaultBlockState(),2);
            try {
                PvpTrialTerrain.verifyGameTest(level,map);
                helper.fail("Accepted damaged terrain");
            } catch (IOException expected) {}
            PvpTrialTerrain.prepareGameTest(level,map);
            PvpTrialTerrain.verifyGameTest(level,map);
        }
        helper.succeed();
    }
}
