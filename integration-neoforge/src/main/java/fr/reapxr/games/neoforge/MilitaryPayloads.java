package fr.reapxr.games.neoforge;

import fr.reapxr.games.core.GamesWire;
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
import java.io.IOException;
import java.util.Objects;
import java.util.Optional;

/** Native transport candidate, not compiled here. No references to client-only Minecraft classes.
 * Register on the mod event bus. The runtime binding must be installed before login. */
public final class MilitaryPayloads {
    public record Request(byte[] bytes) implements CustomPacketPayload {
        public static final Type<Request> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("reapxr","military_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=StreamCodec.of((buf,p)->buf.writeByteArray(p.bytes),buf->new Request(buf.readByteArray(GamesWire.MAX_REQUEST)));
        public Request{bytes=copy(bytes,GamesWire.MAX_REQUEST);}
        @Override public byte[] bytes(){return bytes.clone();}
        @Override public Type<Request> type(){return TYPE;}
    }
    public record Response(byte[] bytes) implements CustomPacketPayload {
        public static final Type<Response> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("reapxr","military_response"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Response> CODEC=StreamCodec.of((buf,p)->buf.writeByteArray(p.bytes),buf->new Response(buf.readByteArray(GamesWire.MAX_RESPONSE)));
        public Response{bytes=copy(bytes,GamesWire.MAX_RESPONSE);}
        @Override public byte[] bytes(){return bytes.clone();}
        @Override public Type<Response> type(){return TYPE;}
    }
    private static byte[] copy(byte[] bytes,int limit){Objects.requireNonNull(bytes);if(bytes.length<7||bytes.length>limit)throw new IllegalArgumentException("Payload size");return bytes.clone();}
    /** Must be bound to the current authenticated physical connection after successful admission. */
    @FunctionalInterface public interface ServerEndpoint { Optional<byte[]> receive(ServerPlayer player,Object connection,byte[] request)throws IOException; }
    /** Implement on client distribution only: reject any old physical connection before mutation. */
    @FunctionalInterface public interface ClientEndpoint { void receive(Object connection,byte[] response)throws IOException; }
    private final ServerEndpoint server;
    private final ClientEndpoint client;
    private final NetworkAdmission inbound=new NetworkAdmission(8,256),outbound=new NetworkAdmission(32,32);
    private static final System.Logger LOG=System.getLogger("REAPXR/Network");
    public MilitaryPayloads(ServerEndpoint server,ClientEndpoint client){this.server=Objects.requireNonNull(server);this.client=Objects.requireNonNull(client);}
    public void register(RegisterPayloadHandlersEvent event){
        var registrar=event.registrar(Integer.toString(GamesWire.VERSION)).optional().executesOn(HandlerThread.NETWORK);
        registrar.playToServer(Request.TYPE,Request.CODEC,this::serverbound);
        registrar.playToClient(Response.TYPE,Response.CODEC,this::clientbound);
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
        try{context.enqueueWork(()->{try{work.run();}catch(IOException|RuntimeException e){LOG.log(System.Logger.Level.WARNING,"Military transport rejected",e);context.disconnect(Component.literal("REAPXR : erreur de synchronisation."));}finally{lease.close();}}).whenComplete((ignored,error)->lease.close());}
        catch(RuntimeException e){lease.close();throw e;}
    }
}
