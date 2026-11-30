package fr.reapxr.nativetest;

import fr.reapxr.games.core.ArenaDefinition.Block;
import fr.reapxr.games.core.ArenaDefinition.Bounds;
import fr.reapxr.games.zombies.ZombieArenaPlan;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

final class TrialZombieTerrain {
    private static final int FLOOR=63;
    private static final BlockPos COUNTER=new BlockPos(7,FLOOR+1,24);
    // The shared trial uses an offset outside all three PvP manifests.
    static ZombieArenaPlan prepareArena(ServerLevel level,int offset) {
        if(!level.getServer().isSameThread()||!level.players().isEmpty()
            ||(!level.dimension().location().toString().equals("reapxr_native_tests:zombie_trial")&&!level.dimension().equals(PvpTrialTerrain.DIMENSION)))
            throw new IllegalStateException("Unsafe Zombies trial dimension");
        room(level,offset,0,15);
        room(level,offset,19,25);
        level.setBlockAndUpdate(counter(offset), Blocks.EMERALD_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(mystery(offset), Blocks.GOLD_BLOCK.defaultBlockState());
        var entries = List.of(at(offset+4, 2), at(offset+6, 2), at(offset+8, 2), at(offset+10, 2));
        var shop = List.of(at(offset+4, 22), at(offset+6, 22), at(offset+8, 22), at(offset+10, 22));
        var spawns = List.of(at(offset+4, 11), at(offset+8, 12), at(offset+11, 11));
        var field = new Bounds(new Block(offset, FLOOR, 0), new Block(offset+15, FLOOR + 5, 15));
        var shelter = new Bounds(new Block(offset, FLOOR, 19), new Block(offset+15, FLOOR + 5, 25));
        return new ZombieArenaPlan(new Bounds(field.min(), shelter.max()), field, shelter, entries, shop, spawns);
    }
    static BlockPos counter(int offset){return COUNTER.offset(offset,0,0);}
    static BlockPos mystery(int offset){return COUNTER.offset(offset-4,0,0);}

    private static Block at(int x, int z) { return new Block(x, FLOOR + 1, z); }

    private static void room(ServerLevel level,int offset, int minZ, int maxZ) {
        for (int x = 0; x <= 15; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                level.setBlockAndUpdate(new BlockPos(x+offset, FLOOR, z), Blocks.SMOOTH_STONE.defaultBlockState());
                level.setBlockAndUpdate(new BlockPos(x+offset, FLOOR + 5, z), Blocks.SEA_LANTERN.defaultBlockState());
                for (int y = FLOOR + 1; y < FLOOR + 5; y++) {
                    var wall = x == 0 || x == 15 || z == minZ || z == maxZ;
                    level.setBlockAndUpdate(new BlockPos(x+offset, y, z), (wall ? Blocks.STONE_BRICKS : Blocks.AIR).defaultBlockState());
                }
            }
        }
    }
}
