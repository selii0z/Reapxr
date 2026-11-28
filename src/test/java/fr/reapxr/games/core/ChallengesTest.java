package fr.reapxr.games.core;
import java.time.LocalDate;
import java.util.*;
import static fr.reapxr.games.core.MilitaryChallenges.*;
public final class ChallengesTest {
    static int checks;
    static void ok(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    static void rejects(Runnable r){boolean caught=false;try{r.run();}catch(IllegalStateException|IllegalArgumentException ex){caught=true;}ok(caught);}
    public static void main(String[] args){
        var date=LocalDate.of(2026,11,26);long seed=31;var ledger=new MilitaryChallenges(date,seed,l->1000000000L);
        ok(CATALOG.size()==350);ok(CATALOG.stream().map(Challenge::id).distinct().count()==350);
        for(var c:CATALOG){ok(c.target()>0&&c.xp()>0);ok(challenge(c.id()).equals(c));}
        ok(CATALOG.stream().filter(c->c.period()==Period.DAILY).count()==100);ok(CATALOG.stream().filter(c->c.period()==Period.WEEKLY).count()==50);ok(CATALOG.stream().filter(c->c.period()==Period.PERMANENT).count()==200);
        for(int i=0;i<365;i++){var d=date.plusDays(i);for(var p:List.of(Period.DAILY,Period.WEEKLY)){var rot=rotation(p,d,seed);ok(rot.size()==(p==Period.DAILY?3:5));ok(rot.equals(rotation(p,d,seed)));ok(rot.stream().map(c->c.scope()+":"+c.metric()).distinct().count()==rot.size());if(p==Period.WEEKLY)ok(rot.equals(rotation(p,week(d),seed)));}}
        ok(MilitaryCosmetics.CATALOG.size()==170);for(var kind:MilitaryCosmetics.Kind.values())ok(MilitaryCosmetics.CATALOG.stream().filter(c->c.kind()==kind).count()==switch(kind){case OPERATOR->20;case TITLE->100;case CALLING_CARD->50;});
        ok(MilitaryCosmetics.CATALOG.stream().map(MilitaryCosmetics.Cosmetic::id).distinct().count()==170);ok(MilitaryCosmetics.owned(ledger.snapshot()).equals(Set.of("operator_001")));ok(MilitaryCosmetics.defaults(ledger.snapshot()).operator().equals("operator_001"));rejects(()->MilitaryCosmetics.select(ledger.snapshot(),"operator_020",null,null));rejects(()->MilitaryCosmetics.select(ledger.snapshot(),null,"operator_001",null));
        ledger.start(1);rejects(()->ledger.start(2));rejects(()->ledger.apply(1,2,date,Mode.ROYALE,Map.of(),Map.of(),0,true));
        var all=new EnumMap<Metric,Long>(Metric.class);for(var m:Metric.values())all.put(m,1000000000L);
        var m=Map.of(Medal.HEADSHOT,5L);var a=ledger.apply(1,1,date,Mode.DOMINATION,all,m,100,true);ok(a.applied()&&!a.unlocked().isEmpty());ok(a.unlocked().stream().noneMatch(c->c.scope()==Scope.ROYALE||c.scope()==Scope.DEATHMATCH));ok(a.xp()==100+a.unlocked().stream().mapToLong(Challenge::xp).sum());ok(a.snapshot().rank().xp()==a.xp());ok(a.snapshot().medals().get(Medal.HEADSHOT)==5);
        ok(MilitaryCosmetics.owned(a.snapshot()).contains("title_004"));ok(MilitaryCosmetics.select(a.snapshot(),"operator_001","title_004",null).title().equals("title_004"));
        var duplicate=ledger.apply(1,1,date,Mode.DOMINATION,all,m,100,true);ok(!duplicate.applied()&&duplicate.xp()==0&&duplicate.snapshot().equals(a.snapshot()));
        var b=ledger.apply(1,2,date,Mode.DOMINATION,all,m,100,true);ok(b.unlocked().isEmpty()&&b.xp()==100);ok(b.snapshot().medals().get(Medal.HEADSHOT)==10);
        var c=ledger.apply(1,3,date,Mode.ROYALE,all,m,100,false);ok(c.applied()&&c.xp()==0&&c.snapshot().progress().equals(b.snapshot().progress())&&c.snapshot().medals().equals(b.snapshot().medals()));
        var restored=new MilitaryChallenges(c.snapshot(),l->1000000000L);ok(!restored.apply(1,3,date,Mode.ROYALE,all,m,100,true).applied());var d=restored.apply(1,4,date,Mode.ROYALE,all,Map.of(),0,true);ok(d.unlocked().stream().allMatch(ch->ch.scope()==Scope.ROYALE));
        var prior=restored.snapshot();rejects(()->restored.apply(1,5,date.minusDays(1),Mode.ROYALE,all,m,0,true));ok(prior.equals(restored.snapshot()));rejects(()->restored.apply(1,5,date,Mode.ROYALE,Map.of(Metric.KILLS,-1L),m,0,true));ok(prior.equals(restored.snapshot()));
        restored.close(1);ok(!restored.apply(1,5,date,Mode.ROYALE,all,m,100,true).applied());rejects(()->restored.start(1));restored.start(2);var f=restored.apply(2,1,date,Mode.DEATHMATCH,all,Map.of(),0,true);ok(f.unlocked().stream().allMatch(ch->ch.scope()==Scope.DEATHMATCH));ok(f.snapshot().completed().get(Period.PERMANENT)==200L);
        var before=restored.snapshot();restored.refresh(date.plusDays(1));ok(restored.snapshot().progress().keySet().stream().noneMatch(id->challenge(id).period()==Period.DAILY));ok(restored.snapshot().progress().entrySet().containsAll(before.progress().entrySet().stream().filter(e->challenge(e.getKey()).period()!=Period.DAILY).toList()));restored.refresh(date.plusDays(4));ok(restored.snapshot().progress().size()==200);ok(restored.snapshot().completed().equals(before.completed()));
        var r=new MilitaryChallenges(date,seed,l->1L);r.start(1);r.apply(1,1,date,Mode.DOMINATION,Map.of(),Map.of(),55,true);r.close(1);ok(r.snapshot().rank().canPrestige(l->1));r.prestige();ok(r.snapshot().rank().prestige()==1&&r.snapshot().highestRank()==56);ok(MilitaryCosmetics.owned(r.snapshot()).contains("operator_007"));ok(MilitaryCosmetics.owned(r.snapshot()).contains("operator_006"));
        ok(MilitaryChallenges.ordinal(new MilitaryRank(11,1000,0))==1605);
        System.out.println("PASS: "+checks+" checks (challenges, rotations, idempotent rewards, medals and cosmetics)");
    }
}
