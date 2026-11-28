package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.ArenaDefinition;
import fr.reapxr.games.zombies.ZombieRecovery;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import java.io.IOException;
import java.util.*;

/** Candidate native survival/teleport component for the Zombies Host. Reuses the same
 * NBT snapshot as PvP so boot recovery can read either mode. Requires real ModSlots implementation. */
public final class ZombieMinecraftPlayerPort implements ZombieRecovery.VerifiedPort {
    public interface Arena {
        /** Idempotent cleanup even if player is offline. No mutation of unrelated mods. */
        void cleanup(UUID player,UUID session)throws IOException;
        /** True only for a currently registered member of this mounted arena. */
        boolean owns(ServerPlayer player,UUID session);
        MinecraftWorldPort.Destination destination(UUID player,boolean shop)throws IOException;
        /** Confirm the actual zone after teleport (not merely the requested coordinates). */
        boolean arrived(ServerPlayer player,boolean shop);
    }
    private final MinecraftServer server;
    private final ServerLevel level;
    private final UUID session;
    private final ArenaDefinition.Bounds bounds;
    private final MinecraftWorldPort.PlayerState snapshots;
    private final Arena arena;
    public ZombieMinecraftPlayerPort(MinecraftServer server,ServerLevel level,UUID session,ArenaDefinition.Bounds bounds,
                                     MinecraftPlayerSnapshot snapshots,Arena arena){
        this.server=Objects.requireNonNull(server);this.level=Objects.requireNonNull(level);this.session=Objects.requireNonNull(session);
        this.bounds=Objects.requireNonNull(bounds);this.snapshots=Objects.requireNonNull(snapshots);this.arena=Objects.requireNonNull(arena);
        if(level.getServer()!=server)throw new IllegalArgumentException("Foreign level");
    }
    private void thread()throws IOException{if(!server.isSameThread())throw new IOException("Not server thread");}
    private ServerPlayer player(UUID id)throws IOException{thread();var p=server.getPlayerList().getPlayer(id);if(p==null||p.isRemoved()||!p.isAlive())throw new IOException("Player unavailable: "+id);return p;}
    @Override public byte[] capture(UUID id)throws IOException{var p=player(id);MinecraftInventoryGuard.requireCleanMenu(p);return snapshots.capture(p);}
    @Override public void cleanup(UUID id,UUID run)throws IOException{thread();if(!session.equals(run))throw new IOException("Wrong session");arena.cleanup(id,run);}
    @Override public void restoreVerified(UUID id,byte[] expected)throws IOException{
        var p=player(id);MinecraftInventoryGuard.requireCleanMenu(p);snapshots.restoreAndVerify(p,expected.clone());
    }
    /** From Host.move only, after the run approves a shop/arena transition. Never a packet destination. */
    public boolean move(UUID id,boolean shop)throws IOException{
        var p=player(id);if(p.serverLevel()!=level||!arena.owns(p,session))return false;
        var d=arena.destination(id,shop);if(d==null||d.level()!=level)return false;
        var pos=BlockPos.containing(d.x(),d.y(),d.z());
        var box=p.getBoundingBox().move(d.x()-p.getX(),d.y()-p.getY(),d.z()-p.getZ());
        if(!inside(pos.below())||!inside(BlockPos.containing(box.minX,box.minY,box.minZ))||!inside(BlockPos.containing(box.maxX,box.maxY,box.maxZ))||!level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),Direction.UP)||!level.noCollision(p,box))return false;
        MinecraftInventoryGuard.requireCleanMenu(p);MinecraftWorldPort.teleport(p,d);
        return arena.owns(p,session)&&arena.arrived(p,shop);
    }
    private boolean inside(BlockPos p){return bounds.contains(new ArenaDefinition.Block(p.getX(),p.getY(),p.getZ()))&&level.hasChunkAt(p);}
}
