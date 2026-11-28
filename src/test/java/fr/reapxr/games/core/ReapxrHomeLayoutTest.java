package fr.reapxr.games.core;

import java.util.List;
public final class ReapxrHomeLayoutTest {
    public static void main(String[] args) {
        int checks=0;
        for(int w:new int[]{320,420,480,640,854,1280,1920}) for(int h:new int[]{180,240,270,360,480,720,1080}) {
            var fit=ReapxrHomeLayout.fit(w,h);
            if(fit.isEmpty()) { if(w>=420&&h>=270) throw new AssertionError("Missing layout"); checks++; continue; }
            var l=fit.get(); var panels=List.of(l.header(),l.navigation(),l.operator(),l.prestige(),l.modes(),l.preview());
            if(!new MilitaryGamesHome.Rect(0,0,w,h).contains(l.frame())) throw new AssertionError("Frame outside screen"); checks++;
            for(var p:panels) {if(!l.frame().contains(p)) throw new AssertionError("Panel outside frame"); checks++;}
            for(int i=0;i<panels.size();i++) for(int j=i+1;j<panels.size();j++) {if(panels.get(i).overlaps(panels.get(j))) throw new AssertionError("Panel overlap"); checks++;}
            for(var r:l.tabs()) {if(!l.navigation().contains(r)||r.width()<=0||r.height()<=0) throw new AssertionError("Tab geometry"); checks++;}
            for(var r:l.cards()) {if(!l.modes().contains(r)||r.width()<=0||r.height()<=0) throw new AssertionError("Card geometry"); checks++;}
            for(int i=0;i<4;i++) for(int j=i+1;j<4;j++) {if(l.cards().get(i).overlaps(l.cards().get(j))) throw new AssertionError("Card overlap"); checks++;}
            if(!l.preview().contains(l.launch())) throw new AssertionError("Launch geometry"); checks++;
        }
        if(ReapxrHomeLayout.Tab.values().length!=6||MilitaryGamesHome.Mode.values().length!=4) throw new AssertionError("Menu contract"); checks++;
        System.out.println("PASS: "+checks+" checks (REAPXR home layout)");
    }
}
