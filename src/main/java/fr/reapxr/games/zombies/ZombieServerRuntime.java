package fr.reapxr.games.zombies;

import java.io.IOException;
import java.time.*;
import java.util.*;
import java.util.function.Predicate;
import fr.reapxr.games.core.PartyRegistry;
import fr.reapxr.games.core.MilitaryMatchController;

/** One server-thread registry. Factory must be side-effect free until session.start;
 * admission must consult the shared PvP/survival reservation authority and boot recovery. */
public final class ZombieServerRuntime {
    public enum Start { STARTED, BLOCKED, BUSY, FAILED, NOT_LEADER, OFFLINE, GROUP_TOO_LARGE }
    public interface Factory {
        boolean ready(List<UUID> members,int map);
        ZombieSession create(UUID id,UUID leader,List<UUID> members,int map)throws IOException;
    }
    public interface Reservation {
        /** False or exception must leave no reservation. */
        boolean reserve(UUID session,Set<UUID> members)throws IOException;
        /** Only after CLOSED. Exception retains reservation; retry with same session. */
        void release(UUID session)throws IOException;
    }
    public static Reservation shared(MilitaryMatchController controller){
        Objects.requireNonNull(controller);return new Reservation(){
            public boolean reserve(UUID id,Set<UUID> members)throws IOException{return controller.reserveZombie(id,members);}
            public void release(UUID id)throws IOException{controller.releaseZombie(id);}
        };
    }
    private final Reservation reservation;
    private final Thread owner=Thread.currentThread();
    private final Factory factory;
    private final Map<UUID,ZombieSession> sessions=new LinkedHashMap<>(),players=new HashMap<>();
    private boolean enabled,stopping,busy;
    /** Standalone simulations only; native entry must use a shared reservation. */
    public ZombieServerRuntime(Factory factory){this(factory,null);}
    public ZombieServerRuntime(Factory factory,Reservation reservation){this.factory=Objects.requireNonNull(factory);this.reservation=reservation;}
    public boolean hasSharedReservation(){thread();return reservation!=null;}
    /** The roster is resolved from the same server PartyRegistry as the PvP lobby, not from a packet. */
    public Start startGroup(UUID sender,PartyRegistry parties,Predicate<UUID> online,int map,Instant now,LocalDate date){
        thread();Objects.requireNonNull(parties);Objects.requireNonNull(online);
        if(sender==null||!online.test(sender))return Start.OFFLINE;
        var party=parties.of(sender).orElse(null);
        if(party!=null&&!sender.equals(party.leader()))return Start.NOT_LEADER;
        var roster=party==null?List.of(sender):party.members();
        if(roster.size()>4)return Start.GROUP_TOO_LARGE;
        if(roster.stream().anyMatch(p->!online.test(p)))return Start.OFFLINE;
        return start(sender,roster,map,now,date);
    }
    private void thread(){if(Thread.currentThread()!=owner)throw new IllegalStateException("Not server thread");}
    /** Only after native isolation and boot recovery have succeeded. */
    public void enable(){thread();if(stopping||!sessions.isEmpty())throw new IllegalStateException("Recovery pending or stopping");enabled=true;}
    /** Admission lock; existing sessions remain owned until explicit recovery. */
    public void suspend(){thread();enabled=false;}
    /** Reusable recovery barrier; never releases a session with outstanding cleanup. */
    public boolean abortAll(Instant now,LocalDate date){thread();enabled=false;if(busy)return false;busy=true;try{for(var s:List.copyOf(sessions.values())){s.stop(now,date);reap(s);}return sessions.isEmpty();}finally{busy=false;}}
    public Optional<ZombieSession> session(UUID player){thread();return Optional.ofNullable(players.get(player));}
    public Optional<ZombieSession> byId(UUID id){thread();return Optional.ofNullable(sessions.get(id));}
    public int count(){thread();return sessions.size();}
    public Start start(UUID leader,Collection<UUID> group,int map,Instant now,LocalDate date){
        thread();Objects.requireNonNull(now);Objects.requireNonNull(date);
        if(!enabled||stopping||busy||leader==null||group==null||map<0||map>2)return Start.BLOCKED;
        if(group.isEmpty()||group.size()>4||group.stream().anyMatch(Objects::isNull))return Start.BLOCKED;
        var members=List.copyOf(group);if(!members.contains(leader)||new HashSet<>(members).size()!=members.size())return Start.BLOCKED;
        if(members.stream().anyMatch(players::containsKey))return Start.BUSY;
        busy=true;
        try{
            if(!factory.ready(members,map))return Start.BLOCKED;
            UUID id=UUID.randomUUID();var run=factory.create(id,leader,members,map);
            if(run==null||!id.equals(run.id())||!members.equals(run.members())||run.state()!=ZombieSession.State.NEW)return Start.FAILED;
            if(reservation!=null&&!reservation.reserve(id,Set.copyOf(members)))return Start.BUSY;
            sessions.put(id,run);members.forEach(p->players.put(p,run));
            boolean ok=run.start(now,date);reap(run);return ok?Start.STARTED:Start.FAILED;
        }catch(IOException|RuntimeException ex){return Start.FAILED;}finally{busy=false;}
    }
    private void reap(ZombieSession s){if(s.state()==ZombieSession.State.CLOSED){
        if(reservation!=null)try{reservation.release(s.id());}catch(IOException|RuntimeException ex){return;}
        sessions.remove(s.id(),s);for(UUID p:s.members())players.remove(p,s);
    }}
    public void tick(Instant now,LocalDate date){thread();if(busy)return;busy=true;try{for(var s:List.copyOf(sessions.values())){s.tick(now,date);reap(s);}}finally{busy=false;}}
    /** The authenticated replacement player is available for restoration during login. */
    public boolean recoverLogin(UUID player) {
        thread();
        Objects.requireNonNull(player);
        if (stopping) return false;
        var session = players.get(player);
        if (session == null) return true;
        if (busy || (session.state() != ZombieSession.State.CLOSING
                && session.state() != ZombieSession.State.CLOSED)) return false;
        busy = true;
        try {
            session.retryClose();
            reap(session);
            return !players.containsKey(player);
        } finally {
            busy = false;
        }
    }

    public boolean wave(UUID p){thread();return enabled&&!stopping&&!busy&&session(p).filter(s->s.nextWave(p)).isPresent();}
    public boolean travel(UUID p,boolean shop){thread();return enabled&&!stopping&&!busy&&session(p).filter(s->s.travel(p,shop)).isPresent();}
    public boolean leave(UUID p,Instant now,LocalDate date){thread();var s=players.get(p);if(s==null)return false;s.stop(now,date);reap(s);return true;}
    public boolean stop(Instant now,LocalDate date){thread();stopping=true;return abortAll(now,date);}
}
