package fr.reapxr.games.neoforge;

import fr.reapxr.games.zombies.ZombieHudWire;
import fr.reapxr.games.core.NetworkAdmission;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.HandlerThread;
import net.neoforged.neoforge.network.PacketDistributor;
import java.io.IOException;
import java.util.Objects;

/** Native candidate. Runtime must own the per-connection sequence and session membership. */
public final class ZombieHudPayloads {
    public record Snapshot(byte[] bytes) implements CustomPacketPayload {
        public static final Type<Snapshot> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("reapxr","zombie_hud"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Snapshot> CODEC=StreamCodec.of((buf,p)->buf.writeByteArray(p.bytes),buf->new Snapshot(buf.readByteArray(ZombieHudWire.MAX_BYTES)));
        public Snapshot{Objects.requireNonNull(bytes);if(bytes.length>ZombieHudWire.MAX_BYTES)throw new IllegalArgumentException("size");bytes=bytes.clone();}
        @Override public byte[] bytes(){return bytes.clone();}
        @Override public Type<Snapshot> type(){return TYPE;}
    }
    @FunctionalInterface public interface ClientEndpoint {void receive(Object listener,byte[] bytes)throws IOException;}
    private final ClientEndpoint client;
    private final NetworkAdmission admission=new NetworkAdmission(32,32);
    public ZombieHudPayloads(ClientEndpoint client){this.client=Objects.requireNonNull(client);}
    public void register(RegisterPayloadHandlersEvent e){e.registrar("zombie-hud-1").optional().executesOn(HandlerThread.NETWORK).playToClient(Snapshot.TYPE,Snapshot.CODEC,this::receive);}
    public static void send(ServerPlayer player,ZombieHudWire.Packet packet)throws IOException{
        if(!player.getUUID().equals(packet.viewer())||player.getServer()==null||player.getServer().getPlayerList().getPlayer(player.getUUID())!=player)return;
        if (!net.neoforged.neoforge.network.registration.NetworkRegistry.hasChannel(player.connection, Snapshot.TYPE.id())) return;
        PacketDistributor.sendToPlayer(player,new Snapshot(ZombieHudWire.encode(packet)));
    }
    private void receive(Snapshot message,IPayloadContext context){
        var permit=admission.tryAcquire(context.connection());if(permit.isEmpty()){context.disconnect(Component.literal("REAPXR : synchronisation Zombies saturée."));return;}
        var lease=permit.get();try{context.enqueueWork(()->{try{client.receive(context.listener(),message.bytes());}catch(IOException|RuntimeException ex){context.disconnect(Component.literal("REAPXR : données Zombies invalides."));}finally{lease.close();}}).whenComplete((v,e)->lease.close());}catch(RuntimeException e){lease.close();throw e;}
    }
}
