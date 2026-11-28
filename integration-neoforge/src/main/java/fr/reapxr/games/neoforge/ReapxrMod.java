package fr.reapxr.games.neoforge;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;

/** Diagnostic entrypoint only. No gameplay, inventory or combat hooks installed. */
@Mod(ReapxrMod.ID)
public final class ReapxrMod {
    public static final String ID="reapxr";
    private static volatile ZombieHudPayloads.ClientEndpoint zombieHud = (listener, bytes) -> {};

    public static void bindZombieHud(ZombieHudPayloads.ClientEndpoint endpoint) {
        zombieHud = java.util.Objects.requireNonNull(endpoint);
    }

    public ReapxrMod(IEventBus modBus){
        modBus.addListener(new ZombieHudPayloads((listener, bytes) -> zombieHud.receive(listener, bytes))::register);
        System.getLogger("REAPXR").log(System.Logger.Level.WARNING,"REAPXR development bootstrap: gameplay disabled pending validated native wiring");
        new ReapxrDiagnosticHooks().register(NeoForge.EVENT_BUS);
    }
}
