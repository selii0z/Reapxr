package fr.reapxr.games.core;

import java.util.IdentityHashMap;
import java.util.Objects;
import java.util.Optional;

/** Bounded queue admission BEFORE scheduling a task onto the server/client game thread.
 * Keys are physical connection identities, not client-supplied UUIDs. No idle keys retained.
 * A permit must be closed when execution finishes or scheduling fails. */
public final class NetworkAdmission {
    private final int perConnection, globalLimit;
    private final IdentityHashMap<Object,Integer> pending = new IdentityHashMap<>();
    private int total;
    public NetworkAdmission(int perConnection,int globalLimit){
        if(perConnection<1||globalLimit<perConnection)throw new IllegalArgumentException("Queue limits");
        this.perConnection=perConnection;this.globalLimit=globalLimit;
    }
    public synchronized Optional<Permit> tryAcquire(Object key){
        Objects.requireNonNull(key);int count=pending.getOrDefault(key,0);
        if(count>=perConnection||total>=globalLimit)return Optional.empty();
        pending.put(key,count+1);total++;return Optional.of(new Permit(key));
    }
    public synchronized int pending(){return total;}
    public synchronized int connections(){return pending.size();}
    public final class Permit implements AutoCloseable {
        private Object key;
        private Permit(Object key){this.key=key;}
        @Override public void close(){synchronized(NetworkAdmission.this){
            if(key==null)return;int n=pending.get(key);if(n==1)pending.remove(key);else pending.put(key,n-1);total--;key=null;
        }}
    }
}
