package fr.reapxr.games.neoforge.client;
import fr.reapxr.games.neoforge.ZombieHudPayloads;
import fr.reapxr.games.zombies.*;
import net.minecraft.client.Minecraft;
import java.io.IOException;
public final class ZombieHudEndpoint implements ZombieHudPayloads.ClientEndpoint {
    private final ZombieHudWire.Receiver receiver;
    public ZombieHudEndpoint(ZombieHudCache cache){receiver=new ZombieHudWire.Receiver(cache);}
    @Override public void receive(Object listener,byte[] bytes)throws IOException{
        var mc=Minecraft.getInstance();var id=mc.player==null?null:mc.player.getUUID();
        receiver.accept(mc.getConnection(),listener,id,bytes,System.nanoTime()/1_000_000L);
    }
}
