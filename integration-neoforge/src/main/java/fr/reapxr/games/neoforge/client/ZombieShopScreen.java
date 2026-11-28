package fr.reapxr.games.neoforge.client;

import fr.reapxr.games.zombies.*;
import fr.reapxr.games.neoforge.ZombieShopPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.io.IOException;
import java.util.Objects;
import static fr.reapxr.games.core.MilitaryVisualTheme.*;

/** Displays the shop snapshot sent by the server after interacting with the counter. */
public final class ZombieShopScreen extends Screen {
    private final ZombieShopClient shop;
    private final Object connection;
    private ZombieShopView.Category category=ZombieShopView.Category.WEAPONS;
    private int quantity=1,page,waitTicks;
    private ZombieShopProtocol.Response rendered;
    private boolean renderedBusy;
    private String error="";
    public ZombieShopScreen(ZombieShopClient shop,Object connection){super(Component.literal("REAPXR — Boutique Zombies"));this.shop=Objects.requireNonNull(shop);this.connection=Objects.requireNonNull(connection);}
    @Override protected void init(){rebuild();}
    private void add(String label,int x,int y,int w,Runnable action,boolean enabled){var b=addRenderableWidget(MilitaryTheme.button(label,x,y,w,18,action));b.active=enabled;}
    private void send(int id,int count){shop.request(id,count).ifPresent(r->{try{ZombieShopPayloads.request(r);waitTicks=0;}catch(IOException|RuntimeException e){error="Envoi incertain : fermez puis rouvrez la boutique.";}});rebuild();}
    private int visible(){return Math.max(1,(height-115)/21);}
    private java.util.List<ZombieShopView.Row> rows(){return shop.view().map(v->ZombieShopView.rows(v,category,quantity)).orElse(java.util.List.of());}
    private void rebuild(){
        clearWidgets();rendered=shop.view().orElse(null);renderedBusy=shop.busy();if(height<145||width<180){add("Fermer",4,Math.max(0,height-24),Math.max(20,width-8),this::onClose,true);return;}int left=8,w=Math.max(32,width-16),half=(w-4)/2;
        add("Armes",left,39,half,()->{category=ZombieShopView.Category.WEAPONS;page=0;rebuild();},!renderedBusy);
        add("Munitions",left+half+4,39,half,()->{category=ZombieShopView.Category.AMMO;page=0;rebuild();},!renderedBusy);
        if(category==ZombieShopView.Category.AMMO){int bw=(w-8)/3;for(int q:new int[]{1,5,10}){int i=q==1?0:q==5?1:2;add("×"+q,left+i*(bw+4),60,bw,()->{quantity=q;rebuild();},!renderedBusy);}}
        var rows=rows();int count=visible(),maxPage=Math.max(0,(rows.size()-1)/count);page=Math.min(page,maxPage);
        for(int i=page*count;i<Math.min(rows.size(),(page+1)*count);i++){var row=rows.get(i);int y=81+(i-page*count)*21;String label=row.name()+" · "+row.units()+" u. · "+row.price()+" pts";if(row.state()!=ZombieShopView.State.READY)label+=" · "+switch(row.state()){case LOCKED_WAVE->"Vague "+row.wave();case INSUFFICIENT_POINTS->"Points insuffisants";case UNAVAILABLE->"Indisponible";case OUTSIDE_SHOP->"Fermé";default->"";};add(label,left,y,w,()->send(row.id(),category==ZombieShopView.Category.WEAPONS?1:quantity),!renderedBusy&&row.state()==ZombieShopView.State.READY);}
        int bw=Math.max(20,(w-8)/3);add("<",left,height-24,bw,()->{page--;rebuild();},page>0);add("Fermer",left+bw+4,height-24,bw,this::onClose,true);add(">",left+2*(bw+4),height-24,bw,()->{page++;rebuild();},page<maxPage);
    }
    @Override public void tick(){if(minecraft.getConnection()!=connection||shop.view().isEmpty()){onClose();return;}if(shop.busy()){if(++waitTicks==100)error="Pas de réponse : fermez puis rouvrez la boutique.";}if(!Objects.equals(rendered,shop.view().orElse(null))||renderedBusy!=shop.busy())rebuild();}
    @Override public void render(GuiGraphics g,int mx,int my,float dt){MilitaryTheme.background(g,width,height);g.drawCenteredString(font,"REAPXR — BOUTIQUE ZOMBIES",width/2,8,0xFFFF565D);if(rendered!=null)g.drawCenteredString(font,"Vague "+rendered.wave()+"  ·  "+rendered.points()+" POINTS",width/2,25,GOLD);super.render(g,mx,my,dt);String state=!error.isEmpty()?error:shop.busy()?"Synchronisation…":rendered==null?"":switch(rendered.status()){case FAILED->"Achat échoué, points conservés";case UNAVAILABLE->"Offre indisponible";case DENIED->"Action refusée";default->"";};if(!state.isEmpty())g.drawCenteredString(font,font.plainSubstrByWidth(state,Math.max(1,width-8)),width/2,height-34,MUTED);}
    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){shop.close();minecraft.setScreen(null);}
    /** One endpoint for the current client connection; stale responses never open a closed shop. */
    public static final class Endpoint implements ZombieShopPayloads.ClientEndpoint {
        @Override public void receive(Object listener,byte[] bytes)throws IOException {
            var mc=Minecraft.getInstance();if(mc.getConnection()==null||mc.getConnection()!=listener||mc.player==null)return;var response=ZombieShopProtocol.response(bytes);
            if(response.status()==ZombieShopProtocol.Status.OPEN){var shop=new ZombieShopClient();shop.open(response);mc.setScreen(new ZombieShopScreen(shop,listener));}
            else if(mc.screen instanceof ZombieShopScreen screen&&screen.connection==listener)screen.shop.receive(response);
        }
    }
}
