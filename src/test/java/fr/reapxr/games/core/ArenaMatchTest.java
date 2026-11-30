package fr.reapxr.games.core;
import java.util.*;
import static fr.reapxr.games.core.ArenaMatch.*;
public final class ArenaMatchTest {
    private static int checks;
    private static void ok(boolean b){checks++;if(!b)throw new AssertionError("arena check "+checks);}
    private static void reject(Runnable r){boolean caught=false;try{r.run();}catch(IllegalArgumentException|IllegalStateException e){caught=true;}ok(caught);}
    private static Score score(ArenaMatch m,UUID id){return m.scores().stream().filter(s->s.fighter().id().equals(id)).findFirst().orElseThrow();}
    private static void ticks(ArenaMatch m,int n,List<Set<UUID>> occ){for(int i=0;i<n;i++)m.tick(occ);}
    public static void main(String[] args){
        UUID a=UUID.randomUUID(),b=UUID.randomUUID(),c=UUID.randomUUID(),d=UUID.randomUUID();
        for(var mode:List.of(GameCoordinator.Mode.MATCH_A_MORT,GameCoordinator.Mode.DOMINATION)){
            ok(PvpGunDamage.convert(mode,8)==24);
            ok(PvpGunDamage.convert(mode,12)==36);
            ok(PvpGunDamage.convert(mode,20)==60);
            ok(PvpGunDamage.convert(mode,.01f)==1);
            ok(PvpGunDamage.convert(mode,Float.MAX_VALUE)==1000);
            for(float invalid:new float[]{0,-1,Float.NaN,Float.POSITIVE_INFINITY})
                ok(PvpGunDamage.convert(mode,invalid)==0);
        }
        ok(PvpGunDamage.convert(GameCoordinator.Mode.BATTLE_ROYALE,12)==60);
        ok(PvpGunDamage.convert(GameCoordinator.Mode.ZOMBIES,12)==0);
        ok(PvpGunDamage.convert(null,12)==0);
        var balanced=new ArenaMatch(Rules.standard(Variant.INDIVIDUAL),List.of(new Fighter(a,null,false),new Fighter(b,null,true)));
        balanced.start();
        int impact=PvpGunDamage.convert(GameCoordinator.Mode.MATCH_A_MORT,12);
        ok(!balanced.damage(a,b,impact,false).killed()&&score(balanced,b).health()==64);
        ok(!balanced.damage(a,b,impact,false).killed()&&score(balanced,b).health()==28);
        ok(balanced.damage(a,b,impact,false).killed()&&score(balanced,b).health()==0);
        var team=List.of(new Fighter(a,Side.BLUE,false),new Fighter(b,Side.RED,true),new Fighter(c,Side.BLUE,false),new Fighter(d,Side.RED,false));
        var r=new Rules(Variant.TEAM,2,10000,100,false,100);
        reject(()->new ArenaMatch(r,List.of(team.get(0),team.get(2))));reject(()->new ArenaMatch(r,List.of(team.get(0),team.get(0))));
        var m=new ArenaMatch(r,team);reject(()->m.damage(a,b,100,false));m.start();reject(m::start);
        ok(m.damage(a,c,100,false).dealt()==0);ok(score(m,c).health()==100);
        ok(m.damage(c,b,40,false).dealt()==40);var kill=m.damage(a,b,100,false);ok(kill.killed()&&kill.dealt()==60&&kill.assists().equals(Set.of(c)));
        ok(score(m,a).botKills()==1&&score(m,a).playerKills()==0);ok(score(m,b).deaths()==1&&score(m,c).assists()==1);ok(m.score(Side.BLUE)==1);
        ok(!m.respawn(b,true));ticks(m,59,List.of());ok(!m.respawn(b,true));m.tick(List.of());ok(!m.respawn(b,false));ok(m.respawn(b,true));ok(!m.respawn(b,true));
        ok(m.damage(a,b,100,false).dealt()==0);m.attack(b);ok(m.damage(a,b,100,false).killed());ok(m.status()==Status.FINISHED);ok(m.result().orElseThrow().winners().equals(Set.of(a,c)));reject(()->m.tick(List.of()));
        var health=new ArenaMatch(new Rules(Variant.TEAM,100,10000,100,true,100),team);health.start();ok(health.damage(a,c,20,false).friendly());ok(score(health,c).health()==80);ticks(health,99,List.of());ok(score(health,c).health()==80);health.tick(List.of());ok(score(health,c).health()==85);ticks(health,12,List.of());ok(score(health,c).health()==100);
        health.damage(a,c,100,false);ok(score(health,a).kills()==0&&health.score(Side.BLUE)==0);health.abandon(a);ok(score(health,a).present()==false);health.abandon(c);health.abandon(d);ok(health.result().orElseThrow().reason()==EndReason.NO_HUMANS);
        var ffa=new ArenaMatch(new Rules(Variant.INDIVIDUAL,1,1000,100,false,100),List.of(new Fighter(a,null,false),new Fighter(d,null,false)));ffa.start();ok(ffa.damage(a,d,100,false).killed());ok(ffa.result().orElseThrow().winners().equals(Set.of(a)));ok(score(ffa,a).playerKills()==1);
        var draw=new ArenaMatch(new Rules(Variant.INDIVIDUAL,5,2,100,false,100),List.of(new Fighter(a,null,false),new Fighter(d,null,false)));draw.start();ticks(draw,2,List.of());ok(draw.result().orElseThrow().draw()&&draw.result().orElseThrow().reason()==EndReason.TIME&&draw.result().orElseThrow().winners().isEmpty());
        var dom=new ArenaMatch(new Rules(Variant.DOMINATION,2,10000,100,false,100),team);dom.start();
        reject(()->dom.tick(List.of(Set.of(a),Set.of(a),Set.of())));ok(dom.elapsed()==0);reject(()->dom.tick(List.of(Set.of())));
        ticks(dom,70,List.of(Set.of(a,c),Set.of(),Set.of()));ok(Math.abs(dom.objectives().getFirst().progress()-.5)<1e-8);
        ticks(dom,50,List.of(Set.of(a,b,c),Set.of(),Set.of()));ok(dom.objectives().getFirst().contested());ok(Math.abs(dom.objectives().getFirst().progress()-.5)<1e-8);
        ticks(dom,70,List.of(Set.of(a,c),Set.of(),Set.of()));ok(dom.objectives().getFirst().owner()==DominationPoint.Team.BLUE);ok(score(dom,a).captures()==1&&score(dom,c).captures()==1);ok(dom.score(Side.BLUE)==0);
        ticks(dom,10,List.of(Set.of(),Set.of(),Set.of()));ok(dom.score(Side.BLUE)==1);ticks(dom,100,List.of(Set.of(),Set.of(),Set.of()));ok(dom.result().orElseThrow().reason()==EndReason.SCORE&&dom.result().orElseThrow().blue()==2);
        var big=new ArenaMatch(Rules.standard(Variant.GRANDE_DOMINATION),team);ok(big.objectives().size()==5);big.start();big.abort();ok(big.result().orElseThrow().reason()==EndReason.ABORTED&&big.result().orElseThrow().winners().isEmpty());
        var rng=new Random(1);var candidates=List.of(new SafeSpawnSelector.Candidate("blocked",100,false,false,false),new SafeSpawnSelector.Candidate("visible",90,true,true,false),new SafeSpawnSelector.Candidate("occupied",80,false,true,true),new SafeSpawnSelector.Candidate("near",5,false,true,false),new SafeSpawnSelector.Candidate("safe",50,false,true,false));
        ok(SafeSpawnSelector.select(candidates,15,rng).orElseThrow().id().equals("safe"));ok(SafeSpawnSelector.select(candidates,60,rng).isEmpty());
        ok(BotDifficulty.DEBUTANT.xp(101)==50);ok(BotDifficulty.NORMAL.xp(101)==101);ok(BotDifficulty.CONFIRME.xp(100)==125);ok(BotDifficulty.VETERAN.xp(100)==150);ok(BotDifficulty.ELITE.xp(100)==200);reject(()->BotDifficulty.ELITE.xp(-1));
        var report=MilitaryReportFactory.arena(1,UUID.randomUUID(),a,"terminal",java.time.Instant.EPOCH,true,m,MilitaryReportFactory.Extra.empty());
        ok(report.counts().kills()==2&&report.counts().get(MilitaryStatistics.Metric.DAMAGE)==160);ok(report.bestStreak()==2&&report.outcome()==MilitaryStatistics.Outcome.WIN);reject(()->MilitaryReportFactory.arena(1,UUID.randomUUID(),b,"terminal",java.time.Instant.EPOCH,true,m,MilitaryReportFactory.Extra.empty()));
        var left=MilitaryReportFactory.arena(2,UUID.randomUUID(),a,"terminal",java.time.Instant.EPOCH,true,health,MilitaryReportFactory.Extra.empty());ok(left.outcome()==MilitaryStatistics.Outcome.LEFT&&left.ticks()==112);
        var capture=MilitaryReportFactory.arena(3,UUID.randomUUID(),a,"terminal",java.time.Instant.EPOCH,true,dom,MilitaryReportFactory.Extra.empty());ok(capture.counts().get(MilitaryStatistics.Metric.CAPTURES)==1&&capture.mode()==MilitaryChallenges.Mode.DOMINATION);
        System.out.println("PASS: "+checks+" checks (arena rules, spawn selection, difficulty XP)");
    }
}
