package fr.reapxr.games.neoforge;

import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

/** Diagnostic only: no admission, world access, network endpoints or inventory mutations. */
public final class ReapxrDiagnosticHooks {
    private static final System.Logger LOG=System.getLogger("REAPXR/Diagnostic");
    public void register(IEventBus bus){bus.addListener(this::started);bus.addListener(this::stopping);bus.addListener(this::commands);}
    private void started(ServerStartedEvent event){LOG.log(System.Logger.Level.INFO,"REAPXR diagnostic server started; all four modes disabled");}
    private void stopping(ServerStoppingEvent event){LOG.log(System.Logger.Level.INFO,"REAPXR diagnostic server stopping; no gameplay sessions registered");}
    private void commands(RegisterCommandsEvent event){
        event.getDispatcher().register(Commands.literal("reapxr_diagnostic")
            .requires(source->source.hasPermission(2))
            .executes(ctx->{ctx.getSource().sendSuccess(()->Component.literal("REAPXR 0.1.0-dev : bootstrap diagnostic actif. Modes de jeu, réseau et mutations d'inventaire désactivés."),false);return 1;}));
    }
}
