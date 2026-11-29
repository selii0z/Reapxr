package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.GameCoordinator;
import fr.reapxr.games.core.SurvivalSnapshotStore;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import java.io.IOException;
import java.util.*;
import java.util.function.Supplier;

/** Initial human entry for the PvP port. Call only after spawn validation and with all
 * inventory guards installed. The controller installs the selected kit at match start,
 * not here. Any partial mutation requires the ordinary snapshot recovery path. */
public final class MinecraftPvpEntry {
    private final MinecraftServer server;
    private final SurvivalSnapshotStore snapshots;
    private final MinecraftModSlotRegistry slots;
    private final Supplier<Optional<GameCoordinator.Session>> active;
    private final Set<UUID> attempted = new HashSet<>();
    private UUID session;

    public MinecraftPvpEntry(MinecraftServer server, SurvivalSnapshotStore snapshots,
                             MinecraftModSlotRegistry slots,
                             Supplier<Optional<GameCoordinator.Session>> active) {
        this.server=Objects.requireNonNull(server);this.snapshots=Objects.requireNonNull(snapshots);
        this.slots=Objects.requireNonNull(slots);this.active=Objects.requireNonNull(active);
    }
    private void authorize(UUID id, ServerPlayer player)throws IOException {
        if(!server.isSameThread()||player.getServer()!=server||player.isRemoved()||!player.isAlive()
                ||server.getPlayerList().getPlayer(player.getUUID())!=player)
            throw new IOException("Unregistered PvP player or foreign thread");
        var current=active.get().orElseThrow(()->new IOException("No PvP session"));
        if(!current.id().equals(id)||current.mode()==GameCoordinator.Mode.ZOMBIES
                ||current.phase()!=GameCoordinator.Phase.PREPARING
                ||!current.players().contains(player.getUUID()))
            throw new IOException("Unauthorized PvP entry");
        var snapshot=snapshots.read(player.getUUID()).orElseThrow(()->new IOException("Missing survival snapshot"));
        if(!snapshot.session().equals(id))throw new IOException("Foreign survival snapshot");
        // The entire roster must be snapshotted before the first destructive entry.
        for(UUID member:current.players()) {
            var saved=snapshots.read(member).orElseThrow(()->new IOException("Incomplete PvP snapshots"));
            if(!saved.session().equals(id))throw new IOException("Foreign roster snapshot");
        }
        MinecraftInventoryGuard.requireCleanMenu(player);
    }

    /** Delegate from MinecraftWorldPort.Arena.initialize. One instance per server runtime. */
    public void initialize(ServerPlayer player, UUID id)throws IOException {
        Objects.requireNonNull(id);Objects.requireNonNull(player);
        authorize(id,player);
        if(session!=null&&!session.equals(id))throw new IOException("Previous entry session not released");
        if(attempted.contains(player.getUUID()))throw new IOException("PvP entry already attempted");
        session=id;
        attempted.add(player.getUUID()); // even a partial failure may not be retried
        slots.isolate(player);
        var inv=player.getInventory();
        inv.clearContent();inv.selected=0;inv.setChanged();
        for(int i=0;i<inv.getContainerSize();i++)
            if(!inv.getItem(i).isEmpty())throw new IOException("PvP inventory isolation failed");
        player.stopUsingItem();player.setSprinting(false);player.removeAllEffects();
        player.setGameMode(GameType.ADVENTURE);
        if(player.gameMode.getGameModeForPlayer()!=GameType.ADVENTURE)
            throw new IOException("PvP game mode refused");
        player.setHealth(player.getMaxHealth());player.setAbsorptionAmount(0);
        player.getFoodData().setFoodLevel(20);
        player.inventoryMenu.broadcastChanges();
    }

    /** Call from cleanup after native quiescence and restoration attempts. Offline snapshots
     * remain owned by ServerMatchLifecycle. No player mutation is permitted here. */
    public void release(UUID id)throws IOException {
        if(!server.isSameThread()||id==null)throw new IOException("Invalid entry release");
        if(session==null)return;
        if(!session.equals(id))throw new IOException("Foreign entry release");
        var current=active.get().orElseThrow(()->new IOException("No cleanup session"));
        if(!id.equals(current.id())||current.phase()!=GameCoordinator.Phase.CLEANUP)
            throw new IOException("Entry release outside cleanup");
        attempted.clear();session=null;
    }
}
