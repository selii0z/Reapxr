package fr.reapxr.games.core;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import static fr.reapxr.games.core.GamesWire.*;
import static fr.reapxr.games.core.MapRotation.Variant.*;
public final class GamesNetworkTest {
    private static int checks;
    static void ok(boolean b){checks++;if(!b)throw new AssertionError("Network check "+checks);}
    interface Attempt{void run()throws Exception;}
    static void rejects(Class<? extends Throwable> type,Attempt a)throws Exception{checks++;try{a.run();}catch(Throwable e){if(type.isInstance(e))return;throw new AssertionError(e);}throw new AssertionError("Expected rejection");}
    static Response request(GamesNetwork net,GamesNetwork.Connection c,Request r,long tick)throws Exception{return decodeResponse(net.receive(c,encodeRequest(r),tick).orElseThrow()).message();}
    static void error(Response r,GamesWire.Error e){ok(r instanceof Rejected x&&x.error()==e);}
    private static void groupFlow()throws Exception{
        var a=UUID.randomUUID();var b=UUID.randomUUID();var c=UUID.randomUUID();var party=new PartyRegistry();
        var busy=new AtomicBoolean(false);
        var lobby=new GamesLobby(party,ArmoryCatalog.base(),()->new GamesLobby.Policy(EnumSet.allOf(GameCoordinator.Mode.class),100,100),
            List::of,p->true,()->!busy.get(),p->UUID.randomUUID());
        var net=new GamesNetwork(lobby,Optional::empty);var ca=net.attach(a);var cb=net.attach(b);var cc=net.attach(c);
        var solo=((Lobby)request(net,cb,new Open(),0)).view().draft();
        var av=((Group)request(net,ca,new GroupRequest(GroupAction.OPEN,null),0)).view();
        ok(av.candidates().contains(b)&&av.leader().equals(a));
        request(net,ca,new GroupRequest(GroupAction.INVITE,b),1);
        var bv=((Group)request(net,cb,new GroupRequest(GroupAction.OPEN,null),1)).view();
        ok(av.party().equals(bv.invitedParty())&&a.equals(bv.inviter()));
        error(request(net,cc,new GroupRequest(GroupAction.ACCEPT,av.party()),1),GamesWire.Error.STALE_OR_BUSY);
        bv=((Group)request(net,cb,new GroupRequest(GroupAction.ACCEPT,av.party()),2)).view();
        ok(bv.members().equals(List.of(a,b))&&bv.invitedParty()==null);
        error(request(net,cb,new Configure(solo.token(),solo.revision(),GamesLobby.Settings.quick(BR)),2),GamesWire.Error.STALE_OR_BUSY);
        error(request(net,cb,new GroupRequest(GroupAction.KICK,a),2),GamesWire.Error.FORBIDDEN);
        busy.set(true);error(request(net,cb,new GroupRequest(GroupAction.LEAVE,null),3),GamesWire.Error.STALE_OR_BUSY);busy.set(false);
        av=((Group)request(net,ca,new GroupRequest(GroupAction.KICK,b),3)).view();ok(av.members().equals(List.of(a)));
        request(net,ca,new GroupRequest(GroupAction.INVITE,b),4);
        request(net,cb,new GroupRequest(GroupAction.DECLINE,av.party()),4);
        error(request(net,cb,new GroupRequest(GroupAction.ACCEPT,av.party()),5),GamesWire.Error.STALE_OR_BUSY);
        request(net,ca,new GroupRequest(GroupAction.INVITE,b),6);
        error(request(net,cb,new GroupRequest(GroupAction.ACCEPT,av.party()),1206),GamesWire.Error.STALE_OR_BUSY);
    }
    public static void main(String[] args)throws Exception{
        groupFlow();
        UUID a=UUID.randomUUID(),b=UUID.randomUUID(),outsider=UUID.randomUUID(),bot=UUID.randomUUID(),token=UUID.randomUUID();
        var rules=ArenaMatch.Rules.standard(ArenaMatch.Variant.TEAM);
        var custom=new GamesLobby.Settings(TEAM,GamesLobby.Preset.CUSTOM,8,0,BotDifficulty.ELITE,true,rules,Set.of("tacz:m4a1"),false,true,false);
        for(Request r:List.of(new Open(),new Configure(token,9,custom),new ChooseSide(token,3,ArenaMatch.Side.BLUE),new Launch(token,6),new Launch(token,7,"terminal"),new Configure(token,0,GamesLobby.Settings.quick(BR)))){
            byte[] p=encodeRequest(r);ok(decodeRequest(p).equals(r));
            for(int len=0;len<p.length;len++){byte[] truncated=Arrays.copyOf(p,len);rejects(IOException.class,()->decodeRequest(truncated));}
            rejects(IOException.class,()->decodeRequest(Arrays.copyOf(p,p.length+1)));rejects(IOException.class,()->decodeResponse(p));
        }
        byte[] open=encodeRequest(new Open());byte[] wrong=open.clone();wrong[4]=99;rejects(IOException.class,()->decodeRequest(wrong));wrong[4]=1;wrong[6]=99;rejects(IOException.class,()->decodeRequest(wrong));rejects(IOException.class,()->decodeRequest(new byte[MAX_REQUEST+1]));
        var party=new PartyRegistry();var cat=ArmoryCatalog.base();var coord=new GameCoordinator();var calls=new AtomicInteger();var selectedMap=new AtomicReference<String>();
        var lobby=new GamesLobby(party,cat,()->new GamesLobby.Policy(EnumSet.allOf(GameCoordinator.Mode.class),100,100),()->List.of(new MapRotation.Arena("terminal",Set.of(TEAM,DOMINATION),2,64,true)),id->true,()->coord.active().isEmpty(),plan->{calls.incrementAndGet();selectedMap.set(plan.mapId());return coord.reserve(plan.settings().mode(),plan.humans()).id();});
        var net=new GamesNetwork(lobby,coord::active);var ca=net.attach(a);var cb=net.attach(b);var co=net.attach(outsider);var client=new GamesNetwork.ClientState();
        byte[] first=net.receive(ca,open,0).orElseThrow();ok(client.accept(first));ok(!client.accept(first));var initial=client.lobby().orElseThrow();ok(initial.draft().leader().equals(a));ok(!initial.canLaunch());
        party.invite(a,b,0,100);party.accept(b,initial.draft().party(),1,64);var joined=((Lobby)request(net,cb,new Open(),1)).view();ok(!joined.leader());
        error(request(net,cb,new Configure(joined.draft().token(),joined.draft().revision(),GamesLobby.Settings.quick(DOMINATION)),1),GamesWire.Error.FORBIDDEN);
        error(request(net,co,new Launch(joined.draft().token(),joined.draft().revision()),1),GamesWire.Error.FORBIDDEN);
        error(request(net,ca,new ChooseSide(initial.draft().token(),initial.draft().revision(),ArenaMatch.Side.BLUE),1),GamesWire.Error.STALE_OR_BUSY);
        var dom=((Lobby)request(net,ca,new Configure(joined.draft().token(),joined.draft().revision(),GamesLobby.Settings.quick(DOMINATION)),1)).view();
        var blue=((Lobby)request(net,ca,new ChooseSide(dom.draft().token(),dom.draft().revision(),ArenaMatch.Side.BLUE),1)).view();
        var ready=((Lobby)request(net,cb,new ChooseSide(blue.draft().token(),blue.draft().revision(),ArenaMatch.Side.BLUE),1)).view();
        error(request(net,cb,new Launch(ready.draft().token(),ready.draft().revision()),1),GamesWire.Error.FORBIDDEN);
        error(request(net,ca,new Launch(ready.draft().token(),ready.draft().revision(),"missing"),1),GamesWire.Error.STALE_OR_BUSY);ok(calls.get()==0);
        byte[] start=net.receive(ca,encodeRequest(new Launch(ready.draft().token(),ready.draft().revision(),"terminal")),1).orElseThrow();ok(client.accept(start));UUID id=client.started().orElseThrow();ok(calls.get()==1);ok("terminal".equals(selectedMap.get()));ok(client.lobby().isEmpty());
        error(request(net,ca,new Launch(ready.draft().token(),ready.draft().revision()),1),GamesWire.Error.STALE_OR_BUSY);ok(calls.get()==1);
        coord.advance(id,GameCoordinator.Phase.INTRO);coord.advance(id,GameCoordinator.Phase.RUNNING);
        Path dir=Files.createTempDirectory("fo-net");try(var store=new MilitaryProfileStore(dir)){
            var svc=new MilitaryProgressService(store,cat,l->100000,WeaponProgress::proposedCurve);var date=LocalDate.of(2026,11,26);long seq=store.allocateMatch();for(UUID p:List.of(a,b)){svc.loadOrCreate(p,date,42);svc.start(p,seq,id,MilitaryChallenges.Mode.DOMINATION,"terminal",true,date);}
            var events=new MilitaryCombatEvents(seq,id,MilitaryChallenges.Mode.DOMINATION,false,BotDifficulty.NORMAL,cat,svc,List.of(HudViewsTest.f(a,false,0),HudViewsTest.f(b,false,0),HudViewsTest.f(bot,true,1)));
            var m=new ArenaMatch(ArenaMatch.Rules.standard(ArenaMatch.Variant.DOMINATION),List.of(new ArenaMatch.Fighter(a,ArenaMatch.Side.BLUE,false),new ArenaMatch.Fighter(b,ArenaMatch.Side.BLUE,false),new ArenaMatch.Fighter(bot,ArenaMatch.Side.RED,true)));m.start();
            var positions=Map.of(a,new GasZone.Position(1,1),b,new GasZone.Position(5,5),bot,new GasZone.Position(9,9));var ammo=new HudMatchViews.Ammo("tacz:m4a1",20,80);var notices=List.of(new MilitaryCombatEvents.Notice(a,"capture",200),new MilitaryCombatEvents.Notice(b,"private",50));
            byte[] hud=net.arenaHud(ca,id,m,events,positions,ammo,notices);var expected=HudMatchViews.arena(m,events,a,positions,ammo,notices);ok(((Hud)decodeResponse(hud).message()).view().equals(expected));ok(client.accept(hud));ok(client.hud().orElseThrow().view().markers().stream().noneMatch(p->p.id().equals(bot)));ok(client.hud().orElseThrow().view().notices().size()==1);ok(client.hud().orElseThrow().view().notices().getFirst().actor().equals(a));
            var intel=new ArenaIntel(false,true,List.of(positions.get(bot)),List.of(positions.get(bot)));
            var intelPacket=new Envelope(43,new Hud(id,expected,CombatFeedback.Status.NONE,intel));
            ok(decodeResponse(encodeResponse(intelPacket)).equals(intelPacket));
            ok(intelPacket.message() instanceof Hud hh && hh.view().markers().stream().noneMatch(p->p.id().equals(bot)));
            var staleVersion=encodeResponse(intelPacket);staleVersion[4]=11;
            rejects(IOException.class,()->decodeResponse(staleVersion));
            rejects(IllegalArgumentException.class,()->new ArenaIntel(true,false,List.of(positions.get(bot)),List.of()));
            rejects(IllegalArgumentException.class,()->new ArenaIntel(true,true,List.of(),List.of()));
            rejects(IllegalArgumentException.class,()->new ArenaIntel(false,false,Collections.nCopies(65,positions.get(bot)),List.of()));
            rejects(IllegalArgumentException.class,()->new ArenaIntel(false,false,List.of(),Collections.nCopies(65,positions.get(bot))));
            var unknown=UUID.randomUUID();
            ok(ArenaIntel.project(Set.of(bot,unknown),positions).equals(List.of(positions.get(bot))));
            ok(ArenaIntel.project(Set.of(),positions).isEmpty());
            var far=new HashMap<>(positions);far.put(bot,new GasZone.Position(33,1));far.put(unknown,new GasZone.Position(2,2));
            ok(ArenaIntel.nearby(a,far,Set.of(a,b,bot)).equals(Set.of(b,bot)));
            far.put(bot,new GasZone.Position(33.01,1));ok(ArenaIntel.nearby(a,far,Set.of(a,b,bot)).equals(Set.of(b)));
            ok(ArenaIntel.nearby(unknown,positions,Set.of(bot)).isEmpty());
            var scan=new ArenaIntel.Scan(2,40,List.of(positions.get(bot)));
            ok(scan.view(2,39).size()==1);ok(scan.view(2,40).isEmpty());ok(scan.view(3,10).isEmpty());
            rejects(SecurityException.class,()->net.arenaHud(co,id,m,events,positions,ammo,notices));rejects(SecurityException.class,()->net.arenaHud(ca,UUID.randomUUID(),m,events,positions,ammo,notices));
            byte[] clear=net.clearHud(ca);ok(client.accept(clear));ok(client.hud().isEmpty());ok(!client.accept(hud));ok(client.hud().isEmpty());
            // Optional BR data, feed and all HUD fields survive encoding without Java serialization.
            var circle=new GasZone.Circle(new GasZone.Position(2,3),200);var gas=new GasZone.View(circle,circle,2,100,true,3);var contract=new RoyaleMatch.Contract(UUID.randomUUID(),RoyaleEconomy.ContractType.RECON,200,3,2);
            var bv=new HudMatchViews.View(GameCoordinator.Mode.BATTLE_ROYALE,100,90,100,100,3,4000,2,1,0,0,0,false,0,200,0,16,8,List.of(),expected.allies(),expected.markers(),Optional.of(gas),Optional.of(contract),Optional.of(ammo),Map.of(KillstreakTracker.Bonus.RECON,1),List.of(new MilitaryCombatEvents.FeedEntry(99,a,bot,MilitaryCombatEvents.Cause.EQUIPMENT,null,false)),expected.notices(),expected.scoreboard());
            rejects(IllegalArgumentException.class,()->new Hud(id,bv,CombatFeedback.Status.NONE,intel));
            var e=new Envelope(42,new Hud(id,bv));ok(decodeResponse(encodeResponse(e)).equals(e));rejects(IOException.class,()->decodeRequest(encodeResponse(e)));rejects(IOException.class,()->decodeResponse(Arrays.copyOf(encodeResponse(e),encodeResponse(e).length-1)));
        }finally{try(var files=Files.walk(dir)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        for(int i=0;i<8;i++)ok(net.receive(co,open,40).isPresent());error(request(net,co,new Open(),40),GamesWire.Error.RATE_LIMIT);ok(net.receive(co,open,40).isEmpty());ok(net.receive(co,open,60).isPresent());
        error(decodeResponse(net.receive(co,new byte[]{1,2,3},60).orElseThrow()).message(),GamesWire.Error.MALFORMED);rejects(IllegalArgumentException.class,()->net.receive(co,open,59));
        var newCo=net.attach(outsider);rejects(SecurityException.class,()->net.receive(co,open,61));net.detach(co);ok(net.receive(newCo,open,61).isPresent());net.detach(newCo);rejects(SecurityException.class,()->net.receive(newCo,open,61));
        var threadError=new AtomicReference<Throwable>();Thread t=new Thread(()->{try{net.receive(ca,open,80);}catch(Throwable e){threadError.set(e);}});t.start();t.join();ok(threadError.get() instanceof IllegalStateException);
        System.out.println("PASS: "+checks+" checks (bounded protocol, authenticated lobby, replay, rate limits and private HUD)");
    }
}
