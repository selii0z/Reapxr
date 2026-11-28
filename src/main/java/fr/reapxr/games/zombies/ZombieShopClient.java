package fr.reapxr.games.zombies;
import java.util.*;
import static fr.reapxr.games.zombies.ZombieShopProtocol.*;
/** One in-flight transaction. No automatic retry of purchases; reconnect or reopen on lost response. */
public final class ZombieShopClient {
    private Response view;private long pending;
    public void open(Response r){if(r.status()!=Status.OPEN)throw new IllegalArgumentException("open");view=r;pending=0;}
    public Optional<Response> view(){return Optional.ofNullable(view);}
    public boolean busy(){return pending!=0;}
    public void close(){view=null;pending=0;}
    public Optional<Request> request(int offer,int quantity){if(view==null||busy()||view.sequence()==Long.MAX_VALUE)return Optional.empty();var r=new Request(view.token(),view.sequence()+1,offer,quantity);pending=r.sequence();return Optional.of(r);}
    public boolean receive(Response r){if(view==null||pending==0||r.status()==Status.OPEN||!view.token().equals(r.token())||r.sequence()!=pending)return false;pending=0;if(r.status()==Status.CLOSED){close();return true;}view=r;return true;}
}
