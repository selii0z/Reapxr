package fr.reapxr.games.core;
import java.util.*;
import java.io.IOException;
import java.util.concurrent.atomic.*;
import static fr.reapxr.games.core.MapRotation.Variant.*;
import static fr.reapxr.games.core.GamesLobby.*;
import static fr.reapxr.games.core.ArenaMatch.Side.*;
public final class GamesLobbyTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    interface Attempt{void run()throws Exception;}
    static void rejects(Attempt a,Class<? extends Throwable> type)throws Exception{try{a.run();}catch(Exception e){if(!type.isInstance(e))throw new AssertionError("expected "+type,e);checks++;return;}throw new AssertionError("expected "+type);}
    static Settings custom(MapRotation.Variant v,int n,int squad,boolean fill){var q=Settings.quick(v);return new Settings(v,Preset.CUSTOM,n,squad,BotDifficulty.ELITE,fill,q.rules(),Set.of(),true,true,true);}
    private static void selectedMapAndGroupRevision()throws Exception{
        UUID a=UUID.randomUUID(),b=UUID.randomUUID();var parties=new PartyRegistry();
        var last=new AtomicReference<Plan>();var calls=new AtomicInteger();
        var maps=new AtomicReference<>(List.of(new MapRotation.Arena("one",Set.of(TEAM),2,64,true),new MapRotation.Arena("two",Set.of(TEAM),2,64,true),new MapRotation.Arena("br",Set.of(BR),16,100,true)));
        var lobby=new GamesLobby(parties,ArmoryCatalog.base(),()->new Policy(EnumSet.allOf(GameCoordinator.Mode.class),100,100),maps::get,p->true,()->true,plan->{last.set(plan);calls.incrementAndGet();return UUID.randomUUID();});
        var party=parties.create(a);parties.invite(a,b,0,100);parties.accept(b,party.id(),1,4);
        var initial=lobby.open(a).draft();var blue=lobby.chooseSide(a,initial.token(),initial.revision(),BLUE).draft();var ready=lobby.chooseSide(b,blue.token(),blue.revision(),RED).draft();
        rejects(()->lobby.launch(b,ready.token(),ready.revision(),"two"),SecurityException.class);
        rejects(()->lobby.launch(a,ready.token(),ready.revision(),"../two"),IllegalArgumentException.class);
        rejects(()->lobby.launch(a,ready.token(),ready.revision(),"br"),IllegalStateException.class);
        var prior=maps.get();maps.set(List.of(prior.getFirst()));rejects(()->lobby.launch(a,ready.token(),ready.revision(),"two"),IllegalStateException.class);maps.set(prior);check(calls.get()==0);
        parties.leave(b);parties.invite(a,b,2,100);parties.accept(b,party.id(),3,4);
        rejects(()->lobby.launch(a,ready.token(),ready.revision(),"two"),IllegalStateException.class);
        var fresh=lobby.open(a);check(fresh.draft().members().equals(ready.members()));check(fresh.draft().revision()>ready.revision());check(fresh.draft().sides().isEmpty());check(!fresh.canLaunch());
        var first=lobby.chooseSide(a,fresh.draft().token(),fresh.draft().revision(),BLUE).draft();var second=lobby.chooseSide(b,first.token(),first.revision(),RED).draft();
        lobby.launch(a,second.token(),second.revision(),"two");check(calls.get()==1);check(last.get().mapId().equals("two"));check(last.get().humans().equals(Set.of(a,b)));
        rejects(()->lobby.launch(a,second.token(),second.revision(),"two"),IllegalStateException.class);check(calls.get()==1);
        var current=lobby.open(a).draft();lobby.launch(a,current.token(),current.revision());check(last.get().mapId()==null);check(calls.get()==2);
    }
    public static void main(String[] args)throws Exception{
        selectedMapAndGroupRevision();
        for(int squad=1;squad<=4;squad++){
            var settings=Settings.royale60(squad);
            check(settings.variant()==BR&&settings.fighters()==60&&settings.squadSize()==squad&&settings.fillBots());
            check(settings.equals(GamesWire.decodeRequest(GamesWire.encodeRequest(new GamesWire.Configure(UUID.randomUUID(),0,settings))) instanceof GamesWire.Configure c?c.settings():null));
        }
        rejects(()->Settings.royale60(0),IllegalArgumentException.class);
        rejects(()->Settings.royale60(5),IllegalArgumentException.class);
        var a=UUID.randomUUID();var b=UUID.randomUUID();var c=UUID.randomUUID();var outsiders=UUID.randomUUID();var online=new HashSet<>(Set.of(a,b,c,outsiders));
        var parties=new PartyRegistry();var available=new AtomicBoolean(true);var fail=new AtomicBoolean(false);var last=new AtomicReference<Plan>();var launched=new AtomicInteger();
        var policy=new AtomicReference<>(new Policy(EnumSet.allOf(GameCoordinator.Mode.class),100,100));
        var maps=new AtomicReference<>(List.of(new MapRotation.Arena("test",Set.of(TEAM,INDIVIDUAL,DOMINATION,GRANDE_DOMINATION),2,64,true),new MapRotation.Arena("br",Set.of(BR),16,100,true),new MapRotation.Arena("missing",Set.of(TEAM),2,64,false)));
        var lobby=new GamesLobby(parties,ArmoryCatalog.base(),policy::get,maps::get,online::contains,available::get,plan->{if(fail.get())throw new IOException("Native launch failed");last.set(plan);launched.incrementAndGet();available.set(false);return UUID.randomUUID();});
        var initial=lobby.open(a);check(initial.leader());check(!initial.canLaunch());check(initial.compatibleMaps().equals(List.of("test")));check(initial.draft().members().equals(List.of(a)));
        var p=parties.of(a).orElseThrow();parties.invite(a,b,0,100);parties.accept(b,p.id(),1,64);var joined=lobby.open(b);check(!joined.leader());check(joined.draft().members().size()==2);check(joined.draft().revision()>initial.draft().revision());
        rejects(()->lobby.configure(a,initial.draft().token(),initial.draft().revision(),Settings.quick(TEAM)),IllegalStateException.class);
        rejects(()->lobby.configure(b,joined.draft().token(),joined.draft().revision(),Settings.quick(TEAM)),SecurityException.class);
        rejects(()->lobby.launch(b,joined.draft().token(),joined.draft().revision()),SecurityException.class);
        rejects(()->lobby.launch(outsiders,joined.draft().token(),joined.draft().revision()),SecurityException.class);
        var aSide=lobby.chooseSide(a,joined.draft().token(),joined.draft().revision(),BLUE);check(!aSide.canLaunch());
        var bSide=lobby.chooseSide(b,aSide.draft().token(),aSide.draft().revision(),BLUE);var ready=lobby.open(a);check(ready.canLaunch());check(!bSide.canLaunch());
        check(ready.draft().sides().size()==2);lobby.launch(a,ready.draft().token(),ready.draft().revision());check(launched.get()==1);check(last.get().arena().size()==12);check(last.get().arena().stream().filter(ArenaMatch.Fighter::bot).count()==10);check(last.get().arena().stream().filter(f->f.side()==BLUE).count()==6);check(last.get().progressionEligible());check(lobby.open(a).busy());
        rejects(()->lobby.launch(a,ready.draft().token(),ready.draft().revision()),IllegalStateException.class);var busy=lobby.open(a);rejects(()->lobby.launch(a,busy.draft().token(),busy.draft().revision()),IllegalStateException.class);check(launched.get()==1);
        available.set(true);var v=lobby.open(a);var odd=custom(TEAM,7,0,true);rejects(()->lobby.configure(a,v.draft().token(),v.draft().revision(),odd),IllegalArgumentException.class);
        var noBots=lobby.configure(a,v.draft().token(),v.draft().revision(),custom(TEAM,6,0,false));check(!noBots.canLaunch());check(noBots.issues().contains("Places libres sans bots"));
        var v2=lobby.configure(a,noBots.draft().token(),noBots.draft().revision(),custom(DOMINATION,32,0,true));check(v2.draft().sides().isEmpty());
        var invalid=custom(DOMINATION,34,0,true);rejects(()->lobby.configure(a,v2.draft().token(),v2.draft().revision(),invalid),IllegalArgumentException.class);
        var v3=lobby.configure(a,v2.draft().token(),v2.draft().revision(),custom(BR,16,3,true));check(v3.canLaunch());
        policy.set(new Policy(Set.of(GameCoordinator.Mode.BATTLE_ROYALE),100,13));check(!lobby.open(a).canLaunch());policy.set(new Policy(Set.of(GameCoordinator.Mode.BATTLE_ROYALE),100,100));
        online.remove(b);check(!lobby.open(a).canLaunch());online.add(b);var prior=maps.get();maps.set(List.of());check(!lobby.open(a).canLaunch());maps.set(prior);check(lobby.open(a).canLaunch());
        fail.set(true);rejects(()->lobby.launch(a,v3.draft().token(),v3.draft().revision()),IOException.class);rejects(()->lobby.launch(a,v3.draft().token(),v3.draft().revision()),IllegalStateException.class);fail.set(false);var br=lobby.open(a);lobby.launch(a,br.draft().token(),br.draft().revision());check(last.get().royale().size()==16);check(last.get().royale().stream().filter(f->!f.bot()).allMatch(f->f.team()==0));check(last.get().royale().stream().map(RoyaleMatch.Fighter::id).distinct().count()==16);check(last.get().royale().getLast().team()==5);check(last.get().progressionEligible());
        available.set(true);policy.set(new Policy(EnumSet.allOf(GameCoordinator.Mode.class),100,100));
        check(Settings.quick(BR).fighters()==60);
        var pre60=lobby.open(a).draft();
        var sixty=lobby.configure(a,pre60.token(),pre60.revision(),Settings.quick(BR));
        check(sixty.canLaunch());lobby.launch(a,sixty.draft().token(),sixty.draft().revision());
        check(last.get().royale().size()==60);check(last.get().royale().stream().filter(RoyaleMatch.Fighter::bot).count()==58);
        check(last.get().royale().stream().map(RoyaleMatch.Fighter::team).distinct().count()==15);
        available.set(true);var duoBase=lobby.open(a).draft();
        var solo=lobby.configure(a,duoBase.token(),duoBase.revision(),Settings.royale60(1));check(!solo.canLaunch());
        var duo=lobby.configure(a,solo.draft().token(),solo.draft().revision(),Settings.royale60(2));check(duo.canLaunch());
        lobby.launch(a,duo.draft().token(),duo.draft().revision());
        check(last.get().royale().stream().map(RoyaleMatch.Fighter::team).distinct().count()==30);
        check(last.get().royale().stream().filter(f->!f.bot()).allMatch(f->f.team()==0));
        available.set(true);var current=lobby.open(a);
        var standard=Settings.quick(INDIVIDUAL);var altered=new ArenaMatch.Rules(ArenaMatch.Variant.INDIVIDUAL,50,12000,150,false,100);
        var badWeapon=new Settings(INDIVIDUAL,Preset.CUSTOM,12,0,BotDifficulty.NORMAL,true,altered,Set.of("foreign:weapon"),false,true,false);rejects(()->lobby.configure(a,current.draft().token(),current.draft().revision(),badWeapon),IllegalArgumentException.class);
        var forgedQuick=new Settings(INDIVIDUAL,Preset.QUICK,12,0,BotDifficulty.NORMAL,true,altered,Set.of(),true,true,true);rejects(()->lobby.configure(a,current.draft().token(),current.draft().revision(),forgedQuick),IllegalArgumentException.class);
        var custom=lobby.configure(a,current.draft().token(),current.draft().revision(),new Settings(INDIVIDUAL,Preset.CUSTOM,12,0,BotDifficulty.NORMAL,true,altered,Set.of(),false,true,false));check(custom.canLaunch());lobby.launch(a,custom.draft().token(),custom.draft().revision());check(!last.get().progressionEligible());check(last.get().arena().stream().allMatch(f->f.side()==null));
        available.set(true);var preLeave=lobby.open(a);parties.leave(a);var newLeader=lobby.open(b);check(newLeader.leader());check(newLeader.draft().leader().equals(b));check(newLeader.draft().members().size()==1);rejects(()->lobby.launch(a,preLeave.draft().token(),preLeave.draft().revision()),SecurityException.class);parties.leave(b);lobby.prune();
        var fresh=lobby.open(b);check(!fresh.draft().token().equals(preLeave.draft().token()));check(!fresh.canLaunch());
        var exception=new AtomicReference<Throwable>();var thread=new Thread(()->{try{lobby.open(b);}catch(Throwable e){exception.set(e);}});thread.start();thread.join();check(exception.get() instanceof IllegalStateException);
        check(standard.rules().maxHealth()==100);System.out.println("PASS: "+checks+" checks (games lobby, permissions, team selection, launch validation and bot rosters)");
    }
}
