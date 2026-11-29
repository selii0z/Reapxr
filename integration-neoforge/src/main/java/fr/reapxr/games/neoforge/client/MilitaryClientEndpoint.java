package fr.reapxr.games.neoforge.client;

import fr.reapxr.games.core.*;
import fr.reapxr.games.neoforge.MilitaryPayloads;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.PacketDistributor;
import java.io.IOException;

/** Client distribution only. Construct lazily on the render thread, never on a dedicated server. */
public final class MilitaryClientEndpoint implements MilitaryPayloads.ClientEndpoint {
    private MilitaryClientBinding binding;
    private HudProfiles hudProfiles;
    private IOException hudLoadError;
    java.nio.file.Path hudPath(){return Minecraft.getInstance().gameDirectory.toPath().resolve("config/reapxr/hud.properties");}
    public HudProfiles hudProfiles(){
        if(hudProfiles==null){try{hudProfiles=HudProfiles.load(hudPath());}catch(IOException ex){hudLoadError=ex;hudProfiles=new HudProfiles();}}
        return hudProfiles;
    }
    void saveHud(HudLayoutEditor editor)throws IOException{
        hudProfiles();if(hudLoadError!=null)throw new IOException("Fichier HUD illisible : sauvegarde bloquée",hudLoadError);
        editor.save(hudPath());
    }
    private MilitaryClientBinding binding(){if(binding==null)binding=new MilitaryClientBinding();return binding;}
    public void connect(){var current=Minecraft.getInstance().getConnection();if(current!=null)binding().connect(current);}
    @Override public void receive(Object listener,byte[] response)throws IOException{
        var mc=Minecraft.getInstance();var current=mc.getConnection();
        var previousHud=binding().state(current).hud().orElse(null);
        if(!binding().accept(current,listener,response))return;
        if(previousHud!=binding().state(current).hud().orElse(null)){MilitaryAllyRenderer.received(this);MilitaryCombatFeedbackRenderer.received(this);}
        binding().state(current).takeResult().ifPresent(result->{
            // Never interrupt another container, editor, or chat screen. History stays available.
            if(mc.player==null)return;
            if(mc.screen==null)mc.setScreen(new MilitaryProgressScreen(null,this,new GamesWire.ReportOpen(result.sequence())));
            else mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("REAPXR : résultat disponible dans le dossier militaire."),false);
        });
    }
    public GamesNetwork.ClientState state(){return binding().state(Minecraft.getInstance().getConnection());}
    public boolean hasServerMenus() {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.getCommands().getRoot().getChild("reapxr_trial_menu")!=null
            && net.neoforged.neoforge.network.registration.NetworkRegistry.hasChannel(
                connection, MilitaryPayloads.Request.TYPE.id());
    }

    public boolean send(GamesWire.Request request)throws IOException{
        if (!hasServerMenus()) return false;
        var current=Minecraft.getInstance().getConnection();var packet=binding().request(current,request);
        if(packet.isEmpty())return false;
        PacketDistributor.sendToServer(new MilitaryPayloads.Request(packet.get()));return true;
    }
}
