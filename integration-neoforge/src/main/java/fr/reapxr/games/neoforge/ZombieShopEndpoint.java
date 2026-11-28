package fr.reapxr.games.neoforge;
import fr.reapxr.games.zombies.*;
import net.minecraft.server.level.ServerPlayer;
import java.io.IOException;
import java.util.*;
import java.util.function.Function;
/** Native candidate. Resolve the session only from the server's active-run registry. */
public final class ZombieShopEndpoint implements ZombieShopPayloads.ServerEndpoint {
    private final Function<UUID,Optional<ZombieShopSession>> sessions;
    public ZombieShopEndpoint(Function<UUID,Optional<ZombieShopSession>> sessions){this.sessions=Objects.requireNonNull(sessions);}
    @Override public Optional<byte[]> receive(ServerPlayer player,Object connection,byte[] bytes)throws IOException {
        var request=ZombieShopProtocol.request(bytes);var session=sessions.apply(player.getUUID()).orElse(null);if(session==null)return Optional.empty();
        var result=session.handle(player.getUUID(),connection,request);return result.isEmpty()?Optional.empty():Optional.of(ZombieShopProtocol.encode(result.orElseThrow()));
    }
    public void open(ServerPlayer player)throws IOException {var session=sessions.apply(player.getUUID()).orElse(null);if(session!=null){var result=session.open(player.getUUID(),player.connection);if(result.isPresent())ZombieShopPayloads.open(player,result.orElseThrow());}}
    public void close(UUID player){sessions.apply(player).ifPresent(s->s.close(player));}
}
