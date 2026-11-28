package fr.reapxr.games.zombies;

import java.util.*;
import static fr.reapxr.games.zombies.ZombieShopProtocol.*;

/** One server-thread instance per active run. The runtime must close it on departure/reconnect and run cleanup.
 * Never trusts a client-supplied player, price, inventory or balance. */
public final class ZombieShopSession {
    private record Entry(Object connection, UUID token,long last) {}
    private final ZombieRun run;
    private final ZombieCommerce.Port port;
    private final Map<UUID,Entry> entries=new HashMap<>();
    public ZombieShopSession(ZombieRun run,ZombieCommerce.Port port){this.run=Objects.requireNonNull(run);this.port=Objects.requireNonNull(port);}
    private boolean allowed(UUID player){return run.canInteract(player,true,false)&&port.authorize(player,ZombieCommerce.Access.SHOP,0);}
    /** Native caller opens only after a validated interaction with the shop merchant. Target 0 means shop itself. */
    public Optional<Response> open(UUID player,Object connection){
        Objects.requireNonNull(connection);if(!allowed(player))return Optional.empty();
        var e=new Entry(connection,UUID.randomUUID(),0);entries.put(player,e);return Optional.of(snapshot(player,e,Status.OPEN));
    }
    public void close(UUID player){entries.remove(player);}
    public void clear(){entries.clear();}
    public Optional<Response> handle(UUID player,Object connection,Request r){
        var e=entries.get(player);if(e==null||e.connection()!=connection||!e.token().equals(r.token())||e.last()==Long.MAX_VALUE||r.sequence()!=e.last()+1)return Optional.empty();
        e=new Entry(connection,e.token(),r.sequence());entries.put(player,e); // consume before executing, even on failure
        if(!allowed(player)){close(player);return Optional.of(new Response(e.token(),e.last(),Status.CLOSED,0,1,0));}
        Status s;
        if(r.offer()==0)s=Status.OK;
        else s=Status.valueOf(run.commerce().buy(player,r.offer(),r.quantity(),port).name());
        return Optional.of(snapshot(player,e,s));
    }
    private Response snapshot(UUID player,Entry e,Status s){int mask=0;for(int i=0;i<ZombieShopRules.OFFERS.size();i++)if(port.available(ZombieShopRules.OFFERS.get(i)))mask|=1<<i;
        return new Response(e.token(),e.last(),s,run.balance(player),run.shopWave(),mask);}
}
