package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.*;
import net.minecraft.world.entity.PathfinderMob;
import java.io.IOException;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Native lifecycle bridge for one prepared trial arena. The central port calls prepare
 * before its first equipLife call, start from onStart, and freeze before survival restore.
 * Entity registration and the central port remain external. */
public final class MinecraftPvpTrialBots implements BotMatchRuntime.Port {
    private final UUID session;
    private final BotEntityBridge<PathfinderMob> bridge;
    private boolean prepared,attempted,released;
    public MinecraftPvpTrialBots(UUID session,MinecraftBotWorld world) {
        this.session=Objects.requireNonNull(session);
        bridge=new BotEntityBridge<>(Objects.requireNonNull(world));
    }
    public void prepare(GamesLobby.Plan plan,MinecraftPvpTrialSpawns spawns)throws IOException {
        if(attempted||released)throw new IllegalStateException("Bot preparation already attempted");
        var positions=spawns.bots();attempted=true;
        bridge.prepare(session,plan);prepared=true;
        bridge.spawnInitial(session,positions);
    }
    BotEntityBridge<PathfinderMob> bridge(UUID id){scope(id);if(released)throw new IllegalStateException("Bot session released");return bridge;}
    public void start(UUID id){require(id);bridge.start(id);}
    public Optional<PathfinderMob> entity(UUID id,UUID fighter){require(id);return bridge.entity(id,fighter);}
    public void freeze(UUID id)throws IOException{
        scope(id);if(prepared&&!released)bridge.freeze(id);
    }
    public void cleanup(UUID id)throws IOException{
        scope(id);if(prepared&&!released){bridge.cleanup(id);released=true;}
    }
    private void scope(UUID id){if(!session.equals(id))throw new IllegalStateException("Foreign bot session");}
    private void require(UUID id){scope(id);if(!prepared||released)throw new IllegalStateException("Bot session unavailable");}
    @Override public Optional<BotMatchRuntime.Senses> observeBot(UUID id,UUID bot,long tick)throws IOException{
        require(id);return bridge.observeBot(id,bot,tick);
    }
    @Override public void executeBot(UUID id,BotScheduler.Plan plan)throws IOException{require(id);bridge.executeBot(id,plan);}
    @Override public void idleBot(UUID id,UUID bot)throws IOException{require(id);bridge.idleBot(id,bot);}
    @Override public void projectBotLife(UUID id,UUID bot,BotMatchRuntime.LifeProjection life)throws IOException{
        require(id);bridge.projectBotLife(id,bot,life);
    }
    public boolean placeBot(UUID id,UUID bot,BotBrain.Pos destination)throws IOException{
        require(id);return bridge.placeBot(id,bot,destination);
    }
}
