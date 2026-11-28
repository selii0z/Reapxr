package fr.reapxr.games.neoforge;

import fr.reapxr.games.zombies.ZombieShopProtocol;
import net.neoforged.neoforge.network.PacketDistributor;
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
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import java.io.IOException;
import java.util.Objects;
import java.util.Optional;

/** Native transport candidate, not compiled here. No references to client-only Minecraft classes.
 * Register on the mod event bus. The runtime binding must be installed before login. */
public final class ZombieShopPayloads {
    public record Request(byte[] bytes) implements CustomPacketPayload {
        public static final Type<Request> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("reapxr","zombie_shop_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=StreamCodec.of((buf,p)->buf.writeByteArray(p.bytes),buf->new Request(buf.readByteArray(ZombieShopProtocol.REQUEST_BYTES)));
        public Request{bytes=copy(bytes,ZombieShopProtocol.REQUEST_BYTES);}
        @Override public byte[] bytes(){return bytes.clone();}
        @Override public Type<Request> type(){return TYPE;}
    }
    public record Response(byte[] bytes) implements CustomPacketPayload {
        public static final Type<Response> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("reapxr","zombie_shop_response"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Response> CODEC=StreamCodec.of((buf,p)->buf.writeByteArray(p.bytes),buf->new Response(buf.readByteArray(ZombieShopProtocol.RESPONSE_BYTES)));
        public Response{bytes=copy(bytes,ZombieShopProtocol.RESPONSE_BYTES);}
        @Override public byte[] bytes(){return bytes.clone();}
        @Override public Type<Response> type(){return TYPE;}
    }
    private static byte[] copy(byte[] bytes,int limit){Objects.requireNonNull(bytes);if(bytes.length!=limit)throw new IllegalArgumentException("Payload size");return bytes.clone();}
    /** Must be bound to the current authenticated physical connection after successful admission. */
    @FunctionalInterface public interface ServerEndpoint { Optional<byte[]> receive(ServerPlayer player,Object connection,byte[] request)throws IOException; }
    /** Implement on client distribution only: reject any old physical connection before mutation. */
    @FunctionalInterface public interface ClientEndpoint { void receive(Object connection,byte[] response)throws IOException; }
    private final ServerEndpoint server;
    private final ClientEndpoint client;
    private final NetworkAdmission inbound=new NetworkAdmission(8,256),outbound=new NetworkAdmission(32,32);
    private static final System.Logger LOG=System.getLogger("REAPXR/Network");
    public ZombieShopPayloads(ServerEndpoint server,ClientEndpoint client){this.server=Objects.requireNonNull(server);this.client=Objects.requireNonNull(client);}
    public void register(RegisterPayloadHandlersEvent event){
        var registrar=event.registrar("zombie-shop-1").optional().executesOn(HandlerThread.NETWORK);
        registrar.playToServer(Request.TYPE,Request.CODEC,this::serverbound);
        registrar.playToClient(Response.TYPE,Response.CODEC,this::clientbound);
    }
    public static void open(ServerPlayer player,ZombieShopProtocol.Response view)throws IOException {
        if(view.status()!=ZombieShopProtocol.Status.OPEN||player.getServer()==null||player.getServer().getPlayerList().getPlayer(player.getUUID())!=player)return;
        if(!NetworkRegistry.hasChannel(player.connection,Response.TYPE.id()))return;
        PacketDistributor.sendToPlayer(player,new Response(ZombieShopProtocol.encode(view)));
    }
    public static void request(ZombieShopProtocol.Request request)throws IOException {
        PacketDistributor.sendToServer(new Request(ZombieShopProtocol.encode(request)));
    }
    private void serverbound(Request message,IPayloadContext context){
        enqueue(context,inbound,()->{
            if(!(context.player() instanceof ServerPlayer player))return;
            var minecraft=player.getServer();
            if(minecraft==null||minecraft.getPlayerList().getPlayer(player.getUUID())!=player||player.connection!=context.listener())return;
            server.receive(player,context.listener(),message.bytes()).ifPresent(bytes->context.reply(new Response(bytes)));
        });
    }
    private void clientbound(Response message,IPayloadContext context){enqueue(context,outbound,()->client.receive(context.listener(),message.bytes()));}
    @FunctionalInterface private interface Work{void run()throws IOException;}
    private static void enqueue(IPayloadContext context,NetworkAdmission gate,Work work){
        var permit=gate.tryAcquire(context.connection());
        if(permit.isEmpty()){context.disconnect(Component.literal("REAPXR : trop de messages en attente."));return;}
        var lease=permit.get();
        try{context.enqueueWork(()->{try{work.run();}catch(IOException|RuntimeException e){LOG.log(System.Logger.Level.WARNING,"Zombie shop transport rejected",e);context.disconnect(Component.literal("REAPXR : erreur de synchronisation."));}finally{lease.close();}}).whenComplete((ignored,error)->lease.close());}
        catch(RuntimeException e){lease.close();throw e;}
    }
}
