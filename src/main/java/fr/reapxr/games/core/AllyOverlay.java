package fr.reapxr.games.core;

import java.util.*;

/** Client projection: only the intersection of server-authorized allies and active markers.
 * No team assignment, entity flags, enemy positions or tactical radar are used. */
public final class AllyOverlay {
    public static final long TTL_MS=1000;
    public static final double MAX_DISTANCE=96;
    public record Context(Object connection,Object world,UUID viewer,boolean arena) {
        boolean valid(){return connection!=null&&world!=null&&viewer!=null&&arena;}
        boolean same(Context other){return other!=null&&connection==other.connection&&world==other.world&&Objects.equals(viewer,other.viewer)&&arena==other.arena;}
    }
    public record Tag(UUID id,boolean bot,int health,int armor,boolean downed,int color,int distance) {
        public String label(String name){return name+" · "+distance+" m · "+(downed?"À terre":health+" PV"+(armor>0?" + "+armor+" ARM":""));}
    }
    private record Entry(HudMatchViews.Ally ally,int color){}
    private Context context;
    private GamesWire.Hud seen;
    private long receivedAt;
    private Map<UUID,Entry> entries=Map.of();
    /** Call on accepted network messages, not on render frames. */
    public void receive(Context current,GamesWire.Hud hud,long now){
        if(!current.same(context)){entries=Map.of();context=current;}
        if(hud==seen)return;
        seen=hud;entries=Map.of();receivedAt=now;
        if(hud==null||!current.valid())return;
        var view=hud.view();
        if(view.individual()||view.mode()==GameCoordinator.Mode.ZOMBIES)return;
        // Eliminated viewers have no self marker. Do not grant a new spectator overlay.
        if(view.markers().stream().filter(HudMatchViews.Marker::self).count()!=1||view.markers().stream().noneMatch(m->m.self()&&m.id().equals(current.viewer())&&finite(m)))return;
        var markers=new HashMap<UUID,HudMatchViews.Marker>();var duplicate=new HashSet<UUID>();
        for(var m:view.markers())if(markers.putIfAbsent(m.id(),m)!=null)duplicate.add(m.id());
        var next=new HashMap<UUID,Entry>();var allies=new HashSet<UUID>();
        int color=view.mode()==GameCoordinator.Mode.BATTLE_ROYALE?0x55DD88:0x55AAFF;
        for(var a:view.allies()){
            if(!allies.add(a.id())){duplicate.add(a.id());continue;}
            var m=markers.get(a.id());
            if(a.id().equals(current.viewer())||m==null||m.self()||!finite(m)||a.downed()!=m.downed()||a.health()<0||a.armor()<0||(!a.downed()&&a.health()==0))continue;
            next.put(a.id(),new Entry(a,a.downed()?0xFFBB55:color));
        }
        duplicate.forEach(next::remove);entries=Map.copyOf(next);
    }
    private static boolean finite(HudMatchViews.Marker m){return Double.isFinite(m.x())&&Double.isFinite(m.z());}
    public Optional<Tag> tag(Context current,UUID id,double distance,long now,boolean visible){
        if(!current.same(context)){entries=Map.of();context=current;}
        if(!visible||!current.valid()||now<receivedAt||now-receivedAt>=TTL_MS||!Double.isFinite(distance)||distance<0||distance>MAX_DISTANCE)return Optional.empty();
        var e=entries.get(id);if(e==null)return Optional.empty();var a=e.ally();
        return Optional.of(new Tag(id,a.bot(),a.health(),a.armor(),a.downed(),e.color(),(int)Math.round(distance)));
    }
}
