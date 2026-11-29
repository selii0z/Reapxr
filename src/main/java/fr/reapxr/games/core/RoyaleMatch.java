package fr.reapxr.games.core;
import java.util.*;
import static fr.reapxr.games.core.RoyaleEconomy.*;
import static fr.reapxr.games.core.GasZone.Position;
import fr.reapxr.games.core.MilitaryCombatEvents.Action;
import fr.reapxr.games.core.MilitaryCombatEvents.Cause;
import fr.reapxr.games.core.MilitaryCombatEvents.Objective;

/** Single-threaded domain state. The adapter verifies world positions, items and interactions. */
public final class RoyaleMatch {
    public enum Life { ALIVE, DOWNED, ELIMINATED, LEFT }
    public enum Status { READY, RUNNING, FINISHED }
    public record Fighter(UUID id,int team,boolean bot){public Fighter{Objects.requireNonNull(id);if(team<0)throw new IllegalArgumentException("Team");}}
    public record View(Fighter fighter,Life life,int health,int armor,int reserve,int cash,int maskSeconds,boolean selfRevive,int kills,int playerKills,int botKills,int revives,long damage,int deaths,int completedContracts,int bestStreak,long leftAt){}
    public record Result(OptionalInt winningTeam,Map<Integer,Integer> placements,boolean abandoned){public Result{placements=Map.copyOf(placements);}}
    public record Contract(UUID id,ContractType type,long expiresAt,int target,int progress){}
    public record Drop(UUID id,DropType type,OptionalInt team){}
    private static final int DOWN_TICKS=600,REVIVE_TICKS=100,PLATE_TICKS=40,REGEN_DELAY=100;
    private static final int MAX_CASH=1_000_000;
    private static final class State {
        final Fighter f;Life life=Life.ALIVE;int hp=100,armor=100,reserve,cash,mask,kills,playerKills,botKills,revives;boolean self;
        int deaths,completedContracts,streak,bestStreak;long damage,lastHit,downUntil,plateAt=-1,leftAt=-1;Credit downedCredit; Position pos;
        State(Fighter f,Position p){this.f=f;pos=p;}
        View view(){return new View(f,life,hp,armor,reserve,cash,mask,self,kills,playerKills,botKills,revives,damage,deaths,completedContracts,bestStreak,leftAt);}
    }
    private record Credit(UUID actor,Cause cause,MilitaryCombatEvents.Gun gun,boolean headshot){}
    record EliminationCredit(long sequence,int team){}
    private long eliminationSequence;private final Map<UUID,EliminationCredit> eliminationCredits=new HashMap<>();
    Optional<EliminationCredit> eliminationCredit(UUID target){return Optional.ofNullable(eliminationCredits.get(target));}
    long eliminationSequence(){return eliminationSequence;}
    private List<Action> combatJournal;
    /** One trusted bridge attaches before the first tick/action. */
    void attachCombatJournal(){if(status!=Status.READY||combatJournal!=null)throw new IllegalStateException("Attach before start");combatJournal=new ArrayList<>();}
    List<Action> drainCombatJournal(){if(combatJournal==null)throw new IllegalStateException("No bridge");var out=List.copyOf(combatJournal);combatJournal.clear();return out;}
    private void emit(Action a){if(combatJournal!=null)combatJournal.add(a);}
    private record Revive(UUID helper,UUID target,long ends){}
    private final Map<UUID,State> states=new LinkedHashMap<>();private final GasZone zone;private final int squadSize;
    private final Map<Integer,Integer> placements=new HashMap<>();private final Map<Integer,Contract> contracts=new HashMap<>();
    private final Map<UUID,Revive> revives=new HashMap<>();private final List<Drop> drops=new ArrayList<>();
    private Status status=Status.READY;private long tick;private Result result;
    public RoyaleMatch(int squadSize,List<Fighter> roster,Map<UUID,Position> spawns,GasZone zone){
        if(!Set.of(1,2,3,4).contains(squadSize)||!Set.of(16,32,64,100).contains(roster.size()))throw new IllegalArgumentException("Format");
        this.squadSize=squadSize;this.zone=Objects.requireNonNull(zone);Map<Integer,Integer> counts=new HashMap<>();
        for(Fighter f:roster){if(states.putIfAbsent(f.id,new State(f,Objects.requireNonNull(spawns.get(f.id))))!=null)throw new IllegalArgumentException("Duplicate fighter");if(counts.merge(f.team,1,Integer::sum)>squadSize)throw new IllegalArgumentException("Team capacity");}
        if(counts.size()<2||roster.stream().allMatch(Fighter::bot))throw new IllegalArgumentException("Roster");
        if(counts.values().stream().filter(n->n<squadSize).count()>1)throw new IllegalArgumentException("Only one partial squad allowed");
    }
    private State get(UUID id){State s=states.get(id);if(s==null)throw new IllegalArgumentException("Unknown fighter");return s;}
    private void running(){if(status!=Status.RUNNING)throw new IllegalStateException("Not running");}
    public Status status(){return status;} public long elapsed(){return tick;}public GasZone.View gas(){return zone.view();}
    public Optional<Result> result(){return Optional.ofNullable(result);}public View view(UUID id){return get(id).view();}
    Position position(UUID id){return get(id).pos;}
    public List<View> scores(){return states.values().stream().map(State::view).toList();}
    public void start(){if(status!=Status.READY)throw new IllegalStateException("Already started");status=Status.RUNNING;}
    private boolean alive(State s){return s.life==Life.ALIVE;}private boolean active(State s){return alive(s)||s.life==Life.DOWNED;}
    private boolean hasLivingAlly(State s){return states.values().stream().anyMatch(a->a!=s&&a.f.team==s.f.team&&alive(a));}
    public void move(UUID id,Position p){running();State s=get(id);if(active(s)){s.pos=Objects.requireNonNull(p);}}
    private void cancelActions(State s){s.plateAt=-1;revives.values().removeIf(r->r.helper.equals(s.f.id)||r.target.equals(s.f.id));}
    void disconnect(UUID player){running();cancelActions(get(player));}
    public int hit(UUID attacker,UUID target,int amount){return hit(attacker,target,amount,Cause.EQUIPMENT,null,false);}
    int hit(UUID attacker,UUID target,int amount,Cause cause,MilitaryCombatEvents.Gun gun,boolean headshot){
        running();if(amount<=0||cause==null||cause==Cause.ENVIRONMENT||(cause==Cause.GUN)!=(gun!=null)||headshot&&gun==null)throw new IllegalArgumentException("Damage");
        State a=get(attacker),b=get(target);if(!alive(a)||!active(b)||a.f.team==b.f.team)return 0;cancelActions(a);
        int dealt=damage(b,amount,false,new Credit(attacker,cause,gun,headshot));a.damage+=dealt;settle();return dealt;
    }
    private int damage(State s,int amount,boolean gas,Credit credit){if(!active(s))return 0;cancelActions(s);s.lastHit=tick;int absorbed=gas?0:Math.min(s.armor,amount);s.armor-=absorbed;int health=Math.min(s.hp,amount-absorbed);s.hp-=health;
        int dealt=absorbed+health;if(credit!=null&&dealt>0)emit(new MilitaryCombatEvents.Damage(credit.actor,s.f.id,credit.gun==null?null:credit.gun.id(),dealt));
        if(s.hp==0){if(alive(s)&&(hasLivingAlly(s)||s.self)){s.life=Life.DOWNED;s.hp=100;s.armor=0;s.downUntil=tick+DOWN_TICKS;s.downedCredit=credit;}else eliminate(s,credit!=null?credit:s.downedCredit);}
        return dealt;
    }
    private void eliminate(State s,Credit credit){if(!active(s))return;cancelActions(s);s.life=Life.ELIMINATED;s.deaths++;s.streak=0;s.hp=s.armor=0;s.downedCredit=null;
        if(credit!=null){State a=get(credit.actor);if(a.f.team!=s.f.team&&a.life!=Life.LEFT){eliminationCredits.put(s.f.id,new EliminationCredit(++eliminationSequence,a.f.team));a.kills++;if(credit.cause!=Cause.KILLSTREAK)a.bestStreak=Math.max(a.bestStreak,++a.streak);if(s.f.bot)a.botKills++;else a.playerKills++;emit(new MilitaryCombatEvents.Elimination(a.f.id,s.f.id,credit.cause,credit.gun,credit.headshot));return;}}
        emit(new MilitaryCombatEvents.Death(s.f.id));
    }
    private Set<Integer> activeTeams(){Set<Integer> set=new HashSet<>();for(State s:states.values())if(active(s))set.add(s.f.team);return set;}
    private void settle(){
        Set<Integer> previous=new HashSet<>();for(State s:states.values())if(!placements.containsKey(s.f.team))previous.add(s.f.team);
        for(State s:states.values())if(s.life==Life.DOWNED&&!s.self&&!hasLivingAlly(s))eliminate(s,s.downedCredit);
        Set<Integer> remaining=activeTeams();for(int team:previous)if(!remaining.contains(team)){placements.put(team,Math.max(1,previous.size()));contracts.remove(team);}
        boolean human=states.values().stream().anyMatch(s->!s.f.bot&&(active(s)||(s.life==Life.ELIMINATED&&remaining.contains(s.f.team))));
        if(remaining.size()<=1||!human){status=Status.FINISHED;OptionalInt win=remaining.size()==1?OptionalInt.of(remaining.iterator().next()):OptionalInt.empty();if(win.isPresent())placements.put(win.getAsInt(),1);result=new Result(win,placements,!human&&remaining.size()>1);revives.clear();}
    }
    Map<UUID,UUID> activeRevives(){
        var out=new HashMap<UUID,UUID>();for(var r:revives.values())out.put(r.helper,r.target);return Map.copyOf(out);
    }
    void cancelRevive(UUID helper){revives.values().removeIf(r->r.helper.equals(helper));}
    boolean actionBusy(UUID id){return get(id).plateAt>=0||revives.values().stream().anyMatch(r->r.helper.equals(id));}
    public boolean startPlate(UUID id){running();State s=get(id);if(!alive(s)||s.reserve==0||s.armor==150||actionBusy(id))return false;s.plateAt=tick+PLATE_TICKS;return true;}
    public boolean beginRevive(UUID helper,UUID target){running();State a=get(helper),b=get(target);boolean self=a==b;if(b.life!=Life.DOWNED||a.f.team!=b.f.team||(self?!b.self:!alive(a))||a.pos.distance(b.pos)>3||a.plateAt>=0||revives.containsKey(target)||revives.values().stream().anyMatch(r->r.helper.equals(helper)))return false;revives.put(target,new Revive(helper,target,tick+REVIVE_TICKS));return true;}
    public Set<UUID> spectatorTargets(UUID id){State s=get(id);if(s.life!=Life.ELIMINATED)return Set.of();Set<UUID> out=new HashSet<>();for(State a:states.values())if(a.f.team==s.f.team&&active(a))out.add(a.f.id);return Set.copyOf(out);}
    public void leave(UUID id){running();State s=get(id);if(s.life==Life.LEFT)return;s.leftAt=tick;cancelActions(s);s.life=Life.LEFT;s.hp=s.armor=0;settle();}
    public void credit(UUID id,int cash){running();State s=get(id);if(!alive(s)||cash<0)throw new IllegalArgumentException("Credit");s.cash=(int)Math.min(MAX_CASH,(long)s.cash+cash);}
    public void grantPlates(UUID id,int n){running();State s=get(id);if(!alive(s)||n<0)throw new IllegalArgumentException("Plates");s.reserve=(int)Math.min(5,(long)s.reserve+n);}
    /** Station proximity and output capacity are validated by adapter before invoking. */
    public boolean purchase(UUID id,Purchase p,boolean stationValidated){running();State s=get(id);if(!stationValidated||!alive(s)||s.cash<p.price||p==Purchase.BUYBACK)return false;
        switch(p){case PLATES->{if(s.reserve==5)return false;s.reserve=Math.min(5,s.reserve+2);}case HEAL->{if(s.hp==100)return false;s.hp=100;}case SELF_REVIVE->{if(s.self)return false;s.self=true;}case GAS_MASK->{if(s.mask==30)return false;s.mask=30;}case LOADOUT->drops.add(new Drop(UUID.randomUUID(),DropType.LOADOUT,OptionalInt.of(s.f.team)));default->{/* adapter grants external effect/item after successful return */}}
        s.cash-=p.price;return true;
    }
    public boolean buyWeaponOrAccessory(UUID id,int price,boolean stationAndOfferValidated){running();State s=get(id);if(!stationAndOfferValidated||!alive(s)||price<500||price>6000||s.cash<price)return false;s.cash-=price;return true;}
    public boolean buyback(UUID buyer,UUID target,Position safeSpawn,boolean stationValidated){running();State a=get(buyer),b=get(target);if(!stationValidated||!alive(a)||b.life!=Life.ELIMINATED||a.f.team!=b.f.team||a.cash<Purchase.BUYBACK.price||placements.containsKey(b.f.team)||safeSpawn==null||zone.outside(safeSpawn))return false;a.cash-=Purchase.BUYBACK.price;b.life=Life.ALIVE;b.hp=100;b.armor=100;b.reserve=b.cash=b.mask=0;b.self=false;b.pos=safeSpawn;b.lastHit=tick;return true;}
    public boolean startContract(UUID id,ContractType type,int required,int durationTicks){running();State s=get(id);if(!alive(s)||required<=0||durationTicks<=0||contracts.containsKey(s.f.team))return false;contracts.put(s.f.team,new Contract(UUID.randomUUID(),Objects.requireNonNull(type),tick+durationTicks,required,0));return true;}
    public Optional<Contract> contract(int team){return Optional.ofNullable(contracts.get(team));}
    void cancelContract(int team,UUID id){contracts.computeIfPresent(team,(t,c)->c.id().equals(id)?null:c);}
    /** Only adapter-validated objective events, not client-reported progress. Reward split among active team members. */
    public boolean contractProgress(UUID id,UUID contractId,int units){running();State s=get(id);Contract c=contracts.get(s.f.team);if(!alive(s)||c==null||!c.id.equals(contractId)||tick>=c.expiresAt||units<=0)return false;int progress=(int)Math.min(c.target,(long)c.progress+units);if(progress<c.target){contracts.put(s.f.team,new Contract(c.id,c.type,c.expiresAt,c.target,progress));return true;}contracts.remove(s.f.team);List<State> eligible=states.values().stream().filter(a->a.f.team==s.f.team&&active(a)).toList();int share=c.type.reward/eligible.size(),remainder=c.type.reward%eligible.size();for(int i=0;i<eligible.size();i++){State a=eligible.get(i);a.completedContracts++;emit(new MilitaryCombatEvents.ObjectiveDone(a.f.id,Objective.CONTRACT));a.cash=Math.min(MAX_CASH,a.cash+share+(i<remainder?1:0));}return true;}
    public List<Drop> drainDrops(){List<Drop> list=List.copyOf(drops);drops.clear();return list;}
    public void tick(){running();tick++;zone.tick();contracts.values().removeIf(c->tick>=c.expiresAt);
        if(tick%6000==0)drops.add(new Drop(UUID.randomUUID(),DropType.PUBLIC_SUPPLY,OptionalInt.empty()));if(tick==9000)drops.add(new Drop(UUID.randomUUID(),DropType.LEGENDARY,OptionalInt.empty()));
        for(State s:states.values())if(active(s)){
            if(tick%20==0&&zone.outside(s.pos)){if(s.mask>0&&!zone.view().closed())s.mask--;else damage(s,zone.view().damagePerSecond(),true,null);}
            if(s.life==Life.DOWNED&&tick>=s.downUntil)eliminate(s,s.downedCredit);
            if(alive(s)){if(s.plateAt>=0&&tick>=s.plateAt){s.plateAt=-1;if(s.reserve>0&&s.armor<150){s.reserve--;s.armor=Math.min(150,s.armor+50);}}if(tick-s.lastHit>=REGEN_DELAY&&tick%4==0)s.hp=Math.min(100,s.hp+5);}
        }
        for(Revive r:List.copyOf(revives.values())){State a=get(r.helper),b=get(r.target);boolean self=a==b;if(b.life!=Life.DOWNED||(self?!b.self:!alive(a))||a.pos.distance(b.pos)>3){revives.remove(r.target);continue;}if(tick>=r.ends){revives.remove(r.target);if(self)b.self=false;else {a.revives++;emit(new MilitaryCombatEvents.ObjectiveDone(a.f.id,Objective.REVIVE));}b.life=Life.ALIVE;b.hp=50;b.armor=0;b.lastHit=tick;b.downedCredit=null;}}
        settle();
    }
}
