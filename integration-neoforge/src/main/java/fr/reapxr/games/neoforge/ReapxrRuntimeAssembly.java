package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.ReapxrServerRuntime;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.IEventBus;
import java.time.ZoneId;
import java.util.Objects;
import java.util.function.Function;

/** Candidate event composition. Not called by the diagnostic mod entrypoint.
 * Lookup must return the same server-thread runtime for its entire lifetime, including shutdown.
 * Only after the physical ports, recovery, client payload endpoints and protections are validated
 * may the real entrypoint install this composition. Never register the old separate hooks too. */
public final class ReapxrRuntimeAssembly {
    private final MilitaryRuntimeHooks military;
    private final ZombieRuntimeHooks zombies;
    private boolean registered;
    public ReapxrRuntimeAssembly(Function<MinecraftServer,ReapxrServerRuntime> lookup,ZoneId zone){
        Objects.requireNonNull(lookup);
        Function<MinecraftServer,ReapxrServerRuntime> require=s->Objects.requireNonNull(lookup.apply(s),"Missing REAPXR runtime");
        military=new MilitaryRuntimeHooks(s->require.apply(s).binding());
        zombies=new ZombieRuntimeHooks(s->require.apply(s).zombies(),s->require.apply(s).parties(),zone,s->require.apply(s).binding().ready());
    }
    public void register(IEventBus bus){if(registered)throw new IllegalStateException("Runtime hooks already registered");registered=true;military.register(bus);zombies.registerCommandsOnly(bus);}
    public MilitaryPayloads.ServerEndpoint militaryEndpoint(){return military;}
    public ZombieRuntimeHooks zombieEndpoint(){return zombies;}
}
