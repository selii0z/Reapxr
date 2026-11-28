package fr.reapxr.games.neoforge;

import fr.reapxr.games.zombies.ZombieArenaPlan;
import fr.reapxr.games.zombies.ZombieHudSender;
import fr.reapxr.games.zombies.ZombieInteractions;
import fr.reapxr.games.zombies.ZombieProfileLifecycle;
import fr.reapxr.games.zombies.ZombieRecovery;
import fr.reapxr.games.zombies.ZombieServerRuntime;
import fr.reapxr.games.zombies.ZombieSession;
import fr.reapxr.games.zombies.ZombieSpawnBridge;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;

/** A server-owned, prebuilt Zombies arena. Admission is available only with native guards and recovery. */
public final class ZombieNativeFactory implements ZombieServerRuntime.Factory {
    private final ServerLevel level;
    private final ZombieArenaPlan plan;
    private final ZombieRecovery recovery;
    private final MinecraftModSlotRegistry slots;
    private final MinecraftPlayerSnapshot snapshots;
    private final ZombieProfileLifecycle profiles;
    private final ZombieChunkTickets tickets;
    private final ZombieHudSender hud = new ZombieHudSender();
    private final IEventBus gameBus;
    private final BooleanSupplier ready;
    private final Function<UUID, ZombieInteractions.World> interactions;
    private final ZombieMinecraftCombat.Authority combatAuthority;
    private final ZombieMinecraftLife life;
    private SessionInfrastructure current;

    public ZombieNativeFactory(ServerLevel level, ZombieArenaPlan plan, ZombieRecovery recovery,
                               MinecraftModSlotRegistry slots, ZombieProfileLifecycle profiles,
                               IEventBus gameBus, BooleanSupplier ready,
                               Function<UUID, ZombieInteractions.World> interactions,
                               ZombieMinecraftCombat.Authority combatAuthority, ZombieMinecraftLife life) {
        this.level = Objects.requireNonNull(level);
        this.plan = Objects.requireNonNull(plan);
        this.recovery = Objects.requireNonNull(recovery);
        this.slots = Objects.requireNonNull(slots);
        this.profiles = Objects.requireNonNull(profiles);
        this.gameBus = Objects.requireNonNull(gameBus);
        this.ready = Objects.requireNonNull(ready);
        this.interactions = Objects.requireNonNull(interactions);
        this.combatAuthority = Objects.requireNonNull(combatAuthority);
        this.life = Objects.requireNonNull(life);
        snapshots = new MinecraftPlayerSnapshot(new MinecraftSurvivalState(slots));
        tickets = new ZombieChunkTickets(level);
    }

    @Override
    public boolean ready(List<UUID> members, int map) {
        return level.getServer().isSameThread() && map == 0 && current == null && ready.getAsBoolean()
                && tickets.retry() && members.stream().allMatch(id -> {
                    var player = level.getServer().getPlayerList().getPlayer(id);
                    return player != null && player.isAlive() && !player.isRemoved() && !player.isSpectator();
                });
    }

    public Optional<ZombieSpawnBridge.Identity> identify(LivingEntity entity) {
        return current == null ? Optional.empty() : current.prepared.spawns().identify(entity);
    }

    public boolean owns(ServerPlayer player, UUID session) {
        return current != null && current.arena.owns(player, session);
    }

    public boolean fighter(ServerPlayer player, UUID session) {
        return owns(player, session) && current.arena.arrived(player, false);
    }

    @Override
    public ZombieSession create(UUID id, UUID leader, List<UUID> members, int map) {
        if (!ready(members, map)) throw new IllegalStateException("Zombies arena is unavailable");
        var infrastructure = new SessionInfrastructure();
        infrastructure.arena = new ZombieMinecraftArena(level, id, plan, infrastructure);
        var points = plan.enemies().stream().map(pos -> new BlockPos(pos.x(), pos.y(), pos.z())).toList();
        infrastructure.prepared = ZombieMinecraftAssembly.prepare(id, profiles::allocate, leader, members, map,
                false, true, id.getLeastSignificantBits(), level, plan.bounds(), points, recovery, snapshots,
                infrastructure.arena, interactions.apply(id), combatAuthority, profiles, hud, life);
        return infrastructure.prepared.session();
    }

    private final class SessionInfrastructure implements ZombieMinecraftArena.Infrastructure {
        private ZombieMinecraftArena arena;
        private ZombieMinecraftAssembly.Prepared prepared;
        private ZombieMinecraftCombat.Events events;

        public boolean acquire(UUID id, Set<ZombieArenaPlan.Chunk> chunks) throws IOException {
            if (current != null || !tickets.acquire(id, chunks)) return false;
            try {
                events = prepared.attachCombatEvents(gameBus);
                prepared.combat().enable();
                current = this;
                return true;
            } catch (RuntimeException failure) {
                try {
                    if (events != null) events.close();
                } catch (RuntimeException rollback) {
                    failure.addSuppressed(rollback);
                }
                try {
                    tickets.release(id);
                } catch (IOException rollback) {
                    failure.addSuppressed(rollback);
                }
                throw failure;
            }
        }

        public void clear(UUID id) {
            // ZombieSession has already confirmed the disappearance of all owned spawns.
            if (events != null) {
                events.close();
                events = null;
            }
        }

        public void release(UUID id) throws IOException {
            tickets.release(id);
            if (current == this) current = null;
        }

        public void isolateSlots(ServerPlayer player) throws IOException { slots.isolate(player); }
        public void cleanupSlots(ServerPlayer player) throws IOException { slots.isolate(player); }
    }
}
