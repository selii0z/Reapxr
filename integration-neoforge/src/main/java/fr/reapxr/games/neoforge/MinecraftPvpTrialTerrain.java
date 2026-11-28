package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.ArenaDefinition;
import fr.reapxr.games.core.GamesLobby;
import fr.reapxr.games.core.PvpTrialLayout;
import fr.reapxr.games.core.PvpTrialMaps;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Dedicated-server fixture candidate. Never mount this over a survival world or a live match.
 * Loot and station blocks are sealed markers until the PvP interaction router is enabled. */
public final class MinecraftPvpTrialTerrain {
    private static final String DIMENSION="reapxr_native_tests:pvp_trial";
    private MinecraftPvpTrialTerrain(){}
    private static void scope(ServerLevel level)throws IOException{
        if(!level.getServer().isSameThread()||!DIMENSION.equals(level.dimension().location().toString()))throw new IOException("Not the disposable PvP trial dimension");
    }
    private static BlockState state(PvpTrialLayout.Cell cell){
        return (switch(cell){
            case AIR->Blocks.AIR;
            case FLOOR->Blocks.SMOOTH_STONE;
            case WALL->Blocks.STONE_BRICKS;
            case OBJECTIVE->Blocks.LIME_CONCRETE;
            case LOOT->Blocks.GOLD_BLOCK;
            case STATION->Blocks.EMERALD_BLOCK;
        }).defaultBlockState();
    }
    /** Call during test bootstrap, before players or a match can enter. No publication on failure. */
    public static void prepare(ServerLevel level)throws IOException{
        scope(level);
        if(!level.players().isEmpty())throw new IOException("Trial dimension occupied");
        for(var map:PvpTrialMaps.definitions())prepareMap(level,map);
    }
    /** Caller holds the selected map chunks and the exclusive workspace reservation. */
    public static void prepareMap(ServerLevel level,ArenaDefinition map)throws IOException{
        scope(level);
        if(!level.players().isEmpty())throw new IOException("Trial dimension occupied");
        if(!PvpTrialMaps.definitions().contains(map))throw new IOException("Foreign trial map");
            var layout=new PvpTrialLayout(map);var b=map.bounds();
            for(int cx=Math.floorDiv(b.min().x(),16);cx<=Math.floorDiv(b.max().x(),16);cx++)
                for(int cz=Math.floorDiv(b.min().z(),16);cz<=Math.floorDiv(b.max().z(),16);cz++)
                    if(level.getChunk(cx,cz)==null)throw new IOException("Trial chunk unavailable");
            for(int x=b.min().x();x<=b.max().x();x++)for(int z=b.min().z();z<=b.max().z();z++)for(int y=b.min().y();y<=b.max().y();y++){
                var pos=new BlockPos(x,y,z);var expected=state(layout.cell(new ArenaDefinition.Block(x,y,z)));
                if(level.isOutsideBuildHeight(pos)||!level.hasChunkAt(pos))throw new IOException("Invalid trial block");
                if(!level.getBlockState(pos).equals(expected))level.setBlockAndUpdate(pos,expected);
                if(!level.getBlockState(pos).equals(expected))throw new IOException("Trial block placement failed: "+pos);
            }
            for(var p:map.spawns()){
                var pos=new BlockPos(p.x(),p.y(),p.z());
                if(!level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),Direction.UP)||!level.isEmptyBlock(pos)||!level.isEmptyBlock(pos.above())||!level.getFluidState(pos).isEmpty()||!level.getFluidState(pos.above()).isEmpty())throw new IOException("Unsafe trial spawn: "+pos);
            }
    }
    public static Map<UUID,ArenaDefinition.Block> assignments(ArenaDefinition map,GamesLobby.Plan plan){
        return new PvpTrialLayout(map).assign(plan);
    }
    /** Caller must verify session ownership and hold chunk tickets. Recheck actual collision before teleport. */
    public static MinecraftWorldPort.Destination destination(ServerLevel level,ArenaDefinition map,Map<UUID,ArenaDefinition.Block> assigned,UUID fighter,LivingEntity entity)throws IOException{
        scope(level);
        if(!PvpTrialMaps.definitions().contains(map)||!fighter.equals(entity.getUUID())||entity.isRemoved()||!entity.isAlive()||entity.getServer()!=level.getServer())throw new IOException("Foreign trial fighter");
        var p=assigned.get(fighter);if(p==null||!map.spawns().contains(p))throw new IOException("Missing trial spawn");
        double x=p.x()+.5,y=p.y(),z=p.z()+.5;
        if(!MinecraftArenaSpawn.safe(level,map.bounds(),entity,entity.getDimensions(Pose.STANDING).makeBoundingBox(x,y,z),x,y,z))throw new IOException("Obstructed trial spawn");
        return new MinecraftWorldPort.Destination(level,x,y,z,0,0);
    }
}
