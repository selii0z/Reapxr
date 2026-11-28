package fr.reapxr.nativetest;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.entity.EntityKineticBullet;
import fr.reapxr.games.core.ArenaDefinition.Block;
import fr.reapxr.games.core.ArenaDefinition.Bounds;
import fr.reapxr.games.core.SurvivalSnapshotStore;
import fr.reapxr.games.core.ArmoryCatalog;
import fr.reapxr.games.core.MilitaryProfileStore;
import fr.reapxr.games.core.MilitaryProgressService;
import fr.reapxr.games.core.GameCoordinator;
import fr.reapxr.games.core.GamesLobby;
import fr.reapxr.games.core.ReapxrServerRuntime;
import fr.reapxr.games.core.ServerMatchLifecycle.LoginDisposition;
import fr.reapxr.games.core.WeaponProgress;
import fr.reapxr.games.neoforge.CuriosInventoryHooks;
import fr.reapxr.games.neoforge.MinecraftModSlotRegistry;
import fr.reapxr.games.neoforge.TaCZNativeHooks;
import fr.reapxr.games.neoforge.ZombieMinecraftCombat;
import fr.reapxr.games.neoforge.ZombieMinecraftDamage;
import fr.reapxr.games.neoforge.ZombieMinecraftLife;
import fr.reapxr.games.neoforge.ZombieNativeAuthority;
import fr.reapxr.games.neoforge.ZombieNativeFactory;
import fr.reapxr.games.neoforge.ZombieRuntimeHooks;
import fr.reapxr.games.zombies.ZombieArenaPlan;
import fr.reapxr.games.zombies.ZombieCombat.Position;
import fr.reapxr.games.zombies.ZombieCommerce;
import fr.reapxr.games.zombies.ZombieInteractions;
import fr.reapxr.games.zombies.ZombieRecovery;
import fr.reapxr.games.zombies.ZombieProfileLifecycle;
import fr.reapxr.games.zombies.ZombieProgress;
import fr.reapxr.games.zombies.ZombieRules;
import fr.reapxr.games.zombies.ZombieRun;
import fr.reapxr.games.zombies.ZombieServerRuntime;
import fr.reapxr.games.zombies.ZombieSession;
import fr.reapxr.games.zombies.ZombieShopRules;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.concurrent.atomic.AtomicReference;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.ListTag;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

@GameTestHolder("reapxr_native_tests")
@PrefixGameTestTemplate(false)
public final class ZombieDamageTests {
    @GameTest(template = "empty", timeoutTicks = 160)
    public static void playerDamage(GameTestHelper test) {
        var victim = InventoryTests.connectedPlayer(test, "ReapxrVictim");
        var teammate = InventoryTests.connectedPlayer(test, "ReapxrHelper");
        // Expire the new connection's native spawn protection before applying mob attacks.
        test.runAfterDelay(65, () -> {
            try {
                fight(test, victim, teammate);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        });
    }

    private static void fight(GameTestHelper test, ServerPlayer victim, ServerPlayer teammate) throws IOException {
        var level = test.getLevel();
        var server = level.getServer();
        var origin = test.absolutePos(new BlockPos(0, 2, 0));
        var enemySpawn = origin.south(2);
        var entries = List.of(origin, origin.east(), origin.east(2), origin.east(3));
        var shop = entries.stream().map(p -> p.south(6)).toList();
        for (var position : List.of(origin, origin.east(), enemySpawn)) {
            level.setBlockAndUpdate(position.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(position, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(position.above(), Blocks.AIR.defaultBlockState());
        }
        var field = new Bounds(block(origin.offset(-1, -1, -1)), block(origin.offset(4, 3, 3)));
        var plan = new ZombieArenaPlan(new Bounds(field.min(), block(origin.offset(4, 3, 7))),
                field, new Bounds(block(origin.offset(-1, -1, 5)), block(origin.offset(4, 3, 7))),
                entries.stream().map(ZombieDamageTests::block).toList(),
                shop.stream().map(ZombieDamageTests::block).toList(), List.of(block(enemySpawn)));
        var world = level.dimension().location().toString();
        var slots = MinecraftModSlotRegistry.forInstalledMods(Set.of(), Map.of());
        var root = server.getWorldPath(LevelResource.ROOT).resolve("reapxr-native-tests")
                .resolve(victim.getUUID().toString());
        try (var store = new MilitaryProfileStore(root.resolve("profiles"))) {
            runArena(test, victim, teammate, enemySpawn, plan, world, slots, store, root);
        }
    }

    private static void runArena(GameTestHelper test, ServerPlayer victim, ServerPlayer teammate,
                                 BlockPos enemySpawn, ZombieArenaPlan plan, String world,
                                 MinecraftModSlotRegistry slots,
                                 MilitaryProfileStore store, java.nio.file.Path root) throws IOException {
        var level = test.getLevel();
        var server = level.getServer();
        var snapshots = new SurvivalSnapshotStore(root.resolve("pending"));
        var recovery = new ZombieRecovery(snapshots);
        var catalog = ArmoryCatalog.base();
        var progress = new MilitaryProgressService(store, catalog, rank -> 100, WeaponProgress::proposedCurve);
        var controller = CuriosPacketTests.testController(root, store, snapshots, catalog, progress, world);
        var nativeFactory = new AtomicReference<ZombieNativeFactory>();
        var shared = new ReapxrServerRuntime(controller, catalog,
                () -> new GamesLobby.Policy(Set.of(GameCoordinator.Mode.ZOMBIES), 4, 0),
                id -> server.getPlayerList().getPlayer(id) != null, new ZombieServerRuntime.Factory() {
                    public boolean ready(List<UUID> members, int map) { return nativeFactory.get().ready(members, map); }
                    public ZombieSession create(UUID id, UUID leader, List<UUID> members, int map) {
                        return nativeFactory.get().create(id, leader, members, map);
                    }
                }, Clock.systemUTC());
        var runtime = shared.zombies();
        var binding = shared.binding();
        var authority = new ZombieNativeAuthority(server, controller, runtime, entity -> nativeFactory.get().identify(entity));
        var life = new ZombieMinecraftLife(server, runtime, new ZombieMinecraftLife.Authority() {
            public boolean owns(ServerPlayer player, UUID session) { return nativeFactory.get().owns(player, session); }
            public void suspendCombat(ServerPlayer player) {}
        });
        var damage = new ZombieMinecraftDamage(runtime, authority, life);
        var bus = NeoForge.EVENT_BUS;
        var profiles = new ZombieProfileLifecycle(store, progress, new ZombieProgress(progress, root.resolve("records")));
        nativeFactory.set(new ZombieNativeFactory(level, plan, recovery, slots, profiles, bus, () -> true,
                ignored -> new NoInteractions(), new ZombieMinecraftCombat.Authority() {
                    public boolean fighter(ServerPlayer player, UUID session) {
                        return nativeFactory.get().fighter(player, session);
                    }
                    public void blast(ServerPlayer player, UUID session, Position position, float amount) {
                        damage.blast(player, position);
                    }
                }, life));
        var parties = shared.parties();
        var party = parties.create(victim.getUUID());
        parties.invite(victim.getUUID(), teammate.getUUID(), 1, 100);
        parties.accept(teammate.getUUID(), party.id(), 2, 4);
        var commands = new CommandDispatcher<CommandSourceStack>();
        new ZombieRuntimeHooks(ignored -> runtime, ignored -> parties, ZoneOffset.UTC).registerCommands(commands);
        Consumer<LivingIncomingDamageEvent> guard = damage::guardIncoming;
        bus.addListener(guard);
        damage.register(bus);
        var gunHooks = new TaCZNativeHooks(ignored -> null, candidate -> candidate == server ? damage : null);
        gunHooks.register(bus);
        var now = Instant.now();
        var date = LocalDate.now();
        var lead = victim.getUUID();
        victim.getInventory().setItem(7, new ItemStack(Items.EMERALD, 5));
        var curios = CuriosApi.getCuriosInventory(victim).orElseThrow()
                .getStacksHandler("reapxr_test").orElseThrow();
        var equipment = new ItemStack(Items.DIAMOND, 2);
        equipment.set(DataComponents.CUSTOM_NAME, Component.literal("Curio de survie"));
        var cosmetic = new ItemStack(Items.AMETHYST_SHARD);
        curios.getStacks().setStackInSlot(0, equipment.copy());
        curios.getCosmeticStacks().setStackInSlot(1, cosmetic.copy());
        curios.getRenders().set(0, false);
        var survivalCurios = slots.capture(victim);
        var corruptSlots = survivalCurios.copy();
        var invalid = corruptSlots.getCompound("curios").getCompound("reapxr_test");
        invalid.getCompound("Stacks").put("Items", new ListTag());
        invalid.getCompound("Cosmetics").putInt("Size", 1);
        try {
            slots.replace(victim, corruptSlots);
            test.fail("Invalid Curios snapshot was accepted");
        } catch (IOException expected) {
            test.assertTrue(survivalCurios.equals(slots.capture(victim)), "Invalid snapshot altered equipped Curios");
        }
        var inventoryHooks = new CuriosInventoryHooks(p -> runtime.session(p.getUUID()).isEmpty());
        bus.register(inventoryHooks);
        try {
            test.assertTrue(curios.getStacks().isItemValid(1, equipment), "Curios fixture tag was not loaded");
            binding.start();
            test.assertTrue(binding.login(lead, victim.connection) == LoginDisposition.NORMAL
                    && binding.login(teammate.getUUID(), teammate.connection) == LoginDisposition.NORMAL,
                    "Shared runtime did not admit normal connections");
            test.assertTrue(command(commands, victim, "start 1") == 0 && controller.available(),
                    "Unconfigured map acquired a reservation");
            test.assertTrue(command(commands, victim, "start 0") == 1, "Could not start arena session");
            test.assertTrue(curios.getStacks().getStackInSlot(0).isEmpty()
                    && curios.getCosmeticStacks().getStackInSlot(1).isEmpty(),
                    "Survival Curios were not isolated on arena entry");
            test.assertTrue(!curios.getStacks().isItemValid(1, equipment), "Arena accepted normal Curios equip");
            var session = runtime.session(lead).orElseThrow();
            test.assertTrue(command(commands, victim, "wave") == 1, "Could not start first wave");
            runtime.tick(now, date);
            var mob = zombieAt(level, enemySpawn);
            checkGunfire(test, level, session, world, victim, mob);
            runtime.tick(now, date);
            mob = zombieAt(level, enemySpawn);
            var outsider = EntityType.ZOMBIE.create(level);
            test.assertTrue(outsider != null, "Could not create an unrelated zombie");
            outsider.moveTo(enemySpawn.getX() + .5, enemySpawn.getY(), enemySpawn.getZ() + .5, 0, 0);
            victim.setHealth(3);
            test.assertTrue(!victim.hurt(victim.damageSources().mobAttack(outsider), 10)
                    && victim.getHealth() == 3 && victim.invulnerableTime == 0,
                    "Unregistered zombie reached native damage processing");
            victim.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 200));
            victim.setAbsorptionAmount(4);
            var strike = victim.damageSources().mobAttack(mob);
            test.assertTrue(victim.hurt(strike, 5) && victim.getHealth() == 2
                    && victim.getAbsorptionAmount() == 0
                    && session.life(lead).orElseThrow() == ZombieRun.Life.ACTIVE,
                    "Native absorption was not applied exactly once");
            victim.invulnerableTime = 0;
            victim.hurt(strike, 10);
            test.assertTrue(victim.isAlive() && victim.getHealth() == 1
                    && victim.getForcedPose() == Pose.SWIMMING
                    && session.life(lead).orElseThrow() == ZombieRun.Life.DOWNED,
                    "Lethal hit did not project a downed player");
            test.assertTrue(!victim.hurt(strike, 10) && victim.getHealth() == 1,
                    "Downed player received another hit");

            test.assertTrue(damage.revive(teammate, victim) && victim.getForcedPose() == null
                    && victim.getHealth() == victim.getMaxHealth() / 2
                    && session.life(lead).orElseThrow() == ZombieRun.Life.ACTIVE,
                    "Teammate could not revive the downed player");
            victim.invulnerableTime = 0;
            victim.hurt(strike, 100);
            teammate.hurt(strike, 100);
            test.assertTrue(teammate.isAlive() && teammate.isSpectator()
                    && session.life(teammate.getUUID()).orElseThrow() == ZombieRun.Life.ELIMINATED,
                    "Last fighter died in vanilla instead of entering spectator mode");

            // Verify that arena items and changed render preferences cannot leak into survival.
            curios.getStacks().setStackInSlot(1, new ItemStack(Items.IRON_INGOT));
            curios.getRenders().set(0, true);
            test.assertTrue(curios.getStacks().extractItem(1, 1, false).isEmpty(),
                    "Arena accepted normal Curios unequip");
            test.assertTrue(command(commands, victim, "leave") == 1, "Arena recovery failed: " + session.failure());
            test.assertTrue(controller.available() && nativeFactory.get().ready(List.of(lead), 0)
                    && victim.getInventory().getItem(7).is(Items.EMERALD)
                    && victim.getInventory().getItem(7).getCount() == 5
                    && victim.getForcedPose() == null && !teammate.isSpectator()
                    && !recovery.pending(lead) && !recovery.pending(teammate.getUUID()),
                    "Survival state was not restored after the downed player left");
            test.assertTrue(survivalCurios.equals(slots.capture(victim))
                    && ItemStack.matches(curios.getStacks().getStackInSlot(0), equipment)
                    && ItemStack.matches(curios.getCosmeticStacks().getStackInSlot(1), cosmetic)
                    && curios.getStacks().getStackInSlot(1).isEmpty()
                    && !curios.getRenders().get(0)
                    && !curios.getStacks().extractItem(0, 1, true).isEmpty(),
                    "Curios survival state or normal access was not restored");
            var profile = store.read(lead).orElseThrow();
            test.assertTrue(profile.active() == null && profile.statistics().history().stream()
                    .anyMatch(result -> result.matchId().equals(session.id())), "Zombies profile was not settled");
            test.assertTrue(command(commands, victim, "start 0") == 1, "Failed to start the reconnect session");
            var interrupted = runtime.session(lead).orElseThrow();
            test.assertTrue(recovery.pending(lead) && recovery.pending(teammate.getUUID()),
                    "Reconnect session did not save both inventories");
            var identity = victim.getGameProfile();
            server.getPlayerList().remove(victim);
            test.assertTrue(server.getPlayerList().getPlayer(lead) == null, "Old connection remained registered");
            binding.logout(lead, victim.connection);
            test.assertTrue(interrupted.state() == ZombieSession.State.CLOSING && recovery.pending(lead)
                    && !recovery.pending(teammate.getUUID()) && controller.zombieEquipmentLease(interrupted.id(), lead, world),
                    "Offline recovery did not retain the correct player snapshot and lease");
            test.assertTrue(!runtime.recoverLogin(lead), "Offline player bypassed the pending recovery");

            var replacement = InventoryTests.connectedPlayer(test, identity);
            test.assertTrue(replacement != victim && server.getPlayerList().getPlayer(lead) == replacement,
                    "Reconnect did not load a fresh player");
            test.assertTrue(binding.login(lead, replacement.connection) == LoginDisposition.NORMAL
                    && !recovery.pending(lead)
                    && runtime.count() == 0 && controller.available(),
                    "Reconnect did not release the resolved recovery");
            test.assertTrue(replacement.getInventory().getItem(7).is(Items.EMERALD)
                    && replacement.getInventory().getItem(7).getCount() == 5
                    && survivalCurios.equals(slots.capture(replacement)),
                    "Reconnect did not restore the real vanilla and Curios inventories");
            test.succeed();
        } finally {
            binding.stop();
            bus.unregister(inventoryHooks);
            bus.unregister(gunHooks);
            bus.unregister(damage);
            bus.unregister(guard);
        }
    }

    private static Zombie zombieAt(ServerLevel level, BlockPos spawn) {
        return level.getEntitiesOfClass(Zombie.class, new AABB(spawn)).stream().findFirst().orElseThrow();
    }

    private static void checkGunfire(GameTestHelper test, ServerLevel level, ZombieSession session,
                                     String world, ServerPlayer shooter, Zombie mob) {
        var operator = IGunOperator.fromLivingEntity(shooter);
        operator.draw(shooter::getMainHandItem);
        test.assertTrue(operator.getCacheProperty() != null, "TaCZ draw did not initialize projectile properties");
        var gun = IGun.getIGunOrNull(shooter.getMainHandItem());
        var gunId = gun.getGunId(shooter.getMainHandItem());
        test.assertTrue(session.effects().pack(session.id(), world, shooter.getUUID(), gunId.toString(),
                true, ZombieShopRules.PACK_MULTIPLIER), "Could not stage a test upgrade");
        var outsider = EntityType.ZOMBIE.create(level);
        test.assertTrue(outsider != null, "Missing outside test target");
        outsider.setNoAi(true);
        outsider.moveTo(shooter.getX(), shooter.getY(), shooter.getZ() - 3, 0, 0);
        test.assertTrue(level.addFreshEntity(outsider), "Could not spawn outside test target");

        var probe = new ShotProbe();
        var bus = NeoForge.EVENT_BUS;
        bus.register(probe);
        try {
            shootAt(level, shooter, outsider);
            test.assertTrue(probe.impacts == 1 && probe.target == outsider && probe.canceled && outsider.getHealth() == outsider.getMaxHealth(),
                    "A TaCZ projectile crossed the arena boundary");
            probe.substituteGun = true;
            shootAt(level, shooter, mob);
            test.assertTrue(probe.impacts == 2 && probe.target == mob && probe.canceled && mob.getHealth() == mob.getMaxHealth(),
                    "A mismatched gun ID reached the target");
            probe.substituteGun = false;

            var start = shooter.position();
            shooter.setPos(start.add(0, 0, 5));
            shooter.setOldPosAndRot();
            shootAt(level, shooter, mob);
            test.assertTrue(probe.impacts == 3 && probe.target == mob && probe.canceled && mob.getHealth() == mob.getMaxHealth(),
                    "A player outside the arena damaged its zombie");
            shooter.setPos(start);
            shooter.setOldPosAndRot();

            mob.setHealth(1);
            shootAt(level, shooter, mob);
            test.assertTrue(probe.impacts == 4 && probe.target == mob && !probe.canceled && probe.base > 0
                    && Math.abs(probe.adjusted - probe.base * ZombieShopRules.PACK_MULTIPLIER) < .001f,
                    "Arena projectile did not receive exactly one upgrade");
            test.assertTrue(mob.isDeadOrDying() && session.hud(shooter.getUUID()).orElseThrow().wave().points() == 100,
                    "TaCZ impact did not score a zombie kill");
        } finally {
            bus.unregister(probe);
            outsider.discard();
        }
    }

    private static void shootAt(ServerLevel level, ServerPlayer shooter, Zombie target) {
        var stack = shooter.getMainHandItem();
        var gun = IGun.getIGunOrNull(stack);
        var gunId = gun.getGunId(stack);
        var data = TimelessAPI.getCommonGunIndex(gunId).orElseThrow().getGunData();
        var bullet = new EntityKineticBullet(level, shooter, stack, data.getAmmoId(), gunId,
                gun.getGunDisplayId(stack), false, data, data.getBulletData());
        var trajectory = target.getBoundingBox().getCenter().subtract(bullet.position());
        if (trajectory.lengthSqr() > 36) {
            throw new IllegalStateException("TaCZ projectile origin differs from the muzzle: " + bullet.position());
        }
        bullet.setDeltaMovement(trajectory.scale(1.1));
        if (!level.addFreshEntity(bullet)) throw new IllegalStateException("Could not spawn the TaCZ projectile");
        try {
            bullet.tick();
        } finally {
            bullet.discard();
        }
    }

    public static final class ShotProbe {
        private Entity target;
        private int impacts;
        private float base, adjusted;
        private boolean canceled, substituteGun;

        @SubscribeEvent(priority = EventPriority.HIGH)
        public void beforeHit(EntityHurtByGunEvent.Pre event) {
            base = event.getBaseAmount();
            if (substituteGun) event.setGunId(ResourceLocation.parse("tacz:m4a1"));
        }

        @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
        public void afterHit(EntityHurtByGunEvent.Pre event) {
            impacts++;
            target = event.getHurtEntity();
            canceled = event.isCanceled();
            adjusted = event.getBaseAmount();
        }
    }

    private static Block block(BlockPos pos) {
        return new Block(pos.getX(), pos.getY(), pos.getZ());
    }

    private static int command(CommandDispatcher<CommandSourceStack> commands, ServerPlayer player,
                               String action) throws IOException {
        try {
            return commands.execute("reapxr_zombies " + action, player.createCommandSourceStack());
        } catch (CommandSyntaxException error) {
            throw new IOException("Zombies command failed", error);
        }
    }

    private static final class NoInteractions implements ZombieInteractions.World {
        public Optional<ZombieInteractions.Actor> actor(UUID player) { return Optional.empty(); }
        public Optional<ZombieInteractions.Target> target(ZombieCommerce.Access access, long id) { return Optional.empty(); }
        public boolean visible(UUID player, ZombieInteractions.Target target) { return false; }
        public boolean authorize(UUID player, ZombieCommerce.Access access, long id) { return false; }
        public boolean give(UUID player, ZombieShopRules.Offer offer, int units) { return false; }
        public boolean pack(UUID player, float multiplier) { return false; }
        public boolean perk(UUID player, ZombieRules.Perk perk) { return false; }
        public boolean openZone(UUID player, ZombieShopRules.Zone zone) { return false; }
        public boolean power(UUID player, ZombieCommerce.Drop drop) { return false; }
        public boolean available(ZombieShopRules.Offer offer) { return false; }
    }
}
