package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.ArenaDefinition;
import fr.reapxr.games.zombies.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.IEventBus;
import java.util.*;

/** Composition root for one native arena, not a loader entrypoint. A server-owned factory supplies
 * a validated arena backend, interaction registry and combat authority. Construction has no world mutation.
 * The common admission lease, orphan recovery, all event guards and actual ModSlots implementation
 * must be installed before the caller may start this session or enable its combat port. */
public final class ZombieMinecraftAssembly {
    private ZombieMinecraftAssembly(){}
    public record Prepared(ZombieSession session,ZombieMinecraftSpawns spawns,ZombieMinecraftCombat combat,ZombieMinecraftHost host){
        public ZombieMinecraftCombat.Events attachCombatEvents(IEventBus gameBus) {
            return combat.attach(gameBus, session::mayTarget, session::death);
        }
    }
    public static Prepared prepare(UUID id,ZombieSession.Sequence sequence,UUID leader,List<UUID> members,int map,boolean personal,boolean eligible,long seed,
                                   ServerLevel level,ArenaDefinition.Bounds bounds,List<BlockPos> spawnPoints,
                                   ZombieRecovery recovery,MinecraftPlayerSnapshot snapshots,ZombieMinecraftHost.Arena arena,
                                   ZombieInteractions.World interactions,ZombieMinecraftCombat.Authority combatAuthority,
                                   ZombieProfileLifecycle profiles,ZombieHudSender hud,ZombieMinecraftLife life){
        Objects.requireNonNull(id);Objects.requireNonNull(level);Objects.requireNonNull(bounds);
        var server=level.getServer();if(!server.isSameThread())throw new IllegalStateException("Not server thread");
        var playerPort=new ZombieMinecraftPlayerPort(server,level,id,bounds,snapshots,arena);
        var host=new ZombieMinecraftHost(server,id,ZombieResultRules.board(map,personal,members.size()>1),eligible,arena,playerPort,profiles,hud,life);
        var spawns=new ZombieMinecraftSpawns(level,id,bounds,spawnPoints);
        var combat=new ZombieMinecraftCombat(level,id,spawns,combatAuthority);
        var session=new ZombieSession(id,sequence,leader,members,map,personal,seed,level.dimension().location().toString(),bounds,recovery,host,spawns,combat,interactions);
        host.bind(session);
        return new Prepared(session,spawns,combat,host);
    }
}
