package fr.reapxr.games.neoforge.client;

import fr.reapxr.games.core.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.io.IOException;
import java.util.*;
import static fr.reapxr.games.core.MilitaryVisualTheme.*;
import static fr.reapxr.games.core.HudProfiles.*;
import static fr.reapxr.games.core.GameCoordinator.Mode;

/** Candidate native editor. Click to center selected widget; local draft only. */
public final class MilitaryHudSettingsScreen extends Screen {
    private final Screen parent;
    private final MilitaryClientEndpoint endpoint;
    private final HudLayoutEditor editor;
    private int px,py,pw,ph;
    private String status="";
    public MilitaryHudSettingsScreen(Screen parent,MilitaryClientEndpoint endpoint,Mode mode){super(Component.literal("Personnaliser le HUD"));this.parent=parent;this.endpoint=endpoint;editor=new HudLayoutEditor(endpoint.hudProfiles(),mode);}
    @Override protected void init(){
        px=8;py=48;pw=Math.max(1,width-16);ph=Math.max(1,height-150);
        if(width<230||height<200)return;
        row(24,new String[]{"Mode suivant","Élément suivant","Afficher / masquer"},new Runnable[]{()->{var modes=Mode.values();editor.mode(modes[(editor.mode().ordinal()+1)%modes.length]);},()->{var elements=new ArrayList<>(HudProfiles.supported(editor.mode()));editor.select(elements.get((elements.indexOf(editor.selected())+1)%elements.size()));},editor::toggle});
        row(height-72,new String[]{"Taille −","Taille +","Opacité −","Opacité +"},new Runnable[]{()->editor.scale(-5),()->editor.scale(5),()->editor.opacity(-5),()->editor.opacity(5)});
        row(height-49,new String[]{"Réinitialiser mode","Annuler modifications","Enregistrer"},new Runnable[]{editor::resetMode,editor::discard,this::save});
        row(height-25,new String[]{"Retour (sans enregistrer)"},new Runnable[]{this::onClose});
    }
    private void row(int y,String[] labels,Runnable[] actions){int w=(width-16-4*(labels.length-1))/labels.length;for(int i=0;i<labels.length;i++)addRenderableWidget(MilitaryTheme.button(labels[i],8+i*(w+4),y,w,19,actions[i]));}
    private void save(){try{endpoint.saveHud(editor);status="Enregistré";}catch(IOException ex){status="Échec : fichier non modifié";}}
    @Override public boolean mouseClicked(double x,double y,int button){
        if(width>=230&&height>=200&&button==0&&x>=px&&x<px+pw&&y>=py&&y<py+ph){var p=editor.pixel(editor.selected(),pw,ph);editor.move(x-px-p.width()/2.0,y-py-p.height()/2.0,pw,ph);status="";return true;}return super.mouseClicked(x,y,button);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        MilitaryTheme.background(g,width,height);g.drawCenteredString(font,"PERSONNALISATION HUD",width/2,7,GOLD);
        if(width<230||height<200){g.drawCenteredString(font,"Agrandis la fenêtre",width/2,height/2,MUTED);return;}
        var p=editor.placement();String summary=modeLabel(editor.mode())+" · "+elementLabel(editor.selected())+" · "+p.scale()+"% · "+p.opacity()+"%"+(p.visible()?"":" · Masqué");
        MilitaryTheme.panel(g,px,py,pw,ph,3,0xFF353B3E,BORDER);g.enableScissor(px,py,px+pw,py+ph);
        try{for(var e:HudProfiles.supported(editor.mode()))if(e!=editor.selected())widget(g,e);widget(g,editor.selected());}finally{g.disableScissor();}
        g.drawCenteredString(font,font.plainSubstrByWidth(summary,width-16),width/2,height-95,TEXT);
        String hint=editor.dirty()?"Modifications non enregistrées · Clique dans l'aperçu":status.isEmpty()?"Clique dans l'aperçu pour déplacer":status;
        if(!status.isEmpty()&&!status.equals("Enregistré"))hint=status;
        g.drawCenteredString(font,font.plainSubstrByWidth(hint,width-16),width/2,height-84,MUTED);super.render(g,mx,my,dt);
    }
    private void widget(GuiGraphics g,Element e){var p=editor.pixel(e,pw,ph);boolean selected=e==editor.selected();if(!p.visible()&&!selected)return;int x=px+p.x(),y=py+p.y();int alpha=(int)(p.alpha()*220);MilitaryTheme.panel(g,x,y,p.width(),p.height(),3,(alpha<<24)|0x17191B,selected?GOLD:((alpha<<24)|0x45484D));if(p.width()>8&&p.height()>9)g.drawString(font,font.plainSubstrByWidth(elementLabel(e),p.width()-6),x+3,y+2,selected?GOLD:((int)(p.alpha()*255)<<24)|0xEEEEEE,false);}
    private static String modeLabel(Mode mode) {
        return switch (mode) {
            case ZOMBIES -> "Zombies";
            case BATTLE_ROYALE -> "Battle Royale";
            case DOMINATION -> "Domination";
            case MATCH_A_MORT -> "Match à mort";
        };
    }

    private static String elementLabel(Element element) {
        return switch (element) {
            case MINIMAP -> "Minicarte";
            case SCORE -> "Score";
            case FEED -> "Éliminations";
            case HEALTH -> "Santé";
            case AMMO -> "Munitions";
            case STREAKS -> "Séries";
            case NOTICES -> "Notifications";
            case TEAM -> "Équipe";
            case GAS -> "Zone de gaz";
            case CASH -> "Solde";
            case CONTRACT -> "Objectif de partie";
            case WAVE -> "Vague";
            case HITMARKER -> "Indicateur de touche";
        };
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Both screens paint their own background before drawing any content.
    }

    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){minecraft.setScreen(parent);}
}
