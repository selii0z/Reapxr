package fr.reapxr.games.core;
import java.nio.file.*;
import java.io.IOException;
import java.util.*;
import java.time.*;
import static fr.reapxr.games.core.GameCoordinator.Mode;
import static fr.reapxr.games.core.HudProfiles.*;
public final class HudViewsTest {
    private static int checks;
    static void ok(boolean b){checks++;if(!b)throw new AssertionError("HUD check "+checks);}
    interface Attempt{void run()throws Exception;}
    static void rejects(Class<? extends Throwable> type,Attempt a)throws Exception{checks++;try{a.run();}catch(Throwable e){if(type.isInstance(e))return;throw new AssertionError(e);}throw new AssertionError("No rejection");}
    static final LocalDate DATE=LocalDate.of(2026,11,26);
    static MilitaryCombatEvents.Fighter f(UUID id,boolean bot,int team){return new MilitaryCombatEvents.Fighter(id,bot,team,Set.of(KillstreakTracker.Bonus.RECON),false);}
    static void scorePages(HudMatchViews.View v,UUID viewer){
        var board=v.scoreboard();var expected=board.stream().map(HudMatchViews.ScoreRow::id).toList();
        for(int capacity=1;capacity<=100;capacity++){
            var first=HudMatchViews.scorePage(v,viewer,capacity,0);var seen=new HashSet<UUID>();
            for(int i=0;i<first.pages();i++){
                var page=HudMatchViews.scorePage(v,viewer,capacity,i);ok(page.index()==i&&page.pages()==first.pages());
                ok(page.rows().size()+page.pinned().stream().count()<=capacity);
                for(var row:page.rows()){ok(row.rank()>=1&&row.rank()<=board.size());ok(board.get(row.rank()-1).equals(row.score()));ok(seen.add(row.score().id()));}
                if(page.pinned().isPresent()){var own=page.pinned().orElseThrow();ok(own.score().id().equals(viewer));ok(board.get(own.rank()-1).equals(own.score()));seen.add(viewer);}
            }
            ok(seen.equals(Set.copyOf(expected)));ok(HudMatchViews.scorePage(v,viewer,capacity,first.pages()).equals(first));
            if(capacity>1&&board.size()>capacity&&expected.contains(viewer))ok(first.pinned().isPresent());else ok(first.pinned().isEmpty());
        }
    }
    static HudMatchViews.View replaceBoard(HudMatchViews.View v,List<HudMatchViews.ScoreRow> board){
        return new HudMatchViews.View(v.mode(),v.tick(),v.health(),v.maxHealth(),v.armor(),v.plates(),v.cash(),v.kills(),v.deaths(),v.blue(),v.red(),v.limit(),v.individual(),v.leaderKills(),v.remainingTicks(),v.respawnTicks(),v.alive(),v.teamsAlive(),v.objectives(),v.allies(),v.markers(),v.gas(),v.contract(),v.ammo(),v.available(),v.feed(),v.notices(),board);
    }
    public static void main(String[] args)throws Exception{
        var operator=new UUID(0,1234);
        ok(HudMatchViews.botCallsign(operator).equals(HudMatchViews.botCallsign(new UUID(0,1234))));
        ok(HudMatchViews.botCallsign(operator).matches("[A-Za-z]+-[0-9]{4}"));
        ok(!HudMatchViews.botCallsign(operator).equals(HudMatchViews.botCallsign(new UUID(0,1235))));
        Path dir=Files.createTempDirectory("fo-hud-test");try{
            var h=new HudProfiles();var file=dir.resolve("hud.properties");var changed=new Placement(.99,.88,150,25,false);
            ok(HudProfiles.load(file).view(Mode.ZOMBIES).equals(h.view(Mode.ZOMBIES)));
            for(var mode:Mode.values())ok(h.view(mode).keySet().equals(HudProfiles.supported(mode)));
            h.set(Mode.BATTLE_ROYALE,Element.MINIMAP,changed);ok(!h.view(Mode.DOMINATION).get(Element.MINIMAP).equals(changed));
            h.set(Mode.ZOMBIES,Element.WAVE,new Placement(.2,.3,60,55,true));h.save(file);var restored=HudProfiles.load(file);
            for(var mode:Mode.values())ok(h.view(mode).equals(restored.view(mode)));
            restored.reset(Mode.BATTLE_ROYALE);ok(!restored.view(Mode.BATTLE_ROYALE).get(Element.MINIMAP).equals(changed));ok(restored.view(Mode.ZOMBIES).equals(h.view(Mode.ZOMBIES)));
            rejects(IllegalArgumentException.class,()->h.set(Mode.ZOMBIES,Element.GAS,changed));rejects(IllegalArgumentException.class,()->new Placement(Double.NaN,0,100,100,true));rejects(IllegalArgumentException.class,()->new Placement(1.1,0,100,100,true));rejects(IllegalArgumentException.class,()->new Placement(0,0,151,100,true));rejects(IllegalArgumentException.class,()->new Placement(0,0,100,9,true));
            var pix=changed.pixels(320,180,120,100);ok(pix.x()+pix.width()<=320&&pix.y()+pix.height()<=180&&!pix.visible()&&pix.alpha()==.25);
            var tiny=changed.pixels(20,12,120,100);ok(tiny.width()<=20&&tiny.height()<=12);rejects(IllegalArgumentException.class,()->changed.pixels(0,12,1,1));
            rejects(UnsupportedOperationException.class,()->h.view(Mode.ZOMBIES).clear());Files.writeString(file,"schema=2\n");rejects(IOException.class,()->HudProfiles.load(file));Files.writeString(file,"schema=1\nZOMBIES.WAVE=0,0,100,100,maybe\n");rejects(IOException.class,()->HudProfiles.load(file));
            h.save(file);ok(HudProfiles.load(file).view(Mode.BATTLE_ROYALE).equals(h.view(Mode.BATTLE_ROYALE)));
            try(var store=new MilitaryProfileStore(dir.resolve("profiles"))){
                var cat=ArmoryCatalog.base();var svc=new MilitaryProgressService(store,cat,l->100000,WeaponProgress::proposedCurve);var a=UUID.randomUUID();var b=UUID.randomUUID();var c=UUID.randomUUID();var id=UUID.randomUUID();long seq=store.allocateMatch();
                for(UUID p:List.of(a,b)){svc.loadOrCreate(p,DATE,42);svc.start(p,seq,id,MilitaryChallenges.Mode.DOMINATION,"terminal",true,DATE);}
                var e=new MilitaryCombatEvents(seq,id,MilitaryChallenges.Mode.DOMINATION,false,BotDifficulty.NORMAL,cat,svc,List.of(f(a,false,0),f(b,false,0),f(c,true,1)));
                var m=new ArenaMatch(ArenaMatch.Rules.standard(ArenaMatch.Variant.DOMINATION),List.of(new ArenaMatch.Fighter(a,ArenaMatch.Side.BLUE,false),new ArenaMatch.Fighter(b,ArenaMatch.Side.BLUE,false),new ArenaMatch.Fighter(c,ArenaMatch.Side.RED,true)));m.start();var bridge=new ArenaCombatBridge(m,e);
                var positions=Map.of(a,new GasZone.Position(1,1),b,new GasZone.Position(5,5),c,new GasZone.Position(9,9));var ammo=new HudMatchViews.Ammo("tacz:m4a1",20,80);var notices=List.of(new MilitaryCombatEvents.Notice(a,"hit",0),new MilitaryCombatEvents.Notice(b,"secret",50));
                var v=HudMatchViews.arena(m,e,a,positions,ammo,notices);ok(v.mode()==Mode.DOMINATION&&v.health()==100&&v.maxHealth()==100);ok(v.markers().size()==2&&v.markers().stream().noneMatch(x->x.id().equals(c)));ok(v.allies().size()==1&&v.allies().getFirst().id().equals(b));ok(v.notices().size()==1&&v.notices().getFirst().actor().equals(a));ok(v.ammo().orElseThrow().equals(ammo));ok(v.scoreboard().size()==3);ok(v.objectives().size()==3&&v.limit()==200);ok(v.remainingTicks()==18000);rejects(IllegalArgumentException.class,()->HudMatchViews.arena(m,e,c,positions,ammo,notices));rejects(IllegalArgumentException.class,()->HudMatchViews.arena(m,e,UUID.randomUUID(),positions,ammo,notices));
                ok(HudMatchViews.arenaCue(null,v)==HudMatchViews.ArenaCue.HIT);
                ok(HudMatchViews.arenaCue(v,v)==HudMatchViews.ArenaCue.NONE);
                for(int i=0;i<200;i++)bridge.tick(List.of(Set.of(a),Set.of(),Set.of()),DATE);v=HudMatchViews.arena(m,e,a,positions,ammo,notices);ok(v.objectives().getFirst().owner()==DominationPoint.Team.BLUE);ok(v.remainingTicks()==17800);
                var beforeKill=v;
                bridge.tick(List.of(Set.of(),Set.of(),Set.of()),DATE);
                bridge.hit(a,c,100,false,MilitaryCombatEvents.Cause.GUN,new MilitaryCombatEvents.Gun("tacz:m4a1",true,true,false),true,DATE);
                v=HudMatchViews.arena(m,e,a,positions,ammo,List.of());
                ok(v.kills()==1&&v.feed().size()==1&&v.feed().getFirst().headshot());ok(v.scoreboard().getFirst().id().equals(a));
                ok(HudMatchViews.arenaCue(beforeKill,v)==HudMatchViews.ArenaCue.KILL);
                var withHeadshot=HudMatchViews.arena(m,e,a,positions,ammo,List.of(new MilitaryCombatEvents.Notice(a,"medal:HEADSHOT",0),new MilitaryCombatEvents.Notice(a,"headshot",0)));
                ok(HudMatchViews.arenaCue(beforeKill,withHeadshot)==HudMatchViews.ArenaCue.HEADSHOT);
                var beforeDeath=v;
                for(int i=0;i<60;i++)bridge.tick(List.of(Set.of(),Set.of(),Set.of()),DATE);ok(m.respawn(c,true));bridge.hit(c,a,100,false,MilitaryCombatEvents.Cause.GUN,new MilitaryCombatEvents.Gun("tacz:m4a1",true,true,false),false,DATE);v=HudMatchViews.arena(m,e,a,positions,null,notices);ok(v.health()==0&&v.respawnTicks()==60&&v.markers().stream().noneMatch(x->x.id().equals(a)));ok(v.ammo().isEmpty());
                ok(HudMatchViews.arenaCue(beforeDeath,v)==HudMatchViews.ArenaCue.DEATH);
                var eliminated=v;
                for(int i=0;i<60;i++)bridge.tick(List.of(Set.of(),Set.of(),Set.of()),DATE);
                ok(m.respawn(a,true));
                var returned=HudMatchViews.arena(m,e,a,positions,ammo,List.of());
                ok(HudMatchViews.arenaCue(eliminated,returned)==HudMatchViews.ArenaCue.RESPAWN);
                ok(HudMatchViews.arenaCue(returned,eliminated)==HudMatchViews.ArenaCue.NONE);
                // Separate FFA session: never expose other players' positions.
                UUID x=UUID.randomUUID(),y=UUID.randomUUID();var ff=new ArenaMatch(ArenaMatch.Rules.standard(ArenaMatch.Variant.INDIVIDUAL),List.of(new ArenaMatch.Fighter(x,null,false),new ArenaMatch.Fighter(y,null,true)));ff.start();var fe=new MilitaryCombatEvents(store.allocateMatch(),UUID.randomUUID(),MilitaryChallenges.Mode.DEATHMATCH,true,BotDifficulty.NORMAL,cat,svc,List.of(f(x,false,0),f(y,true,1)));
                var fv=HudMatchViews.arena(ff,fe,x,Map.of(x,new GasZone.Position(1,1),y,new GasZone.Position(2,2)),null,List.of());ok(fv.individual()&&fv.limit()==30&&fv.markers().size()==1&&fv.allies().isEmpty());
                // Real BR model: only own squad positions and economy.
                var fighters=new ArrayList<RoyaleMatch.Fighter>();var ef=new ArrayList<MilitaryCombatEvents.Fighter>();var pos=new HashMap<UUID,GasZone.Position>();
                for(int i=0;i<16;i++){UUID p=UUID.randomUUID();fighters.add(new RoyaleMatch.Fighter(p,i/2,i!=0));ef.add(f(p,i!=0,i/2));pos.put(p,new GasZone.Position(i,0));}
                UUID me=fighters.getFirst().id(),ally=fighters.get(1).id(),enemy=fighters.get(2).id();var br=new RoyaleMatch(2,fighters,pos,GasZone.standard(500,16,new Random(1)));br.start();var be=new MilitaryCombatEvents(store.allocateMatch(),UUID.randomUUID(),MilitaryChallenges.Mode.ROYALE,false,BotDifficulty.NORMAL,cat,svc,ef);
                br.credit(me,4000);br.grantPlates(me,3);br.startContract(me,RoyaleEconomy.ContractType.values()[0],3,1000);var bv=HudMatchViews.royale(br,be,me,pos,null,List.of());ok(bv.mode()==Mode.BATTLE_ROYALE&&bv.armor()==100&&bv.plates()==3&&bv.cash()==4000);ok(bv.alive()==16&&bv.teamsAlive()==8&&bv.gas().isPresent()&&bv.contract().isPresent());ok(bv.markers().size()==2&&bv.markers().stream().noneMatch(t->t.id().equals(enemy)));ok(bv.allies().getFirst().id().equals(ally));ok(bv.available().isEmpty());ok(bv.scoreboard().size()==2&&bv.scoreboard().stream().noneMatch(r->r.id().equals(enemy)));
                br.hit(enemy,ally,250);bv=HudMatchViews.royale(br,be,me,pos,null,List.of());ok(bv.allies().getFirst().downed()&&bv.markers().stream().anyMatch(t->t.id().equals(ally)&&t.downed()));
                ok(HudMatchViews.arenaCue(null,bv)==HudMatchViews.ArenaCue.NONE);
                scorePages(bv,me);scorePages(bv,enemy); // an enemy cannot be added by pagination
                var big=new ArrayList<HudMatchViews.ScoreRow>();for(int i=0;i<100;i++)big.add(new HudMatchViews.ScoreRow(i==99?a:new UUID(1,i),i!=99,i%2,100-i,i,0,true));
                var bigView=replaceBoard(v,big);scorePages(bigView,a);scorePages(replaceBoard(v,List.of()),a);
                rejects(IllegalArgumentException.class,()->HudMatchViews.scorePage(bigView,a,0,0));rejects(IllegalArgumentException.class,()->HudMatchViews.scorePage(bigView,a,101,0));rejects(IllegalArgumentException.class,()->HudMatchViews.scorePage(bigView,a,10,-1));
                br.leave(me);rejects(IllegalArgumentException.class,()->HudMatchViews.royale(br,be,me,pos,null,List.of()));
            }
        }finally{try(var files=Files.walk(dir)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS: "+checks+" checks (HUD profiles, persistence, combat projections, private markers and notifications)");
    }
}
