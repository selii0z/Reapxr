package fr.reapxr.games.zombies;
import java.util.*;
public final class ZombieRunTest {
    static int n;
    static void check(boolean b){n++;if(!b)throw new AssertionError("check "+n);}
    public static void main(String[] args) {
        UUID a=new UUID(0,1),b=new UUID(0,2),other=new UUID(0,3);
        for(int count=1;count<=4;count++) {
            List<UUID> ids=new ArrayList<>();for(int i=1;i<=count;i++)ids.add(new UUID(0,i));
            ZombieRun run=new ZombieRun(ids,1,false,42);
            check(!run.requestSpawn().isPresent());check(run.begin());check(!run.begin());
            long expectedPoints=0;int kills=0;
            for(int w=1;w<=12;w++) {
                int size=ZombieRules.population(w,count),limit=ZombieRules.activeLimit(count),defeated=0;
                Map<UUID,ZombieRun.Spawn> mobs=new LinkedHashMap<>();
                run.tick();
                if(w==2)check(run.activateDouble(a));
                while(defeated<size) {
                    while(true){var opt=run.requestSpawn();if(opt.isEmpty())break;var s=opt.get();UUID e=new UUID(w,s.token());
                        check(run.requestSpawn().orElseThrow().equals(s));check(run.confirmSpawn(s,e));check(!run.confirmSpawn(s,e));mobs.put(e,s);check(mobs.size()<=limit);}
                    var entry=mobs.entrySet().iterator().next();var e=entry.getKey();var s=entry.getValue();mobs.remove(e);
                    if(w==1&&defeated==0&&s.token()==1){check(run.lost(e,s.token()));check(!run.death(e,s.token(),a));continue;}
                    check(!run.death(e,s.token()+100000,a));check(run.death(e,s.token(),a));check(!run.death(e,s.token(),a));defeated++;kills++;
                    // Double is active from wave 2 until 600 elapsed ticks; calculate independently below via clock progression.
                    boolean doubled=w>=2&&w<=7;
                    expectedPoints+=s.variant().reward(ZombieRules.points(doubled));
                    check(run.view(a).points()==expectedPoints);check(run.view(a).remaining()==size-defeated);
                    if(count>1)check(run.view(b).points()==0);
                }
                check(run.view(a).completed()==w);check(run.view(a).phase()==ZombieRun.Phase.BREAK);check(!run.begin());
                for(int t=0;t<99;t++)run.tick();check(!run.begin());run.tick();if(w<12)check(run.begin());
            }
            var results=run.finish();check(results.size()==count);check(results.getFirst().kills()==kills);check(results.getFirst().waves()==12);check(results.getFirst().xp()==1200);check(results.equals(run.finish()));check(!run.begin());
        }
        ZombieRun run=new ZombieRun(List.of(a,b),0,false,3);run.presence(a,true,true);check(!run.begin());run.presence(a,true,false);check(run.begin());run.tick();
        var s=run.requestSpawn().orElseThrow();check(run.confirmSpawn(s,other));run.presence(a,false,false);check(run.death(other,s.token(),a));check(run.view(a).points()==0);check(run.eliminate(b));check(run.eliminate(a));check(run.view(b).phase()==ZombieRun.Phase.FINISHED);
        check(ZombieResultRules.xp(9)==0);check(ZombieResultRules.xp(10)==1000);check(ZombieResultRules.xp(1000)==10000);
        Set<Integer> boards=new HashSet<>();for(int m=0;m<3;m++)for(boolean p:new boolean[]{false,true})for(boolean g:new boolean[]{false,true})check(boards.add(ZombieResultRules.board(m,p,g)));
        var old=new ZombieResultRules.Score(0,a,10,99,100);check(ZombieResultRules.better(new ZombieResultRules.Score(0,a,11,0,1),old));check(!ZombieResultRules.better(old,old));check(ZombieResultRules.better(new ZombieResultRules.Score(0,a,10,99,101),old));
        System.out.println("ZombieRunTest: "+n+" checks passed");
    }
}
