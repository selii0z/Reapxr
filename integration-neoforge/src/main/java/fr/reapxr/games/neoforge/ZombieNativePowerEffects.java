package fr.reapxr.games.neoforge;

import fr.reapxr.games.zombies.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import java.util.*;

/** Candidate native bridge, not compiled or registered. The runtime owns the registry and drop visuals. */
public final class ZombieNativePowerEffects implements ZombiePowerEffects.Port {
    public interface Registry {
        Optional<ServerPlayer> fighter(UUID session,UUID player);
        Optional<LivingEntity> zombie(UUID session,UUID entity,long token);
    }
    private final UUID session;
    private final ServerLevel level;
    private final Registry registry;
    public ZombieNativePowerEffects(UUID session,ServerLevel level,Registry registry){this.session=Objects.requireNonNull(session);this.level=Objects.requireNonNull(level);this.registry=Objects.requireNonNull(registry);}
    public boolean refill(UUID player){
        if(!level.getServer().isSameThread())return false;
        var p=registry.fighter(session,player).orElse(null);
        return p!=null&&p.getUUID().equals(player)&&p.level()==level&&ZombieMaxAmmo.refill(p);
    }
    public boolean discard(UUID entity,long token){
        if(!level.getServer().isSameThread())return false;
        var z=registry.zombie(session,entity,token).orElse(null);
        if(z==null||!z.getUUID().equals(entity)||z.level()!=level||!z.isAlive()||level.getEntity(entity)!=z)return false;
        // Registry callbacks must not dispatch lost/death synchronously during discard.
        z.discard();return z.isRemoved();
    }
}
