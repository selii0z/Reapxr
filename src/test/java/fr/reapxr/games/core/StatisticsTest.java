package fr.reapxr.games.core;
import java.time.Instant;
import java.util.*;
import static fr.reapxr.games.core.MilitaryStatistics.*;
import static fr.reapxr.games.core.MilitaryChallenges.Mode;
import static fr.reapxr.games.core.MilitaryLeaderboards.Category;

public final class StatisticsTest {
    private static int checks;
    private static void check(boolean yes){checks++;if(!yes)throw new AssertionError("Check "+checks);}
    private static void rejects(Runnable action){checks++;try{action.run();throw new AssertionError("Expected rejection "+checks);}catch(IllegalArgumentException|ArithmeticException expected){}}
    private static UUID uuid(long n){return new UUID(0,n);}
    private static Counts counts(long players,long bots,long deaths){return new Counts(Map.of(Metric.PLAYER_KILLS,players,Metric.BOT_KILLS,bots,Metric.DEATHS,deaths,Metric.DAMAGE,100L*(players+bots),Metric.HEADSHOTS,players));}
    private static Report report(long seq,UUID player,Mode mode,Outcome out,boolean eligible,Counts c){return new Report(seq,uuid(seq+1000),player,mode,"map_a",Instant.ofEpochSecond(seq),1200,out,eligible,mode==Mode.ROYALE&&out==Outcome.WIN?OptionalInt.of(1):OptionalInt.empty(),c,c.kills(),Map.of("tacz:ak47",c),100,50);}
    public static void main(String[] args){
        UUID a=uuid(1),b=uuid(2),c=uuid(3);MilitaryStatistics book=new MilitaryStatistics(a);
        var r1=report(1,a,Mode.DOMINATION,Outcome.WIN,true,counts(3,5,2));
        check(book.record(r1));check(!book.record(r1));check(book.snapshot().global().played()==1);check(book.snapshot().global().counts().kills()==8);
        check(book.snapshot().global().counts().ratio()==4);check(book.snapshot().global().wins()==1);check(book.snapshot().global().winRate()==1);
        check(book.snapshot().mode(Mode.DOMINATION).counts().get(Metric.BOT_KILLS)==5);check(book.snapshot().mode(Mode.ROYALE).played()==0);
        check(book.snapshot().map(Mode.DOMINATION,"map_a").played()==1);check(book.snapshot().weapon("tacz:ak47").kills()==8);
        check(book.record(report(3,a,Mode.DEATHMATCH,Outcome.LEFT,true,counts(1,2,1))));check(book.snapshot().global().left()==1);check(book.snapshot().global().losses()==0);check(book.snapshot().global().winRate()==1);check(book.snapshot().global().counts().kills()==11);
        check(book.record(report(4,a,Mode.ROYALE,Outcome.WIN,true,counts(2,1,0))));check(book.snapshot().global().bestPlacement().orElse(0)==1);
        check(book.record(report(5,a,Mode.DOMINATION,Outcome.LOSS,false,counts(0,200,0))));check(book.snapshot().global().played()==3);check(book.snapshot().global().counts().kills()==14);check(book.snapshot().history().size()==4);
        check(book.record(report(6,a,Mode.DEATHMATCH,Outcome.LOSS,true,counts(0,0,3))));check(Math.abs(book.snapshot().global().winRate()-2.0/3)<1e-10);
        check(book.record(report(7,a,Mode.DEATHMATCH,Outcome.DRAW,true,counts(0,0,0))));check(book.snapshot().global().winRate()==.5);
        check(book.record(report(8,a,Mode.DOMINATION,Outcome.INTERRUPTED,true,counts(0,1,0))));check(book.snapshot().global().interrupted()==1);check(book.snapshot().global().winRate()==.5);
        check(book.snapshot().global().bestKills()==8);check(book.snapshot().global().bestStreak()==8);check(book.snapshot().global().bestDamage()==800);check(book.snapshot().global().militaryXp()==600);
        check(book.snapshot().recent(Optional.of(Mode.ROYALE)).size()==1);check(book.snapshot().recent(Optional.empty()).getFirst().sequence()==8);
        var saved=book.snapshot();book=new MilitaryStatistics(saved);check(book.snapshot().equals(saved));check(!book.record(r1));
        var target=book;rejects(()->target.record(report(9,b,Mode.ROYALE,Outcome.WIN,true,counts(1,1,1))));check(book.snapshot().equals(saved));
        rejects(()->new Counts(Map.of(Metric.DEATHS,-1L)));rejects(()->new Counts(Map.of(Metric.HEADSHOTS,1L)));
        rejects(()->new Report(9,uuid(100),a,Mode.DOMINATION,"map",Instant.EPOCH,1,Outcome.WIN,true,OptionalInt.of(1),counts(0,0,0),0,Map.of(),0,0));
        rejects(()->new Report(9,uuid(100),a,Mode.ROYALE,"map",Instant.EPOCH,1,Outcome.WIN,true,OptionalInt.of(2),counts(0,0,0),0,Map.of(),0,0));
        rejects(()->new Report(9,uuid(100),a,Mode.DOMINATION,"map",Instant.EPOCH,1,Outcome.WIN,true,OptionalInt.empty(),counts(0,0,0),1,Map.of(),0,0));
        rejects(()->new Report(9,uuid(100),a,Mode.DOMINATION,"map",Instant.EPOCH,1,Outcome.WIN,true,OptionalInt.empty(),counts(1,0,0),1,Map.of("weapon",counts(2,0,0)),0,0));
        var duplicate=new Report(99,r1.matchId(),a,r1.mode(),r1.mapId(),r1.endedAt(),r1.ticks(),r1.outcome(),true,r1.placement(),r1.counts(),r1.bestStreak(),r1.weapons(),r1.militaryXp(),r1.weaponXp());check(!book.record(duplicate));
        for(int i=9;i<=120;i++)check(book.record(report(i,a,Mode.DOMINATION,Outcome.WIN,true,counts(1,0,0))));
        check(book.snapshot().history().size()==HISTORY_LIMIT);check(book.snapshot().history().getFirst().sequence()==21);check(book.snapshot().global().played()==118);check(book.snapshot().global().counts().kills()==127);check(!book.record(r1));
        check(book.snapshot().weapon("tacz:ak47").kills()==127);check(book.snapshot().map(Mode.DOMINATION,"map_a").played()==114);
        var other=new MilitaryStatistics(b);other.record(report(1,b,Mode.DOMINATION,Outcome.WIN,true,counts(127,0,0)));var third=new MilitaryStatistics(c);
        var profiles=List.of(new MilitaryLeaderboards.Profile(book.snapshot(),new MilitaryRank(11,1,0),4,20),new MilitaryLeaderboards.Profile(other.snapshot(),new MilitaryRank(10,55,0),10,10),new MilitaryLeaderboards.Profile(third.snapshot(),MilitaryRank.initial(),0,0));
        var rows=MilitaryLeaderboards.rank(profiles,Category.KILLS,Optional.empty(),Optional.empty(),10);check(rows.size()==3);check(rows.get(0).position()==1&&rows.get(1).position()==1&&rows.get(2).position()==3);check(rows.get(0).player().equals(a));
        check(MilitaryLeaderboards.rank(profiles,Category.PLAYER_KILLS,Optional.empty(),Optional.empty(),10).getFirst().player().equals(b));
        check(MilitaryLeaderboards.rank(profiles,Category.PRESTIGE,Optional.empty(),Optional.empty(),10).getFirst().player().equals(a));
        check(MilitaryLeaderboards.rank(profiles,Category.MASTERED_WEAPONS,Optional.empty(),Optional.empty(),10).getFirst().player().equals(b));
        check(MilitaryLeaderboards.rank(profiles,Category.CHALLENGES,Optional.empty(),Optional.empty(),10).getFirst().player().equals(a));
        check(MilitaryLeaderboards.rank(profiles,Category.WINS,Optional.empty(),Optional.of(Set.of(b,c)),1).getFirst().player().equals(b));
        check(MilitaryLeaderboards.rank(profiles,Category.WINS,Optional.of(Mode.ROYALE),Optional.empty(),1).getFirst().player().equals(a));
        rejects(()->MilitaryLeaderboards.rank(profiles,Category.PRESTIGE,Optional.of(Mode.ROYALE),Optional.empty(),10));
        rejects(()->MilitaryLeaderboards.rank(List.of(profiles.getFirst(),profiles.getFirst()),Category.KILLS,Optional.empty(),Optional.empty(),10));
        rejects(()->MilitaryLeaderboards.rank(profiles,Category.KILLS,Optional.empty(),Optional.empty(),0));
        // A failed aggregation must not consume the sequence or mutate previously accepted records.
        var overflow=new MilitaryStatistics(a);var huge=new Counts(Map.of(Metric.DAMAGE,Long.MAX_VALUE));
        var hugeReport=new Report(1,uuid(901),a,Mode.DEATHMATCH,"map",Instant.EPOCH,0,Outcome.LEFT,true,OptionalInt.empty(),huge,0,Map.of(),0,0);
        overflow.record(hugeReport);var before=overflow.snapshot();rejects(()->overflow.record(report(2,a,Mode.DEATHMATCH,Outcome.WIN,true,counts(1,0,0))));check(overflow.snapshot().equals(before));
        System.out.println("PASS: "+checks+" checks (statistics, bounded history, records, leaderboards and replay protection)");
    }
}
