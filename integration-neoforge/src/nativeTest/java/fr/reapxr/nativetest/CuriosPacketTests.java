package fr.reapxr.nativetest;

import fr.reapxr.games.core.ArenaDefinition;
import fr.reapxr.games.core.ArenaSessionManager;
import fr.reapxr.games.core.ArenaWorkspace;
import fr.reapxr.games.core.ArmoryCatalog;
import fr.reapxr.games.core.MilitaryMatchController;
import fr.reapxr.games.core.MilitaryProfileStore;
import fr.reapxr.games.core.MilitaryProgressService;
import fr.reapxr.games.core.SurvivalSnapshotStore;
import fr.reapxr.games.core.WeaponProgress;
import fr.reapxr.games.neoforge.MinecraftEquipmentGate;
import fr.reapxr.games.neoforge.MinecraftInventoryGuard;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.common.network.client.CPacketDestroy;
import top.theillusivec4.curios.common.network.client.CPacketOpenCurios;
import top.theillusivec4.curios.common.network.client.CPacketOpenVanilla;
import top.theillusivec4.curios.common.network.client.CPacketPage;
import top.theillusivec4.curios.common.network.client.CPacketToggleCosmetics;
import top.theillusivec4.curios.common.network.client.CPacketToggleRender;

@GameTestHolder("reapxr_native_tests")
@PrefixGameTestTemplate(false)
public final class CuriosPacketTests {
    @GameTest(template = "empty")
    public static void curiosPayloads(GameTestHelper test) throws IOException {
        var player = InventoryTests.connectedPlayer(test, "ReapxrCurioNet");
        var server = test.getLevel().getServer();
        var root = server.getWorldPath(LevelResource.ROOT).resolve("reapxr-native-tests").resolve("curio-packets");
        try (var profiles = new MilitaryProfileStore(root.resolve("profiles"))) {
            var snapshots = new SurvivalSnapshotStore(root.resolve("pending"));
            var controller = testController(root, profiles, snapshots);
            controller.recoverBoot();
            var reference = new MinecraftEquipmentGate(controller, ignored -> null);
            MinecraftInventoryGuard.install(candidate -> candidate == server ? reference : null);

            var inventory = CuriosApi.getCuriosInventory(player).orElseThrow();
            var slots = inventory.getStacksHandler("reapxr_test").orElseThrow();
            var accessory = new ItemStack(Items.DIAMOND, 2);
            var cosmetic = new ItemStack(Items.AMETHYST_SHARD);
            slots.getStacks().setStackInSlot(0, accessory.copy());
            slots.getCosmeticStacks().setStackInSlot(0, cosmetic.copy());
            slots.getRenders().set(0, true);
            var toggle = new CPacketToggleRender("reapxr_test", 0);
            var open = new CPacketOpenCurios(ItemStack.EMPTY);

            send(player, toggle);
            test.assertTrue(!slots.getRenders().get(0), "Render toggle was blocked in survival");
            send(player, open);
            test.assertTrue(player.containerMenu != player.inventoryMenu, "Curios menu did not open in survival");
            send(player, new CPacketOpenVanilla(ItemStack.EMPTY));
            test.assertTrue(player.containerMenu == player.inventoryMenu, "Curios menu could not close in survival");

            // NeoForge queues both tasks from the worker in order. Reserve before letting the server drain them.
            var queued = CompletableFuture.supplyAsync(() -> {
                send(player, toggle);
                return server.submit(() -> {});
            }).join();
            var session = UUID.randomUUID();
            test.assertTrue(controller.reserveZombie(session, Set.of(player.getUUID())), "Could not reserve the test player");
            try {
                test.assertTrue(!MinecraftInventoryGuard.ordinary(player), "Test player was not locked");
                server.managedBlock(queued::isDone);
                queued.join();
                test.assertTrue(!slots.getRenders().get(0), "Queued survival packet bypassed the arena lock");
                send(player, toggle);
                send(player, open);
                send(player, new CPacketToggleCosmetics(player.containerMenu.containerId));
                send(player, new CPacketPage(player.containerMenu.containerId, true));
                send(player, new CPacketDestroy());
                test.assertTrue(!slots.getRenders().get(0) && player.containerMenu == player.inventoryMenu
                        && ItemStack.matches(slots.getStacks().getStackInSlot(0), accessory)
                        && ItemStack.matches(slots.getCosmeticStacks().getStackInSlot(0), cosmetic),
                        "Curios packet changed protected inventory");
            } finally {
                controller.releaseZombie(session);
            }

            var pendingSession = UUID.randomUUID();
            snapshots.saveBeforeEntry(new SurvivalSnapshotStore.Snapshot(player.getUUID(), pendingSession, new byte[] {1}));
            send(player, toggle);
            test.assertTrue(!slots.getRenders().get(0), "Curios packet passed while restoration was pending");
            snapshots.acknowledgeRestored(player.getUUID(), pendingSession);
            send(player, toggle);
            test.assertTrue(slots.getRenders().get(0), "Curios packet remained blocked after restoration");
        }
        test.succeed();
    }

    private static void send(ServerPlayer player, CustomPacketPayload payload) {
        NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(payload));
    }

    private static MilitaryMatchController testController(Path root, MilitaryProfileStore profiles,
                                                           SurvivalSnapshotStore snapshots) throws IOException {
        var catalog = ArmoryCatalog.base();
        var progress = new MilitaryProgressService(profiles, catalog, level -> 100, WeaponProgress::proposedCurve);
        return testController(root, profiles, snapshots, catalog, progress, "reapxr:test_arena");
    }

    static MilitaryMatchController testController(Path root, MilitaryProfileStore profiles,
                                                  SurvivalSnapshotStore snapshots, ArmoryCatalog catalog,
                                                  MilitaryProgressService progress, String dimension) throws IOException {
        return testController(root, profiles, snapshots, catalog, progress, dimension, null);
    }

    static MilitaryMatchController testController(Path root, MilitaryProfileStore profiles,
                                                  SurvivalSnapshotStore snapshots, ArmoryCatalog catalog,
                                                  MilitaryProgressService progress, String dimension,
                                                  Restore restore) throws IOException {
        var workspace = new ArenaWorkspace(root.resolve("templates"), root.resolve("arenas"), 1024,
                new ArenaWorkspace.Loader() {
                    public void load(UUID session, Path data, ArenaDefinition map) {
                        throw new AssertionError("Payload test must not mount a world");
                    }
                    public void unloadAndConfirm(UUID session, Path data) {
                        throw new AssertionError("Payload test must not unmount a world");
                    }
                });
        var port = (MilitaryMatchController.Port) Proxy.newProxyInstance(
                MilitaryMatchController.Port.class.getClassLoader(),
                new Class<?>[] {MilitaryMatchController.Port.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "cleanupOrphans" -> null;
                    case "legacyGameActive" -> false;
                    case "restoreAndPersist" -> {
                        if (restore == null) throw new AssertionError("Unexpected native recovery");
                        yield restore.persist((UUID) args[0], (byte[]) args[1]);
                    }
                    default -> throw new AssertionError("Unexpected native test port: " + method.getName());
                });
        var maps = new ArenaSessionManager(workspace, dimension, List.of());
        return new MilitaryMatchController(port, maps, snapshots, profiles, progress, catalog,
                dimension, Clock.systemUTC(), new Random(0), 1);
    }

    interface Restore {
        boolean persist(UUID player, byte[] payload) throws IOException;
    }
}
