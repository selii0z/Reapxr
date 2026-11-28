package fr.reapxr.nativetest;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.entity.EntityKineticBullet;
import fr.reapxr.games.core.ArenaDefinition.Block;
import fr.reapxr.games.core.ArenaDefinition.Bounds;
import fr.reapxr.games.core.SurvivalSnapshotStore;
import fr.reapxr.games.neoforge.CuriosInventoryHooks;
import fr.reapxr.games.neoforge.MinecraftModSlotRegistry;
import fr.reapxr.games.neoforge.MinecraftPlayerSnapshot;
import fr.reapxr.games.neoforge.MinecraftSurvivalState;
import fr.reapxr.games.neoforge.TaCZNativeHooks;
import fr.reapxr.games.neoforge.ZombieArenaInfrastructure;
import fr.reapxr.games.neoforge.ZombieChunkTickets;
import fr.reapxr.games.neoforge.ZombieMinecraftArena;
import fr.reapxr.games.neoforge.ZombieMinecraftCombat;
import fr.reapxr.games.neoforge.ZombieMinecraftDamage;
import fr.reapxr.games.neoforge.ZombieMinecraftLife;
import fr.reapxr.games.neoforge.ZombieMinecraftSpawns;
import fr.reapxr.games.neoforge.ZombieNativeAuthority;
import fr.reapxr.games.zombies.ZombieArenaPlan;
import fr.reapxr.games.zombies.ZombieCombat.Position;
import fr.reapxr.games.zombies.ZombieCommerce;
import fr.reapxr.games.zombies.ZombieHud;
import fr.reapxr.games.zombies.ZombieInteractions;
import fr.reapxr.games.zombies.ZombieRecovery;
import fr.reapxr.games.zombies.ZombieRules;
import fr.reapxr.games.zombies.ZombieRun;
import fr.reapxr.games.zombies.ZombieServerRuntime;
import fr.reapxr.games.zombies.ZombieSession;
import fr.reapxr.games.zombies.ZombieShopRules;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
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
        var players = Map.of(victim.getUUID(), victim, teammate.getUUID(), teammate);
        var slots = MinecraftModSlotRegistry.forInstalledMods(Set.of(), Map.of());
        var snapshots = new MinecraftPlayerSnapshot(new MinecraftSurvivalState(slots));
        var recovery = new ZombieRecovery(new SurvivalSnapshotStore(server.getWorldPath(LevelResource.ROOT)
                .resolve("reapxr-native-tests").resolve(victim.getUUID().toString())));
        var reservation = new Reservation();
        var tickets = new ZombieChunkTickets(level);
        class Factory implements ZombieServerRuntime.Factory {
            private ZombieMinecraftArena arena;
            private ZombieMinecraftSpawns spawns;
            private ZombieMinecraftCombat combat;
            private ZombieMinecraftLife life;

            public boolean ready(List<UUID> roster, int map) { return true; }

            public ZombieSession create(UUID id, UUID leader, List<UUID> roster, int map) {
                arena = new ZombieMinecraftArena(level, id, plan, new ZombieArenaInfrastructure(tickets, slots, session -> {}));
                spawns = new ZombieMinecraftSpawns(level, id, field, List.of(enemySpawn));
                combat = new ZombieMinecraftCombat(level, id, spawns, new ZombieMinecraftCombat.Authority() {
                    public boolean fighter(ServerPlayer player, UUID session) {
                        return arena.owns(player, session) && arena.arrived(player, false);
                    }

                    public void blast(ServerPlayer player, UUID session, Position position, float damage) {
                        test.fail("Unexpected explosive zombie");
                    }
                });
                return new ZombieSession(id, 1, leader, roster, map, false, 0, world, field,
                        recovery, new Host(arena, players, snapshots, life), spawns, combat, new NoInteractions());
            }
        }
        var factory = new Factory();
        var runtime = new ZombieServerRuntime(factory, reservation);
        var authority = new ZombieNativeAuthority(server, runtime,
                (session, player, dimension) -> session.equals(reservation.owner)
                        && world.equals(dimension) && players.containsKey(player),
                entity -> factory.spawns == null ? Optional.empty() : factory.spawns.identify(entity));
        var life = new ZombieMinecraftLife(server, runtime, new ZombieMinecraftLife.Authority() {
            public boolean owns(ServerPlayer player, UUID session) { return factory.arena.owns(player, session); }
            public void suspendCombat(ServerPlayer player) {}
        });
        factory.life = life;
        var damage = new ZombieMinecraftDamage(runtime, authority, life);
        var bus = NeoForge.EVENT_BUS;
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
            runtime.enable();
            test.assertTrue(runtime.start(lead, List.of(lead, teammate.getUUID()), 0, now, date)
                    == ZombieServerRuntime.Start.STARTED, "Could not start arena session");
            test.assertTrue(curios.getStacks().getStackInSlot(0).isEmpty()
                    && curios.getCosmeticStacks().getStackInSlot(1).isEmpty(),
                    "Survival Curios were not isolated on arena entry");
            test.assertTrue(!curios.getStacks().isItemValid(1, equipment), "Arena accepted normal Curios equip");
            var session = runtime.session(lead).orElseThrow();
            try (var events = factory.combat.attach(bus, session::mayTarget, session::death)) {
                factory.combat.enable();
                test.assertTrue(runtime.wave(lead), "Could not start first wave");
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
                test.assertTrue(runtime.abortAll(now, date), "Arena recovery failed: " + session.failure());
            }
            test.assertTrue(!tickets.blocked() && reservation.owner == null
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
            test.succeed();
        } finally {
            runtime.abortAll(now, date);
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

    private static final class Reservation implements ZombieServerRuntime.Reservation {
        private UUID owner;
        public boolean reserve(UUID session, Set<UUID> members) {
            if (owner != null) return false;
            owner = session;
            return true;
        }
        public void release(UUID session) {
            if (!session.equals(owner)) throw new IllegalStateException("Foreign reservation");
            owner = null;
        }
    }

    private record Host(ZombieMinecraftArena arena, Map<UUID, ServerPlayer> players,
                        MinecraftPlayerSnapshot snapshots, ZombieMinecraftLife life)
            implements ZombieSession.Host, ZombieRecovery.VerifiedPort {
        public boolean reserve(UUID session, List<UUID> members) throws IOException { return arena.reserve(session, members); }
        public byte[] capture(UUID player) throws IOException { return snapshots.capture(players.get(player)); }
        public void enter(UUID player, UUID session, long sequence, int board, LocalDate date) throws IOException {
            arena.enter(players.get(player), session);
        }
        public ZombieSession.Presence presence(UUID player) {
            return arena.arrived(players.get(player), false) ? ZombieSession.Presence.ARENA : ZombieSession.Presence.ABSENT;
        }
        public void hud(UUID player, UUID session, Optional<ZombieHud.View> view) {}
        public void settle(UUID player, UUID session, long sequence, Optional<ZombieRun.Result> result, Instant end, LocalDate date) {}
        public boolean move(UUID player, boolean shop) { return !shop; }
        public boolean revive(UUID helper, UUID target) { return life.revivePhysical(players.get(helper), players.get(target)); }
        public void clearArena(UUID session) throws IOException { arena.clear(session); }
        public void cleanup(UUID player, UUID session) throws IOException {
            players.get(player).setForcedPose(null);
            arena.cleanup(player, session);
        }
        public void restoreVerified(UUID player, byte[] expected) throws IOException {
            snapshots.restoreAndVerify(players.get(player), expected);
        }
        public void release(UUID session) throws IOException { arena.release(session); }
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
