package fr.reapxr.games.core;

import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;

/** Versioned, bounded application payloads; transport framing is the native adapter's job.
 * Separate directions: no server state, sender UUID, score, or XP accepted in a request. */
public final class GamesWire {
    private GamesWire(){}
    public static final int VERSION=14, MAX_REQUEST=8192, MAX_RESPONSE=65536;
    private static final int MAGIC=0x464F3430;
    public sealed interface Request permits Open,Configure,ChooseSide,Launch,Ping,MenuOpen,MenuClick,EditorRequest,ReportOpen,ArenaAction,GroupRequest {}
    public record Open() implements Request {}
    public enum GroupAction{OPEN,INVITE,ACCEPT,DECLINE,LEAVE,KICK}
    public record GroupRequest(GroupAction action,UUID target) implements Request{public GroupRequest{Objects.requireNonNull(action);if((action==GroupAction.OPEN||action==GroupAction.LEAVE)!=(target==null))throw new IllegalArgumentException("Group target");}}
    public record Configure(UUID token,long revision,GamesLobby.Settings settings) implements Request {}
    public record ChooseSide(UUID token,long revision,ArenaMatch.Side side) implements Request {}
    public record Launch(UUID token,long revision,String mapId) implements Request {
        public Launch(UUID token,long revision){this(token,revision,null);}
        public Launch{GamesLobby.validateMapId(mapId);}
    }
    public record Ping(UUID session,RoyaleTactics.Kind kind,ArenaDefinition.Block location) implements Request {}
    public record MenuOpen(MilitaryMenus.Section section) implements Request {}
    public record MenuClick(long revision,int row) implements Request {}
    public record EditorRequest(ArenaEditorMenus.Action action,UUID token,long revision,String arguments) implements Request {}
    public record ReportOpen(long sequence) implements Request {public ReportOpen{if(sequence<=0)throw new IllegalArgumentException("Report sequence");}}
    public enum ArenaActionKind { OFFENSIVE, TACTICAL, BONUS }
    public record ArenaAction(UUID session,long tick,int deaths,ArenaActionKind kind,KillstreakTracker.Bonus bonus) implements Request {
        public ArenaAction {Objects.requireNonNull(session);Objects.requireNonNull(kind);if(tick<0||deaths<0||(kind==ArenaActionKind.BONUS)!=(bonus!=null))throw new IllegalArgumentException("Action");}
    }
    public sealed interface Response permits Lobby,Started,Rejected,Hud,ClearHud,Tactical,Menu,Editor,ResultReady,ClassWindow,ActionAccepted,Group {}
    public record ActionAccepted() implements Response {}
    public record Group(GamesLobby.GroupView view) implements Response {}
    public record ClassWindow(UUID session) implements Response {}
    public record ResultReady(UUID session,long sequence) implements Response {public ResultReady{Objects.requireNonNull(session);if(sequence<=0)throw new IllegalArgumentException("Report sequence");}}
    public record Editor(ArenaEditorMenus.View view) implements Response {}
    public record Menu(MilitaryMenus.Page page) implements Response {}
    public record Tactical(UUID session,RoyaleTactics.View view) implements Response {}
    public record Lobby(GamesLobby.View view) implements Response {}
    public record Started(UUID session) implements Response {}
    public enum Error { MALFORMED, RATE_LIMIT, FORBIDDEN, STALE_OR_BUSY, INVALID_SETTINGS, UNAVAILABLE }
    public record Rejected(Error error) implements Response {}
    public record Hud(UUID session,HudMatchViews.View view,CombatFeedback.Status feedback,ArenaIntel intel) implements Response {
        public Hud(UUID session,HudMatchViews.View view){this(session,view,CombatFeedback.Status.NONE);}
        public Hud(UUID session,HudMatchViews.View view,CombatFeedback.Status feedback){this(session,view,feedback,ArenaIntel.NONE);}
        public Hud{Objects.requireNonNull(intel);Objects.requireNonNull(session);Objects.requireNonNull(view);Objects.requireNonNull(feedback);if((feedback.active()||!intel.equals(ArenaIntel.NONE))&&(view.health()<=0||view.mode()!=GameCoordinator.Mode.DOMINATION&&view.mode()!=GameCoordinator.Mode.MATCH_A_MORT))throw new IllegalArgumentException("Feedback context");}
    }
    public record ClearHud() implements Response {}
    public record Envelope(long sequence,Response message){public Envelope{if(sequence<=0)throw new IllegalArgumentException("Sequence");Objects.requireNonNull(message);}}
    @FunctionalInterface private interface Write<T>{void accept(DataOutputStream o,T v)throws IOException;}
    @FunctionalInterface private interface Read<T>{T get(DataInputStream i)throws IOException;}
    private static byte[] encode(int direction,int max,Write<Integer> payload)throws IOException{
        var b=new ByteArrayOutputStream();try(var o=new DataOutputStream(b)){o.writeInt(MAGIC);o.writeByte(VERSION);o.writeByte(direction);payload.accept(o,0);}
        if(b.size()>max)throw new IOException("Payload too large");return b.toByteArray();
    }
    private static <T>T decode(byte[] b,int dir,int max,Read<T> read)throws IOException{
        if(b==null||b.length>max||b.length<7)throw new IOException("Payload length");
        try(var i=new DataInputStream(new ByteArrayInputStream(b))){if(i.readInt()!=MAGIC||i.readUnsignedByte()!=VERSION||i.readUnsignedByte()!=dir)throw new IOException("Protocol/direction");T v=read.get(i);if(i.available()!=0)throw new IOException("Trailing bytes");return v;}
        catch(IllegalArgumentException|NullPointerException e){throw new IOException("Invalid payload",e);}
    }
    public static byte[] encodeRequest(Request r)throws IOException{return encode(1,MAX_REQUEST,(o,unused)->{
        switch(r){case Open ignored->o.writeByte(1);case Configure c->{o.writeByte(2);token(o,c.token,c.revision);settings(o,c.settings);}case ChooseSide s->{o.writeByte(3);token(o,s.token,s.revision);en(o,s.side);}case Launch l->{o.writeByte(4);token(o,l.token,l.revision);opt(o,l.mapId,GamesWire::text);}case Ping p->{o.writeByte(5);uuid(o,p.session);en(o,p.kind);block(o,p.location);}case MenuOpen m->{o.writeByte(6);en(o,m.section);}case MenuClick m->{o.writeByte(7);o.writeLong(nonnegative(m.revision));o.writeInt(m.row);}case EditorRequest a->{o.writeByte(8);en(o,a.action);opt(o,a.token,GamesWire::uuid);o.writeLong(nonnegative(a.revision));text(o,a.arguments);}case ReportOpen r2->{o.writeByte(9);o.writeLong(r2.sequence);}case ArenaAction a->{o.writeByte(10);uuid(o,a.session);o.writeLong(a.tick);o.writeInt(a.deaths);en(o,a.kind);opt(o,a.bonus,GamesWire::en);}case GroupRequest g->{o.writeByte(11);en(o,g.action);opt(o,g.target,GamesWire::uuid);}}
    });}
    public static Request decodeRequest(byte[] b)throws IOException{return decode(b,1,MAX_REQUEST,i->switch(i.readUnsignedByte()){
        case 1->new Open();case 2->new Configure(uuid(i),nonnegative(i.readLong()),settings(i));case 3->new ChooseSide(uuid(i),nonnegative(i.readLong()),en(i,ArenaMatch.Side.class));case 4->new Launch(uuid(i),nonnegative(i.readLong()),opt(i,GamesWire::text));case 5->new Ping(uuid(i),en(i,RoyaleTactics.Kind.class),block(i));case 6->new MenuOpen(en(i,MilitaryMenus.Section.class));case 7->new MenuClick(nonnegative(i.readLong()),i.readInt());case 8->new EditorRequest(en(i,ArenaEditorMenus.Action.class),opt(i,GamesWire::uuid),nonnegative(i.readLong()),text(i));case 9->new ReportOpen(i.readLong());case 10->new ArenaAction(uuid(i),i.readLong(),i.readInt(),en(i,ArenaActionKind.class),opt(i,r->en(r,KillstreakTracker.Bonus.class)));case 11->new GroupRequest(en(i,GroupAction.class),opt(i,GamesWire::uuid));default->throw new IOException("Unknown request");});}
    public static byte[] encodeResponse(Envelope e)throws IOException{return encode(2,MAX_RESPONSE,(o,unused)->{o.writeLong(e.sequence);switch(e.message){
        case Lobby l->{o.writeByte(1);lobby(o,l.view);}case Started s->{o.writeByte(2);uuid(o,s.session);}case Rejected r->{o.writeByte(3);en(o,r.error);}case Hud h->{o.writeByte(4);uuid(o,h.session);hud(o,h.view);o.writeByte(h.feedback.flashTicks());o.writeByte(h.feedback.stunTicks());o.writeByte(h.feedback.fireTicks());intel(o,h.intel);}case ClearHud ignored->o.writeByte(5);case Tactical t->{o.writeByte(6);uuid(o,t.session);tactical(o,t.view);}case Menu m->{o.writeByte(7);menu(o,m.page);}case Editor a->{o.writeByte(8);var v=a.view;opt(o,v.token(),GamesWire::uuid);o.writeLong(v.revision());text(o,v.title());list(o,v.lines(),24,GamesWire::text);list(o,v.issues(),16,GamesWire::text);}case ResultReady r->{o.writeByte(9);uuid(o,r.session);o.writeLong(r.sequence);}case ClassWindow w->{o.writeByte(10);opt(o,w.session,GamesWire::uuid);}case ActionAccepted ignored->o.writeByte(11);case Group g->{o.writeByte(12);var v=g.view;uuid(o,v.party());uuid(o,v.leader());list(o,v.members(),100,GamesWire::uuid);opt(o,v.invitedParty(),GamesWire::uuid);opt(o,v.inviter(),GamesWire::uuid);list(o,v.candidates(),100,GamesWire::uuid);o.writeBoolean(v.busy());} }
    });}
    public static Envelope decodeResponse(byte[] b)throws IOException{return decode(b,2,MAX_RESPONSE,i->new Envelope(i.readLong(),switch(i.readUnsignedByte()){
        case 1->new Lobby(lobby(i));case 2->new Started(uuid(i));case 3->new Rejected(en(i,Error.class));case 4->new Hud(uuid(i),hud(i),new CombatFeedback.Status(i.readUnsignedByte(),i.readUnsignedByte(),i.readUnsignedByte()),intel(i));case 5->new ClearHud();case 6->new Tactical(uuid(i),tactical(i));case 7->new Menu(menu(i));case 8->new Editor(new ArenaEditorMenus.View(opt(i,GamesWire::uuid),nonnegative(i.readLong()),text(i),list(i,24,GamesWire::text),list(i,16,GamesWire::text)));case 9->new ResultReady(uuid(i),i.readLong());case 10->new ClassWindow(opt(i,GamesWire::uuid));case 11->new ActionAccepted();case 12->new Group(new GamesLobby.GroupView(uuid(i),uuid(i),list(i,100,GamesWire::uuid),opt(i,GamesWire::uuid),opt(i,GamesWire::uuid),list(i,100,GamesWire::uuid),bool(i)));default->throw new IOException("Unknown response");}));}
    private static void intel(DataOutputStream o,ArenaIntel v)throws IOException{
        o.writeBoolean(v.jammed());o.writeBoolean(v.advanced());
        list(o,v.radar(),64,(w,p)->{w.writeDouble(p.x());w.writeDouble(p.z());});
        list(o,v.heartbeat(),64,(w,p)->{w.writeDouble(p.x());w.writeDouble(p.z());});
    }
    private static ArenaIntel intel(DataInputStream i)throws IOException{
        return new ArenaIntel(bool(i),bool(i),list(i,64,r->new GasZone.Position(r.readDouble(),r.readDouble())),
            list(i,64,r->new GasZone.Position(r.readDouble(),r.readDouble())));
    }
    private static void menu(DataOutputStream o,MilitaryMenus.Page p)throws IOException{o.writeLong(p.revision());en(o,p.section());text(o,p.title());text(o,p.subtitle());list(o,p.rows(),10,(w,r)->{text(w,r.label());text(w,r.detail());w.writeBoolean(r.enabled());opt(w,r.visual(),GamesWire::text);});opt(o,p.emblem(),GamesWire::text);}
    private static MilitaryMenus.Page menu(DataInputStream i)throws IOException{return new MilitaryMenus.Page(nonnegative(i.readLong()),en(i,MilitaryMenus.Section.class),text(i),text(i),list(i,10,r->new MilitaryMenus.Row(text(r),text(r),bool(r),opt(r,GamesWire::text))),opt(i,GamesWire::text));}
    private static long nonnegative(long n)throws IOException{if(n<0)throw new IOException("Negative number");return n;}
    private static void token(DataOutputStream o,UUID token,long rev)throws IOException{uuid(o,token);o.writeLong(nonnegative(rev));}
    private static void uuid(DataOutputStream o,UUID v)throws IOException{o.writeLong(v.getMostSignificantBits());o.writeLong(v.getLeastSignificantBits());}
    private static UUID uuid(DataInputStream i)throws IOException{return new UUID(i.readLong(),i.readLong());}
    private static void text(DataOutputStream o,String s)throws IOException{byte[] b=s.getBytes(StandardCharsets.UTF_8);if(b.length>512)throw new IOException("Text limit");o.writeShort(b.length);o.write(b);}
    private static String text(DataInputStream i)throws IOException{int n=i.readUnsignedShort();if(n>512)throw new IOException("Text limit");byte[] b=i.readNBytes(n);if(b.length!=n)throw new EOFException();return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString();}
    private static void en(DataOutputStream o,Enum<?> e)throws IOException{text(o,e.name());}
    private static <E extends Enum<E>>E en(DataInputStream i,Class<E> t)throws IOException{return Enum.valueOf(t,text(i));}
    private static boolean bool(DataInputStream i)throws IOException{int b=i.readUnsignedByte();if(b>1)throw new IOException("Boolean");return b==1;}
    private static <T>void list(DataOutputStream o,Collection<T> v,int max,Write<T> w)throws IOException{if(v.size()>max)throw new IOException("Collection limit");o.writeShort(v.size());for(T x:v)w.accept(o,x);}
    private static <T>List<T> list(DataInputStream i,int max,Read<T> r)throws IOException{int n=i.readUnsignedShort();if(n>max)throw new IOException("Collection limit");var a=new ArrayList<T>(n);for(int j=0;j<n;j++)a.add(r.get(i));return List.copyOf(a);}
    private static <T>void opt(DataOutputStream o,T v,Write<T> w)throws IOException{o.writeBoolean(v!=null);if(v!=null)w.accept(o,v);}
    private static <T>T opt(DataInputStream i,Read<T> r)throws IOException{return bool(i)?r.get(i):null;}
    private static <T>Set<T> unique(List<T> l)throws IOException{var s=Set.copyOf(l);if(s.size()!=l.size())throw new IOException("Duplicate value");return s;}
    private static void settings(DataOutputStream o,GamesLobby.Settings s)throws IOException{
        en(o,s.variant());en(o,s.preset());o.writeInt(s.fighters());o.writeInt(s.squadSize());en(o,s.difficulty());o.writeBoolean(s.fillBots());
        opt(o,s.rules(),(w,r)->{en(w,r.variant());w.writeInt(r.scoreLimit());w.writeInt(r.durationTicks());w.writeInt(r.maxHealth());w.writeBoolean(r.friendlyFire());w.writeInt(r.scoreIntervalTicks());});
        list(o,new TreeSet<>(s.allowedWeapons()),256,GamesWire::text);o.writeBoolean(s.perks());o.writeBoolean(s.equipment());o.writeBoolean(s.streaks());
    }
    private static GamesLobby.Settings settings(DataInputStream i)throws IOException{return new GamesLobby.Settings(en(i,MapRotation.Variant.class),en(i,GamesLobby.Preset.class),i.readInt(),i.readInt(),en(i,BotDifficulty.class),bool(i),opt(i,r->new ArenaMatch.Rules(en(r,ArenaMatch.Variant.class),r.readInt(),r.readInt(),r.readInt(),bool(r),r.readInt())),unique(list(i,256,GamesWire::text)),bool(i),bool(i),bool(i));}
    private static void lobby(DataOutputStream o,GamesLobby.View v)throws IOException{var d=v.draft();uuid(o,d.party());token(o,d.token(),d.revision());uuid(o,d.leader());list(o,d.members(),100,GamesWire::uuid);settings(o,d.settings());
        list(o,new TreeMap<>(d.sides()).entrySet(),100,(w,e)->{uuid(w,e.getKey());en(w,e.getValue());});o.writeBoolean(v.leader());o.writeBoolean(v.busy());list(o,v.compatibleMaps(),256,GamesWire::text);list(o,v.issues(),32,GamesWire::text);}
    private static GamesLobby.View lobby(DataInputStream i)throws IOException{UUID party=uuid(i),token=uuid(i);long rev=nonnegative(i.readLong());UUID leader=uuid(i);var members=list(i,100,GamesWire::uuid);unique(members);var s=settings(i);var sides=new HashMap<UUID,ArenaMatch.Side>();for(var e:list(i,100,r->Map.entry(uuid(r),en(r,ArenaMatch.Side.class))))if(sides.put(e.getKey(),e.getValue())!=null)throw new IOException("Duplicate side");if(!members.contains(leader)||!members.containsAll(sides.keySet()))throw new IOException("Roster");return new GamesLobby.View(new GamesLobby.Draft(party,token,rev,leader,members,s,sides),bool(i),bool(i),list(i,256,GamesWire::text),list(i,32,GamesWire::text));}
    private static void block(DataOutputStream o,ArenaDefinition.Block b)throws IOException{o.writeInt(b.x());o.writeInt(b.y());o.writeInt(b.z());}
    private static ArenaDefinition.Block block(DataInputStream i)throws IOException{return new ArenaDefinition.Block(i.readInt(),i.readInt(),i.readInt());}
    private static void tactical(DataOutputStream o,RoyaleTactics.View v)throws IOException{
        o.writeLong(v.tick());o.writeLong(v.radarTicks());
        list(o,v.pings(),100,(w,p)->{uuid(w,p.owner());en(w,p.kind());block(w,p.location());w.writeLong(p.expiresAt());});
        list(o,v.radar(),100,(w,r)->{uuid(w,r.enemy());w.writeDouble(r.position().x());w.writeDouble(r.position().z());});
    }
    private static RoyaleTactics.View tactical(DataInputStream i)throws IOException{
        long tick=nonnegative(i.readLong()),duration=nonnegative(i.readLong());
        var pings=list(i,100,r->new RoyaleTactics.Ping(uuid(r),en(r,RoyaleTactics.Kind.class),block(r),nonnegative(r.readLong())));
        var radar=list(i,100,r->new RoyaleTactics.Radar(uuid(r),new GasZone.Position(r.readDouble(),r.readDouble())));
        if(duration>600||duration==0&&!radar.isEmpty())throw new IOException("Radar state");
        return new RoyaleTactics.View(tick,pings,radar,duration);
    }
    private static void circle(DataOutputStream o,GasZone.Circle c)throws IOException{o.writeDouble(c.center().x());o.writeDouble(c.center().z());o.writeDouble(c.radius());}
    private static GasZone.Circle circle(DataInputStream i)throws IOException{return new GasZone.Circle(new GasZone.Position(i.readDouble(),i.readDouble()),i.readDouble());}
    private static void hud(DataOutputStream o,HudMatchViews.View v)throws IOException{
        en(o,v.mode());o.writeLong(v.tick());for(int n:new int[]{v.health(),v.maxHealth(),v.armor(),v.plates(),v.cash(),v.kills(),v.deaths(),v.blue(),v.red(),v.limit()})o.writeInt(n);o.writeBoolean(v.individual());o.writeInt(v.leaderKills());o.writeLong(v.remainingTicks());o.writeLong(v.respawnTicks());o.writeInt(v.alive());o.writeInt(v.teamsAlive());
        list(o,v.objectives(),5,(w,p)->{opt(w,p.owner(),GamesWire::en);opt(w,p.capturing(),GamesWire::en);w.writeDouble(p.progress());w.writeBoolean(p.contested());});
        list(o,v.allies(),100,(w,a)->{uuid(w,a.id());w.writeBoolean(a.bot());w.writeInt(a.health());w.writeInt(a.armor());w.writeInt(a.cash());w.writeBoolean(a.downed());});
        list(o,v.markers(),100,(w,m)->{uuid(w,m.id());w.writeDouble(m.x());w.writeDouble(m.z());w.writeBoolean(m.self());w.writeBoolean(m.downed());});
        opt(o,v.gas().orElse(null),(w,g)->{circle(w,g.current());circle(w,g.next());w.writeInt(g.phase());w.writeInt(g.ticksRemaining());w.writeBoolean(g.closing());w.writeInt(g.damagePerSecond());w.writeBoolean(g.closed());});
        opt(o,v.contract().orElse(null),(w,c)->{uuid(w,c.id());en(w,c.type());w.writeLong(c.expiresAt());w.writeInt(c.target());w.writeInt(c.progress());});
        opt(o,v.ammo().orElse(null),(w,a)->{text(w,a.gun());w.writeInt(a.loaded());w.writeInt(a.reserve());});
        list(o,new TreeMap<>(v.available()).entrySet(),KillstreakTracker.Bonus.values().length,(w,e)->{en(w,e.getKey());w.writeInt(e.getValue());});
        list(o,v.feed(),8,(w,f)->{w.writeLong(f.tick());uuid(w,f.attacker());uuid(w,f.victim());en(w,f.cause());opt(w,f.gun(),GamesWire::text);w.writeBoolean(f.headshot());});
        list(o,v.notices(),128,(w,n)->{uuid(w,n.actor());text(w,n.key());w.writeLong(n.xp());});
        list(o,v.scoreboard(),100,(w,r)->{uuid(w,r.id());w.writeBoolean(r.bot());w.writeInt(r.team());w.writeInt(r.kills());w.writeInt(r.deaths());w.writeInt(r.objectives());w.writeBoolean(r.present());});
    }
    private static HudMatchViews.View hud(DataInputStream i)throws IOException{
        var mode=en(i,GameCoordinator.Mode.class);long tick=nonnegative(i.readLong());int[] n=new int[10];for(int j=0;j<n.length;j++)n[j]=i.readInt();boolean individual=bool(i);int leader=i.readInt();long remaining=i.readLong(),respawn=i.readLong();int alive=i.readInt(),teams=i.readInt();
        var objectives=list(i,5,r->new DominationPoint.State(opt(r,x->en(x,DominationPoint.Team.class)),opt(r,x->en(x,DominationPoint.Team.class)),r.readDouble(),bool(r)));
        var allies=list(i,100,r->new HudMatchViews.Ally(uuid(r),bool(r),r.readInt(),r.readInt(),r.readInt(),bool(r)));
        var markers=list(i,100,r->new HudMatchViews.Marker(uuid(r),r.readDouble(),r.readDouble(),bool(r),bool(r)));
        var gas=opt(i,r->new GasZone.View(circle(r),circle(r),r.readInt(),r.readInt(),bool(r),r.readInt(),bool(r)));
        var contract=opt(i,r->new RoyaleMatch.Contract(uuid(r),en(r,RoyaleEconomy.ContractType.class),r.readLong(),r.readInt(),r.readInt()));
        var ammo=opt(i,r->new HudMatchViews.Ammo(text(r),r.readInt(),r.readInt()));
        var bonuses=new EnumMap<KillstreakTracker.Bonus,Integer>(KillstreakTracker.Bonus.class);for(var e:list(i,KillstreakTracker.Bonus.values().length,r->Map.entry(en(r,KillstreakTracker.Bonus.class),r.readInt())))if(bonuses.put(e.getKey(),e.getValue())!=null)throw new IOException("Duplicate bonus");
        var feed=list(i,8,r->new MilitaryCombatEvents.FeedEntry(r.readLong(),uuid(r),uuid(r),en(r,MilitaryCombatEvents.Cause.class),opt(r,GamesWire::text),bool(r)));
        var notices=list(i,128,r->new MilitaryCombatEvents.Notice(uuid(r),text(r),r.readLong()));
        var scoreboard=list(i,100,r->new HudMatchViews.ScoreRow(uuid(r),bool(r),r.readInt(),r.readInt(),r.readInt(),r.readInt(),bool(r)));
        return new HudMatchViews.View(mode,tick,n[0],n[1],n[2],n[3],n[4],n[5],n[6],n[7],n[8],n[9],individual,leader,remaining,respawn,alive,teams,objectives,allies,markers,Optional.ofNullable(gas),Optional.ofNullable(contract),Optional.ofNullable(ammo),bonuses,feed,notices,scoreboard);
    }
}
