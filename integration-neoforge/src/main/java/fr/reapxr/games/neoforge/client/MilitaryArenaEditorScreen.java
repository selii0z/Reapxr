package fr.reapxr.games.neoforge.client;

import fr.reapxr.games.core.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.io.IOException;
import java.util.*;
import static fr.reapxr.games.core.ArenaEditorMenus.Action.*;

/** Candidate admin screen. The editor works on manifests, not live blocks. All permissions,
 * revisions and actual template verification are server-owned. */
public final class MilitaryArenaEditorScreen extends Screen {
    private final Screen parent;private final MilitaryClientEndpoint endpoint;
    private Object connection;private ArenaEditorMenus.View view;private EditBox field;
    private ArenaEditorMenus.Action action=OPEN;private long sent;private boolean initialized,waiting,confirm;
    private int timeout,offset;private String error="",value="";
    public MilitaryArenaEditorScreen(Screen parent,MilitaryClientEndpoint endpoint){super(Component.literal("REAPXR — Éditeur de cartes"));this.parent=parent;this.endpoint=Objects.requireNonNull(endpoint);}
    private int panel(){return Math.max(100,Math.min(width-12,530));}private int left(){return (width-panel())/2;}
    private void add(String label,int x,int y,int w,boolean enabled,Runnable run){var b=addRenderableWidget(MilitaryTheme.button(label,x,y,w,20,run));b.active=enabled;}
    @Override protected void init(){if(!initialized){initialized=true;connection=minecraft.getConnection();endpoint.connect();send(STATUS,"");}rebuild();}
    private void send(ArenaEditorMenus.Action a,String args){if(waiting)return;try{var s=endpoint.state();sent=s.sequence();waiting=endpoint.send(new GamesWire.EditorRequest(a,view==null?null:view.token(),view==null?0:view.revision(),args));timeout=0;error=waiting?"":"Serveur indisponible";}catch(IOException|RuntimeException e){error="Envoi impossible";waiting=false;}rebuild();}
    private String example(){return switch(action){case OPEN->"terminal";case CATALOG->"0";case CONFIGURE->"TEAM,DOMINATION 2 12 0,0,0 100,100,100";case MARKER->"+ SPAWN 10,64,10";case MARKER_LIST->"SPAWN 0";case OBJECTIVE->"+ A 25,64,25 5";default->"";};}
    private void choose(ArenaEditorMenus.Action a){action=a;value=example();field=null;confirm=false;rebuild();}
    private void rebuild(){if(field!=null)value=field.getValue();clearWidgets();int l=left(),w=panel(),b=(w-9)/4;boolean draft=view!=null&&view.token()!=null;boolean free=!waiting;
        int t=(w-12)/5;add("Catalogue",l,24,t,free&&!draft,()->choose(CATALOG));add("Ouvrir",l+t+3,24,t,free&&!draft,()->choose(OPEN));add("Actualiser",l+2*(t+3),24,t,free,()->send(STATUS,""));add("Limites",l+3*(t+3),24,t,free&&draft,()->choose(CONFIGURE));add("Liste points",l+4*(t+3),24,t,free&&draft,()->choose(MARKER_LIST));
        add("Marqueur",l,47,b,free&&draft,()->choose(MARKER));add("Objectif",l+b+3,47,b,free&&draft,()->choose(OBJECTIVE));add(confirm?"Confirmer":"Publier",l+2*(b+3),47,b,free&&draft&&view.issues().isEmpty(),()->{if(confirm){confirm=false;send(PUBLISH,"");}else{confirm=true;rebuild();}});add("Abandonner",l+3*(b+3),47,b,free&&draft,()->send(DISCARD,""));
        field=new EditBox(font,l,81,w-78,20,Component.literal("Paramètres"));field.setMaxLength(512);field.setValue(value);field.setEditable(free);field.setResponder(v->{value=v;confirm=false;});addRenderableWidget(field);add("Appliquer",l+w-75,81,75,free&&(draft?Set.of(CONFIGURE,MARKER,OBJECTIVE,MARKER_LIST).contains(action):Set.of(OPEN,CATALOG).contains(action)),()->send(action,field.getValue()));
        int bw=(w-6)/3;add("Retour",l,height-25,bw,true,this::onClose);add("▲",l+bw+3,height-25,bw,offset>0,()->{offset=Math.max(0,offset-visible());rebuild();});add("▼",l+2*(bw+3),height-25,bw,offset+visible()<lines().size(),()->{offset+=visible();rebuild();});}
    private int visible(){return Math.max(1,(height-162)/12);}
    private List<String> lines(){if(view==null)return List.of();var a=new ArrayList<>(view.lines());for(String s:view.issues())a.add("! "+s);return a;}
    @Override public void tick(){if(minecraft.getConnection()!=connection){minecraft.setScreen(null);return;}var s=endpoint.state();if(waiting&&s.editorSequence()>sent){waiting=false;view=s.editor().orElseThrow();offset=0;confirm=false;error="";if(view.token()!=null&&Set.of(OPEN,CATALOG).contains(action)){action=CONFIGURE;value=example();field=null;}rebuild();}else if(waiting&&(s.errorSequence()>sent||++timeout>100)){waiting=false;error=s.error().map(Enum::name).orElse("Pas de réponse");rebuild();}}
    @Override public void render(GuiGraphics g,int mx,int my,float dt){MilitaryTheme.background(g,width,height);int l=left(),w=panel();g.drawCenteredString(font,"REAPXR — ÉDITEUR DE CARTES",width/2,8,MilitaryVisualTheme.GOLD);g.drawString(font,font.plainSubstrByWidth(action.name()+" : "+example(),w),l,70,MilitaryVisualTheme.MUTED);if(view!=null)g.drawString(font,font.plainSubstrByWidth(view.title(),w),l,108,MilitaryVisualTheme.GOLD);var rows=lines();for(int i=offset;i<Math.min(rows.size(),offset+visible());i++){String r=rows.get(i);g.drawString(font,font.plainSubstrByWidth(r,w),l,122+(i-offset)*12,r.startsWith("!")?MilitaryVisualTheme.ERROR:MilitaryVisualTheme.TEXT);}g.drawCenteredString(font,font.plainSubstrByWidth(waiting?"Synchronisation…":error,w),width/2,height-38,MilitaryVisualTheme.GOLD);super.render(g,mx,my,dt);}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){minecraft.setScreen(parent);}
}
