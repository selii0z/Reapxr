package fr.reapxr.games.neoforge.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import static fr.reapxr.games.core.MilitaryVisualTheme.*;

/** Candidate shared party lobby. Server validates every command; no map is created on the client. */
public final class ZombieLaunchScreen extends Screen {
    private final Screen parent;
    private int selected;
    private Object connection;
    private boolean sent;
    public ZombieLaunchScreen(Screen parent){super(Component.literal("REAPXR — Zombies"));this.parent=parent;}
    @Override protected void init(){connection=minecraft.getConnection();rebuild();}
    private void rebuild(){clearWidgets();int w=Math.min(300,width-20),x=(width-w)/2,y=height/2-65;if(w<100||height<160)return;
        for(int i=0;i<3;i++){final int index=i;int bw=(w-8)/3;addRenderableWidget(MilitaryTheme.button((selected==i?"[ ":"")+"Carte "+(i+1)+(selected==i?" ]":""),x+i*(bw+4),y,bw,20,()->{selected=index;rebuild();}));}
        addRenderableWidget(MilitaryTheme.button("Préparer la partie (1 à 4 joueurs)", x, y + 30, w, 20,
                () -> { sent = true; send("start " + selected); }));
        addRenderableWidget(MilitaryTheme.button("Lancer la vague",x,y+54,w,20,()->{send("wave");minecraft.setScreen(null);}));
        int half=(w-4)/2;addRenderableWidget(MilitaryTheme.button("Zone sécurisée",x,y+78,half,20,()->send("shop")));addRenderableWidget(MilitaryTheme.button("Arène",x+half+4,y+78,half,20,()->send("arena")));
        addRenderableWidget(MilitaryTheme.button("Quitter la partie",x,y+102,half,20,()->{send("leave");onClose();}));addRenderableWidget(MilitaryTheme.button("Retour",x+half+4,y+102,half,20,this::onClose));
    }
    private void send(String command){if(connection!=null&&minecraft.getConnection()==connection)minecraft.getConnection().sendCommand("reapxr_zombies "+command);}
    @Override public void tick(){if(minecraft.getConnection()!=connection)minecraft.setScreen(null);}
    @Override public void render(GuiGraphics g,int mx,int my,float delta){MilitaryTheme.background(g,width,height);g.drawCenteredString(font,"ZOMBIES — SOLO / GROUPE",width/2,Math.max(3,height/2-88),GOLD);if(sent)g.drawCenteredString(font,"Consulte la réponse du serveur dans le chat",width/2,Math.max(12,height/2-76),MUTED);super.render(g,mx,my,delta);}
    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){minecraft.setScreen(parent);}
}
