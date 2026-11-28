package fr.reapxr.games.zombies;

import java.io.IOException;
import java.util.*;
import fr.reapxr.games.zombies.ZombieArenaPlan.Chunk;

/** Server-thread, one instance per dimension. Failed rollback quarantines the lease until retried. */
public final class ZombieChunkLease {
    public interface Port {
        /** Idempotent per owner/chunk; never borrow another system's ticket. */
        void add(UUID owner,Chunk chunk)throws IOException;
        boolean ready(Chunk chunk)throws IOException;
        /** Idempotent, including when add threw after mutating. */
        void remove(UUID owner,Chunk chunk)throws IOException;
    }
    private final Port port;
    private final LinkedHashSet<Chunk> held=new LinkedHashSet<>();
    private UUID owner,lastReleased;
    private boolean rollback,busy;
    public ZombieChunkLease(Port port){this.port=Objects.requireNonNull(port);}
    public boolean blocked(){return owner!=null;}
    public boolean recovering(){return rollback;}
    public Set<Chunk> held(){return Set.copyOf(held);}
    public boolean acquire(UUID session,Set<Chunk> chunks)throws IOException{
        Objects.requireNonNull(session);var copy=Set.copyOf(chunks);
        if(copy.isEmpty()||copy.size()>256)throw new IllegalArgumentException("chunk count");
        if(busy||blocked())return false;
        owner=session;lastReleased=null;busy=true;
        try{
            for(var c:copy){held.add(c);port.add(session,c);}
            for(var c:copy)if(!port.ready(c))throw new IOException("Chunk not ready: "+c);
            return true;
        }catch(IOException|RuntimeException ex){
            rollback=true;
            if(!drain())throw new IOException("Chunk rollback pending; arena quarantined",ex);
            return false;
        }finally{busy=false;}
    }
    /** Active session release only after arena cleanup. */
    public boolean release(UUID session){
        if(busy||session==null)return false;
        if(owner==null)return session.equals(lastReleased);
        if(!owner.equals(session))return false;
        busy=true;rollback=true;try{return drain();}finally{busy=false;}
    }
    /** Retry only a previously failed rollback/release; never release an active session. */
    public boolean retry(){if(busy)return false;if(!rollback)return owner==null;busy=true;try{return drain();}finally{busy=false;}}
    private boolean drain(){
        for(var c:List.copyOf(held))try{port.remove(owner,c);held.remove(c);}catch(IOException|RuntimeException ex){/* retain for retry */}
        if(!held.isEmpty())return false;
        lastReleased=owner;owner=null;rollback=false;return true;
    }
}
