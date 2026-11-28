package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.ArenaDefinition.Block;
import fr.reapxr.games.core.ArenaDefinition.Bounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

final class MinecraftArenaSpawn {
    private MinecraftArenaSpawn() {}

    static boolean safe(ServerLevel level, Bounds bounds, Entity entity, AABB target,
                        double x, double y, double z) {
        BlockPos floor = BlockPos.containing(x, y, z).below();
        BlockPos min = BlockPos.containing(target.minX, target.minY, target.minZ);
        BlockPos max = BlockPos.containing(Math.nextDown(target.maxX), Math.nextDown(target.maxY),
                Math.nextDown(target.maxZ));
        if (!inside(level, bounds, floor) || !inside(level, bounds, min)
                || !inside(level, bounds, max)) return false;
        // Check the other corners as well, for boxes straddling two chunk boundaries.
        if (!level.hasChunkAt(new BlockPos(min.getX(), min.getY(), max.getZ()))
                || !level.hasChunkAt(new BlockPos(max.getX(), min.getY(), min.getZ()))) return false;
        return level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)
                && level.noCollision(entity, target)
                && !level.containsAnyLiquid(target);
    }

    private static boolean inside(ServerLevel level, Bounds bounds, BlockPos pos) {
        return bounds.contains(new Block(pos.getX(), pos.getY(), pos.getZ()))
                && !level.isOutsideBuildHeight(pos)
                && level.hasChunkAt(pos);
    }
}
