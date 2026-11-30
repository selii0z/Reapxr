package fr.reapxr.games.core;

import java.util.*;
import static fr.reapxr.games.core.GameCoordinator.Mode;

/** Server-side projections. Never send the raw roster positions to the client.
 * Names, ammo and positions must be supplied by the authoritative native adapter.
 * Does not perform rendering or grant access to any action. */
public final class HudMatchViews {
    private HudMatchViews(){}
    /** Stable readable callsign, not a player's real identity. No enemy location data. */
    public static String botCallsign(UUID id){
        Objects.requireNonNull(id);
        var names=List.of("Atlas","Viper","Ghost","Raven","Titan","Echo","Falcon","Wolf","Nova","Ranger","Orion","Hawk");
        int hash=id.hashCode();
        return names.get(Math.floorMod(hash,names.size()))+"-"+String.format(Locale.ROOT,"%04d",Math.floorMod(hash,10000));
    }
    public record Ammo(String gun,int loaded,int reserve){public Ammo{Objects.requireNonNull(gun);if(loaded<0||reserve<0)throw new IllegalArgumentException("Ammo");}}
    public record Ally(UUID id,boolean bot,int health,int armor,int cash,boolean downed){}
    public record Marker(UUID id,double x,double z,boolean self,boolean downed){}
    /** Public arena scores; BR scores are restricted to the viewer's squad. No position or enemy health. */
    public record ScoreRow(UUID id,boolean bot,int team,int kills,int deaths,int objectives,boolean present){}
    public record View(Mode mode,long tick,int health,int maxHealth,int armor,int plates,int cash,int kills,int deaths,
                       int blue,int red,int limit,boolean individual,int leaderKills,long remainingTicks,long respawnTicks,int alive,int teamsAlive,
                       List<DominationPoint.State> objectives,List<Ally> allies,List<Marker> markers,
                       Optional<GasZone.View> gas,Optional<RoyaleMatch.Contract> contract,Optional<Ammo> ammo,
                       Map<KillstreakTracker.Bonus,Integer> available,List<MilitaryCombatEvents.FeedEntry> feed,
                       List<MilitaryCombatEvents.Notice> notices,List<ScoreRow> scoreboard){
        public View{objectives=List.copyOf(objectives);allies=List.copyOf(allies);markers=List.copyOf(markers);available=Map.copyOf(available);feed=List.copyOf(feed);notices=List.copyOf(notices);scoreboard=List.copyOf(scoreboard);}
    }
    /** A single local feedback cue per fresh arena snapshot. No progression,
     * inventory mutation or new network action is needed to acknowledge a kill. */
    public enum ArenaCue { NONE, HIT, KILL, HEADSHOT, DEATH, RESPAWN }
    public static ArenaCue arenaCue(View previous,View current){
        Objects.requireNonNull(current);
        if(current.mode()!=Mode.MATCH_A_MORT&&current.mode()!=Mode.DOMINATION)return ArenaCue.NONE;
        if(previous!=null&&(previous.mode()!=current.mode()||current.tick()<=previous.tick()))return ArenaCue.NONE;
        if(previous!=null){
            if(previous.health()>0&&current.health()==0)return ArenaCue.DEATH;
            if(previous.health()==0&&current.health()>0)return ArenaCue.RESPAWN;
        }
        if(current.health()==0)return ArenaCue.NONE;
        if(current.notices().stream().anyMatch(n->n.key().equalsIgnoreCase("headshot")||n.key().equalsIgnoreCase("medal:headshot")))return ArenaCue.HEADSHOT;
        if(current.notices().stream().anyMatch(n->n.key().equalsIgnoreCase("elimination")||n.key().equalsIgnoreCase("kill"))
            ||previous!=null&&current.kills()>previous.kills())return ArenaCue.KILL;
        if(current.notices().stream().anyMatch(n->n.key().equalsIgnoreCase("hit")))return ArenaCue.HIT;
        return ArenaCue.NONE;
    }
    /** Client presentation only: retain absolute rankings and the viewer's own row.
     * Pagination cannot reveal rows that the server did not include in the view. */
    public record RankedRow(int rank,ScoreRow score){}
    public record ScorePage(int index,int pages,List<RankedRow> rows,Optional<RankedRow> pinned){
        public ScorePage{rows=List.copyOf(rows);Objects.requireNonNull(pinned);}
    }
    public static ScorePage scorePage(View view,UUID viewer,int capacity,long requestedPage){
        Objects.requireNonNull(view);Objects.requireNonNull(viewer);
        if(capacity<1||capacity>100||requestedPage<0)throw new IllegalArgumentException("Score page");
        var all=new ArrayList<RankedRow>();RankedRow own=null;
        for(var row:view.scoreboard()){
            var ranked=new RankedRow(all.size()+1,row);all.add(ranked);
            if(row.id().equals(viewer))own=ranked;
        }
        // Reserve a row only when the full board does not fit. On very small
        // screens, one row still cycles through all competitors.
        boolean pin=own!=null&&all.size()>capacity&&capacity>1;
        if(pin)all.remove(own);
        int slots=capacity-(pin?1:0);
        int pages=Math.max(1,(all.size()+slots-1)/slots);
        int index=(int)(requestedPage%pages),start=index*slots;
        return new ScorePage(index,pages,all.subList(start,Math.min(all.size(),start+slots)),pin?Optional.of(own):Optional.empty());
    }
    private static List<ScoreRow> sorted(List<ScoreRow> rows){return rows.stream().sorted(Comparator.comparingInt(ScoreRow::kills).reversed().thenComparingInt(ScoreRow::deaths).thenComparing(ScoreRow::id)).toList();}
    private static List<MilitaryCombatEvents.Notice> personal(UUID id,List<MilitaryCombatEvents.Notice> notices){return notices.stream().filter(n->n.actor().equals(id)).toList();}
    private static List<MilitaryCombatEvents.FeedEntry> feed(MilitaryCombatEvents events){var f=events.feed();return f.subList(Math.max(0,f.size()-8),f.size());}
    private static List<Marker> markers(UUID self,Set<UUID> permitted,Set<UUID> downed,Map<UUID,GasZone.Position> positions){
        var list=new ArrayList<Marker>();for(UUID id:permitted){var p=positions.get(id);if(p!=null)list.add(new Marker(id,p.x(),p.z(),id.equals(self),downed.contains(id)));}return list.stream().sorted(Comparator.comparing(Marker::id)).toList();
    }
    public static View arena(ArenaMatch match,MilitaryCombatEvents events,UUID viewer,Map<UUID,GasZone.Position> positions,Ammo ammo,List<MilitaryCombatEvents.Notice> notices){
        var scores=match.scores();var me=scores.stream().filter(s->s.fighter().id().equals(viewer)&&s.present()&&!s.fighter().bot()).findFirst().orElseThrow(()->new IllegalArgumentException("Not a participant"));
        var allies=new ArrayList<Ally>();var permitted=new HashSet<UUID>();if(me.health()>0)permitted.add(viewer);
        if(!match.rules().individual())for(var s:scores)if(!s.fighter().id().equals(viewer)&&s.present()&&!match.suspended(s.fighter().id())&&s.fighter().side()==me.fighter().side()){
            allies.add(new Ally(s.fighter().id(),s.fighter().bot(),s.health(),0,0,false));if(s.health()>0)permitted.add(s.fighter().id());
        }
        var available=new EnumMap<KillstreakTracker.Bonus,Integer>(KillstreakTracker.Bonus.class);for(var b:KillstreakTracker.Bonus.values()){int n=events.available(viewer,b);if(n>0)available.put(b,n);}
        return new View(match.rules().objectives()>0?Mode.DOMINATION:Mode.MATCH_A_MORT,match.elapsed(),me.health(),match.rules().maxHealth(),0,0,0,me.kills(),me.deaths(),match.score(ArenaMatch.Side.BLUE),match.score(ArenaMatch.Side.RED),match.rules().scoreLimit(),match.rules().individual(),scores.stream().mapToInt(ArenaMatch.Score::kills).max().orElse(0),Math.max(0,match.rules().durationTicks()-match.elapsed()),me.health()==0?Math.max(0,me.respawnAt()-match.elapsed()):0,0,0,match.objectives(),allies,markers(viewer,permitted,Set.of(),positions),Optional.empty(),Optional.empty(),Optional.ofNullable(ammo),available,feed(events),personal(viewer,notices),sorted(scores.stream().map(s->new ScoreRow(s.fighter().id(),s.fighter().bot(),s.fighter().side()==null?-1:s.fighter().side().ordinal(),s.kills(),s.deaths(),s.captures(),s.present()&&!match.suspended(s.fighter().id()))).toList()));
    }
    public static View royale(RoyaleMatch match,MilitaryCombatEvents events,UUID viewer,Map<UUID,GasZone.Position> positions,Ammo ammo,List<MilitaryCombatEvents.Notice> notices){
        var me=match.view(viewer);if(me.fighter().bot()||me.life()==RoyaleMatch.Life.LEFT)throw new IllegalArgumentException("Not a participant");
        var allies=new ArrayList<Ally>();var permitted=new HashSet<UUID>();var downed=new HashSet<UUID>();var teams=new HashSet<Integer>();int alive=0;
        for(var s:match.scores()){
            boolean active=s.life()==RoyaleMatch.Life.ALIVE||s.life()==RoyaleMatch.Life.DOWNED;
            if(active){alive++;teams.add(s.fighter().team());}
            if(s.fighter().team()!=me.fighter().team())continue;
            if(!s.fighter().id().equals(viewer)&&s.life()!=RoyaleMatch.Life.LEFT)allies.add(new Ally(s.fighter().id(),s.fighter().bot(),s.health(),s.armor(),s.cash(),s.life()==RoyaleMatch.Life.DOWNED));
            if(active)permitted.add(s.fighter().id());if(s.life()==RoyaleMatch.Life.DOWNED)downed.add(s.fighter().id());
        }
        return new View(Mode.BATTLE_ROYALE,match.elapsed(),me.health(),100,me.armor(),me.reserve(),me.cash(),me.kills(),me.deaths(),0,0,0,false,0,match.gas().ticksRemaining(),0,alive,teams.size(),List.of(),allies,markers(viewer,permitted,downed,positions),Optional.of(match.gas()),match.contract(me.fighter().team()),Optional.ofNullable(ammo),Map.of(),feed(events),personal(viewer,notices),sorted(match.scores().stream().filter(s->s.fighter().team()==me.fighter().team()).map(s->new ScoreRow(s.fighter().id(),s.fighter().bot(),s.fighter().team(),s.kills(),s.deaths(),s.completedContracts(),s.life()!=RoyaleMatch.Life.LEFT)).toList()));
    }
}
