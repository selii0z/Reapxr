package fr.reapxr.games.neoforge.client;

import fr.reapxr.games.core.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.io.IOException;
import java.util.*;

final class MilitaryGroupScreen extends Screen{
    private final Screen parent;private final MilitaryClientEndpoint endpoint;
    private Object connection;private boolean opened;private int ticks,page;
    private long seen,errorFloor;private GamesLobby.GroupView view;private String status="";
    MilitaryGroupScreen(Screen parent,MilitaryClientEndpoint endpoint){super(Component.literal("REAPXR — Groupe"));this.parent=parent;this.endpoint=endpoint;}
    @Override protected void init(){
        if(!opened){opened=true;connection=minecraft.getConnection();endpoint.connect();seen=endpoint.state().groupSequence();send(GamesWire.GroupAction.OPEN,null);}
        rebuild();
    }
    private void send(GamesWire.GroupAction action,UUID target){
        try{errorFloor=endpoint.state().sequence();if(!endpoint.send(new GamesWire.GroupRequest(action,target)))status="Serveur indisponible";else if(action!=GamesWire.GroupAction.OPEN)status="Demande envoyée";}
        catch(IOException|RuntimeException e){status="Action indisponible";}
    }
    private String name(UUID id){var info=minecraft.getConnection()==null?null:minecraft.getConnection().getPlayerInfo(id);return info==null?id.toString().substring(0,8):info.getProfile().getName();}
    private void add(String label,int x,int y,int w,Runnable action,boolean enabled){var b=addRenderableWidget(MilitaryTheme.button(label,x,y,w,18,action));b.active=enabled;}
    private int rows(){return Math.max(1,Math.min(5,(height-102)/22));}
    private void rebuild(){
        clearWidgets();int left=width/2-145,right=width/2+5;
        add("Retour",Math.max(4,left),height-24,100,this::onClose,true);
        if(view==null||minecraft.player==null||width<300||height<145)return;
        var me=minecraft.player.getUUID();boolean leader=me.equals(view.leader()),idle=!view.busy();
        int i=0;for(var id:view.members().stream().limit(4).toList()){
            int y=42+22*i++;if(!id.equals(me)&&leader)add("Exclure",left+94,y,46,()->send(GamesWire.GroupAction.KICK,id),idle);
        }
        if(view.invitedParty()!=null){
            UUID invited=view.invitedParty();
            add("Accepter",left,height-69,68,()->send(GamesWire.GroupAction.ACCEPT,invited),idle);
            add("Refuser",left+72,height-69,68,()->send(GamesWire.GroupAction.DECLINE,invited),idle);
        }
        add("Quitter",left,height-46,140,()->send(GamesWire.GroupAction.LEAVE,null),idle&&view.members().size()>1);
        int limit=rows(),pages=Math.max(1,(view.candidates().size()+limit-1)/limit);page=Math.min(page,pages-1);
        for(int j=0;j<limit&&page*limit+j<view.candidates().size();j++){
            UUID id=view.candidates().get(page*limit+j);
            add("Inviter "+name(id),right,42+j*22,140,()->send(GamesWire.GroupAction.INVITE,id),idle&&leader&&view.members().size()<4);
        }
        add("<",right,height-46,40,()->{page--;rebuild();},page>0);
        add(">",right+100,height-46,40,()->{page++;rebuild();},page+1<pages);
        add("Actualiser",right,height-24,140,()->send(GamesWire.GroupAction.OPEN,null),true);
    }
    @Override public void tick(){
        if(minecraft.getConnection()!=connection){minecraft.setScreen(null);return;}
        var state=endpoint.state();
        if(state.groupSequence()>seen){seen=state.groupSequence();var next=state.group().orElse(null);if(!Objects.equals(view,next)){view=next;rebuild();}if(status.equals("Demande envoyée"))status="";}
        if(state.errorSequence()>errorFloor){errorFloor=state.errorSequence();status="Action refusée par le serveur";}
        if(++ticks%40==0)send(GamesWire.GroupAction.OPEN,null);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float delta){
        MilitaryTheme.background(g,width,height);
        g.drawCenteredString(font,"REAPXR — GROUPE",width/2,12,MilitaryVisualTheme.GOLD);
        if(view!=null&&width>=300&&height>=145){
            int left=width/2-145,right=width/2+5;
            g.drawString(font,"Escouade "+view.members().size()+"/4",left,29,MilitaryVisualTheme.TEXT,false);
            g.drawString(font,"Joueurs disponibles",right,29,MilitaryVisualTheme.TEXT,false);
            int i=0;for(var id:view.members().stream().limit(4).toList()){
                g.drawString(font,font.plainSubstrByWidth((id.equals(view.leader())?"★ ":"")+name(id),90),left,47+22*i++,MilitaryVisualTheme.TEXT,false);
            }
            if(view.inviter()!=null)g.drawString(font,font.plainSubstrByWidth("Invitation : "+name(view.inviter()),140),left,height-81,MilitaryVisualTheme.GOLD,false);
            g.drawCenteredString(font,(page+1)+"/"+Math.max(1,(view.candidates().size()+rows()-1)/rows()),right+70,height-40,MilitaryVisualTheme.MUTED);
        }else g.drawCenteredString(font,view==null?"En attente du serveur":"Agrandis la fenêtre",width/2,height/2,MilitaryVisualTheme.MUTED);
        if(!status.isEmpty())g.drawCenteredString(font,status,width/2,height-10,MilitaryVisualTheme.ERROR);
        super.render(g,mx,my,delta);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){minecraft.setScreen(parent);}
}
