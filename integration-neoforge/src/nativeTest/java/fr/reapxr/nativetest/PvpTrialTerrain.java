package fr.reapxr.nativetest;

import fr.reapxr.games.core.ArenaDefinition;
import fr.reapxr.games.core.PvpTrialLayout;
import fr.reapxr.games.core.PvpTrialMaps;
import java.io.IOException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Test-only terrain materializer. Never mount or edit an imported survival world. */
final class PvpTrialTerrain {
    static final ResourceKey<Level> DIMENSION = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath("reapxr_native_tests", "pvp_trial"));
    private PvpTrialTerrain() {}

    static void prepare(ServerLevel level, ArenaDefinition map) throws IOException {
        prepare(level,map,DIMENSION);
    }
    // Vanilla GameTestServer constructs only the three vanilla dimensions. The
    // isolated test runner may use its disposable Nether, never a normal server.
    static void prepareGameTest(ServerLevel level,ArenaDefinition map)throws IOException {
        requireGameTest(level);
        prepare(level,map,Level.NETHER);
    }
    private static void requireGameTest(ServerLevel level)throws IOException {
        if(!(level.getServer() instanceof GameTestServer)||!Level.NETHER.equals(level.dimension()))
            throw new IOException("Not a disposable GameTest Nether");
    }
    private static void prepare(ServerLevel level,ArenaDefinition map,ResourceKey<Level> expectedDimension)throws IOException {
        if (!level.getServer().isSameThread() || !expectedDimension.equals(level.dimension())
                || level.getServer().getLevel(expectedDimension) != level || !level.players().isEmpty())
            throw new IOException("Not an empty dedicated PvP test dimension");
        var layout = new PvpTrialLayout(map); // only exact built-in trial definitions
        var bounds = map.bounds();
        var min = bounds.min();
        var max = bounds.max();
        if (level.isOutsideBuildHeight(pos(min)) || level.isOutsideBuildHeight(pos(max)))
            throw new IOException("Trial outside build height");
        for (int cx = Math.floorDiv(min.x(),16); cx <= Math.floorDiv(max.x(),16); cx++)
            for (int cz = Math.floorDiv(min.z(),16); cz <= Math.floorDiv(max.z(),16); cz++)
                if (level.getChunk(cx,cz) == null) throw new IOException("Trial chunk unavailable");
        // Markers deliberately are inert solid blocks: no vanilla containers, inventory or loot.
        for (int x=min.x(); x<=max.x(); x++)
            for (int z=min.z(); z<=max.z(); z++)
                for (int y=min.y(); y<=max.y(); y++) {
                    var p = new ArenaDefinition.Block(x,y,z);
                    var block = pos(p);
                    var expected = state(layout.cell(p));
                    if (!level.getBlockState(block).equals(expected)) level.setBlock(block,expected,2);
                    if (!level.getBlockState(block).equals(expected))
                        throw new IOException("Trial terrain write refused at " + p);
                }
        verify(level,map,expectedDimension);
    }
    static void verify(ServerLevel level, ArenaDefinition map) throws IOException {
        verify(level,map,DIMENSION);
    }
    static void verifyGameTest(ServerLevel level,ArenaDefinition map)throws IOException {
        requireGameTest(level);
        verify(level,map,Level.NETHER);
    }
    private static void verify(ServerLevel level,ArenaDefinition map,ResourceKey<Level> expectedDimension)throws IOException {
        if (!level.getServer().isSameThread() || !expectedDimension.equals(level.dimension())
                || level.getServer().getLevel(expectedDimension)!=level)
            throw new IOException("Foreign trial dimension");
        var layout=new PvpTrialLayout(map);
        var min=map.bounds().min();var max=map.bounds().max();
        for (int x=min.x();x<=max.x();x++)
            for (int z=min.z();z<=max.z();z++)
                for (int y=min.y();y<=max.y();y++) {
                    var p=new ArenaDefinition.Block(x,y,z);var b=pos(p);
                    if (!level.hasChunkAt(b)||!level.getBlockState(b).equals(state(layout.cell(p))))
                        throw new IOException("Unexpected trial terrain at "+p);
                }
    }
    static BlockPos pos(ArenaDefinition.Block p) { return new BlockPos(p.x(),p.y(),p.z()); }
    static BlockState state(PvpTrialLayout.Cell cell) {
        return switch(cell) {
            case AIR -> Blocks.AIR.defaultBlockState();
            case FLOOR -> Blocks.SMOOTH_STONE.defaultBlockState();
            case WALL -> Blocks.STONE_BRICKS.defaultBlockState();
            case OBJECTIVE -> Blocks.YELLOW_CONCRETE.defaultBlockState();
            case LOOT -> Blocks.GOLD_BLOCK.defaultBlockState();
            case STATION -> Blocks.EMERALD_BLOCK.defaultBlockState();
            case CRATE -> Blocks.DARK_OAK_PLANKS.defaultBlockState();
        };
    }
}
