package fr.reapxr.games.neoforge;

import fr.reapxr.games.zombies.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.GameType;
import java.util.*;

/** Candidate projection. Host must call restore cleanup before restoring the survival snapshot.
 * Do not enable until all equipment gates and real downed movement restrictions are validated. */
public final class ZombieMinecraftLife {
    public interface Authority {
        boolean owns(ServerPlayer p,UUID session);
        void suspendCombat(ServerPlayer p);
    }
    private final MinecraftServer server;
    private final ZombieServerRuntime runtime;
    private final Authority authority;
    public ZombieMinecraftLife(MinecraftServer server,ZombieServerRuntime runtime,Authority authority){this.server=Objects.requireNonNull(server);this.runtime=Objects.requireNonNull(runtime);this.authority=Objects.requireNonNull(authority);}
    private ZombieSession session(ServerPlayer p){
        if(!server.isSameThread()||p==null||p.getServer()!=server||!p.isAlive()||server.getPlayerList().getPlayer(p.getUUID())!=p)throw new IllegalStateException("Unavailable player");
        var s=runtime.session(p.getUUID()).orElseThrow();if(!authority.owns(p,s.id()))throw new IllegalStateException("Foreign arena");return s;
    }
    public void fatal(ServerPlayer p,ZombieRun.FatalResult result){
        var s=session(p);var state=s.life(p.getUUID()).orElseThrow();
        switch(result){
            case SECOND_CHANCE -> {if(state!=ZombieRun.Life.ACTIVE)throw new IllegalStateException("Life mismatch");p.setHealth(p.getMaxHealth());}
            case DOWNED -> {if(state!=ZombieRun.Life.DOWNED)throw new IllegalStateException("Life mismatch");down(p);}
            case ELIMINATED -> {if(state!=ZombieRun.Life.ELIMINATED)throw new IllegalStateException("Life mismatch");eliminated(p);}
            case DENIED -> throw new IllegalArgumentException("Denied hit");
        }
    }
    private void suspend(ServerPlayer p){authority.suspendCombat(p);p.stopUsingItem();p.setSprinting(false);}
    private void down(ServerPlayer p){suspend(p);p.setForcedPose(Pose.SWIMMING);p.setHealth(Math.min(1,p.getMaxHealth()));}
    private void eliminated(ServerPlayer p){suspend(p);p.setForcedPose(null);p.closeContainer();p.setGameMode(GameType.SPECTATOR);if(!p.isSpectator())throw new IllegalStateException("Spectator denied");}
    /** One tick per member to project bleedout and team wipe. No health reset for active players. */
    public void tick(ServerPlayer p){var s=session(p);s.life(p.getUUID()).ifPresent(state->{if(state==ZombieRun.Life.DOWNED)down(p);else if(state==ZombieRun.Life.ELIMINATED&&!p.isSpectator())eliminated(p);});}
    /** Host.revive calls this only after model and range validation, before committing revival. */
    public boolean revivePhysical(ServerPlayer h,ServerPlayer t){
        var s=session(h);if(s!=session(t)||s.life(t.getUUID()).orElseThrow()!=ZombieRun.Life.DOWNED||h.level()!=t.level()||h.distanceToSqr(t)>9||!h.hasLineOfSight(t)||!t.level().noCollision(t,t.getDimensions(Pose.STANDING).makeBoundingBox(t.getX(),t.getY(),t.getZ())))return false;
        t.setForcedPose(null);t.setHealth(Math.max(1,t.getMaxHealth()/2));return true;
    }
    /** Called under the Host's cleanup authority, before survival state is restored. */
    public void clear(ServerPlayer p,UUID id){if(!authority.owns(p,id))throw new IllegalStateException("Foreign cleanup");p.setForcedPose(null);p.setCamera(p);}
}
