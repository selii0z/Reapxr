package fr.reapxr.games.neoforge.client;

import fr.reapxr.games.core.HudProfiles;
import fr.reapxr.games.zombies.*;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import java.util.Objects;
import java.util.function.Supplier;

/** Native candidate; caller must wire session and payload events to the cache. */
public final class ZombieHudRenderer {
    private final ZombieHudCache cache;
    private final Supplier<HudProfiles> profiles;
    public ZombieHudRenderer(ZombieHudCache cache,Supplier<HudProfiles> profiles){this.cache=Objects.requireNonNull(cache);this.profiles=Objects.requireNonNull(profiles);}
    public void register(IEventBus gameBus){gameBus.addListener(this::render);}
    private void render(RenderGuiEvent.Post event){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null){cache.clear();return;}
        if(mc.options.hideGui||mc.screen!=null)return;
        var view=cache.current(mc.player.getUUID(),System.nanoTime()/1_000_000L).orElse(null);if(view==null)return;
        var g=event.getGuiGraphics();
        var layout = profiles.get();
        for(var panel:ZombieHud.panels(view,id->{var connection=mc.getConnection();var info=connection==null?null:connection.getPlayerInfo(id);return info==null?null:info.getProfile().getName();})){
            var p=panel.place(layout,g.guiWidth(),g.guiHeight());if(!p.visible())continue;
            int w=panel.width(),h=panel.height(),alpha=(int)(p.alpha()*220);var pose=g.pose();pose.pushPose();
            try{pose.translate(p.x(),p.y(),0);pose.scale(p.width()/(float)w,p.height()/(float)h,1);
                MilitaryTheme.rounded(g,0,0,w,h,4,(alpha<<24)|0x24272B);
                g.fill(0,0,2,h,((int)(p.alpha()*255)<<24)|0xC83A42);
                int y=4;for(String line:panel.lines()){g.drawString(mc.font,mc.font.plainSubstrByWidth(line,w-10),5,y,((int)(p.alpha()*255)<<24)|0xEEEEEE,false);y+=11;}
            }finally{pose.popPose();}
        }
    }
}
