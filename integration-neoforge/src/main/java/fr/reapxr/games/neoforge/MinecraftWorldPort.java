package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.GameCoordinator;
import fr.reapxr.games.core.ServerMatchLifecycle;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import java.io.IOException;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Candidate native port. Never enable without validated player-state and arena implementations.
 * All operations run on the server thread. Arena methods must be idempotent on retry. */
public final class MinecraftWorldPort implements ServerMatchLifecycle.WorldPort {
    public record Destination(ServerLevel level,double x,double y,double z,float yaw,float pitch){
        public Destination{
            Objects.requireNonNull(level);
            if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||!Float.isFinite(yaw)||!Float.isFinite(pitch))throw new IllegalArgumentException("Invalid destination");
        }
    }
    public interface PlayerState {
        byte[] capture(ServerPlayer player)throws IOException;
        /** Must validate before mutation, restore by replacement, force and verify persistent save. */
        void restoreAndVerify(ServerPlayer player,byte[] snapshot)throws IOException;
    }
    public interface Arena {
        boolean legacyActive();
        void prepare(GameCoordinator.Session session)throws IOException;
        Destination spawn(UUID session,UUID player)throws IOException;
        /** Clears survival inventory and installs authorized starting kit, including mod slots. */
        void initialize(ServerPlayer player,UUID session)throws IOException;
        /** Confirm the authenticated arrival after the physical teleport. */
        default void entered(ServerPlayer player,UUID session)throws IOException{}
        /** Resume saved military state, not the initial kit. False means login must be blocked. */
        boolean resume(ServerPlayer player,UUID session)throws IOException;
        void depart(UUID player,UUID session)throws IOException;
        /** Freeze physical combat, cancel delayed actions and clear temporary effects before restore.
         * Must be idempotent, also when prepare failed partially; never mutate released players. */
        void quiesce(UUID session)throws IOException;
        void cleanup(UUID session)throws IOException;
        void cleanupOrphans()throws IOException;
    }
    private final MinecraftServer server;
    private final PlayerState state;
    private final Arena arena;
    public MinecraftWorldPort(MinecraftServer server,PlayerState state,Arena arena){this.server=Objects.requireNonNull(server);this.state=Objects.requireNonNull(state);this.arena=Objects.requireNonNull(arena);}
    private ServerPlayer requirePlayer(UUID id)throws IOException{var p=server.getPlayerList().getPlayer(id);if(p==null)throw new IOException("Offline player: "+id);return p;}
    public boolean legacyGameActive(){return arena.legacyActive();}
    public byte[] capture(UUID id)throws IOException{return state.capture(requirePlayer(id));}
    public void prepare(GameCoordinator.Session s)throws IOException{arena.prepare(s);}
    public void enter(UUID id,UUID session)throws IOException{
        var player=requirePlayer(id);var target=arena.spawn(session,id);
        if(target.level().getServer()!=server)throw new IOException("Wrong server");
        MinecraftInventoryGuard.requireCleanMenu(player);arena.initialize(player,session);
        teleport(player,target);
        arena.entered(player,session);
    }
    static void teleport(ServerPlayer player,Destination d)throws IOException{
        MinecraftInventoryGuard.trustedTravel(player,d.level().dimension().location().toString(),()->{
            if(!player.teleportTo(d.level(),d.x(),d.y(),d.z(),Set.of(),d.yaw(),d.pitch()))throw new IOException("Teleport refused");
        });
        if(player.serverLevel()!=d.level()||player.distanceToSqr(d.x(),d.y(),d.z())>0.01)throw new IOException("Teleport not confirmed");
        // TaCZ interpolates from the previous position when creating a projectile in this tick.
        player.setOldPosAndRot();
    }
    public boolean restoreAndPersist(UUID id,byte[] payload)throws IOException{
        var p=server.getPlayerList().getPlayer(id);if(p==null)return false;
        MinecraftInventoryGuard.requireCleanMenu(p);state.restoreAndVerify(p,payload);return true;
    }
    public boolean resume(UUID id,UUID session)throws IOException{var p=server.getPlayerList().getPlayer(id);return p!=null&&arena.resume(p,session);}
    public void depart(UUID id,UUID session)throws IOException{arena.depart(id,session);}
    public void quiesce(UUID session)throws IOException{arena.quiesce(session);}
    public void cleanup(UUID session)throws IOException{arena.cleanup(session);}
    public void cleanupOrphans()throws IOException{arena.cleanupOrphans();}
}
