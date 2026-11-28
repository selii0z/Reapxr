package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.GameType;
import java.io.IOException;
import java.util.*;

/** Native candidate for the central session port. The persistent survival snapshot owns game-mode restoration. */
public final class MinecraftHumanLife {
    public interface Authority {
        boolean authorized(UUID session,ServerPlayer player)throws IOException;
        /** Cancel weapon use, reload, sprint and other actions when leaving FIGHTING. Must be idempotent. */
        void suspendCombat(ServerPlayer player)throws IOException;
        /** Recheck occupancy, enemies, line of sight and all other map-specific hazards immediately before placement. */
        default boolean safeRespawn(UUID session,ServerPlayer player,ArenaDefinition.Block spawn)throws IOException{return false;}
    }
    private final ServerLevel level;private final ArenaDefinition map;private final UUID session;private final MilitaryMatchController controller;private final Authority authority;
    public MinecraftHumanLife(ServerLevel level,ArenaDefinition map,UUID session,MilitaryMatchController controller,Authority authority){this.level=Objects.requireNonNull(level);this.map=Objects.requireNonNull(map);this.session=Objects.requireNonNull(session);this.controller=Objects.requireNonNull(controller);this.authority=Objects.requireNonNull(authority);}
    private boolean valid(ServerPlayer p)throws IOException{return p.serverLevel()==level&&level.getServer().getPlayerList().getPlayer(p.getUUID())==p&&p.isAlive()&&PhysicalMatchFrame.inside(map.bounds(),new BotBrain.Pos(p.getX(),p.getY(),p.getZ()))&&authority.authorized(session,p);}
    public void project(HumanLifeProjection life)throws IOException{
        if(!session.equals(life.session()))throw new IOException("Foreign life projection");
        var p=level.getServer().getPlayerList().getPlayer(life.fighter());
        if(p==null||!valid(p))throw new IOException("Human projection outside authorized arena");
        if(!controller.humanLife(session,p.getUUID(),level.dimension().location().toString()).filter(life::equals).isPresent())throw new IOException("Stale human life projection");
        if(!life.canFight()){authority.suspendCombat(p);p.stopUsingItem();p.setSprinting(false);}
        var desired=life.spectator()?GameType.SPECTATOR:GameType.ADVENTURE;
        if(p.gameMode.getGameModeForPlayer()!=desired){p.closeContainer();p.setGameMode(desired);if(p.gameMode.getGameModeForPlayer()!=desired)throw new IOException("Game mode refused");}
        // NeoForge forced pose candidate; validate the real synchronized crawl in game.
        p.setForcedPose(life.downed()?Pose.SWIMMING:null);
        if(!life.spectator())p.setHealth(life.nativeHealth(p.getMaxHealth()));
    }
    /** Delegate from placeRespawn after the existing SafeSpawnSelector selects a manifest spawn.
     * The model stays dead until the teleport is confirmed; only the existing controller grants the next kit. */
    public boolean placeRespawn(ServerPlayer p,ArenaDefinition.Block spawn)throws IOException{
        if(!valid(p)||!p.isSpectator()||!map.spawns().contains(spawn))return false;
        var life=controller.humanLife(session,p.getUUID(),level.dimension().location().toString());
        if(life.isEmpty()||!life.get().respawnReady())return false;
        var pos=new BlockPos(spawn.x(),spawn.y(),spawn.z());
        for(var b:List.of(pos.below(),pos,pos.above()))if(!level.hasChunkAt(b)||!map.bounds().contains(new ArenaDefinition.Block(b.getX(),b.getY(),b.getZ())))return false;
        double x=spawn.x()+.5,y=spawn.y(),z=spawn.z()+.5;
        if(!level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),Direction.UP)||!level.getFluidState(pos).isEmpty()||!level.getFluidState(pos.above()).isEmpty())return false;
        if(!level.noCollision(p,p.getDimensions(Pose.STANDING).makeBoundingBox(x,y,z))||!authority.safeRespawn(session,p,spawn))return false;
        p.setCamera(p);
        MinecraftWorldPort.teleport(p,new MinecraftWorldPort.Destination(level,x,y,z,p.getYRot(),p.getXRot()));
        p.setDeltaMovement(0,0,0);p.fallDistance=0;
        return true;
    }
    /** Clear only the owned forced pose before snapshot restore, while the central session still owns the player. */
    public void clear(ServerPlayer p)throws IOException{if(!authority.authorized(session,p))throw new IOException("Foreign pose cleanup");p.setForcedPose(null);}
}
