package fr.reapxr.games.core;

import java.io.IOException;
import java.util.*;

/** Server-thread staged replacement of a human's temporary inventory. No client inputs.
 * On failure the controller must freeze and recover using the durable survival snapshot.
 * Never attempt a second install automatically after a partial native mutation. */
public final class PhysicalKitInstaller<T> {
    public interface Port<T> {
        boolean authorized(UUID session, UUID player) throws IOException;
        T stage(MatchLoadouts.Kit kit) throws IOException;
        void replace(UUID player,T staged) throws IOException;
        boolean matches(UUID player,T staged) throws IOException;
    }
    private final Thread owner=Thread.currentThread();
    private final SurvivalSnapshotStore snapshots;
    private final ArmoryCatalog catalog;
    private final Port<T> port;
    public PhysicalKitInstaller(SurvivalSnapshotStore snapshots,ArmoryCatalog catalog,Port<T> port){
        this.snapshots=Objects.requireNonNull(snapshots);this.catalog=Objects.requireNonNull(catalog);this.port=Objects.requireNonNull(port);
    }
    private void verify(UUID session,UUID player)throws IOException{
        var snapshot=snapshots.read(player).orElseThrow(()->new IOException("Missing survival snapshot"));
        if(!session.equals(snapshot.session())||!port.authorized(session,player))throw new IOException("Unauthorized kit replacement");
    }
    public void install(UUID session,UUID player,MatchLoadouts.Kit kit)throws IOException{
        if(Thread.currentThread()!=owner)throw new IllegalStateException("Not server thread");
        Objects.requireNonNull(session);Objects.requireNonNull(player);Objects.requireNonNull(kit);
        verify(session,player);
        if(kit.guns().size()>2)throw new IOException("Too many weapons");
        if(kit.royaleStarter()&&!kit.equals(MatchLoadouts.starter(catalog)))throw new IOException("Invalid BR starter");
        for(var gun:kit.guns())try{catalog.validate(gun.id(),gun.attachments(),50);}catch(IllegalArgumentException ex){throw new IOException("Invalid kit catalog",ex);}
        T staged=Objects.requireNonNull(port.stage(kit));
        verify(session,player); // recheck authority and durable snapshot immediately before mutation
        port.replace(player,staged);
        if(!port.matches(player,staged))throw new IOException("Kit verification failed; recover survival snapshot");
    }
}
