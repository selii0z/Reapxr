package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import java.io.IOException;
import java.util.*;

/** Spawn adapter for the disposable PvP test layouts only.
 * Construct after the workspace is mounted; the central port must supply the live
 * ArenaSessionManager and the server-authenticated plan, never client input.
 * This adapter neither mounts worlds nor mutates players or terrain. */
public final class MinecraftPvpTrialSpawns {
    private final ServerLevel level;
    private final ArenaSessionManager arenas;
    private final UUID session;
    private final ArenaDefinition map;
    private final GamesLobby.Plan plan;
    private final Map<UUID,ArenaDefinition.Block> slots;

    public MinecraftPvpTrialSpawns(ServerLevel level,ArenaSessionManager arenas,UUID session,
                                    ArenaDefinition map,GamesLobby.Plan plan)throws IOException {
        this.level=Objects.requireNonNull(level);this.arenas=Objects.requireNonNull(arenas);
        this.session=Objects.requireNonNull(session);this.map=Objects.requireNonNull(map);
        this.plan=Objects.requireNonNull(plan);
        requireMounted();
        slots=new PvpTrialLayout(map).assign(plan);
    }
    private void requireMounted()throws IOException {
        if(!level.getServer().isSameThread())throw new IOException("Not server thread");
        if(level.getServer().getLevel(level.dimension())!=level)throw new IOException("Trial world no longer mounted");
        var active=arenas.active().orElseThrow(()->new IOException("No mounted trial arena"));
        if(!session.equals(active.session())||!map.equals(active.map())||active.variant()!=plan.settings().variant()
                ||!active.members().equals(plan.humans())||active.running()
                ||arenas.allowsWorldMutation(level.dimension().location().toString()))
            throw new IOException("Foreign or stale trial preparation");
    }
    private ArenaDefinition.Block slot(UUID id)throws IOException {
        requireMounted();var p=slots.get(id);if(p==null)throw new IOException("Unknown trial fighter");return p;
    }
    /** Recheck immediately before the WorldPort initializes the player's temporary inventory. */
    public MinecraftWorldPort.Destination human(UUID id)throws IOException {
        var p=slot(id);
        if(!plan.humans().contains(id))throw new IOException("Not a human fighter");
        ServerPlayer player=level.getServer().getPlayerList().getPlayer(id);
        if(player==null||player.isRemoved()||!player.isAlive())throw new IOException("Player unavailable");
        double x=p.x()+.5,y=p.y(),z=p.z()+.5;
        var target=player.getDimensions(Pose.STANDING).makeBoundingBox(x,y,z);
        if(!MinecraftArenaSpawn.safe(level,map.bounds(),player,target,x,y,z))throw new IOException("Unsafe trial spawn");
        return new MinecraftWorldPort.Destination(level,x,y,z,0,0);
    }
    /** Native bot creation performs the actual collision and fluid checks. */
    public BotBrain.Pos bot(UUID id)throws IOException {
        var p=slot(id);if(plan.humans().contains(id))throw new IOException("Not a bot fighter");
        return new BotBrain.Pos(p.x()+.5,p.y(),p.z()+.5);
    }
    /** Complete server-authored bot roster for deployment before match activation. */
    public Map<UUID,BotBrain.Pos> bots()throws IOException {
        requireMounted();
        var result=new LinkedHashMap<UUID,BotBrain.Pos>();
        slots.forEach((id,p)->{if(!plan.humans().contains(id))
            result.put(id,new BotBrain.Pos(p.x()+.5,p.y(),p.z()+.5));});
        return Map.copyOf(result);
    }
    /** The same assigned coordinates feed the BR model and physical spawn adapters. */
    public Map<UUID,GasZone.Position> royale()throws IOException {
        requireMounted();
        if(plan.settings().variant()!=MapRotation.Variant.BR)throw new IOException("Not a BR trial");
        var result=new LinkedHashMap<UUID,GasZone.Position>();
        slots.forEach((id,p)->result.put(id,new GasZone.Position(p.x()+.5,p.z()+.5)));
        return Map.copyOf(result);
    }
}
