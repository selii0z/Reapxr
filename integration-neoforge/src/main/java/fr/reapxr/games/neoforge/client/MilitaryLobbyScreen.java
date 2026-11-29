package fr.reapxr.games.neoforge.client;

import fr.reapxr.games.core.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.io.IOException;
import java.util.Objects;

/** First native quick-lobby candidate. Not compiled or connected to the RC22 menu yet.
 * Server responses own the draft token, revision, availability and launch permission. */
public final class MilitaryLobbyScreen extends Screen {
    private final Screen parent;
    private final MilitaryClientEndpoint endpoint;
    private GamesLobby.View view;
    private String localError="";
    private Object openedConnection;
    private java.util.UUID initialStart;
    private boolean requested,waitingForLobby;
    private long lobbyFloor;
    private int refreshTicks;
    private MilitaryGamesHome.Mode initialMode;
    public MilitaryLobbyScreen(Screen parent,MilitaryClientEndpoint endpoint){this(parent,endpoint,null);}
    public MilitaryLobbyScreen(Screen parent,MilitaryClientEndpoint endpoint,MilitaryGamesHome.Mode mode){super(Component.literal("REAPXR — Jeux"));this.parent=parent;this.endpoint=Objects.requireNonNull(endpoint);if(mode!=null&&mode.legacy())throw new IllegalArgumentException("Legacy Zombies screen");initialMode=mode;}
    @Override protected void init(){
        if(!requested){openedConnection=minecraft.getConnection();endpoint.connect();initialStart=endpoint.state().started().orElse(null);requested=true;refresh();}
        rebuild();
    }
    private void send(GamesWire.Request request){try{localError=endpoint.send(request)?"":"Serveur indisponible";}catch(IOException|RuntimeException e){localError="Impossible d'envoyer la demande";}}
    private void refresh(){lobbyFloor=endpoint.state().sequence();view=null;send(new GamesWire.Open());waitingForLobby=localError.isEmpty();rebuild();}
    private void add(String label,int x,int y,int w,Runnable action,boolean enabled){var button=addRenderableWidget(MilitaryTheme.button(label,x,y,w,20,action));button.active=enabled;}
    private void rebuild(){
        clearWidgets();
        if(width<300||height<200){add("Retour",Math.max(0,width/2-40),Math.max(0,height-24),80,this::onClose,true);return;}
        int left=width/2-148;int right=width/2+4;boolean leader=view!=null&&view.leader()&&!view.busy();
        add("Actualiser",4,4,60,this::refresh,true);
        if(minecraft.player!=null&&minecraft.player.hasPermissions(2))add("Éditeur",Math.max(0,width-65),4,60,()->minecraft.setScreen(new MilitaryArenaEditorScreen(this,endpoint)),true);
        add("Battle Royale",left,43,144,()->choose(MapRotation.Variant.BR),leader);
        add("Domination",right,43,144,()->choose(MapRotation.Variant.DOMINATION),leader);
        add("Grande Domination",left,67,144,()->choose(MapRotation.Variant.GRANDE_DOMINATION),leader);
        add("Match à mort — équipe",right,67,144,()->choose(MapRotation.Variant.TEAM),leader);
        add("Chacun pour soi",left,91,144,()->choose(MapRotation.Variant.INDIVIDUAL),leader);
        add("Dossier militaire",right,91,144,()->minecraft.setScreen(new MilitaryProgressScreen(this,endpoint)),true);
        boolean team=view!=null&&!view.busy()&&view.draft().settings().teamMatch();
        if(view!=null&&view.draft().settings().variant()==MapRotation.Variant.BR){
            String[] formats={"Solo","Duo","Trio","Escouade"};
            for(int i=0;i<4;i++){
                int squad=i+1;boolean selected=view.draft().settings().squadSize()==squad;
                add((selected?"✓ ":"")+formats[i],left+i*76,115,72,()->squad(squad),
                    leader&&view.draft().members().size()<=squad&&!selected);
            }
        }else{
            add("Équipe bleue",left,115,144,()->side(ArenaMatch.Side.BLUE),team);
            add("Équipe rouge",right,115,144,()->side(ArenaMatch.Side.RED),team);
        }
        add("Retour",left,height-27,144,this::onClose,true);
        add("Lancer",right,height-27,144,()->{if(view!=null&&view.canLaunch()){var d=view.draft();send(new GamesWire.Launch(d.token(),d.revision()));}},view!=null&&view.canLaunch());
    }
    private void choose(MapRotation.Variant variant){if(view!=null){var d=view.draft();send(new GamesWire.Configure(d.token(),d.revision(),GamesLobby.Settings.quick(variant)));}}
    private void squad(int count){if(view!=null&&view.leader()&&!view.busy()&&view.draft().settings().variant()==MapRotation.Variant.BR){
        var d=view.draft();send(new GamesWire.Configure(d.token(),d.revision(),GamesLobby.Settings.royale60(count)));
    }}
    private void side(ArenaMatch.Side side){if(view!=null){var d=view.draft();send(new GamesWire.ChooseSide(d.token(),d.revision(),side));}}
    private static String label(MapRotation.Variant v){return switch(v){case BR->"Battle Royale";case DOMINATION->"Domination";case GRANDE_DOMINATION->"Grande Domination";case TEAM->"Match à mort en équipe";case INDIVIDUAL->"Chacun pour soi";case ZOMBIES->"Zombies";};}
    @Override public void tick(){
        if(minecraft.getConnection()!=openedConnection){minecraft.setScreen(null);return;}
        var state=endpoint.state();var next=state.lobby().orElse(null);
        if(waitingForLobby){
            if(state.lobbySequence()>lobbyFloor&&next!=null){
                var configure=MilitaryGamesHome.initialSelection(initialMode,lobbyFloor,state.lobbySequence(),next);
                initialMode=null;
                if(configure.isPresent()){
                    lobbyFloor=state.sequence();send(configure.orElseThrow());waitingForLobby=localError.isEmpty();
                    if(!waitingForLobby)rebuild();
                }else{waitingForLobby=false;view=next;rebuild();}
            }else if(state.errorSequence()>lobbyFloor){waitingForLobby=false;initialMode=null;rebuild();}
        }else if(state.lobbySequence()>lobbyFloor&&!Objects.equals(view,next)){view=next;rebuild();}
        if(state.started().filter(id->!id.equals(initialStart)).isPresent()){minecraft.setScreen(null);return;}
        // Refresh without resetting widgets, so side choices and changed party membership
        // become visible to every member. Launch still uses a server-validated revision.
        if(++refreshTicks%40==0&&!waitingForLobby&&view!=null)send(new GamesWire.Open());
    }
    @Override public void render(GuiGraphics g,int mx,int my,float delta){
        MilitaryTheme.background(g,width,height);
        if(width<300||height<200){
            g.drawCenteredString(font,"Réduis l'échelle GUI",width/2,height/2,MilitaryVisualTheme.TEXT);
            super.render(g,mx,my,delta);return;
        }
        g.drawCenteredString(font,"REAPXR — JEUX",width/2,13,MilitaryVisualTheme.GOLD);
        g.drawCenteredString(font,"Parties rapides",width/2,27,MilitaryVisualTheme.MUTED);
        // Preserve the existing controls and status at small GUI sizes.
        if(view!=null&&height>=267&&width>=300){
            var t=MilitaryVisualAssets.mode(view.draft().settings().variant());
            int w=Math.min(292,width-16),h=w*t.height()/t.width();
            if(180+h<=height-30)MilitaryTheme.texture(g,t,(width-w)/2,180,w,h);
        }
        super.render(g,mx,my,delta);
        if(height>=200){
            String status=view==null?"En attente du serveur":label(view.draft().settings().variant())+" · "+view.draft().settings().fighters()+" combattants · "+view.draft().members().size()+" joueur(s)";
            g.drawCenteredString(font,status,width/2,142,MilitaryVisualTheme.TEXT);
            if(view!=null){
                var detail=view.busy()?"Partie en cours":!view.issues().isEmpty()?view.issues().getFirst():
                    view.draft().settings().variant()==MapRotation.Variant.BR
                        ?(60/view.draft().settings().squadSize())+" équipes · "+(view.draft().settings().fighters()-view.draft().members().size())+" bots"
                        :view.compatibleMaps().size()+" carte(s) compatible(s)";
                g.drawCenteredString(font,font.plainSubstrByWidth(detail,width-12),width/2,155,MilitaryVisualTheme.GOLD);
            }
            String err=localError.isEmpty()?endpoint.state().error().map(e->switch(e){case RATE_LIMIT->"Trop de demandes";case FORBIDDEN->"Action non autorisée";case STALE_OR_BUSY->"Salon modifié : actualisez";case INVALID_SETTINGS->"Paramètres invalides";case UNAVAILABLE->"Serveur indisponible";case MALFORMED->"Demande invalide";}).orElse(""):localError;
            if(!err.isEmpty()&&height>=215)g.drawCenteredString(font,err,width/2,169,MilitaryVisualTheme.ERROR);
        }
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){minecraft.setScreen(parent);}
}
