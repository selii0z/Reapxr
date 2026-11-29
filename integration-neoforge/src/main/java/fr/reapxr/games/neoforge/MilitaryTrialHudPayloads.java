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
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.network.PacketDistributor;
import java.io.IOException;
import java.util.Objects;

/** Optional one-way development HUD. Does not advertise the gameplay/menu request channel.
 * Only HUD and tactical projections from the authenticated server are accepted. */
public final class MilitaryTrialHudPayloads {
    public record Snapshot(byte[] bytes) implements CustomPacketPayload{
        public static final Type<Snapshot> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("reapxr","trial_military_hud"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Snapshot> CODEC=StreamCodec.of((buf,p)->buf.writeByteArray(p.bytes),buf->new Snapshot(buf.readByteArray(GamesWire.MAX_RESPONSE)));
        public Snapshot{Objects.requireNonNull(bytes);if(bytes.length<7||bytes.length>GamesWire.MAX_RESPONSE)throw new IllegalArgumentException("HUD size");bytes=bytes.clone();}
        @Override public byte[] bytes(){return bytes.clone();}
        @Override public Type<Snapshot> type(){return TYPE;}
    }
    private final MilitaryPayloads.ClientEndpoint client;
    private final NetworkAdmission admission=new NetworkAdmission(32,32);
    public MilitaryTrialHudPayloads(MilitaryPayloads.ClientEndpoint client){this.client=Objects.requireNonNull(client);}
    public void register(RegisterPayloadHandlersEvent event){
        event.registrar("trial-hud-"+GamesWire.VERSION).optional().executesOn(HandlerThread.NETWORK).playToClient(Snapshot.TYPE,Snapshot.CODEC,this::receive);
    }
    private static void allowed(GamesWire.Envelope envelope)throws IOException{
        if(!(envelope.message() instanceof GamesWire.Hud||envelope.message() instanceof GamesWire.Tactical||envelope.message() instanceof GamesWire.ClearHud))
            throw new IOException("Unexpected trial HUD response");
    }
    public static boolean available(ServerPlayer p){
        return p.getServer()!=null&&p.getServer().getPlayerList().getPlayer(p.getUUID())==p
            &&NetworkRegistry.hasChannel(p.connection,Snapshot.TYPE.id());
    }
    public static void send(ServerPlayer p,GamesWire.Envelope envelope)throws IOException{
        allowed(envelope);if(available(p))PacketDistributor.sendToPlayer(p,new Snapshot(GamesWire.encodeResponse(envelope)));
    }
    private void receive(Snapshot message,IPayloadContext context){
        var permit=admission.tryAcquire(context.connection());if(permit.isEmpty()){context.disconnect(Component.literal("REAPXR : HUD saturé."));return;}
        var lease=permit.get();
        try{context.enqueueWork(()->{
            try{allowed(GamesWire.decodeResponse(message.bytes()));client.receive(context.listener(),message.bytes());}
            catch(IOException|RuntimeException e){context.disconnect(Component.literal("REAPXR : HUD invalide."));}
            finally{lease.close();}
        }).whenComplete((v,e)->lease.close());}catch(RuntimeException e){lease.close();throw e;}
    }
}
