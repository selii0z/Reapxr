package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.MilitaryMatchController;
import fr.reapxr.games.zombies.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import java.util.*;
import java.util.function.Function;

/** Candidate, not compiled. Adapters resolve exact registered objects, never tags/packet UUIDs alone.
 * The common military dimension and lease are mandatory. Do not register damage bypass before
 * the native fatal-hit, TaCZ and mutation protections are installed. */
public final class ZombieNativeAuthority {
    private final MinecraftServer server;
    private final ZombieArenaAccess gate;
    private final Function<LivingEntity,Optional<ZombieSpawnBridge.Identity>> identify;
    public ZombieNativeAuthority(MinecraftServer server,MilitaryMatchController controller,ZombieServerRuntime runtime,
                                 Function<LivingEntity,Optional<ZombieSpawnBridge.Identity>> identify){
        this(server, runtime, Objects.requireNonNull(controller)::zombieEquipmentLease, identify);
    }
    public ZombieNativeAuthority(MinecraftServer server, ZombieServerRuntime runtime, ZombieArenaAccess.Lease lease,
                                 Function<LivingEntity,Optional<ZombieSpawnBridge.Identity>> identify) {
        this.server=Objects.requireNonNull(server);this.gate=new ZombieArenaAccess(runtime,lease);
        this.identify=Objects.requireNonNull(identify);
    }
    boolean applies(Entity entity) {
        return entity.getServer() == server && server.isSameThread();
    }
    ZombieArenaAccess.Player player(ServerPlayer p){
        if(!server.isSameThread()||p==null||p.getServer()!=server||p.isRemoved()||!p.isAlive()||p.isCreative()||p.isSpectator()||server.getPlayerList().getPlayer(p.getUUID())!=p)return null;
        return new ZombieArenaAccess.Player(p.getUUID(),p.serverLevel().dimension().location().toString(),new ZombieCombat.Position(p.getX(),p.getY(),p.getZ()));
    }
    ZombieArenaAccess.Zombie zombie(LivingEntity e){
        if(!server.isSameThread()||e==null||e.getServer()!=server||e.isRemoved()||!e.isAlive())return null;
        if(!(e.level() instanceof net.minecraft.server.level.ServerLevel level)||level.getEntity(e.getUUID())!=e)return null;
        var id=identify.apply(e).orElse(null);
        return id!=null&&id.entity().equals(e.getUUID())&&id.world().equals(level.dimension().location().toString())?new ZombieArenaAccess.Zombie(id,new ZombieCombat.Position(e.getX(),e.getY(),e.getZ())):null;
    }
    public boolean member(UUID id){return gate.member(id);}
    public ZombieDamageRouter router(ZombieServerRuntime runtime){return new ZombieDamageRouter(runtime,gate);}
    public boolean equipment(ServerPlayer p){try{return gate.equipment(player(p));}catch(RuntimeException ex){return false;}}
    public boolean playerHitsZombie(ServerPlayer p,LivingEntity e){try{return gate.playerHitsZombie(player(p),zombie(e));}catch(RuntimeException ex){return false;}}
    public boolean zombieHitsPlayer(LivingEntity e,ServerPlayer p){try{return gate.zombieHitsPlayer(zombie(e),player(p));}catch(RuntimeException ex){return false;}}
}
