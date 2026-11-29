package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.io.IOException;
import java.util.*;

/** Independent native checks for a deathmatch respawn. The authenticated entity lookup
 * is owned by the trial port. No client coordinates or stale visibility cache. */
final class MinecraftTrialRespawns {
    @FunctionalInterface interface Entities {
        Optional<LivingEntity> entity(UUID fighter,boolean aliveOnly)throws IOException;
    }
    private final ServerLevel level;
    private final ArenaDefinition map;
    private final Map<UUID,ArenaMatch.Fighter> roster;
    private final Entities entities;
    MinecraftTrialRespawns(ServerLevel level,ArenaDefinition map,GamesLobby.Plan plan,Entities entities){
        this.level=Objects.requireNonNull(level);this.map=Objects.requireNonNull(map);
        this.entities=Objects.requireNonNull(entities);
        var members=new HashMap<UUID,ArenaMatch.Fighter>();
        for(var f:plan.arena())if(members.putIfAbsent(f.id(),f)!=null)throw new IllegalArgumentException("Duplicate fighter");
        roster=Map.copyOf(members);
    }
    SafeSpawnSelector.Candidate candidate(UUID fighter,String id,ArenaDefinition.Block spawn)throws IOException{
        if(!level.getServer().isSameThread())throw new IOException("Foreign thread");
        var member=roster.get(fighter);
        var avatar=entities.entity(fighter,false).orElse(null);
        if(member==null||avatar==null||!map.spawns().contains(spawn))
            return new SafeSpawnSelector.Candidate(id,0,true,false,true);
        double x=spawn.x()+.5,y=spawn.y(),z=spawn.z()+.5;
        var target=avatar.getDimensions(Pose.STANDING).makeBoundingBox(x,y,z);
        boolean safe=MinecraftArenaSpawn.safe(level,map.bounds(),avatar,target,x,y,z);
        var point=new Vec3(x,y+1.6,z);
        boolean occupied=false,visible=false;
        double nearest=Double.MAX_VALUE;
        for(var other:roster.values()){
            if(other.id().equals(fighter))continue;
            var e=entities.entity(other.id(),true).orElse(null);
            if(e==null)continue;
            if(e.getBoundingBox().intersects(target.inflate(.5)))occupied=true;
            if(member.side()!=null&&member.side()==other.side())continue;
            double distance=e.position().distanceTo(new Vec3(x,y,z));
            nearest=Math.min(nearest,distance);
            if(distance<=90){
                var eye=e.getEyePosition();
                // Unknown chunk visibility is unsafe, not a reason to grant a spawn.
                if(!loaded(eye,point)||level.clip(new ClipContext(eye,point,ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE,e)).getType()==HitResult.Type.MISS)visible=true;
            }
        }
        return new SafeSpawnSelector.Candidate(id,nearest,visible,safe,occupied);
    }
    private boolean loaded(Vec3 from,Vec3 to){
        int steps=Math.max(1,(int)Math.ceil(from.distanceTo(to)));
        for(int i=0;i<=steps;i++){
            double f=i/(double)steps;
            var p=from.lerp(to,f);
            if(!level.hasChunkAt(BlockPos.containing(p.x,p.y,p.z)))return false;
        }
        return true;
    }
}
