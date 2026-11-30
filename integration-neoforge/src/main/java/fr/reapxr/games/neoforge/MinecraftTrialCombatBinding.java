package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.MilitaryMatchController;
import fr.reapxr.games.core.PvpGunDamage;
import net.minecraft.server.MinecraftServer;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** Native event binding for the isolated PvP trial. Register through TaCZNativeHooks
 * only after the arena guards and runtime are installed. Never restore inventories
 * from a damage callback. The runtime's normal recovery path owns cleanup. */
public final class MinecraftTrialCombatBinding implements TaCZNativeHooks.Binding {
    private final MinecraftServer server;
    private final MilitaryMatchController controller;
    private final Clock clock;
    private static final System.Logger LOG=System.getLogger("REAPXR/PvPTrial");
    public MinecraftTrialCombatBinding(MinecraftServer server,MilitaryMatchController controller,Clock clock){
        this.server=Objects.requireNonNull(server);this.controller=Objects.requireNonNull(controller);
        this.clock=Objects.requireNonNull(clock);
    }
    @Override public MilitaryMatchController controller(){return controller;}
    @Override public long serverTick(){return Integer.toUnsignedLong(server.getTickCount());}
    @Override public LocalDate serverDate(){return LocalDate.now(clock);}
    /** Mode-specific balancing; the authenticated controller owns the active mode. */
    @Override public int militaryDamage(float nativeDamage){
        return PvpGunDamage.convert(controller.active().map(s->s.mode()).orElse(null),nativeDamage);
    }
    @Override public void projectHealth(UUID victim){
        // The controller already projects both bot and human life synchronously.
        // Reapplying a projection here could repeat a death/respawn side effect.
    }
    @Override public void fail(Exception failure){
        LOG.log(System.Logger.Level.ERROR,"PvP trial combat failed; recovery required",failure);
        if(server.isSameThread())controller.requestRecovery();
        else server.execute(controller::requestRecovery);
    }
}
