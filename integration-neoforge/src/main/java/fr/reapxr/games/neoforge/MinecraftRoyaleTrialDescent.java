package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import java.io.IOException;
import java.util.*;

/** Low-altitude, server-authored introductory descent on the flat test map.
 * Includes a short horizontal approach; no aircraft, gliding equipment or player-directed steering yet.
 * Never changes persistent flight permissions or gravity. */
final class MinecraftRoyaleTrialDescent {
    static final int TICKS=30;
    private static final double HEIGHT=5, APPROACH=4;
    @FunctionalInterface interface Entities{LivingEntity resolve(UUID fighter)throws IOException;}
    private final ServerLevel level;
    private final ArenaDefinition map;
    private final Map<UUID,ArenaDefinition.Block> slots;
    private int step;
    MinecraftRoyaleTrialDescent(ServerLevel level,ArenaDefinition map,GamesLobby.Plan plan){
        this.level=level;this.map=map;this.slots=new PvpTrialLayout(map).assign(plan);
    }
    boolean advance(Entities resolver)throws IOException{
        if(!level.getServer().isSameThread())throw new IOException("Foreign descent thread");
        if(step>TICKS)return true;
        double fraction=1-step/(double)TICKS;
        double height=HEIGHT*fraction;
        var avatars=new LinkedHashMap<LivingEntity,BotBrain.Pos>();
        // Validate every destination before any movement this tick.
        for(var entry:slots.entrySet()){
            var e=resolver.resolve(entry.getKey());
            if(e.level()!=level||e.isRemoved()||!e.isAlive()||level.getEntity(entry.getKey())!=e)
                throw new IOException("Lost deployment entity");
            var p=entry.getValue();
            // The authored slots have eleven blocks of spacing. A common approach
            // vector preserves spacing and lands exactly on the original slots.
            double x=p.x()+.5-APPROACH*fraction,y=p.y()+height,z=p.z()+.5;
            var target=e.getDimensions(Pose.STANDING).makeBoundingBox(x,y,z);
            var low=net.minecraft.core.BlockPos.containing(target.minX,target.minY,target.minZ);
            var high=net.minecraft.core.BlockPos.containing(Math.nextDown(target.maxX),Math.nextDown(target.maxY),Math.nextDown(target.maxZ));
            if(!map.bounds().contains(new ArenaDefinition.Block(low.getX(),low.getY(),low.getZ()))
                ||!map.bounds().contains(new ArenaDefinition.Block(high.getX(),high.getY(),high.getZ()))
                ||!level.hasChunkAt(low)||!level.hasChunkAt(high)||!level.noCollision(e,target)||level.containsAnyLiquid(target)
                ||(step==TICKS&&!MinecraftArenaSpawn.safe(level,map.bounds(),e,target,x,y,z)))
                throw new IOException("Obstructed trial descent");
            avatars.put(e,new BotBrain.Pos(x,y,z));
        }
        for(var entry:avatars.entrySet()){
            var e=entry.getKey();var pos=entry.getValue();
            if(e instanceof ServerPlayer player){
                player.stopUsingItem();player.setSprinting(false);
                MinecraftWorldPort.teleport(player,new MinecraftWorldPort.Destination(level,pos.x(),pos.y(),pos.z(),player.getYRot(),player.getXRot()));
            }else{
                e.moveTo(pos.x(),pos.y(),pos.z(),e.getYRot(),e.getXRot());
                if(e.distanceToSqr(pos.x(),pos.y(),pos.z())>.01)throw new IOException("Bot descent refused");
            }
            e.setDeltaMovement(0,0,0);e.fallDistance=0;
        }
        step++;return step>TICKS;
    }
}
