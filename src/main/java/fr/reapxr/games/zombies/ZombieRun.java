package fr.reapxr.games.zombies;

import java.util.*;

/** Server-thread-only standalone wave state. Native adapter must validate presence and entity ownership. */
public final class ZombieRun {
    public enum Phase { READY, FIGHT, BREAK, FINISHED }
    public enum Life { ACTIVE, DOWNED, ELIMINATED }
    public enum FatalResult { DENIED, SECOND_CHANCE, DOWNED, ELIMINATED }
    public static final int BLEEDOUT_TICKS=600;
    /** Native port validates actual session, range, and completed interaction; no re-entry. */
    public interface LifePort {
        boolean revive(UUID helper, UUID target);
        boolean move(UUID player, boolean toShop);
    }
    public record Spawn(long token, int wave, int index, ZombieRules.Variant variant, double healthMultiplier) {}
    public record Result(UUID player, int board, int waves, int kills, long ticks, int xp) {}
    public record View(int wave, int completed, int remaining, int active, long points, Phase phase, long breakTicks) {}
    private static final class Player {
        boolean present = true, alive = true, shop;
        int waves, kills; long ticks, points, downUntil;
        boolean eligible() { return present && alive && downUntil==0; }
    }
    private final Map<UUID,Player> players = new LinkedHashMap<>();
    private final Map<UUID,Spawn> active = new HashMap<>();
    private final ArrayDeque<Spawn> retries = new ArrayDeque<>();
    private final Random random;
    private final ZombieCommerce commerce;
    private final int board;
    private Phase phase = Phase.READY;
    private int completed, target, nextIndex, defeated;
    private long clock, token, readyAt, doubleUntil;
    private Spawn pending;
    public ZombieRun(Collection<UUID> members,int map,boolean personal,long seed) {
        Objects.requireNonNull(members);
        if(members.isEmpty()||members.size()>4||new HashSet<>(members).size()!=members.size()||members.stream().anyMatch(Objects::isNull)) throw new IllegalArgumentException("members");
        board=ZombieResultRules.board(map,personal,members.size()>1);
        members.forEach(id->players.put(id,new Player())); random=new Random(seed); commerce=new ZombieCommerce(this,seed ^ 0x5EEDCAFE1234L);
    }
    public void presence(UUID id,boolean present,boolean shop) {
        Player p=players.get(id); if(p==null||phase==Phase.FINISHED)return;
        p.present=present; p.shop=shop;
    }
    public boolean eliminate(UUID id) {
        Player p=players.get(id); if(p==null||!p.alive||phase!=Phase.FIGHT)return false;
        p.alive=false; p.downUntil=0; commerce.playerEliminated(id); if(players.values().stream().noneMatch(q->q.alive))finish(); return true;
    }
    public Life life(UUID id) {
        Player p=Objects.requireNonNull(players.get(id),"unknown player");
        return !p.alive?Life.ELIMINATED:p.downUntil!=0?Life.DOWNED:Life.ACTIVE;
    }
    public long bleedoutRemaining(UUID id) {
        return Math.max(0,Objects.requireNonNull(players.get(id)).downUntil-clock);
    }
    /** Server invokes only for a verified fatal hit on a living player in the arena. */
    public FatalResult fatalHit(UUID id) {
        Player p=players.get(id);
        if(phase!=Phase.FIGHT||p==null||!p.eligible()||p.shop)return FatalResult.DENIED;
        if(commerce.consumeSecondChance(id))return FatalResult.SECOND_CHANCE;
        if(players.entrySet().stream().anyMatch(e->!e.getKey().equals(id)&&e.getValue().eligible()&&!e.getValue().shop)) {
            p.downUntil=clock+BLEEDOUT_TICKS; return FatalResult.DOWNED;
        }
        eliminateDuringLife(id); resolveWipe(); return FatalResult.ELIMINATED;
    }
    private void eliminateDuringLife(UUID id) {
        Player p=players.get(id); p.alive=false;p.downUntil=0;commerce.playerEliminated(id);
    }
    private void resolveWipe() {
        if(players.values().stream().noneMatch(p->p.alive&&p.downUntil==0)) {
            for(var e:players.entrySet())if(e.getValue().alive)eliminateDuringLife(e.getKey());
            finish();
        }
    }
    public boolean revive(UUID helper,UUID target,LifePort port) {
        if((phase!=Phase.FIGHT&&phase!=Phase.BREAK)||helper==null||helper.equals(target))return false;
        Player h=players.get(helper),p=players.get(target);
        if(h==null||p==null||!h.eligible()||h.shop||!p.present||!p.alive||p.shop||p.downUntil<=clock)return false;
        if(!port.revive(helper,target))return false;
        p.downUntil=0;return true;
    }
    /** Only the confirmed native move may change the logical shop flag. */
    public boolean travel(UUID id,boolean toShop,LifePort port) {
        Player p=players.get(id);
        if((phase!=Phase.READY&&phase!=Phase.BREAK)||p==null||!p.eligible())return false;
        if(p.shop==toShop)return true;
        if(!port.move(id,toShop))return false;
        p.shop=toShop;return true;
    }
    public boolean begin() {
        if((phase!=Phase.READY&&phase!=Phase.BREAK)||clock<readyAt||completed==Integer.MAX_VALUE||players.values().stream().noneMatch(p->p.eligible()&&!p.shop))return false;
        // A native adapter must first move all eligible players out of the safe shop.
        if(players.values().stream().anyMatch(p->p.eligible()&&p.shop))return false;
        target=ZombieRules.population(completed+1,players.size()); nextIndex=defeated=0;
        phase=Phase.FIGHT; return true;
    }
    public void tick() {
        if(phase==Phase.FINISHED)return;
        clock++; commerce.expire();
        for(var e:players.entrySet())if(e.getValue().downUntil!=0&&e.getValue().downUntil<=clock)eliminateDuringLife(e.getKey());
        if(phase==Phase.FIGHT||phase==Phase.BREAK)resolveWipe();
        if(phase==Phase.FINISHED)return;
        if(phase==Phase.FIGHT||phase==Phase.BREAK)for(Player p:players.values())if(p.eligible()&&(phase==Phase.BREAK||!p.shop))p.ticks++;
    }
    public Optional<Spawn> requestSpawn() {
        if(phase!=Phase.FIGHT||active.size()>=ZombieRules.activeLimit(players.size()))return Optional.empty();
        if(pending==null) {
            if(!retries.isEmpty()) { Spawn s=retries.removeFirst(); pending=new Spawn(++token,s.wave(),s.index(),s.variant(),s.healthMultiplier()); }
            else if(nextIndex<target) { int w=completed+1,i=nextIndex++; pending=new Spawn(++token,w,i,ZombieRules.variant(w,i,random.nextInt(100)),ZombieRules.healthMultiplier(w)); }
        }
        return Optional.ofNullable(pending);
    }
    public boolean confirmSpawn(Spawn request,UUID entity) {
        if(phase!=Phase.FIGHT||pending==null||!pending.equals(request)||entity==null||active.containsKey(entity))return false;
        active.put(entity,pending); pending=null; return true;
    }
    /** Only the live entity and its current spawn token belong to this wave. */
    public boolean ownsZombie(UUID entity,long spawnToken) {
        Spawn s=active.get(entity);return phase==Phase.FIGHT&&s!=null&&s.token()==spawnToken;
    }
    /** Server-only immutable snapshots for arena-scoped power effects. */
    Map<UUID,Spawn> activeSpawns() { return Map.copyOf(active); }
    List<UUID> combatants() {
        return players.keySet().stream().filter(id->canInteract(id,false,true)).toList();
    }
    public boolean lost(UUID entity,long spawnToken) {
        Spawn s=active.get(entity); if(phase!=Phase.FIGHT||s==null||s.token()!=spawnToken)return false;
        active.remove(entity); retries.addLast(s); return true;
    }
    public boolean death(UUID entity,long spawnToken,UUID killer) {
        Spawn s=active.get(entity); if(phase!=Phase.FIGHT||s==null||s.token()!=spawnToken)return false;
        active.remove(entity); defeated++;
        Player p=players.get(killer);
        if(p!=null&&p.eligible()&&!p.shop) {
            if(p.kills<Integer.MAX_VALUE)p.kills++;
            long amount=s.variant().reward(ZombieRules.points(clock<doubleUntil));
            p.points=Math.min(Long.MAX_VALUE-amount,p.points)+amount;
            commerce.onKill(entity);
        }
        if(defeated==target&&active.isEmpty()&&pending==null&&retries.isEmpty()) {
            completed++;
            for(Player q:players.values())if(q.eligible()&&!q.shop)q.waves=completed;
            phase=Phase.BREAK; readyAt=clock+100;
        }
        return true;
    }
    /** Call only after the native adapter validates a collected DOUBLE power-up. */
    public boolean activateDouble(UUID id) {
        Player p=players.get(id); if(phase!=Phase.FIGHT||p==null||!p.eligible()||p.shop)return false;
        doubleUntil=clock+ZombieRules.POWER_DURATION; return true;
    }
    public ZombieCommerce commerce(){return commerce;}
    long clock(){return clock;}
    boolean fighting(){return phase==Phase.FIGHT;}
    int shopWave(){return phase==Phase.FIGHT?completed+1:Math.max(1,completed);}
    long balance(UUID id){Player p=players.get(id);return p==null?0:p.points;}
    boolean canInteract(UUID id,boolean shop,boolean combatOnly){
        Player p=players.get(id);
        return p!=null&&p.eligible()&&phase!=Phase.FINISHED&&(!combatOnly||phase==Phase.FIGHT&&!p.shop)&&(!shop||p.shop&&phase!=Phase.FIGHT);
    }
    boolean debit(UUID id,long amount){Player p=players.get(id);if(p==null||!p.eligible()||phase==Phase.FINISHED||amount<0||p.points<amount)return false;p.points-=amount;return true;}
    void refund(UUID id,long amount){Player p=players.get(id);if(p!=null&&amount>=0)p.points=Math.min(Long.MAX_VALUE-amount,p.points)+amount;}
    public View view(UUID id) {
        Player p=Objects.requireNonNull(players.get(id),"unknown player");
        return new View(phase==Phase.FIGHT?completed+1:completed,completed,phase==Phase.FIGHT?target-defeated:0,active.size(),p.points,phase,Math.max(0,readyAt-clock));
    }
    /** Server-only view, never exposes another run's members or positions. */
    public Optional<ZombieHud.View> hud(UUID viewer) {
        Player self=players.get(viewer);
        if(self==null||!self.present||phase==Phase.FINISHED)return Optional.empty();
        var allies=new ArrayList<ZombieHud.Member>();
        for(var e:players.entrySet())if(!e.getKey().equals(viewer)) {
            var p=e.getValue();
            allies.add(new ZombieHud.Member(e.getKey(),life(e.getKey()),p.present,bleedoutRemaining(e.getKey())));
        }
        return Optional.of(new ZombieHud.View(clock,view(viewer),life(viewer),bleedoutRemaining(viewer),self.shop,
            self.kills,commerce.stage(),commerce.perks(viewer),Math.max(0,doubleUntil-clock),commerce.instaRemaining(),allies));
    }
    public List<Result> finish() {
        phase=Phase.FINISHED; commerce.finish(); active.clear(); retries.clear(); pending=null; doubleUntil=0;
        return players.entrySet().stream().filter(e->e.getValue().ticks>0).map(e->{Player p=e.getValue();return new Result(e.getKey(),board,p.waves,p.kills,p.ticks,ZombieResultRules.xp(p.waves));}).toList();
    }
}
