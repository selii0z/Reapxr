package fr.reapxr.games.neoforge.client;

import fr.reapxr.games.core.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.io.IOException;
import java.util.Objects;

/** Native candidate for the authenticated military menu. Only display data and row clicks cross the wire. */
public final class MilitaryProgressScreen extends Screen {
    private final Screen parent;private final MilitaryClientEndpoint endpoint;
    private Object connection;private MilitaryMenus.Page page;private MilitaryMenus.Section section=MilitaryMenus.Section.RANK;
    private final GamesWire.Request initialRequest;private long requestFloor;private boolean initialized,waiting;private int first,waitTicks;private String error="";
    public MilitaryProgressScreen(Screen parent,MilitaryClientEndpoint endpoint){this(parent,endpoint,new GamesWire.MenuOpen(MilitaryMenus.Section.RANK));}
    public MilitaryProgressScreen(Screen parent,MilitaryClientEndpoint endpoint,GamesWire.Request initialRequest){super(Component.literal("REAPXR — Dossier militaire"));this.parent=parent;this.endpoint=Objects.requireNonNull(endpoint);this.initialRequest=Objects.requireNonNull(initialRequest);}
    @Override protected void init(){if(!initialized){initialized=true;connection=minecraft.getConnection();endpoint.connect();page=null;request(initialRequest);}rebuild();}
    private void request(GamesWire.Request r){if(waiting)return;try{requestFloor=endpoint.state().sequence();waiting=endpoint.send(r);waitTicks=0;error=waiting?"":"Serveur indisponible";}catch(IOException|RuntimeException e){error="Impossible d'envoyer la demande";waiting=false;}rebuild();}
    private void add(String label,int x,int y,int w,int h,boolean enabled,Runnable action){var b=addRenderableWidget(MilitaryTheme.button(label,x,y,w,h,action));b.active=enabled;}
    private int panelWidth(){return Math.max(100,Math.min(width-16,520));}
    private int left(){return (width-panelWidth())/2;}
    private int rowsVisible(){return Math.max(1,(height-127)/27);}
    private String shortText(String s,int w){return font.plainSubstrByWidth(s,Math.max(1,w));}
    private String name(MilitaryMenus.Section s){return switch(s){case RANK->"Grade";case ARMORY->"Armurerie";case CLASSES->"Classes";case CHALLENGES->"Défis";case STATISTICS->"Stats";case COSMETICS->"Collection";case LEADERBOARDS->"Classements";case RESULTS->"Résultats";};}
    private boolean resultReport(){return page!=null&&page.section()==MilitaryMenus.Section.RESULTS&&!page.title().equals("Historique des parties");}
    private int resultColor(){if(page==null)return MilitaryVisualTheme.GOLD;String t=page.title();
        if(t.endsWith(" — Victoire"))return 0xFF80D6A4;
        if(t.endsWith(" — Défaite"))return 0xFFEF7777;
        return MilitaryVisualTheme.GOLD;
    }
    private void rebuild(){clearWidgets();int l=left(),w=panelWidth(),tw=(w-9)/4;int n=0;for(var s:MilitaryMenus.Section.values()){add(name(s),l+(n%4)*(tw+3),24+(n++/4)*23,tw,20,!waiting,()->{section=s;request(new GamesWire.MenuOpen(s));});}
        if(page!=null){int count=rowsVisible();first=Math.max(0,Math.min(first,Math.max(0,page.rows().size()-count)));for(int i=first;i<Math.min(first+count,page.rows().size());i++){int row=i;var r=page.rows().get(i);int rw=w-(r.visual()!=null&&w>=180?76:0);if(!resultReport()||r.enabled())add(shortText(r.label(),rw-16),l,91+(i-first)*27,rw,16,!waiting&&r.enabled(),()->request(new GamesWire.MenuClick(page.revision(),row)));}}
        int bw=(w-6)/3;add("Retour",l,height-25,bw,20,true,this::onClose);add("▲",l+bw+3,height-25,bw,20,first>0,()->{first=Math.max(0,first-rowsVisible());rebuild();});add("▼",l+2*(bw+3),height-25,bw,20,page!=null&&first+rowsVisible()<page.rows().size(),()->{first+=rowsVisible();rebuild();});}
    @Override public void tick(){if(minecraft.getConnection()!=connection){minecraft.setScreen(null);return;}var state=endpoint.state();var next=state.menu().orElse(null);if(waiting&&next!=null&&state.menuSequence()>requestFloor){page=next;section=next.section();first=0;waiting=false;error="";rebuild();}else if(waiting&&(state.errorSequence()>requestFloor||++waitTicks>100)){waiting=false;error=state.error().map(Enum::name).orElse("Pas de réponse — actualisez un onglet");rebuild();}}
    @Override public void render(GuiGraphics g,int mx,int my,float delta){MilitaryTheme.background(g,width,height);int l=left(),w=panelWidth();g.drawCenteredString(font,resultReport()?"REAPXR — BILAN DE PARTIE":"REAPXR — DOSSIER MILITAIRE",width/2,8,resultReport()?resultColor():MilitaryVisualTheme.GOLD);if(page!=null){int head=w-(page.emblem()!=null&&w>=180?22:0);g.drawString(font,shortText(page.title(),head),l,70,resultReport()?resultColor():MilitaryVisualTheme.GOLD);g.drawString(font,shortText(page.subtitle(),head),l,80,MilitaryVisualTheme.MUTED);if(page.emblem()!=null&&w>=180)MilitaryVisualAssets.find(page.emblem()).ifPresent(t->MilitaryTheme.texture(g,t,l+w-18,69,18,20));for(int i=first;i<Math.min(first+rowsVisible(),page.rows().size());i++){var r=page.rows().get(i);int y=91+(i-first)*27;int rw=w-(r.visual()!=null&&w>=180?76:0);if(resultReport()&&!r.enabled()){
                MilitaryTheme.panel(g,l,y,rw,24,3,MilitaryVisualTheme.PANEL,MilitaryVisualTheme.BORDER);
                g.drawString(font,shortText(r.label(),rw-10),l+5,y+3,MilitaryVisualTheme.TEXT,false);
                g.drawString(font,shortText(r.detail(),rw-10),l+5,y+13,MilitaryVisualTheme.GOLD,false);
            }else g.drawString(font,shortText(r.detail(),rw-4),l+2,y+17,MilitaryVisualTheme.MUTED);if(r.visual()!=null&&w>=180)MilitaryVisualAssets.find(r.visual()).ifPresent(t->{int h=Math.min(24,72*t.height()/t.width());int tw=h*t.width()/t.height();MilitaryTheme.texture(g,t,l+w-4-tw,y+(26-h)/2,tw,h);});}}super.render(g,mx,my,delta);if(waiting||!error.isEmpty())g.drawCenteredString(font,shortText(waiting?"Synchronisation…":error,w),width/2,height-36,waiting?MilitaryVisualTheme.GOLD:MilitaryVisualTheme.ERROR);}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){if(parent instanceof MilitaryLobbyScreen)try{endpoint.send(new GamesWire.Open());}catch(IOException|RuntimeException ignored){}minecraft.setScreen(parent);}
}
