package fr.reapxr.games.neoforge.client;

import fr.reapxr.games.core.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.sounds.SoundEvents;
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
    private long receivedAt, noticeUntil, hitUntil, killUntil, boardOpenedAt=-1;
    private List<MilitaryCombatEvents.Notice> notices=List.of();
    public MilitaryHudRenderer(MilitaryClientEndpoint endpoint){this.endpoint=Objects.requireNonNull(endpoint);this.profiles=endpoint.hudProfiles();}
    public void register(IEventBus gameBus){gameBus.addListener(this::render);}
    private void reset(){last=null;notices=List.of();noticeUntil=hitUntil=killUntil=receivedAt=0;boardOpenedAt=-1;}
    private void render(RenderGuiEvent.Post event){
        var mc=Minecraft.getInstance();var h=endpoint.state().hud().orElse(null);if(h==null||mc.player==null||mc.level==null){reset();return;}
        long now=System.nanoTime()/1_000_000L;
        if(h!=last){
            if(last==null||!last.session().equals(h.session()))reset();
            var previous=last==null?null:last.view();
            last=h;receivedAt=now;
            boolean arena=h.view().mode()==GameCoordinator.Mode.MATCH_A_MORT||h.view().mode()==GameCoordinator.Mode.DOMINATION;
            var fresh=h.view().notices().stream().filter(n->!n.key().equals("hit")).toList();
            if(!fresh.isEmpty()){notices=fresh;noticeUntil=now+2200;}
            if(arena){
                var cue=HudMatchViews.arenaCue(previous,h.view());
                switch(cue){
                    case HIT -> hitUntil=Math.max(hitUntil,now+180);
                    case KILL,HEADSHOT -> {
                        killUntil=now+320;hitUntil=killUntil;
                        if(fresh.stream().noneMatch(n->n.key().equalsIgnoreCase("elimination")||n.key().equalsIgnoreCase("headshot")||n.key().equalsIgnoreCase("medal:headshot"))){
                            notices=List.of(new MilitaryCombatEvents.Notice(mc.player.getUUID(),"elimination",0));
                            noticeUntil=now+2200;
                        }
                    }
                    case DEATH,RESPAWN -> {hitUntil=killUntil=0;notices=List.of();noticeUntil=0;}
                    default -> {}
                }
                if(mc.screen==null&&!mc.options.hideGui)playArenaCue(mc,cue);
            }else{
                if(h.view().notices().stream().anyMatch(n->n.key().equals("hit")))hitUntil=now+180;
                if(h.view().notices().stream().anyMatch(n->n.key().equals("elimination")||n.key().equals("headshot"))){
                    killUntil=now+320;hitUntil=killUntil;
                }
            }
        }
        if(now-receivedAt>2000||mc.options.hideGui||mc.screen!=null)return;
        var g=event.getGuiGraphics();var v=h.view();
        boolean br=v.mode()==GameCoordinator.Mode.BATTLE_ROYALE;
        boolean down=v.markers().stream().anyMatch(m->m.self()&&m.downed());
        healthPanel(g,v,down,br);
        panel(g,v,Element.SCORE,164,30,List.of(v.mode()==GameCoordinator.Mode.BATTLE_ROYALE?"Survivants "+v.alive()+" · Équipes "+v.teamsAlive():v.individual()?"TOI "+v.kills()+" · 1er "+v.leaderKills()+" / "+v.limit():"BLEU "+v.blue()+"  —  "+v.red()+" ROUGE",br?"Éliminations "+v.kills():v.health()==0?(v.respawnTicks()>0?"Réapparition "+seconds(v.respawnTicks()):"Recherche d'un point libre"):seconds(v.remainingTicks())));
        if(v.health()>0)v.ammo().ifPresent(a->panel(g,v,Element.AMMO,112,29,List.of(a.gun(),a.loaded()+" / "+a.reserve())));
        if(!v.objectives().isEmpty())dominationPanel(g,v);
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
        if(mc.options.keyPlayerList.isDown()){
            if(boardOpenedAt<0)boardOpenedAt=now;
            scoreboard(g,v,mc.player.getUUID(),(now-boardOpenedAt)/2500);
        }else boardOpenedAt=-1;
    }
    // Local confirmation only, never broadcast or replay on every rendered frame.
    // Reuse vanilla sounds and ordinary sound volume controls for the first pass.
    private static void playArenaCue(Minecraft mc,HudMatchViews.ArenaCue cue){
        if(mc.player==null)return;
        switch(cue){
            case HIT -> mc.player.playSound(SoundEvents.ARROW_HIT_PLAYER,.30f,1.25f);
            case KILL -> mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP,.45f,.85f);
            case HEADSHOT -> mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP,.48f,1.35f);
            case DEATH -> mc.player.playSound(SoundEvents.SHIELD_BREAK,.25f,.75f);
            case RESPAWN -> mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP,.22f,1.05f);
            default -> {}
        }
    }
    private void healthPanel(GuiGraphics g,HudMatchViews.View v,boolean down,boolean br){
        final int w=128,h=36;
        var p=place(g,v,Element.HEALTH,w,h);if(p==null||!p.visible())return;
        var font=Minecraft.getInstance().font;var pose=g.pose();pose.pushPose();
        try{
            pose.translate(p.x(),p.y(),0);pose.scale(p.width()/(float)w,p.height()/(float)h,1);
            int alpha=(int)(p.alpha()*255)<<24;
            MilitaryTheme.rounded(g,0,0,w,h,4,((int)(p.alpha()*220)<<24)|0x24272B);
            String top=down?"À TERRE":v.health()==0?"ÉLIMINÉ":"VIE  "+v.health()+" / "+v.maxHealth();
            int rgb=v.health()*100L<=v.maxHealth()*30L?0xFF6655:0x75D5A2;
            g.drawString(font,top,5,4,alpha|0xEEEEEE,false);
            g.fill(5,15,w-5,20,alpha|0x41464C);
            int filled=(int)((w-10)*Math.max(0,Math.min(1,v.health()/(double)Math.max(1,v.maxHealth()))));
            if(filled>0)g.fill(5,15,5+filled,20,alpha|rgb);
            String bottom=br?"Armure "+v.armor()+" · Plaques "+v.plates():"Élim. "+v.kills()+"  ·  Morts "+v.deaths();
            g.drawString(font,font.plainSubstrByWidth(bottom,w-10),5,24,alpha|0xEEEEEE,false);
        }finally{pose.popPose();}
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
    private static int teamColor(DominationPoint.Team team){
        return team==null?0x777D85:team==DominationPoint.Team.BLUE?0x2868C4:0xB62D36;
    }
    private void dominationPanel(GuiGraphics g,HudMatchViews.View v){
        int w=155,h=50;
        var p=place(g,v,Element.STREAKS,w,h);if(p==null||!p.visible())return;
        var font=Minecraft.getInstance().font;var pose=g.pose();pose.pushPose();
        try{
            pose.translate(p.x(),p.y(),0);pose.scale(p.width()/(float)w,p.height()/(float)h,1);
            int alpha=(int)(p.alpha()*255)<<24;
            MilitaryTheme.rounded(g,0,0,w,h,4,((int)(p.alpha()*220)<<24)|0x24272B);
            g.drawString(font,"OBJECTIFS",5,4,alpha|0xEEEEEE,false);
            int count=v.objectives().size(),tile=(w-8)/count;
            for(int i=0;i<count;i++){
                var state=v.objectives().get(i);int x=4+i*tile,tw=tile-3;
                MilitaryTheme.rounded(g,x,15,tw,17,3,alpha|teamColor(state.owner()));
                g.drawCenteredString(font,Character.toString((char)('A'+i))+(state.contested()?"!":""),x+tw/2,19,alpha|0xFFFFFF);
                g.fill(x,34,x+tw,38,alpha|0x41464C);
                int progress=(int)Math.round(tw*Math.max(0,Math.min(1,state.progress())));
                if(state.capturing()!=null&&progress>0)
                    g.fill(x,34,x+progress,38,alpha|teamColor(state.capturing()));
                if(state.contested())g.fill(x,15,x+tw,17,alpha|0xFFD05C);
            }
            g.drawString(font,"Bonus disponibles : "+v.available().size(),5,41,alpha|0xEEEEEE,false);
        }finally{pose.popPose();}
    }
    private String name(UUID id,boolean bot){var c=Minecraft.getInstance().getConnection();var info=c==null?null:c.getPlayerInfo(id);return bot?HudMatchViews.botCallsign(id):info==null?id.toString().substring(0,6):info.getProfile().getName();}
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

    private void scoreboard(GuiGraphics g,HudMatchViews.View v,UUID viewer,long pageNumber){
        int w=Math.min(320,g.guiWidth()-12);
        int capacity=Math.min(100,Math.max(0,(g.guiHeight()-54)/14));
        if(w<150||capacity==0)return;
        var page=HudMatchViews.scorePage(v,viewer,capacity,pageNumber);
        var rows=new ArrayList<>(page.rows());page.pinned().ifPresent(rows::add);
        int x=(g.guiWidth()-w)/2,y=12,h=42+rows.size()*14;
        var font=Minecraft.getInstance().font;
        MilitaryTheme.panel(g,x,y,w,h,5,MilitaryVisualTheme.BACKGROUND,MilitaryVisualTheme.BORDER);
        String heading=v.mode()==GameCoordinator.Mode.BATTLE_ROYALE?"ESCOUADE":v.individual()?"CHACUN POUR SOI":v.mode()==GameCoordinator.Mode.DOMINATION?"DOMINATION":"MATCH À MORT";
        g.drawString(font,heading,x+7,y+6,0xD5B879,false);
        String pageText=(page.index()+1)+"/"+page.pages();
        g.drawString(font,pageText,x+w-font.width(pageText)-7,y+6,0xB9BEC6,false);
        boolean objectives=!v.objectives().isEmpty();
        int right=x+w-8,deathX=right-(objectives?42:0),killX=deathX-42;
        g.fill(x+5,y+18,x+w-5,y+19,0xFF555A62);
        g.drawString(font,"#  COMBATTANT",x+7,y+22,0xB9BEC6,false);
        g.drawString(font,"É",killX-5,y+22,0xB9BEC6,false);
        g.drawString(font,"M",deathX-5,y+22,0xB9BEC6,false);
        if(objectives)g.drawString(font,"OBJ",right-font.width("OBJ"),y+22,0xB9BEC6,false);
        for(int i=0;i<rows.size();i++){
            var ranked=rows.get(i);var r=ranked.score();int ry=y+34+i*14;
            boolean self=r.id().equals(viewer);
            g.fill(x+5,ry-1,x+w-5,ry+12,self?0xFF494334:i%2==0?0xFF262B31:0xFF20252A);
            int tint=!r.present()?0x8B9098:self?0xFFE0A0:r.team()==0&&!v.individual()&&v.mode()!=GameCoordinator.Mode.BATTLE_ROYALE?0x6CB5FF:r.team()==1&&!v.individual()&&v.mode()!=GameCoordinator.Mode.BATTLE_ROYALE?0xFF8A80:0xEEEEEE;
            g.drawString(font,Integer.toString(ranked.rank()),x+7,ry+2,tint,false);
            String label=(self?"TOI · ":"")+name(r.id(),r.bot())+(r.present()?"":" (parti)");
            g.drawString(font,font.plainSubstrByWidth(label,Math.max(1,killX-x-34)),x+26,ry+2,tint,false);
            String kills=Integer.toString(r.kills()),deaths=Integer.toString(r.deaths());
            g.drawString(font,kills,killX-font.width(kills),ry+2,0xEEEEEE,false);
            g.drawString(font,deaths,deathX-font.width(deaths),ry+2,0xEEEEEE,false);
            if(objectives){String n=Integer.toString(r.objectives());g.drawString(font,n,right-font.width(n),ry+2,0xEEEEEE,false);}
        }
    }
}
