package fr.reapxr.games.neoforge.client;

import fr.reapxr.games.core.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import java.io.IOException;
import java.util.Objects;
import java.util.function.Supplier;
import static fr.reapxr.games.core.MilitaryGamesHome.Rect;
import static fr.reapxr.games.core.MilitaryVisualTheme.*;

/** REAPXR main menu, based on the approved four-column mockup. Server-backed actions require a negotiated military channel. */
public final class MilitaryGamesHomeScreen extends Screen {
    private final Screen parent;
    private final MilitaryClientEndpoint endpoint;
    private final Supplier<Screen> zombies;
    private MilitaryGamesHome.Mode selected=MilitaryGamesHome.Mode.ZOMBIES;
    private ReapxrHomeLayout.Layout layout;
    private Object connection;
    private boolean opened;
    private long rankFloor;
    private MilitaryMenus.Page rank;
    private String status="";
    public MilitaryGamesHomeScreen(Screen parent,MilitaryClientEndpoint endpoint,Supplier<Screen> zombies){
        super(Component.literal("REAPXR"));this.parent=parent;this.endpoint=Objects.requireNonNull(endpoint);this.zombies=zombies;
    }
    /** Enable only when the standalone server command bridge is registered and validated. */
    public MilitaryGamesHomeScreen(Screen parent,MilitaryClientEndpoint endpoint,boolean zombieCommands){
        super(Component.literal("REAPXR"));this.parent=parent;this.endpoint=Objects.requireNonNull(endpoint);this.zombies=zombieCommands?()->new ZombieLaunchScreen(this):null;
    }
    @Override protected void init(){
        if (!opened) {
            opened = true;
            connection = minecraft.getConnection();
            if (endpoint.hasServerMenus()) {
                endpoint.connect();
                rankFloor = endpoint.state().sequence();
                try {
                    if (!endpoint.send(new GamesWire.MenuOpen(MilitaryMenus.Section.RANK))) status = "Serveur indisponible";
                } catch (IOException | RuntimeException ex) {
                    status = "Profil indisponible";
                }
            }
        }
        rebuild();
    }
    private void rebuild(){
        clearWidgets();layout=ReapxrHomeLayout.fit(width,height).orElse(null);
        if(layout==null){addRenderableWidget(MilitaryTheme.button("Retour",Math.max(0,width/2-40),Math.max(0,height-24),80,20,this::onClose));return;}
        var tabs=ReapxrHomeLayout.Tab.values();
        boolean serverMenus = endpoint.hasServerMenus();
        for (int i = 0; i < tabs.length; i++) {
            var tab = tabs[i];
            var r = layout.tabs().get(i);
            var button = addRenderableWidget(MilitaryTheme.button(tab.label, r.x(), r.y(), r.width(), r.height(), () -> openTab(tab)));
            button.active = serverMenus || tab == ReapxrHomeLayout.Tab.MULTI || tab == ReapxrHomeLayout.Tab.SETTINGS;
        }
        for(var mode:MilitaryGamesHome.Mode.values())addRenderableWidget(new CardButton(layout.cards().get(mode.ordinal()),mode));
        var r=layout.launch();var launch=addRenderableWidget(new LaunchButton(r));launch.active=serverMenus && (selected!=MilitaryGamesHome.Mode.ZOMBIES||zombies!=null);
        var f=layout.frame();addRenderableWidget(MilitaryTheme.button("X",f.x()+f.width()-24,f.y()+5,18,18,this::onClose));
    }
    private void openTab(ReapxrHomeLayout.Tab tab){
        switch(tab){
            case MULTI -> { }
            case REWARDS -> menu(MilitaryMenus.Section.COSMETICS);
            case PRESTIGE -> menu(MilitaryMenus.Section.RANK);
            case GROUP -> minecraft.setScreen(new MilitaryLobbyScreen(this,endpoint));
            case QUESTS -> menu(MilitaryMenus.Section.CHALLENGES);
            case SETTINGS -> {
                var mode = switch (selected) {
                    case ZOMBIES -> GameCoordinator.Mode.ZOMBIES;
                    case ROYALE -> GameCoordinator.Mode.BATTLE_ROYALE;
                    case DOMINATION -> GameCoordinator.Mode.DOMINATION;
                    case DEATHMATCH -> GameCoordinator.Mode.MATCH_A_MORT;
                };
                minecraft.setScreen(new MilitaryHudSettingsScreen(this, endpoint, mode));
            }
        }
    }
    private void menu(MilitaryMenus.Section section){minecraft.setScreen(new MilitaryProgressScreen(this,endpoint,new GamesWire.MenuOpen(section)));}
    private void launch(){if(selected.legacy()){if(zombies==null)return;var screen=zombies.get();if(screen!=null)minecraft.setScreen(screen);else status="Zombies : migration en cours";}else minecraft.setScreen(new MilitaryLobbyScreen(this,endpoint,selected));}
    @Override public void tick(){if(minecraft.getConnection()!=connection){minecraft.setScreen(null);return;}if(!endpoint.hasServerMenus())return;var s=endpoint.state();var p=s.menu().orElse(null);if(p!=null&&p.section()==MilitaryMenus.Section.RANK&&s.menuSequence()>rankFloor)rank=p;}
    private void panel(GuiGraphics g,Rect r){MilitaryTheme.panel(g,r.x(),r.y(),r.width(),r.height(),4,0xF017171B,0xFF6D3438);}
    private void center(GuiGraphics g,Rect r,String s,int y,int color){g.drawCenteredString(font,font.plainSubstrByWidth(s,Math.max(0,r.width()-8)),r.x()+r.width()/2,y,color);}
    private void art(GuiGraphics g,String name,int x,int y,int w,int h,int sw,int sh){if(w>0&&h>0)g.blit(ResourceLocation.fromNamespaceAndPath("reapxr","textures/gui/military/home/"+name+".png"),x,y,w,h,0f,0f,sw,sh,sw,sh);}
    private String artName(MilitaryGamesHome.Mode mode){return switch(mode){case ZOMBIES->"zombies";case ROYALE->"royale";case DOMINATION->"domination";case DEATHMATCH->"deathmatch";};}
    private void modeArt(GuiGraphics g,MilitaryGamesHome.Mode m,int x,int y,int w,int h){int sw=m==MilitaryGamesHome.Mode.ROYALE||m==MilitaryGamesHome.Mode.DEATHMATCH?294:291,sh=m==MilitaryGamesHome.Mode.DOMINATION||m==MilitaryGamesHome.Mode.DEATHMATCH?132:136;art(g,artName(m),x,y,w,h,sw,sh);}
    @Override public void render(GuiGraphics g,int mx,int my,float delta){
        g.fill(0,0,width,height,0xB8000000);
        if(layout==null){g.drawCenteredString(font,"Agrandis la fenêtre ou réduis l'échelle GUI",width/2,height/2,TEXT);super.render(g,mx,my,delta);return;}
        var f=layout.frame();MilitaryTheme.panel(g,f.x(),f.y(),f.width(),f.height(),8,0xFF0D0E11,0xFFBB242B);
        var h=layout.header();art(g,"banner",h.x(),h.y(),h.width(),h.height(),1043,155);
        for(var r:java.util.List.of(layout.navigation(),layout.operator(),layout.prestige(),layout.modes(),layout.preview()))panel(g,r);
        var o=layout.operator();var p=layout.prestige();var m=layout.modes();var a=layout.preview();
        center(g,o,"OPÉRATEUR",o.y()+6,TEXT);center(g,p,"PRESTIGE",p.y()+6,GOLD);center(g,m,"MODES DE JEU",m.y()+5,TEXT);center(g,a,"APERÇU DU MODE",a.y()+5,TEXT);
        String[] parts=rank==null?new String[0]:rank.subtitle().split(" · ");
        center(g,o,parts.length==3?parts[0].replace("Grade","Niveau"):endpoint.hasServerMenus()?"Profil en attente":"Hors session",o.y()+23,GOLD);
        center(g,o,parts.length==3?parts[2]:"— XP",o.y()+37,TEXT);
        if(endpoint.hasServerMenus()&&o.height()>65){center(g,o,"Prochaine récompense",o.y()+54,MUTED);if(o.height()>78)center(g,o,"Voir Récompenses",o.y()+67,TEXT);}
        center(g,p,parts.length==3?parts[1]:"—",p.y()+23,TEXT);if(endpoint.hasServerMenus()&&p.height()>45)center(g,p,"Voir progression",p.y()+36,MUTED);
        int imageH=Math.min((a.width()-10)*46/100,Math.max(15,a.height()/3));
        modeArt(g,selected,a.x()+5,a.y()+18,a.width()-10,imageH);
        int ay=a.y()+21+imageH;center(g,a,selected.label(),ay,TEXT);
        if(ay+14<layout.launch().y())center(g,a,selected.description(),ay+14,MUTED);
        if(ay+29<layout.launch().y())center(g,a,!endpoint.hasServerMenus()?"Parties désactivées":selected.legacy()&&zombies==null?"Zombies indisponible":"Configuration dans le salon",ay+29,GOLD);
        if(!status.isEmpty()&&layout.launch().y()-11>ay+30)center(g,a,status,layout.launch().y()-11,MUTED);
        super.render(g,mx,my,delta);
    }
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Both screens paint their own background before drawing any content.
    }

    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){minecraft.setScreen(parent);}
    private final class CardButton extends Button {
        final MilitaryGamesHome.Mode mode;
        CardButton(Rect r,MilitaryGamesHome.Mode mode){super(r.x(),r.y(),r.width(),r.height(),Component.literal(mode.label()),b->{selected=mode;rebuild();},DEFAULT_NARRATION);this.mode=mode;}
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float dt){int x=getX(),y=getY(),w=getWidth(),h=getHeight();MilitaryTheme.panel(g,x,y,w,h,4,0xFF141417,selected==mode||isHoveredOrFocused()?0xFFFF343B:0xFF616166);modeArt(g,mode,x+3,y+3,w-6,Math.max(1,h-19));center(g,new Rect(x,y,w,h),mode.label(),y+h-12,selected==mode?GOLD:TEXT);}
    }
    private final class LaunchButton extends Button {
        LaunchButton(Rect r){super(r.x(),r.y(),r.width(),r.height(),Component.literal("Lancer le mode"),b->launch(),DEFAULT_NARRATION);}
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float dt){MilitaryTheme.panel(g,getX(),getY(),getWidth(),getHeight(),4,!active?DISABLED:isHoveredOrFocused()?0xFF9B292E:0xFF742024,active?0xFFE54448:BORDER);center(g,new Rect(getX(),getY(),getWidth(),getHeight()),"LANCER LE MODE",getY()+6,active?TEXT:MUTED);}
    }
}
