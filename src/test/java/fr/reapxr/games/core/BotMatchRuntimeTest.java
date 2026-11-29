package fr.reapxr.games.core;
import java.util.*;
import java.io.*;
import static fr.reapxr.games.core.BotBrain.*;

public final class BotMatchRuntimeTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    static final Pos POS=new Pos(0,0,0);
    static class Port implements BotMatchRuntime.Port {
        final List<BotScheduler.Plan> actions=new ArrayList<>();final Map<UUID,BotMatchRuntime.Senses> senses=new HashMap<>();
        int observed,attempted,idled;boolean safe,placed=true;UUID lastSpawn;boolean fail;
        public Optional<BotMatchRuntime.Senses> observeBot(UUID session,UUID id,long tick)throws IOException{observed++;if(fail)throw new IOException("observe");return Optional.ofNullable(senses.get(id));}
        public void executeBot(UUID session,BotScheduler.Plan plan){actions.add(plan);}
        public void idleBot(UUID session,UUID id){idled++;}
        public List<SafeSpawnSelector.Candidate> spawnCandidates(UUID session,UUID id){return List.of(new SafeSpawnSelector.Candidate("bad",50,true,true,false),new SafeSpawnSelector.Candidate("close",2,false,true,false),new SafeSpawnSelector.Candidate("good",30,false,safe,false));}
        public boolean placeRespawn(UUID session,UUID id,String candidate){check(candidate.equals("good"));attempted++;lastSpawn=id;return placed;}
    }
    static BotMatchRuntime.Senses sense(List<Enemy> enemies,List<Ally> allies,List<Site> sites,int ammo,int reserve){return new BotMatchRuntime.Senses(POS,ammo,reserve,false,false,enemies,allies,sites);}
    static void step(ArenaMatch arena,BotMatchRuntime runtime)throws IOException{arena.tick(List.of());runtime.advance();}
    static ArenaMatch.Score score(ArenaMatch arena,UUID id){return arena.scores().stream().filter(s->s.fighter().id().equals(id)).findFirst().orElseThrow();}
    public static void main(String[] args)throws Exception{
        UUID human=new UUID(0,1),bot=new UUID(0,2),ally=new UUID(0,3),foreign=new UUID(0,4);var port=new Port();
        var a=new ArenaMatch(ArenaMatch.Rules.standard(ArenaMatch.Variant.TEAM),List.of(new ArenaMatch.Fighter(human,ArenaMatch.Side.BLUE,false),new ArenaMatch.Fighter(bot,ArenaMatch.Side.RED,true),new ArenaMatch.Fighter(ally,ArenaMatch.Side.RED,true)));
        var r=new BotMatchRuntime(UUID.randomUUID(),a,null,BotDifficulty.ELITE,port,new Random(1));r.advance();check(port.observed==0);a.start();
        port.senses.put(bot,sense(List.of(new Enemy(ally,new Pos(1,0,0),true),new Enemy(foreign,new Pos(1,0,0),true),new Enemy(human,new Pos(4,0,0),true)),List.of(new Ally(human,POS,false)),List.of(),20,40));
        for(int i=0;i<8;i++)step(a,r);check(!port.actions.isEmpty());check(port.idled>0);check(port.actions.stream().allMatch(p->p.bot().equals(bot)&&p.decision().action()==Action.FIRE&&p.decision().target().orElseThrow().equals(human)));
        port.actions.clear();int idleBefore=port.idled;a.damage(human,bot,100,false);check(score(a,bot).health()==0);for(int i=0;i<59;i++)step(a,r);check(port.attempted==0);check(port.actions.isEmpty());check(port.idled>=idleBefore+59);step(a,r);check(port.attempted==0);check(score(a,bot).health()==0);
        port.safe=true;port.placed=false;step(a,r);check(port.attempted==1);check(score(a,bot).health()==0);port.placed=true;step(a,r);check(port.lastSpawn.equals(bot));check(score(a,bot).health()==100);check(score(a,bot).protectedUntil()==a.elapsed()+60);check(a.damage(human,bot,100,false).dealt()==0);
        a.abandon(bot);port.actions.clear();step(a,r);check(port.actions.isEmpty());check(score(a,bot).health()==0);check(port.attempted==2);a.abort();int seen=port.observed;r.advance();check(port.observed==seen);
        // An open arena must not strand a player in spectator mode.
        var open=new Port(){
            public boolean allowsExposedRespawn(){return true;}
            public boolean placeRespawn(UUID session,UUID id,String candidate){check(candidate.equals("bad"));attempted++;return true;}
        };
        var dom=new ArenaMatch(ArenaMatch.Rules.standard(ArenaMatch.Variant.TEAM),List.of(
            new ArenaMatch.Fighter(human,ArenaMatch.Side.BLUE,false),new ArenaMatch.Fighter(bot,ArenaMatch.Side.RED,true)));
        var dr=new BotMatchRuntime(UUID.randomUUID(),dom,null,BotDifficulty.NORMAL,open,new Random(4));
        dom.start();dom.damage(bot,human,100,false);
        for(int i=0;i<99;i++){step(dom,dr);}
        check(score(dom,human).health()==0&&open.attempted==0);
        step(dom,dr);
        check(score(dom,human).health()==100&&open.attempted==1);
        check(score(dom,human).protectedUntil()==dom.elapsed()+60);
        check(SafeSpawnSelector.fallback(List.of(new SafeSpawnSelector.Candidate("blocked",50,true,true,true),new SafeSpawnSelector.Candidate("void",90,false,false,false))).isEmpty());
        var roster=new ArrayList<RoyaleMatch.Fighter>();var spawns=new HashMap<UUID,GasZone.Position>();for(int i=1;i<=16;i++){UUID id=new UUID(0,i);roster.add(new RoyaleMatch.Fighter(id,i-1,i!=1));spawns.put(id,new GasZone.Position(i,0));}
        var br=new RoyaleMatch(1,roster,spawns,GasZone.standard(500,16,new Random(2)));var bp=new Port();var rr=new BotMatchRuntime(UUID.randomUUID(),null,br,BotDifficulty.NORMAL,bp,new Random(3));br.start();br.grantPlates(bot,1);
        bp.senses.put(bot,sense(List.of(),List.of(),List.of(),20,40));
        for(int i=0;i<45;i++){int previous=bp.observed;br.tick();rr.advance();check(bp.observed-previous<=10);}
        check(bp.idled>0);check(br.view(bot).armor()==150);check(br.view(bot).reserve()==0);check(bp.observed==450);
        bp.fail=true;br.tick();try{rr.advance();throw new AssertionError("expected failure");}catch(IOException expected){check(expected.getMessage().equals("observe"));}
        System.out.println("PASS: "+checks+" checks (bot runtime, roster filtering, safe respawns, BR plates, budget and errors)");
    }
}
