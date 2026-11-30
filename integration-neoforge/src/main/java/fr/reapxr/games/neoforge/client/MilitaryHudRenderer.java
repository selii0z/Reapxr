package fr.reapxr.games.neoforge.client;

import fr.reapxr.games.core.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import java.util.*;
import static fr.reapxr.games.core.HudProfiles.Element;

/** Client-only candidate. Render on game bus; do not register on dedicated server.
 * Radar is relative to the viewer and shows only server-authorized markers.
 * Actual world-space contours, map textures and gun icons require a separate renderer. */
public final class MilitaryHudRenderer {
    private final MilitaryClientEndpoint endpoint;
    private final HudProfiles profiles;
    private GamesWire.Hud last;
    private long receivedAt, noticeUntil, hitUntil, killUntil;
    private List<MilitaryCombatEvents.Notice> notices=List.of();
    public MilitaryHudRenderer(MilitaryClientEndpoint endpoint){this.endpoint=Objects.requireNonNull(endpoint);this.profiles=endpoint.hudProfiles();}
    public void register(IEventBus gameBus){gameBus.addListener(this::render);}
    private void reset(){last=null;notices=List.of();noticeUntil=hitUntil=killUntil=receivedAt=0;}
    private void render(RenderGuiEvent.Post event){
        var mc=Minecraft.getInstance();var h=endpoint.state().hud().orElse(null);if(h==null||mc.player==null||mc.level==null){reset();return;}
        long now=System.nanoTime()/1_000_000L;
        if(h!=last){if(last==null||!last.session().equals(h.session()))reset();last=h;receivedAt=now;
            if(!h.view().notices().isEmpty()){
                if(h.view().notices().stream().anyMatch(n->n.key().equals("hit")))hitUntil=now+180;
                if(h.view().notices().stream().anyMatch(n->n.key().equals("elimination")||n.key().equals("headshot"))){
                    killUntil=now+320;hitUntil=killUntil;
                }
                var fresh=h.view().notices().stream().filter(n->!n.key().equals("hit")).toList();if(!fresh.isEmpty()){notices=fresh;noticeUntil=now+2200;}
            }
        }
        if(now-receivedAt>2000||mc.options.hideGui||mc.screen!=null)return;
        var g=event.getGuiGraphics();var v=h.view();
        boolean br=v.mode()==GameCoordinator.Mode.BATTLE_ROYALE;
        boolean down=v.markers().stream().anyMatch(m->m.self()&&m.downed());
        panel(g,v,Element.HEALTH,128,28,List.of(down?"À TERRE":v.health()==0?"ÉLIMINÉ":"VIE  "+v.health()+" / "+v.maxHealth(),br?"Armure "+v.armor()+" · Plaques "+v.plates():"Éliminations "+v.kills()+" · Morts "+v.deaths()));
        panel(g,v,Element.SCORE,164,30,List.of(v.mode()==GameCoordinator.Mode.BATTLE_ROYALE?"Survivants "+v.alive()+" · Équipes "+v.teamsAlive():v.individual()?"Éliminations "+v.kills()+" / "+v.limit():"BLEU "+v.blue()+"  —  "+v.red()+" ROUGE",br?"Éliminations "+v.kills():v.health()==0?(v.respawnTicks()>0?"Réapparition "+seconds(v.respawnTicks()):"Recherche d'un point libre"):seconds(v.remainingTicks())));
        if(v.health()>0)v.ammo().ifPresent(a->panel(g,v,Element.AMMO,112,29,List.of(a.gun(),a.loaded()+" / "+a.reserve())));
        if(!v.objectives().isEmpty())panel(g,v,Element.STREAKS,155,28,List.of("Objectifs "+objectives(v),"Bonus disponibles : "+v.available().size()));
        else if(!v.available().isEmpty())panel(g,v,Element.STREAKS,150,18,List.of("Bonus disponibles : "+v.available().size()));
        v.gas().ifPresent(z->panel(g,v,Element.GAS,120,29,List.of(z.closed()?"ZONE FERMÉE":z.closing()?"GAZ EN MOUVEMENT":"Prochain cercle",seconds(z.ticksRemaining()))));
        v.contract().ifPresent(c->panel(g,v,Element.CONTRACT,140,29,List.of(c.type().name(),c.progress()+" / "+c.target())));
        if(v.mode()==GameCoordinator.Mode.BATTLE_ROYALE)panel(g,v,Element.CASH,95,18,List.of("$ "+v.cash()));
        var team=v.allies().stream().limit(5).map(a->name(a.id(),a.bot())+" · "+(a.downed()?"À terre":a.health()==0?"Éliminé":a.health()+" PV"+(br?" / "+a.armor()+" A":""))).toList();if(!team.isEmpty())panel(g,v,Element.TEAM,144,8+team.size()*11,team);
        var botIds=new HashSet<UUID>();for(var r:v.scoreboard())if(r.bot())botIds.add(r.id());
        var feed=v.feed().stream().filter(f->v.tick()>=f.tick()&&v.tick()-f.tick()<=100).map(f->name(f.attacker(),botIds.contains(f.attacker()))+" > "+name(f.victim(),botIds.contains(f.victim()))+(f.gun()==null?"":" · "+f.gun().substring(f.gun().lastIndexOf(':')+1))+(f.headshot()?" [T]":"")).toList();if(!feed.isEmpty())panel(g,v,Element.FEED,178,8+feed.size()*11,feed);
        if(now<noticeUntil&&!notices.isEmpty()){
            var labels=notices.stream().map(MilitaryHudRenderer::noticeLabel).distinct().limit(3).toList();
            panel(g,v,Element.NOTICES,145,8+labels.size()*11,labels);
        }
        if(now<hitUntil&&v.health()>0){
            var marker=place(g,v,Element.HITMARKER,14,14);
            if(marker!=null&&marker.visible()){
                int cx=g.guiWidth()/2,cy=g.guiHeight()/2;
                int color=((int)(marker.alpha()*255)<<24)|(now<killUntil?0xFF5353:0xFFFFFF);
                for(int i=3;i<=6;i++){
                    g.fill(cx-i,cy-i,cx-i+1,cy-i+1,color);
                    g.fill(cx+i,cy-i,cx+i+1,cy-i+1,color);
                    g.fill(cx-i,cy+i,cx-i+1,cy+i+1,color);
                    g.fill(cx+i,cy+i,cx+i+1,cy+i+1,color);
                }
            }
        }
        radar(g,h);
        if(!br&&v.health()==0)respawnBanner(g,v);
        if(mc.options.keyPlayerList.isDown())scoreboard(g,v);
    }
    /** Driven entirely by the last authoritative HUD frame. A zero countdown
     * is not a successful spawn; display the pending placement explicitly. */
    private static void respawnBanner(GuiGraphics g,HudMatchViews.View v){
        int w=Math.min(210,g.guiWidth()-12);
        if(w<80)return;
        int x=(g.guiWidth()-w)/2,y=Math.max(36,g.guiHeight()/2-32);
        var font=Minecraft.getInstance().font;
        MilitaryTheme.rounded(g,x,y,w,42,4,0xDD15191D);
        g.drawCenteredString(font,"ÉLIMINÉ",g.guiWidth()/2,y+7,0xFF6D63);
        String status=v.respawnTicks()>0?"Réapparition dans "+((v.respawnTicks()+19)/20)+" s":"Recherche d'un point libre...";
        g.drawCenteredString(font,font.plainSubstrByWidth(status,w-10),g.guiWidth()/2,y+23,0xEEEEEE);
    }
    private static String noticeLabel(MilitaryCombatEvents.Notice n){
        String key=n.key().toLowerCase(Locale.ROOT);
        String label=switch(key){
            case "medal:headshot","headshot" -> "TIR À LA TÊTE";
            case "kill","elimination","medal:kill" -> "ÉLIMINATION";
            case "assist" -> "ASSISTANCE";
            case "capture" -> "OBJECTIF CAPTURÉ";
            case "defense" -> "DÉFENSE";
            default -> {
                String value=key.contains(":")?key.substring(key.indexOf(':')+1):key;
                yield value.replace('_',' ').toUpperCase(Locale.ROOT);
            }
        };
        return label+(n.xp()>0?" +"+n.xp()+" XP":"");
    }
    private static String seconds(long ticks){long s=Math.max(0,ticks+19)/20;return String.format(Locale.ROOT,"%d:%02d",s/60,s%60);}
    private static String objectives(HudMatchViews.View v){var out=new StringJoiner(" ");for(int i=0;i<v.objectives().size();i++){var p=v.objectives().get(i);out.add((char)('A'+i)+":"+(p.contested()?"!":p.owner()==null?"-":p.owner().name().substring(0,1)));}return out.toString();}
    private String name(UUID id,boolean bot){var c=Minecraft.getInstance().getConnection();var info=c==null?null:c.getPlayerInfo(id);return info==null?(bot?"Bot ":"")+id.toString().substring(0,6):info.getProfile().getName();}
    private HudProfiles.Pixel place(GuiGraphics g,HudMatchViews.View v,Element e,int w,int h){var p=profiles.view(v.mode()).get(e);return p==null?null:p.pixels(g.guiWidth(),g.guiHeight(),w,h);}
    private void panel(GuiGraphics g,HudMatchViews.View v,Element e,int w,int h,List<String> lines){
        var p=place(g,v,e,w,h);if(p==null||!p.visible())return;var font=Minecraft.getInstance().font;var pose=g.pose();pose.pushPose();try{pose.translate(p.x(),p.y(),0);pose.scale(p.width()/(float)w,p.height()/(float)h,1);int alpha=(int)(p.alpha()*220);MilitaryTheme.rounded(g,0,0,w,h,4,(alpha<<24)|0x24272B);int y=4;for(String line:lines){g.drawString(font,font.plainSubstrByWidth(line,w-8),4,y,((int)(p.alpha()*255)<<24)|0xEEEEEE,false);y+=11;}}finally{pose.popPose();}
    }
    private void radar(GuiGraphics g,GamesWire.Hud h){var v=h.view();var self=v.markers().stream().filter(HudMatchViews.Marker::self).findFirst();if(self.isEmpty())return;var p=place(g,v,Element.MINIMAP,76,76);if(p==null||!p.visible())return;int cx=p.x()+p.width()/2,cy=p.y()+p.height()/2;g.fill(p.x(),p.y(),p.x()+p.width(),p.y()+p.height(),((int)(p.alpha()*200)<<24)|0x171717);
        v.gas().ifPresent(z->{
            var at=new GasZone.Position(self.get().x(),self.get().z());
            circle(g,p,cx,cy,at,z.current(),0xEEEEEE,false);
            if(!z.closed())circle(g,p,cx,cy,at,z.next(),0xE2B957,true);
            if(z.closed()||!z.current().contains(at))g.drawString(Minecraft.getInstance().font,"GAZ",p.x()+2,p.y()+2,0xFF6655,false);
        });
        for(var m:v.markers()){double dx=m.x()-self.get().x(),dz=m.z()-self.get().z();if(Math.abs(dx)>64||Math.abs(dz)>64)continue;int x=cx+(int)(dx*p.width()/140),y=cy+(int)(dz*p.height()/140);int color=m.self()?0xFFFFFF:m.downed()?0xFFBB55:v.mode()==GameCoordinator.Mode.BATTLE_ROYALE?0x55DD88:0x55AAFF;g.fill(x-1,y-1,x+2,y+2,((int)(p.alpha()*255)<<24)|color);}
        if(nowFreshIntel(h)){
            for(var enemy:h.intel().radar())dot(g,p,cx,cy,enemy.x()-self.get().x(),enemy.z()-self.get().z(),0xEE5555);
            for(var enemy:h.intel().heartbeat())dot(g,p,cx,cy,enemy.x()-self.get().x(),enemy.z()-self.get().z(),0xFFBB55);
            if(h.intel().jammed())g.drawString(Minecraft.getInstance().font,"BROUILLÉ",p.x()+2,p.y()+2,0xFFBB55,false);
        }
        endpoint.state().tactical().filter(t->t.session().equals(h.session())&&t.view().tick()<=v.tick()&&v.tick()-t.view().tick()<=10).ifPresent(t->{
            for(var ping:t.view().pings())if(ping.expiresAt()>v.tick())dot(g,p,cx,cy,ping.location().x()-self.get().x(),ping.location().z()-self.get().z(),0xFFD66B);
            if(t.view().radarTicks()>v.tick()-t.view().tick())for(var enemy:t.view().radar())dot(g,p,cx,cy,enemy.position().x()-self.get().x(),enemy.position().z()-self.get().z(),0xEE5555);
        });}
    /** Sample the bounded minimap pixels, not the circumference in world blocks.
     * Remains O(width*height) even for a huge imported map. */
    private static void circle(GuiGraphics g,HudProfiles.Pixel p,int cx,int cy,GasZone.Position self,GasZone.Circle circle,int rgb,boolean dashed){
        if(p.width()<1||p.height()<1)return;
        double sx=140.0/p.width(),sz=140.0/p.height(),tolerance=Math.max(sx,sz)*.68;
        int color=((int)(p.alpha()*210)<<24)|rgb;
        for(int x=p.x();x<p.x()+p.width();x++)for(int y=p.y();y<p.y()+p.height();y++){
            if(dashed&&((x+y)&3)>=2)continue;
            double wx=self.x()+(x-cx)*sx,wz=self.z()+(y-cy)*sz;
            if(Math.abs(Math.hypot(wx-circle.center().x(),wz-circle.center().z())-circle.radius())<=tolerance)
                g.fill(x,y,x+1,y+1,color);
        }
    }
    private boolean nowFreshIntel(GamesWire.Hud h){return h.view().health()>0&&System.nanoTime()/1_000_000L-receivedAt<=1000;}
    private static void dot(GuiGraphics g,HudProfiles.Pixel p,int cx,int cy,double dx,double dz,int color){if(Math.abs(dx)>64||Math.abs(dz)>64)return;int x=cx+(int)(dx*p.width()/140),y=cy+(int)(dz*p.height()/140);g.fill(x-1,y-1,x+2,y+2,((int)(p.alpha()*255)<<24)|color);}

    private void scoreboard(GuiGraphics g,HudMatchViews.View v){int w=Math.min(250,g.guiWidth()-8),rows=Math.min(v.scoreboard().size(),Math.max(0,(g.guiHeight()-42)/12));if(w<80)return;int x=(g.guiWidth()-w)/2,y=15;var font=Minecraft.getInstance().font;MilitaryTheme.panel(g,x,y,w,26+rows*12,5,MilitaryVisualTheme.BACKGROUND,MilitaryVisualTheme.BORDER);g.drawString(font,"SCORES  ·  E / M / OBJ",x+5,y+5,0xD5B879,false);for(int i=0;i<rows;i++){var r=v.scoreboard().get(i);String line=name(r.id(),r.bot())+(r.present()?"":" (parti)")+"  "+r.kills()+" / "+r.deaths()+" / "+r.objectives();g.drawString(font,font.plainSubstrByWidth(line,w-10),x+5,y+20+i*12,0xEEEEEE,false);}}
}
