package fr.reapxr.games.zombies;
import java.util.*;
import fr.reapxr.games.core.*;
import static fr.reapxr.games.core.HudProfiles.Element;
public final class ZombieHudTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    public static void main(String[] args){
        UUID a=new UUID(1,1),b=new UUID(1,2),c=new UUID(1,3),s=new UUID(2,1),s2=new UUID(2,2);
        var r=new ZombieRun(List.of(a,b),0,false,3);var v=r.hud(a).orElseThrow();
        check(r.hud(c).isEmpty());check(v.allies().size()==1&&v.allies().getFirst().id().equals(b));check(v.wave().phase()==ZombieRun.Phase.READY);check(r.begin());
        var spawn=r.requestSpawn().orElseThrow();check(r.confirmSpawn(spawn,c));check(r.death(c,spawn.token(),a));check(r.activateDouble(a));
        v=r.hud(a).orElseThrow();check(v.wave().wave()==1);check(v.wave().points()==100);check(v.kills()==1);check(v.doubleTicks()==600);check(r.hud(b).orElseThrow().wave().points()==0);
        check(r.fatalHit(b)==ZombieRun.FatalResult.DOWNED);v=r.hud(a).orElseThrow();check(v.allies().getFirst().bleedout()==600);check(r.hud(b).orElseThrow().life()==ZombieRun.Life.DOWNED);
        var panels=ZombieHud.panels(v,id->"Partenaire");check(panels.size()==4);check(panels.stream().flatMap(p->p.lines().stream()).anyMatch(x->x.contains("À terre 30 s")));
        check(panels.stream().flatMap(p->p.lines().stream()).anyMatch(x->x.contains("Double points · 30 s")));
        var profiles=new HudProfiles();for(int width:new int[]{1,160,320,854,1920})for(int height:new int[]{1,90,180,480,1080})for(var panel:panels){var p=panel.place(profiles,width,height);check(p.x()>=0&&p.y()>=0&&p.x()+p.width()<=width&&p.y()+p.height()<=height);}
        var old=profiles.view(GameCoordinator.Mode.ZOMBIES).get(Element.CASH);profiles.set(GameCoordinator.Mode.ZOMBIES,Element.CASH,new HudProfiles.Placement(1,1,150,30,false));
        var cash=panels.stream().filter(p->p.element()==Element.CASH).findFirst().orElseThrow().place(profiles,320,180);check(!cash.visible()&&cash.alpha()==.3&&cash.x()+cash.width()==320&&cash.y()+cash.height()==180);profiles.set(GameCoordinator.Mode.ZOMBIES,Element.CASH,old);
        var cache=new ZombieHudCache();check(!cache.accept(s,a,v,10));cache.begin(s,a);check(!cache.accept(s2,a,v,10));check(!cache.accept(s,b,v,10));check(cache.accept(s,a,v,10));check(cache.current(a,2010).isPresent());check(cache.current(a,2011).isEmpty());check(cache.current(b,100).isEmpty());
        r.tick();var next=r.hud(a).orElseThrow();check(next.doubleTicks()==599);check(cache.accept(s,a,next,20));check(!cache.accept(s,a,v,21));check(!cache.accept(s,a,next,19));
        r.presence(b,false,false);check(r.hud(b).isEmpty());check(!r.hud(a).orElseThrow().allies().getFirst().online());
        cache.begin(s2,a);check(cache.current(a,21).isEmpty());check(!cache.accept(s,a,next,21));check(cache.accept(s2,a,next,21));cache.clear();check(cache.current(a,21).isEmpty());
        for(int i=1;i<600;i++)r.tick();v=r.hud(a).orElseThrow();check(v.doubleTicks()==0);check(v.allies().getFirst().life()==ZombieRun.Life.ELIMINATED);check(v.allies().getFirst().bleedout()==0);
        r.finish();check(r.hud(a).isEmpty());
        System.out.println("ZombieHudTest: "+checks+" checks passed");
    }
}
