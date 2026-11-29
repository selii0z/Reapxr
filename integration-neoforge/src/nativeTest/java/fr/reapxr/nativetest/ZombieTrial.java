package fr.reapxr.nativetest;

import com.tacz.guns.api.item.IGun;
import fr.reapxr.games.core.ArenaDefinition.Block;
import fr.reapxr.games.core.ArenaDefinition.Bounds;
import fr.reapxr.games.core.ArenaIsolation;
import fr.reapxr.games.core.ArmoryCatalog;
import fr.reapxr.games.core.GameCoordinator;
import fr.reapxr.games.core.GamesLobby;
import fr.reapxr.games.core.MilitaryProfileStore;
import fr.reapxr.games.core.MilitaryProgressService;
import fr.reapxr.games.core.ReapxrServerRuntime;
import fr.reapxr.games.core.SurvivalSnapshotStore;
import fr.reapxr.games.core.WeaponProgress;
import fr.reapxr.games.neoforge.ArenaProtectionHooks;
import fr.reapxr.games.neoforge.CuriosInventoryHooks;
import fr.reapxr.games.neoforge.MinecraftEquipmentGate;
import fr.reapxr.games.neoforge.MinecraftInventoryGuard;
import fr.reapxr.games.neoforge.MinecraftModSlotRegistry;
import fr.reapxr.games.neoforge.MinecraftPlayerSnapshot;
import fr.reapxr.games.neoforge.MinecraftSurvivalState;
import fr.reapxr.games.neoforge.ReapxrMod;
import fr.reapxr.games.neoforge.ReapxrRuntimeAssembly;
import fr.reapxr.games.neoforge.TaCZNativeHooks;
import fr.reapxr.games.neoforge.ZombieMinecraftCombat;
import fr.reapxr.games.neoforge.ZombieMinecraftDamage;
import fr.reapxr.games.neoforge.ZombieMinecraftLife;
import fr.reapxr.games.neoforge.ZombieMinecraftShop;
import fr.reapxr.games.neoforge.ZombieNativeAuthority;
import fr.reapxr.games.neoforge.ZombieNativeFactory;
import fr.reapxr.games.zombies.ZombieArenaPlan;
import fr.reapxr.games.zombies.ZombieCombat.Position;
import fr.reapxr.games.zombies.ZombieProfileLifecycle;
import fr.reapxr.games.zombies.ZombieProgress;
import fr.reapxr.games.zombies.ZombieRecovery;
import fr.reapxr.games.zombies.ZombieServerRuntime;
import fr.reapxr.games.zombies.ZombieSession;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/** Disposable dedicated-server fixture for exercising the client entry point with real packets. */
final class ZombieTrial {
    private static final ResourceKey<Level> DIMENSION = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath("reapxr_native_tests", "zombie_trial"));
    private static final int FLOOR = 63;
    private static final BlockPos COUNTER = new BlockPos(7, FLOOR + 1, 24);
    private ReapxrServerRuntime runtime;
    private final ReapxrRuntimeAssembly assembly = new ReapxrRuntimeAssembly(server -> runtime, Clock.systemUTC().getZone());
    private ZombieNativeFactory factory;
    private MilitaryProfileStore store;

    void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.HIGH, this::start);
        bus.addListener(this::discardPersistedEntities);
        bus.addListener(this::close);
        assembly.register(bus);
        ReapxrMod.bindZombieShopServer(assembly.zombieEndpoint());
    }

    private void start(ServerStartedEvent event) {
        try {
            assemble(event);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not prepare Zombies trial", e);
        }
    }

    private void assemble(ServerStartedEvent event) throws IOException {
        var server = event.getServer();
        var level = Objects.requireNonNull(server.getLevel(DIMENSION), "Missing Zombies trial dimension");
        server.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        var plan = prepareArena(level);
        var world = DIMENSION.location().toString();
        var root = server.getWorldPath(LevelResource.ROOT).resolve("reapxr-zombie-trial");
        var snapshots = new SurvivalSnapshotStore(root.resolve("pending"));
        var slots = MinecraftModSlotRegistry.forInstalledMods(Set.of(), Map.of());
        var codec = new MinecraftPlayerSnapshot(new MinecraftSurvivalState(slots));
        store = new MilitaryProfileStore(root.resolve("profiles"));
        var catalog = ArmoryCatalog.base();
        var progress = new MilitaryProgressService(store, catalog, rank -> 100, WeaponProgress::proposedCurve);
        var controller = CuriosPacketTests.testController(root, store, snapshots, catalog, progress, world,
                (id, payload) -> {
                    var player = server.getPlayerList().getPlayer(id);
                    if (player == null) return false;
                    codec.restoreAndVerify(player, payload);
                    return true;
                });
        runtime = new ReapxrServerRuntime(controller, catalog,
                () -> new GamesLobby.Policy(Set.of(GameCoordinator.Mode.ZOMBIES), 4, 0),
                id -> server.getPlayerList().getPlayer(id) != null, new ZombieServerRuntime.Factory() {
                    public boolean ready(List<UUID> members, int map) { return factory.ready(members, map); }
                    public ZombieSession create(UUID id, UUID leader, List<UUID> members, int map) {
                        return factory.create(id, leader, members, map);
                    }
                }, Clock.systemUTC());
        var zombies = runtime.zombies();
        var authority = new ZombieNativeAuthority(server, controller, zombies, entity -> factory.identify(entity));
        var life = new ZombieMinecraftLife(server, zombies, new ZombieMinecraftLife.Authority() {
            public boolean owns(ServerPlayer player, UUID session) { return factory.owns(player, session); }
            public void suspendCombat(ServerPlayer player) { player.stopUsingItem(); }
        });
        var damage = new ZombieMinecraftDamage(zombies, authority, life);
        var profiles = new ZombieProfileLifecycle(store, progress, new ZombieProgress(progress, root.resolve("records")));
        var bus = NeoForge.EVENT_BUS;
        var shop = new ZombieMinecraftShop(level, COUNTER, Blocks.EMERALD_BLOCK);
        factory = new ZombieNativeFactory(level, plan, new ZombieRecovery(snapshots), slots, profiles, bus,
                runtime.binding()::ready, id -> shop.bind(id, player -> factory.owns(player, id)),
                new ZombieMinecraftCombat.Authority() {
                    public boolean fighter(ServerPlayer player, UUID session) { return factory.fighter(player, session); }
                    public void blast(ServerPlayer player, UUID session, Position position, float amount) {
                        damage.blast(player, position);
                    }
                }, life);
        var equipment = new MinecraftEquipmentGate(controller, player -> null, authority);
        var isolation = new ArenaIsolation(world);
        MinecraftInventoryGuard.install(candidate -> candidate == server ? equipment : null);
        new ArenaProtectionHooks(candidate -> isolation, candidate -> equipment,
                (player, stack) -> IGun.getIGunOrNull(stack) != null, candidate -> damage).register(bus);
        shop.register(bus, assembly.zombieEndpoint());
        bus.register(new CuriosInventoryHooks());
        damage.register(bus);
        new TaCZNativeHooks(candidate -> null, candidate -> damage).register(bus);
    }

    private void discardPersistedEntities(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && event.getLevel().dimension().equals(DIMENSION)
                && !(event.getEntity() instanceof Player)) event.setCanceled(true);
    }

    private void close(ServerStoppedEvent event) {
        if (store == null) return;
        try {
            store.close();
        } catch (IOException e) {
            System.getLogger(ZombieTrial.class.getName()).log(System.Logger.Level.ERROR, "Trial profile close failed", e);
        }
    }

    private static ZombieArenaPlan prepareArena(ServerLevel level) {return prepareArena(level,0);}
    // The shared trial uses an offset outside all three PvP manifests.
    static ZombieArenaPlan prepareArena(ServerLevel level,int offset) {
        if(!level.getServer().isSameThread()||!level.players().isEmpty()
            ||(!level.dimension().equals(DIMENSION)&&!level.dimension().equals(PvpTrialTerrain.DIMENSION)))
            throw new IllegalStateException("Unsafe Zombies trial dimension");
        room(level,offset,0,15);
        room(level,offset,19,25);
        level.setBlockAndUpdate(counter(offset), Blocks.EMERALD_BLOCK.defaultBlockState());
        var entries = List.of(at(offset+4, 2), at(offset+6, 2), at(offset+8, 2), at(offset+10, 2));
        var shop = List.of(at(offset+4, 22), at(offset+6, 22), at(offset+8, 22), at(offset+10, 22));
        var spawns = List.of(at(offset+4, 11), at(offset+8, 12), at(offset+11, 11));
        var field = new Bounds(new Block(offset, FLOOR, 0), new Block(offset+15, FLOOR + 5, 15));
        var shelter = new Bounds(new Block(offset, FLOOR, 19), new Block(offset+15, FLOOR + 5, 25));
        return new ZombieArenaPlan(new Bounds(field.min(), shelter.max()), field, shelter, entries, shop, spawns);
    }
    static BlockPos counter(int offset){return COUNTER.offset(offset,0,0);}

    private static Block at(int x, int z) { return new Block(x, FLOOR + 1, z); }

    private static void room(ServerLevel level,int offset, int minZ, int maxZ) {
        for (int x = 0; x <= 15; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                level.setBlockAndUpdate(new BlockPos(x+offset, FLOOR, z), Blocks.SMOOTH_STONE.defaultBlockState());
                level.setBlockAndUpdate(new BlockPos(x+offset, FLOOR + 5, z), Blocks.SEA_LANTERN.defaultBlockState());
                for (int y = FLOOR + 1; y < FLOOR + 5; y++) {
                    var wall = x == 0 || x == 15 || z == minZ || z == maxZ;
                    level.setBlockAndUpdate(new BlockPos(x+offset, y, z), (wall ? Blocks.STONE_BRICKS : Blocks.AIR).defaultBlockState());
                }
            }
        }
    }
}
