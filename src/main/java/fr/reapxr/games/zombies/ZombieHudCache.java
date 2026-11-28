package fr.reapxr.games.zombies;

import java.util.*;

/** Client-thread cache; begin/end must be driven by authenticated session lifecycle events. */
public final class ZombieHudCache {
    public static final long TIMEOUT_MS=2000;
    private UUID session,viewer;
    private ZombieHud.View view;
    private long receivedAt;
    public void begin(UUID session,UUID viewer){this.session=Objects.requireNonNull(session);this.viewer=Objects.requireNonNull(viewer);view=null;receivedAt=0;}
    public void clear(){session=null;viewer=null;view=null;receivedAt=0;}
    public boolean accept(UUID session,UUID viewer,ZombieHud.View next,long now){
        Objects.requireNonNull(next);
        if(this.session==null||!this.session.equals(session)||!this.viewer.equals(viewer)||now<0||next.allies().stream().anyMatch(m->m.id().equals(viewer))||view!=null&&(next.tick()<view.tick()||now<receivedAt))return false;
        view=next;receivedAt=now;return true;
    }
    public Optional<ZombieHud.View> current(UUID viewer,long now){return this.viewer!=null&&this.viewer.equals(viewer)&&view!=null&&now>=receivedAt&&now-receivedAt<=TIMEOUT_MS?Optional.of(view):Optional.empty();}
}
