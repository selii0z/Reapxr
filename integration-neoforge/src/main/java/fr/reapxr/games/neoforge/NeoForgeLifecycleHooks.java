package fr.reapxr.games.neoforge;
import fr.reapxr.games.core.ServerMatchLifecycle;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import java.util.Objects;
import java.util.function.Function;

/** Candidate lifecycle registration. Register once, after native adapters have been validated.
 * Runtime factory must provide one binding per server, on the server thread, and keep it through
 * shutdown. The login hook alone cannot guarantee isolation from other mods' earlier hooks:
 * native interaction, damage, death, item and dimension gates must also be wired and tested. */
public final class NeoForgeLifecycleHooks {
    private static final System.Logger LOG=System.getLogger("REAPXR/Military");
    private final Function<MinecraftServer,ServerMatchLifecycle> lookup;
    public NeoForgeLifecycleHooks(Function<MinecraftServer,ServerMatchLifecycle> lookup){this.lookup=Objects.requireNonNull(lookup);}
    public void register(IEventBus bus){bus.addListener(this::started);bus.addListener(this::stopping);bus.addListener(this::login);}
    private void started(ServerStartedEvent event){
        try{require(event.getServer()).recoverBoot();}catch(Exception e){LOG.log(System.Logger.Level.ERROR,"Military boot recovery failed; admission remains blocked",e);}
    }
    private void stopping(ServerStoppingEvent event){
        try{var life=require(event.getServer());var session=life.active();if(session.isPresent())life.abort(session.get().id());}catch(Exception e){LOG.log(System.Logger.Level.ERROR,"Military cleanup failed; retain pending snapshots for restart",e);}
    }
    private void login(PlayerEvent.PlayerLoggedInEvent event){
        if(!(event.getEntity() instanceof ServerPlayer player))return;
        try{
            var result=require(player.getServer()).admitLogin(player.getUUID());
            if(result==ServerMatchLifecycle.LoginDisposition.BLOCKED)deny(player);
        }catch(Exception e){LOG.log(System.Logger.Level.ERROR,"Military login recovery failed",e);deny(player);}
    }
    private ServerMatchLifecycle require(MinecraftServer server){return Objects.requireNonNull(lookup.apply(Objects.requireNonNull(server)),"Missing military runtime");}
    private static void deny(ServerPlayer player){player.connection.disconnect(Component.literal("REAPXR : récupération de votre inventaire nécessaire. Contactez un administrateur."));}
}
