package fr.reapxr.games.core;

import java.io.IOException;
import java.util.*;
import java.util.function.Supplier;
import static fr.reapxr.games.core.GamesWire.*;

/** Server-thread endpoint. The transport must authenticate the player, enqueue on the server
 * thread, bound queued messages per connection and call detach on logout. No game events are
 * accepted from the wire. All HUD data must originate from the live server-owned models. */
public final class GamesNetwork {
    private final Thread owner=Thread.currentThread();
    private final GamesLobby lobby;
    private final MilitaryMatchController controller;
    private final MilitaryMenus menus;
    private final ArenaEditorMenus editor;
    private final Supplier<Optional<GameCoordinator.Session>> active;
    private final Map<UUID,Connection> connections=new HashMap<>();
    public static final int REQUESTS_PER_WINDOW=8, WINDOW_TICKS=20;
    public static final class Connection {
        private final UUID sender;
        private long sequence,windowStart=-1,lastTick=-1;
        private int requests;
        private boolean warned,hudActive;private UUID observedMatch,classWindow;
        private MilitaryMenus.Session menu;
        private final ArrayDeque<Hud> actionHud=new ArrayDeque<>();
        private Connection(UUID sender){this.sender=sender;}
        public UUID sender(){return sender;}
    }
    public GamesNetwork(GamesLobby lobby,Supplier<Optional<GameCoordinator.Session>> active){this(lobby,active,null);}
    public GamesNetwork(GamesLobby lobby,Supplier<Optional<GameCoordinator.Session>> active,MilitaryMatchController controller){this(lobby,active,controller,null);}
    public GamesNetwork(GamesLobby lobby,Supplier<Optional<GameCoordinator.Session>> active,MilitaryMatchController controller,ArenaEditorMenus editor){this.editor=editor;this.lobby=Objects.requireNonNull(lobby);this.active=Objects.requireNonNull(active);this.controller=controller;this.menus=controller==null?null:controller.menus();}
    private void thread(){if(Thread.currentThread()!=owner)throw new IllegalStateException("Not server thread");}
    /** Only the authenticated native login/handshake may attach. Replaces old connection. */
    public Connection attach(UUID sender){thread();var c=new Connection(Objects.requireNonNull(sender));if(menus!=null)c.menu=menus.connect(sender);if(connections.put(sender,c)!=null&&editor!=null)editor.disconnect(sender);return c;}
    public void detach(Connection c){thread();if(connections.remove(c.sender,c)&&editor!=null)editor.disconnect(c.sender);}
    private void require(Connection c){thread();if(connections.get(c.sender)!=c)throw new SecurityException("Expired connection");}
    private byte[] packet(Connection c,Response r)throws IOException{long seq=Math.incrementExact(c.sequence);byte[] data=GamesWire.encodeResponse(new Envelope(seq,r));c.sequence=seq;return data;}
    /** Returns no response after the first rate-limit warning in a window, limiting amplification.
     * Tick is supplied by the server, not by the incoming packet. */
    public Optional<byte[]> receive(Connection c,byte[] payload,long serverTick)throws IOException{
        require(c);if(serverTick<0||serverTick<c.lastTick)throw new IllegalArgumentException("Server tick");c.lastTick=serverTick;
        if(c.windowStart<0||serverTick-c.windowStart>=WINDOW_TICKS){c.windowStart=serverTick;c.requests=0;c.warned=false;}
        if(c.requests>=REQUESTS_PER_WINDOW){if(c.warned)return Optional.empty();c.warned=true;return Optional.of(packet(c,new Rejected(GamesWire.Error.RATE_LIMIT)));}c.requests++;
        Request request;try{request=GamesWire.decodeRequest(payload);}catch(IOException e){return Optional.of(packet(c,new Rejected(GamesWire.Error.MALFORMED)));}
        Response response;
        try{response=switch(request){case Open ignored->new Lobby(lobby.open(c.sender));case GroupRequest g->new Group(lobby.group(c.sender,g.action(),g.target(),serverTick,Set.copyOf(connections.keySet())));case Configure a->new Lobby(lobby.configure(c.sender,a.token(),a.revision(),a.settings()));case ChooseSide a->new Lobby(lobby.chooseSide(c.sender,a.token(),a.revision(),a.side()));case Launch a->new Started(lobby.launch(c.sender,a.token(),a.revision(),a.mapId()));case Ping p->{session(c,p.session(),GameCoordinator.Mode.BATTLE_ROYALE);if(controller==null||!controller.royalePing(p.session(),c.sender,p.kind(),p.location()))yield new Rejected(GamesWire.Error.FORBIDDEN);yield new Tactical(p.session(),controller.royaleTactics(p.session(),c.sender).orElseThrow());}case MenuOpen m->{if(c.menu==null)yield new Rejected(GamesWire.Error.UNAVAILABLE);yield new Menu(c.menu.open(m.section()));}case MenuClick m->{if(c.menu==null)yield new Rejected(GamesWire.Error.UNAVAILABLE);yield new Menu(c.menu.click(m.revision(),m.row()));}case ReportOpen a->{if(c.menu==null)yield new Rejected(GamesWire.Error.UNAVAILABLE);yield new Menu(c.menu.report(a.sequence()));}case ArenaAction a->{if(controller==null)yield new Rejected(GamesWire.Error.UNAVAILABLE);if(c.actionHud.stream().noneMatch(h->h.session().equals(a.session())&&h.view().tick()==a.tick()&&h.view().deaths()==a.deaths()&&h.view().health()>0)||!controller.arenaAction(c.sender,a))yield new Rejected(GamesWire.Error.FORBIDDEN);yield new ActionAccepted();}case EditorRequest a->{if(editor==null)yield new Rejected(GamesWire.Error.UNAVAILABLE);yield new Editor(editor.handle(c.sender,a));}};}
        catch(SecurityException e){response=new Rejected(GamesWire.Error.FORBIDDEN);}
        catch(IllegalArgumentException e){response=new Rejected(GamesWire.Error.INVALID_SETTINGS);}
        catch(IllegalStateException|NoSuchElementException e){response=new Rejected(GamesWire.Error.STALE_OR_BUSY);}
        catch(IOException e){response=new Rejected(GamesWire.Error.UNAVAILABLE);}
        return Optional.of(packet(c,response));
    }
    private void session(Connection c,UUID id,GameCoordinator.Mode mode){require(c);var s=active.get().orElseThrow(()->new IllegalStateException("No game"));if(!s.id().equals(id)||s.mode()!=mode||s.phase()!=GameCoordinator.Phase.RUNNING||!s.players().contains(c.sender))throw new SecurityException("Not a participant in current session");}
    public byte[] arenaHud(Connection c,UUID id,ArenaMatch match,MilitaryCombatEvents events,Map<UUID,GasZone.Position> positions,HudMatchViews.Ammo ammo,List<MilitaryCombatEvents.Notice> freshNotices)throws IOException{
        var mode=match.rules().objectives()>0?GameCoordinator.Mode.DOMINATION:GameCoordinator.Mode.MATCH_A_MORT;session(c,id,mode);if(!events.sessionId().equals(id))throw new SecurityException("Wrong event session");
        return packet(c,new Hud(id,HudMatchViews.arena(match,events,c.sender,positions,ammo,freshNotices)));
    }
    public byte[] royaleHud(Connection c,UUID id,RoyaleMatch match,MilitaryCombatEvents events,Map<UUID,GasZone.Position> positions,HudMatchViews.Ammo ammo,List<MilitaryCombatEvents.Notice> freshNotices)throws IOException{
        session(c,id,GameCoordinator.Mode.BATTLE_ROYALE);if(!events.sessionId().equals(id))throw new SecurityException("Wrong event session");
        return packet(c,new Hud(id,HudMatchViews.royale(match,events,c.sender,positions,ammo,freshNotices)));
    }
    public byte[] royaleTactical(Connection c,UUID id)throws IOException{
        session(c,id,GameCoordinator.Mode.BATTLE_ROYALE);
        if(controller==null)throw new IllegalStateException("No controller");
        return packet(c,new Tactical(id,controller.royaleTactics(id,c.sender).orElseThrow()));
    }
    public byte[] clearHud(Connection c)throws IOException{require(c);c.classWindow=null;c.actionHud.clear();return packet(c,new ClearHud());}
    /** Periodic push from the controller, never from a client supplied roster. */
    public List<byte[]> liveHud(Connection c)throws IOException{
        require(c);if(controller==null)return List.of();var match=active.get();
        if(match.isPresent()&&match.orElseThrow().players().contains(c.sender))c.observedMatch=match.orElseThrow().id();
        var hud=controller.hud(c.sender);var window=controller.classWindow(c.sender).orElse(null);
        if(hud.isEmpty()){
            var packets=new ArrayList<byte[]>();if(c.hudActive){c.hudActive=false;packets.add(clearHud(c));}
            updateClassWindow(c,window,packets);
            if(match.isEmpty()&&c.observedMatch!=null){var result=controller.completedResult(c.sender,c.observedMatch);if(result.isPresent())packets.add(packet(c,result.orElseThrow()));c.observedMatch=null;}
            return List.copyOf(packets);
        }
        var h=hud.orElseThrow();session(c,h.session(),h.view().mode());
        var packets=new ArrayList<byte[]>();packets.add(packet(c,h));c.hudActive=true;
        if(h.view().mode()==GameCoordinator.Mode.DOMINATION||h.view().mode()==GameCoordinator.Mode.MATCH_A_MORT){if(!c.actionHud.isEmpty()&&!c.actionHud.getLast().session().equals(h.session()))c.actionHud.clear();if(c.actionHud.size()==5)c.actionHud.removeFirst();c.actionHud.addLast(h);}else c.actionHud.clear();
        if(h.view().mode()==GameCoordinator.Mode.BATTLE_ROYALE)packets.add(royaleTactical(c,h.session()));
        updateClassWindow(c,window,packets);return List.copyOf(packets);
    }
    private void updateClassWindow(Connection c,UUID window,List<byte[]> packets)throws IOException{
        if(!Objects.equals(c.classWindow,window)){packets.add(packet(c,new ClassWindow(window)));c.classWindow=window;}
    }
    /** One instance per authenticated client connection. Native dispatch must preserve transport
     * order and discard queued packets from old connections. No persistent server data here. */
    public static final class ClientState {
        private long lastSequence,editorSequence,errorSequence,lobbySequence,menuSequence;
        private GamesLobby.View lobby;
        private GamesLobby.GroupView group;private long groupSequence;
        private Hud hud;
        private Tactical tactical;
        private MilitaryMenus.Page menu;private ResultReady result;
        private ArenaEditorMenus.View editor;
        private UUID started,classWindow;
        private GamesWire.Error error;
        public boolean accept(byte[] bytes)throws IOException{Envelope e=GamesWire.decodeResponse(bytes);if(e.sequence()<=lastSequence)return false;lastSequence=e.sequence();switch(e.message()){
            case Menu m->{menu=m.page();menuSequence=e.sequence();error=null;}
            case ResultReady r->{result=r;}
            case ClassWindow w->{classWindow=w.session();}
            case Editor a->{editor=a.view();editorSequence=e.sequence();error=null;}
            case Lobby l->{lobby=l.view();lobbySequence=e.sequence();error=null;}
            case Group g->{group=g.view();groupSequence=e.sequence();lobby=null;error=null;}
            case Started s->{started=s.session();lobby=null;hud=null;tactical=null;error=null;}
            case ActionAccepted ignored->{error=null;}
            case Rejected r->{error=r.error();errorSequence=e.sequence();}
            case Hud h->{if(hud!=null&&!hud.session().equals(h.session()))tactical=null;hud=h;started=h.session();}
            case ClearHud ignored->{hud=null;tactical=null;started=null;classWindow=null;}
            case Tactical t->{if(started==null||started.equals(t.session()))tactical=t;}
        }return true;}
        public Optional<ArenaEditorMenus.View> editor(){return Optional.ofNullable(editor);}
        public long sequence(){return lastSequence;}
        public long editorSequence(){return editorSequence;}
        public long lobbySequence(){return lobbySequence;}
        public long errorSequence(){return errorSequence;}
        public Optional<UUID> classWindow(){return Optional.ofNullable(classWindow);}
        public long menuSequence(){return menuSequence;}
        public Optional<ResultReady> takeResult(){var r=result;result=null;return Optional.ofNullable(r);}
        public Optional<MilitaryMenus.Page> menu(){return Optional.ofNullable(menu);}
        public Optional<GamesLobby.GroupView> group(){return Optional.ofNullable(group);}
        public long groupSequence(){return groupSequence;}
        public Optional<GamesLobby.View> lobby(){return Optional.ofNullable(lobby);}
        public Optional<Tactical> tactical(){return Optional.ofNullable(tactical);}
        public Optional<Hud> hud(){return Optional.ofNullable(hud);}
        public Optional<UUID> started(){return Optional.ofNullable(started);}
        public Optional<GamesWire.Error> error(){return Optional.ofNullable(error);}
    }
}
