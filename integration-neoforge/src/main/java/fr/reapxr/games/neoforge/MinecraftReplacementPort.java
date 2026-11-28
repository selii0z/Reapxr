package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.*;
import net.minecraft.world.entity.PathfinderMob;
import java.io.IOException;
import java.util.*;

/** Candidate delegate for MilitaryMatchController.Port, not registered or compiled.
 * Authority must validate the current session, absence, team and safe spawn in the mounted level.
 * MinecraftBotWorld.Binding.authorized must recognize the same provisional reservation. */
public final class MinecraftReplacementPort {
    @FunctionalInterface public interface Authority {
        Optional<BotBrain.Pos> safeSpawn(UUID session,UUID absent,UUID bot,ArenaMatch.Side side)throws IOException;
    }
    private final BotEntityBridge<PathfinderMob> bridge;
    private final Authority authority;
    public MinecraftReplacementPort(BotEntityBridge<PathfinderMob> bridge,Authority authority){this.bridge=Objects.requireNonNull(bridge);this.authority=Objects.requireNonNull(authority);}
    public boolean spawnReplacement(UUID session,UUID absent,UUID bot,ArenaMatch.Side side)throws IOException{
        var spawn=authority.safeSpawn(session,absent,bot,side);
        if(spawn.isEmpty())return false;
        bridge.spawnReplacement(session,absent,bot,side==null?-1:side.ordinal(),spawn.get());
        return true;
    }
    public void discardReplacement(UUID session,UUID absent,UUID bot)throws IOException{bridge.discardReplacement(session,absent,bot);}
    /** Called by central equipLife for the already registered bot. No human inventory access. */
    public void equip(UUID session,UUID bot,MatchLoadouts.Kit kit)throws IOException{
        if(!(bridge.entity(session,bot).orElseThrow(()->new IOException("Missing bot")) instanceof MilitaryBotEntity entity))throw new IOException("Wrong entity type");
        TaCZBotWeapons.equip(entity,kit);
    }
}
