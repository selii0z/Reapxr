package fr.reapxr.games.neoforge;

import fr.reapxr.games.zombies.ZombieCommerce;
import fr.reapxr.games.zombies.ZombieInteractions;
import fr.reapxr.games.zombies.ZombieRules;
import fr.reapxr.games.zombies.ZombieShopRules;
import java.io.IOException;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** A configured counter in one physical arena. Purchases recheck the live block and reach. */
public final class ZombieMinecraftShop {
    private final ServerLevel level;
    private final BlockPos counter;
    private final Block block;

    public ZombieMinecraftShop(ServerLevel level, BlockPos counter, Block block) {
        this.level = Objects.requireNonNull(level);
        this.counter = Objects.requireNonNull(counter).immutable();
        this.block = Objects.requireNonNull(block);
    }

    public void register(IEventBus bus, ZombieRuntimeHooks endpoint) {
        // The counter is handled before ordinary right-click protection. Always suppress vanilla use.
        bus.addListener(EventPriority.HIGH, (PlayerInteractEvent.RightClickBlock event) -> {
            if (event.getLevel() != level || !event.getPos().equals(counter) || !mounted()
                    || !(event.getEntity() instanceof ServerPlayer player)) return;
            event.setCanceled(true);
            if (event.getHand() != InteractionHand.MAIN_HAND) return;
            try {
                endpoint.openShop(player);
            } catch (IOException failure) {
                System.getLogger(ZombieMinecraftShop.class.getName()).log(
                        System.Logger.Level.WARNING, "Could not send Zombies shop", failure);
            }
        });
    }

    public ZombieInteractions.World bind(UUID session, Predicate<ServerPlayer> owns) {
        return new Session(Objects.requireNonNull(session), Objects.requireNonNull(owns));
    }

    private boolean mounted() {
        return level.getServer().isSameThread() && level.hasChunkAt(counter) && level.getBlockState(counter).is(block);
    }

    private static ZombieInteractions.Position position(Vec3 pos) {
        return new ZombieInteractions.Position(pos.x, pos.y, pos.z);
    }

    private final class Session implements ZombieInteractions.World {
        private final UUID id;
        private final String dimension = level.dimension().location().toString();
        private final Predicate<ServerPlayer> owns;

        private Session(UUID id, Predicate<ServerPlayer> owns) {
            this.id = id;
            this.owns = owns;
        }

        private ServerPlayer player(UUID id) {
            if (!level.getServer().isSameThread()) return null;
            var player = level.getServer().getPlayerList().getPlayer(id);
            return player != null && player.serverLevel() == level && player.isAlive()
                    && !player.isSpectator() && owns.test(player) ? player : null;
        }

        public Optional<ZombieInteractions.Actor> actor(UUID playerId) {
            return Optional.ofNullable(player(playerId))
                    .map(p -> new ZombieInteractions.Actor(id, dimension, position(p.position())));
        }

        public Optional<ZombieInteractions.Target> target(ZombieCommerce.Access access, long target) {
            if (access != ZombieCommerce.Access.SHOP || target != 0 || !mounted()) return Optional.empty();
            return Optional.of(new ZombieInteractions.Target(access, target, id, dimension, position(counter.getCenter())));
        }

        public boolean visible(UUID playerId, ZombieInteractions.Target target) {
            var player = player(playerId);
            if (player == null) return false;
            var hit = level.clip(new ClipContext(player.getEyePosition(), counter.getCenter(),
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(counter);
        }

        public boolean authorize(UUID player, ZombieCommerce.Access access, long target) {
            return access == ZombieCommerce.Access.SHOP && mounted();
        }

        public boolean give(UUID playerId, ZombieShopRules.Offer offer, int units) {
            var player = player(playerId);
            return player != null && ZombieTaCZPurchases.give(player, offer, units);
        }

        public boolean available(ZombieShopRules.Offer offer) { return ZombieTaCZPurchases.available(offer); }
        public boolean pack(UUID player, float multiplier) { return false; }
        public boolean perk(UUID player, ZombieRules.Perk perk) { return false; }
        public boolean openZone(UUID player, ZombieShopRules.Zone zone) { return false; }
        public boolean power(UUID player, ZombieCommerce.Drop drop) { return false; }
    }
}
