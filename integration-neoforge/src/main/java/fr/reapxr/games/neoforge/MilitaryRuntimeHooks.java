package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.MilitaryRuntimeBinding;
import fr.reapxr.games.core.ServerMatchLifecycle;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import java.io.IOException;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/** Native candidate, not compiled here. Replaces NeoForgeLifecycleHooks; never register both.
 * Factory/registry must supply exactly one binding for each server, constructed on its thread.
 * Do not enable until all physical world ports and isolation hooks have been validated. */
public final class MilitaryRuntimeHooks implements MilitaryPayloads.ServerEndpoint {
    private static final System.Logger LOG=System.getLogger("REAPXR/Runtime");
    private final Function<MinecraftServer,MilitaryRuntimeBinding> lookup;
    public MilitaryRuntimeHooks(Function<MinecraftServer,MilitaryRuntimeBinding> lookup){this.lookup=Objects.requireNonNull(lookup);}
    public void register(IEventBus gameBus){gameBus.addListener(this::started);gameBus.addListener(this::stopping);gameBus.addListener(this::tick);gameBus.addListener(this::login);gameBus.addListener(this::logout);}
    private MilitaryRuntimeBinding binding(MinecraftServer server){return Objects.requireNonNull(lookup.apply(Objects.requireNonNull(server)),"Missing military runtime");}
    private void started(ServerStartedEvent e){try{binding(e.getServer()).start();}catch(Exception x){LOG.log(System.Logger.Level.ERROR,"Military boot failed",x);}}
    private void stopping(ServerStoppingEvent e){try{binding(e.getServer()).stop();}catch(Exception x){LOG.log(System.Logger.Level.ERROR,"Military shutdown recovery failed; retain snapshots",x);}}
    private void tick(ServerTickEvent.Post e){
        var runtime=binding(e.getServer());try{runtime.tick();}catch(Exception x){LOG.log(System.Logger.Level.ERROR,"Military tick failed; runtime blocked",x);}
        for(var player:e.getServer().getPlayerList().getPlayers())try{
            for(byte[] packet:runtime.hud(player.getUUID(),player.connection))PacketDistributor.sendToPlayer(player,new MilitaryPayloads.Response(packet));
        }catch(IOException|RuntimeException x){LOG.log(System.Logger.Level.WARNING,"Military HUD transmission failed",x);}
    }
    private void login(PlayerEvent.PlayerLoggedInEvent e){if(!(e.getEntity() instanceof ServerPlayer p))return;
        try{if(binding(p.getServer()).login(p.getUUID(),p.connection)==ServerMatchLifecycle.LoginDisposition.BLOCKED)deny(p);}
        catch(Exception x){LOG.log(System.Logger.Level.ERROR,"Military login failed",x);deny(p);}}
    private void logout(PlayerEvent.PlayerLoggedOutEvent e){if(!(e.getEntity() instanceof ServerPlayer p))return;try{binding(p.getServer()).logout(p.getUUID(),p.connection);}catch(Exception x){LOG.log(System.Logger.Level.WARNING,"Military disconnect failed",x);}}
    private static void deny(ServerPlayer p){p.connection.disconnect(Component.literal("REAPXR : récupération nécessaire. Contactez un administrateur."));}
    @Override public Optional<byte[]> receive(ServerPlayer p,Object listener,byte[] request)throws IOException{
        if(listener!=p.connection)return Optional.empty();return binding(p.getServer()).receive(p.getUUID(),listener,request);
    }
}
