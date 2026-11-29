package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.MilitaryMatchController;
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
    /** Trial policy: Minecraft's standard 20 HP corresponds to 100 military HP.
     * Keep positive damage positive; cap pathological event values. Balance is provisional. */
    @Override public int militaryDamage(float nativeDamage){
        if(!Float.isFinite(nativeDamage)||nativeDamage<=0)return 0;
        return (int)Math.max(1,Math.min(1000,Math.round((double)nativeDamage*5)));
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
