package fr.reapxr.nativetest;

import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IGun;
import fr.reapxr.games.core.ArenaDefinition.Block;
import fr.reapxr.games.core.ArenaDefinition.Bounds;
import fr.reapxr.games.core.ArmoryCatalog;
import fr.reapxr.games.core.MatchLoadouts;
import fr.reapxr.games.neoforge.MinecraftModSlotRegistry;
import fr.reapxr.games.neoforge.MinecraftPlayerSnapshot;
import fr.reapxr.games.neoforge.MinecraftSurvivalState;
import fr.reapxr.games.neoforge.TaCZKitFactory;
import fr.reapxr.games.neoforge.ZombieArenaInfrastructure;
import fr.reapxr.games.neoforge.ZombieChunkTickets;
import fr.reapxr.games.neoforge.ZombieMinecraftArena;
import fr.reapxr.games.neoforge.ZombieMinecraftCombat;
import fr.reapxr.games.neoforge.ZombieMinecraftPlayerPort;
import fr.reapxr.games.neoforge.ZombieMinecraftSpawns;
import fr.reapxr.games.zombies.ZombieArenaPlan;
import fr.reapxr.games.zombies.ZombieCombat;
import fr.reapxr.games.zombies.ZombieRun;
import fr.reapxr.games.zombies.ZombieSpawnBridge;
import fr.reapxr.games.zombies.ZombieSpawnBridge.Identity;
import fr.reapxr.games.zombies.ZombieSpawnBridge.Presence;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("reapxr_native_tests")
@PrefixGameTestTemplate(false)
public final class ZombieArenaTests {
    @GameTest(template = "empty")
    public static void temporaryArena(GameTestHelper test) throws IOException {
        var level = test.getLevel();
        var player = InventoryTests.connectedPlayer(test, "ReapxrArena");
        var slots = new MinecraftModSlotRegistry(Set.of(), Map.of());
        var snapshotter = new MinecraftPlayerSnapshot(new MinecraftSurvivalState(slots));
        player.getInventory().setItem(7, new ItemStack(Items.EMERALD, 5));
        byte[] snapshot = snapshotter.capture(player);

        var origin = test.absolutePos(new BlockPos(0, 2, 0));
        var entry = List.of(origin, origin.east(), origin.east(2), origin.east(3));
        var shop = entry.stream().map(p -> p.south(6)).toList();
        var wet = origin.south(2);
        var dry = wet.east(2);
        for (var p : List.of(origin, wet, dry, shop.getFirst())) {
            level.setBlockAndUpdate(p.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(p.above(), Blocks.AIR.defaultBlockState());
        }

        var fieldBounds = bounds(origin.offset(-1, -1, -1), origin.offset(4, 3, 3));
        var shopBounds = bounds(origin.offset(-1, -1, 5), origin.offset(4, 3, 7));
        var plan = new ZombieArenaPlan(bounds(origin.offset(-1, -1, -1), origin.offset(4, 3, 7)),
                fieldBounds, shopBounds, entry.stream().map(ZombieArenaTests::block).toList(),
                shop.stream().map(ZombieArenaTests::block).toList(), List.of(block(wet), block(dry)));

        var session = UUID.randomUUID();
        var tickets = new ZombieChunkTickets(level);
        var spawns = new ZombieMinecraftSpawns(level, session, fieldBounds, List.of(wet, dry));
        var run = new ZombieRun(List.of(player.getUUID()), 0, false, 0);
        var world = level.dimension().location().toString();
        var bridge = new ZombieSpawnBridge(run, session, world, spawns);
        var infrastructure = new ZombieArenaInfrastructure(tickets, slots, id -> {
            if (!session.equals(id) || !bridge.close()) throw new IOException("Zombie cleanup failed");
        });
        var arena = new ZombieMinecraftArena(level, session, plan, infrastructure);
        test.assertTrue(arena.reserve(session, List.of(player.getUUID())), "Chunk reservation failed");

        level.setBlockAndUpdate(origin, Blocks.WATER.defaultBlockState());
        try {
            arena.enter(player, session);
            test.fail("Admitted a player into water");
        } catch (IOException expected) {
            test.assertTrue("Unsafe arena entry".equals(expected.getMessage()), "Unexpected admission refusal");
            test.assertTrue(player.getInventory().getItem(7).getCount() == 5, "Rejected entry changed inventory");
        }

        level.setBlockAndUpdate(origin, Blocks.AIR.defaultBlockState());
        arena.enter(player, session);
        test.assertTrue(arena.arrived(player, false), "Player failed to arrive in the playing area");
        test.assertTrue(player.getInventory().getItem(7).isEmpty() && !player.getMainHandItem().isEmpty(),
                "Starter kit did not replace survival inventory");

        var gunStack = player.getMainHandItem();
        var gun = IGun.getIGunOrNull(gunStack);
        var ammoStack = player.getInventory().getItem(1);
        var ammo = IAmmo.getIAmmoOrNull(ammoStack);
        test.assertTrue(gun != null && gun.getCurrentAmmoCount(gunStack) == 17
                && ammo != null && ammo.isAmmoOfGun(gunStack, ammoStack) && ammoStack.getCount() == 60,
                "Starter kit is missing its loaded gun or compatible reserve");
        var playerPort = new ZombieMinecraftPlayerPort(level.getServer(), level, session,
                plan.bounds(), snapshotter, arena);
        level.setBlockAndUpdate(shop.getFirst(), Blocks.WATER.defaultBlockState());
        test.assertTrue(!playerPort.move(player.getUUID(), true) && arena.arrived(player, false),
                "Unsafe shop move changed the player's location");
        level.setBlockAndUpdate(shop.getFirst(), Blocks.AIR.defaultBlockState());
        test.assertTrue(playerPort.move(player.getUUID(), true), "Player did not reach the shop");
        test.assertTrue(playerPort.move(player.getUUID(), false), "Player did not return to the arena");

        level.setBlockAndUpdate(wet, Blocks.WATER.defaultBlockState());
        test.assertTrue(run.begin(), "First wave did not start");
        var nativeCombat = new ZombieMinecraftCombat(level, session, spawns, new ZombieMinecraftCombat.Authority() {
            public boolean fighter(ServerPlayer candidate, UUID arenaId) {
                return arena.owns(candidate, arenaId) && arena.arrived(candidate, false);
            }
            public void blast(ServerPlayer candidate, UUID arenaId,
                              ZombieCombat.Position origin, float damage) {
                test.fail("First wave unexpectedly detonated a zombie");
            }
        });
        var combat = new ZombieCombat(run, bridge, fieldBounds, nativeCombat);
        var spawned = new ArrayList<Identity>();
        var probe = new CombatProbe(spawns);
        NeoForge.EVENT_BUS.register(probe);
        try (var events = nativeCombat.attach(NeoForge.EVENT_BUS, combat::mayTarget, combat::death)) {
            nativeCombat.enable();
            int population = run.view(player.getUUID()).remaining();
            for (int i = 0; i < population; i++) {
                test.assertTrue(bridge.step(), "Zombie did not spawn");
                var mobs = level.getEntitiesOfClass(Zombie.class, new AABB(dry));
                test.assertTrue(mobs.size() == 1, "Expected one living arena zombie at the dry spawn");
                var entity = mobs.getFirst();
                var zombie = bridge.identity(entity.getUUID()).orElseThrow();
                spawned.add(zombie);
                var foreign = new Identity(UUID.randomUUID(), world, zombie.entity(), zombie.token());
                test.assertTrue(!spawns.remove(foreign) && !combat.death(foreign, player.getUUID(), null),
                        "Foreign session removed or scored the zombie");
                var strike = player.damageSources().playerAttack(player);
                if (i == 0) {
                    probe.cancelNextDeath = true;
                    entity.die(strike);
                    test.assertTrue(!probe.cancelNextDeath && entity.isAlive()
                            && run.view(player.getUUID()).remaining() == population,
                            "Canceled death advanced the wave");
                }
                test.assertTrue(entity.hurt(strike, 1000f) && entity.isDeadOrDying(), "Zombie survived the strike");
                // NeoForge may see another death callback before the native corpse is cleared.
                entity.die(strike);
                test.assertTrue(run.view(player.getUUID()).remaining() == population - i - 1
                        || run.view(player.getUUID()).phase() == ZombieRun.Phase.BREAK,
                        "Native damage failed to score exactly once");
            }
            var view = run.view(player.getUUID());
            test.assertTrue(view.completed() == 1 && view.phase() == ZombieRun.Phase.BREAK
                    && view.points() == 100L * population, "First wave did not settle correctly");
            test.assertTrue(probe.dropAttempts == population, "Vanilla drop event was not exercised");
            var rewardArea = new AABB(dry).inflate(2);
            test.assertTrue(level.getEntitiesOfClass(ItemEntity.class, rewardArea).isEmpty()
                    && level.getEntitiesOfClass(ExperienceOrb.class, rewardArea).isEmpty(),
                    "Arena zombies emitted vanilla rewards");
            arena.clear(session);
        } finally {
            NeoForge.EVENT_BUS.unregister(probe);
        }

        arena.cleanup(player.getUUID(), session);
        snapshotter.restoreAndVerify(player, snapshot);
        arena.release(session);
        test.assertTrue(spawned.stream().allMatch(id -> spawns.presence(id) == Presence.ABSENT) && !tickets.blocked(), "Arena was not released");
        test.assertTrue(player.getInventory().getItem(7).is(Items.EMERALD)
                && player.getInventory().getItem(7).getCount() == 5, "Survival items were not restored");
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void royaleStarterKit(GameTestHelper test) throws IOException {
        var kit = TaCZKitFactory.stage(MatchLoadouts.starter(ArmoryCatalog.base()),
                test.getLevel().registryAccess());
        var gun = IGun.getIGunOrNull(kit.getFirst());
        test.assertTrue(gun != null, "Battle Royale starter gun missing");
        int capacity = gun.getCurrentAmmoCount(kit.getFirst());
        int reserve = 0;
        for (var stack : kit.subList(1, kit.size())) {
            var ammo = IAmmo.getIAmmoOrNull(stack);
            test.assertTrue(ammo != null && ammo.isAmmoOfGun(kit.getFirst(), stack),
                    "Battle Royale starter ammo is incompatible");
            reserve += stack.getCount();
        }
        test.assertTrue(capacity > 0 && reserve == capacity * 2, "Wrong Battle Royale starter reserve");
        test.succeed();
    }

    public static final class CombatProbe {
        private final ZombieMinecraftSpawns spawns;
        private int dropAttempts;
        private boolean cancelNextDeath;

        CombatProbe(ZombieMinecraftSpawns spawns) {
            this.spawns = spawns;
        }

        @SubscribeEvent(priority = EventPriority.HIGH)
        public void onDeath(LivingDeathEvent event) {
            if (cancelNextDeath && spawns.identify(event.getEntity()).isPresent()) {
                cancelNextDeath = false;
                event.setCanceled(true);
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGH)
        public void onDrops(LivingDropsEvent event) {
            var zombie = event.getEntity();
            if (spawns.identify(zombie).isEmpty()) return;
            dropAttempts++;
            event.getDrops().add(new ItemEntity(zombie.level(), zombie.getX(), zombie.getY(),
                    zombie.getZ(), new ItemStack(Items.GOLD_INGOT)));
        }
    }

    private static Block block(BlockPos pos) {
        return new Block(pos.getX(), pos.getY(), pos.getZ());
    }

    private static Bounds bounds(BlockPos min, BlockPos max) {
        return new Bounds(block(min), block(max));
    }
}
