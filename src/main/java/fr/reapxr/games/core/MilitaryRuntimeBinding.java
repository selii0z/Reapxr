package fr.reapxr.games.core;

import java.io.IOException;
import java.util.*;

/** One per server; binds authenticated native listeners to the central controller.
 * All methods are server-thread only. Never attach a connection before login recovery. */
public final class MilitaryRuntimeBinding {
    public interface Lifecycle {
        void recoverBoot() throws IOException;
        ServerMatchLifecycle.LoginDisposition login(UUID player) throws IOException;
        default void disconnect(UUID player) {}
        void tick() throws IOException;
        void recover() throws IOException;
        default void shutdown() throws IOException {recover();}
        boolean faulty();
    }
    private static final class Link {final Object listener;final GamesNetwork.Connection connection;boolean hudCleared;Link(Object listener,GamesNetwork.Connection connection){this.listener=listener;this.connection=connection;} Object listener(){return listener;} GamesNetwork.Connection connection(){return connection;}}
    private enum State { NEW, READY, FAILED, STOPPED }
    private final Thread owner=Thread.currentThread();
    private final Lifecycle lifecycle;
    private final GamesNetwork network;
    private final Map<UUID,Link> links=new HashMap<>();
    private State state=State.NEW;
    private long tick;
    public MilitaryRuntimeBinding(MilitaryMatchController controller, GamesNetwork network) {
        this(new Lifecycle() {
            public void recoverBoot()throws IOException{controller.recoverBoot();}
            public ServerMatchLifecycle.LoginDisposition login(UUID p)throws IOException{return controller.login(p);}
            public void disconnect(UUID p){controller.disconnect(p);}
            public void tick()throws IOException{controller.tick();}
            public void recover()throws IOException{controller.recover();}
            public boolean faulty(){return controller.faulty();}
        },network);
        Objects.requireNonNull(controller);
    }
    MilitaryRuntimeBinding(Lifecycle lifecycle,GamesNetwork network){this.lifecycle=Objects.requireNonNull(lifecycle);this.network=Objects.requireNonNull(network);}
    private void thread(){if(Thread.currentThread()!=owner)throw new IllegalStateException("Not server thread");}
    public boolean ready(){thread();return state==State.READY&&!lifecycle.faulty();}
    public void start()throws IOException{
        thread();if(state!=State.NEW)throw new IllegalStateException("Runtime already started");
        try{lifecycle.recoverBoot();bootSucceeded=true;state=State.READY;}catch(IOException|RuntimeException e){state=State.FAILED;throw e;}
    }
    public ServerMatchLifecycle.LoginDisposition login(UUID player,Object listener)throws IOException{
        thread();Objects.requireNonNull(player);Objects.requireNonNull(listener);
        // Never allow an older logout to remove a replacement connection.
        Link old=links.remove(player);if(old!=null)network.detach(old.connection());
        if(!ready()){if(old!=null)lifecycle.disconnect(player);return ServerMatchLifecycle.LoginDisposition.BLOCKED;}
        try {
            var disposition=lifecycle.login(player);
            if(disposition!=ServerMatchLifecycle.LoginDisposition.BLOCKED)links.put(player,new Link(listener,network.attach(player)));
            else if(old!=null)lifecycle.disconnect(player);
            return disposition;
        }catch(IOException|RuntimeException e){if(old!=null)lifecycle.disconnect(player);throw e;}
    }
    public void logout(UUID player,Object listener){
        thread();Link l=links.get(player);if(l!=null&&l.listener()==listener){links.remove(player);network.detach(l.connection());lifecycle.disconnect(player);}
        // A logout is not an explicit abandonment: leave the recovery snapshot intact.
    }
    public Optional<byte[]> receive(UUID player,Object listener,byte[] request)throws IOException{
        thread();Link l=links.get(player);if(l==null||l.listener()!=listener||!ready())return Optional.empty();
        return network.receive(l.connection(),request,tick);
    }
    public void tick()throws IOException{
        thread();if(!ready())return;
        try{tick=Math.incrementExact(tick);lifecycle.tick();if(lifecycle.faulty())state=State.FAILED;}
        catch(IOException|RuntimeException e){state=State.FAILED;throw e;}
    }
    /** Called by the native server tick after simulation. Current listener identity is mandatory. */
    public List<byte[]> hud(UUID player,Object listener)throws IOException{
        thread();Link l=links.get(player);if(l==null||l.listener()!=listener)return List.of();
        if(!ready()){if(!l.hudCleared){l.hudCleared=true;return List.of(network.clearHud(l.connection()));}return List.of();}
        l.hudCleared=false;return tick%5==0?network.liveHud(l.connection()):List.of();
    }
    /** Called only by trusted admin/runtime code, not by a network packet. */
    public void recover()throws IOException{
        thread();if(state==State.NEW||state==State.STOPPED)throw new IllegalStateException("Runtime inactive");
        // Boot failure is not equivalent to a failed match; restart is required.
        if(!bootSucceeded)throw new IllegalStateException("Boot recovery not completed");
        try{lifecycle.recover();if(lifecycle.faulty())throw new IOException("Recovery incomplete");state=State.READY;}
        catch(IOException|RuntimeException e){state=State.FAILED;throw e;}
    }
    private boolean bootSucceeded;
    public void stop()throws IOException{
        thread();if(state==State.STOPPED)return;
        try{if(bootSucceeded)lifecycle.shutdown();}
        finally{for(Link l:links.values())network.detach(l.connection());links.clear();state=State.STOPPED;}
    }
}
