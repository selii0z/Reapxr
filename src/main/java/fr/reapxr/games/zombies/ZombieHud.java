package fr.reapxr.games.zombies;

import fr.reapxr.games.core.HudProfiles;
import java.util.*;
import java.util.function.Function;
import static fr.reapxr.games.core.HudProfiles.Element;

/** Read-only server projection and common panel model for the Zombies overlay. */
public final class ZombieHud {
    private ZombieHud() {}
    public record Member(UUID id,ZombieRun.Life life,boolean online,long bleedout) {
        public Member { Objects.requireNonNull(id); Objects.requireNonNull(life); validateLife(life,bleedout); }
    }
    private static void validateLife(ZombieRun.Life life,long bleedout){
        if(bleedout<0||bleedout>ZombieRun.BLEEDOUT_TICKS||(life==ZombieRun.Life.DOWNED)!=(bleedout>0))throw new IllegalArgumentException("bleedout");
    }
    public record View(long tick,ZombieRun.View wave,ZombieRun.Life life,long bleedout,boolean shop,int kills,int stage,
                       Set<Integer> perks,long doubleTicks,long instaTicks,List<Member> allies) {
        public View {
            Objects.requireNonNull(wave); Objects.requireNonNull(life); validateLife(life,bleedout);
            perks=Set.copyOf(perks); allies=List.copyOf(allies);
            if(tick<0||kills<0||stage<0||stage>2||doubleTicks<0||doubleTicks>ZombieRules.POWER_DURATION||instaTicks<0||instaTicks>ZombieRules.POWER_DURATION||allies.size()>3||allies.stream().map(Member::id).distinct().count()!=allies.size()||perks.stream().anyMatch(id->ZombieRules.PERKS.stream().noneMatch(p->p.id()==id)))throw new IllegalArgumentException("HUD state");
            if(wave.wave()<0||wave.completed()<0||wave.points()<0||wave.active()<0||wave.remaining()<wave.active()||wave.breakTicks()<0||wave.breakTicks()>100||wave.phase()==null||wave.phase()==ZombieRun.Phase.FINISHED)throw new IllegalArgumentException("wave");
        }
    }
    public record Panel(Element element,int width,int height,List<String> lines){
        public Panel {lines=List.copyOf(lines);}
        public HudProfiles.Pixel place(HudProfiles profiles,int w,int h){return profiles.view(fr.reapxr.games.core.GameCoordinator.Mode.ZOMBIES).get(element).pixels(w,h,width,height);}
    }
    public static List<Panel> panels(View v,Function<UUID,String> names){
        Objects.requireNonNull(v); Objects.requireNonNull(names);
        var out=new ArrayList<Panel>();var w=v.wave();
        String phase=switch(w.phase()) {case READY->"PRÉPARATION";case FIGHT->"VAGUE "+w.wave();case BREAK->"VAGUE "+w.completed()+" TERMINÉE";case FINISHED->throw new IllegalArgumentException("finished");};
        add(out,Element.WAVE,144,List.of(phase,w.phase()==ZombieRun.Phase.FIGHT?"Restants : "+w.remaining()+" · Actifs : "+w.active():w.breakTicks()>0?"Reprise : "+seconds(w.breakTicks())+" s":"En attente"));
        add(out,Element.CASH,154,List.of("POINTS : "+w.points(),"Éliminations : "+v.kills()));
        var status=new ArrayList<String>();
        status.add(v.life()==ZombieRun.Life.DOWNED?"À TERRE · "+seconds(v.bleedout())+" s":v.life()==ZombieRun.Life.ELIMINATED?"ÉLIMINÉ":v.shop()?"ZONE SÉCURISÉE":"Secteur "+(v.stage()+1));
        if(v.doubleTicks()>0)status.add("Double points · "+seconds(v.doubleTicks())+" s");
        if(v.instaTicks()>0)status.add("Mort instantanée · "+seconds(v.instaTicks())+" s");
        for(var p:ZombieRules.PERKS)if(v.perks().contains(p.id()))status.add(p.name());
        add(out,Element.NOTICES,155,status);
        var team=new ArrayList<String>();
        for(var m:v.allies()){
            String name=Objects.requireNonNullElse(names.apply(m.id()),m.id().toString().substring(0,8));
            String state=switch(m.life()){case ACTIVE->"Actif";case DOWNED->"À terre "+seconds(m.bleedout())+" s";case ELIMINATED->"Éliminé";};
            team.add(name+" · "+state+(m.online()?"":" (hors ligne)"));
        }
        if(!team.isEmpty())add(out,Element.TEAM,180,team);
        return List.copyOf(out);
    }
    private static long seconds(long ticks){return (ticks+19)/20;}
    private static void add(List<Panel> out,Element e,int width,List<String> lines){out.add(new Panel(e,width,8+11*lines.size(),lines));}
}
