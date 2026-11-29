package fr.reapxr.nativetest;

import fr.reapxr.games.core.GameCoordinator;
import fr.reapxr.games.core.SurvivalSnapshotStore;
import fr.reapxr.games.neoforge.MinecraftModSlotRegistry;
import fr.reapxr.games.neoforge.MinecraftPlayerSnapshot;
import fr.reapxr.games.neoforge.MinecraftPvpEntry;
import fr.reapxr.games.neoforge.MinecraftSurvivalState;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("reapxr_native_tests")
@PrefixGameTestTemplate(false)
public final class PvpEntryTests {
    @GameTest(template="empty")
    public static void snapshotBeforePvpEntry(GameTestHelper helper)throws IOException {
        var player=InventoryTests.connectedPlayer(helper,"PvpEntry");
        var other=InventoryTests.connectedPlayer(helper,"PvpOther");
        var slots=new MinecraftModSlotRegistry(Set.of(),Map.of());
        var codec=new MinecraftPlayerSnapshot(new MinecraftSurvivalState(slots));
        var snapshots=new SurvivalSnapshotStore(Files.createTempDirectory("reapxr-pvp-entry"));
        var games=new GameCoordinator();
        var session=games.reserve(GameCoordinator.Mode.MATCH_A_MORT,Set.of(player.getUUID(),other.getUUID()));
        var entry=new MinecraftPvpEntry(helper.getLevel().getServer(),snapshots,slots,games::active);
        var inv=player.getInventory();
        inv.setItem(3,new ItemStack(Items.EMERALD,13));inv.selected=3;
        var payload=codec.capture(player);
        snapshots.saveBeforeEntry(new SurvivalSnapshotStore.Snapshot(player.getUUID(),session.id(),payload));
        try {
            entry.initialize(player,session.id());helper.fail("Accepted incomplete roster snapshots");
        } catch(IOException expected) {
            helper.assertTrue(inv.getItem(3).is(Items.EMERALD),"Failed entry changed inventory");
        }
        snapshots.saveBeforeEntry(new SurvivalSnapshotStore.Snapshot(other.getUUID(),session.id(),codec.capture(other)));
        try {
            entry.initialize(player,UUID.randomUUID());helper.fail("Accepted foreign session");
        } catch(IOException expected) {}
        player.inventoryMenu.setCarried(new ItemStack(Items.APPLE));
        try {
            entry.initialize(player,session.id());helper.fail("Accepted occupied cursor");
        } catch(IOException expected) {
            helper.assertTrue(player.inventoryMenu.getCarried().is(Items.APPLE),"Cursor item lost");
        }
        player.inventoryMenu.setCarried(ItemStack.EMPTY);
        entry.initialize(player,session.id());
        helper.assertTrue(inv.getItem(3).isEmpty()&&inv.selected==0,"Inventory not isolated");
        helper.assertTrue(player.gameMode.getGameModeForPlayer()==GameType.ADVENTURE,"Wrong mode");
        helper.assertTrue(snapshots.hasPending(player.getUUID()),"Snapshot lost before restoration");
        inv.setItem(0,new ItemStack(Items.DIRT));
        try {
            entry.initialize(player,session.id());helper.fail("Accepted repeated entry");
        } catch(IOException expected) {
            helper.assertTrue(inv.getItem(0).is(Items.DIRT),"Repeated entry mutated inventory");
        }
        games.advance(session.id(),GameCoordinator.Phase.CLEANUP);
        codec.restoreAndVerify(player,payload);
        snapshots.acknowledgeRestored(player.getUUID(),session.id());
        helper.assertTrue(inv.getItem(3).is(Items.EMERALD)&&inv.getItem(3).getCount()==13
                &&inv.getItem(0).isEmpty()&&inv.selected==3,"Survival inventory mismatch");
        codec.restoreAndVerify(other,snapshots.read(other.getUUID()).orElseThrow().payload());
        snapshots.acknowledgeRestored(other.getUUID(),session.id());
        entry.release(session.id());games.releaseAfterCleanup(session.id());
        helper.succeed();
    }
}
