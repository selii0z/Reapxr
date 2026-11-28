package fr.reapxr.games.zombies;

import fr.reapxr.games.core.*;
import java.io.IOException;
import java.time.*;
import java.util.*;

/** Shared durable progression lifecycle for a physical Zombies Host. Server thread only.
 * The common admission lease must already be held. Do not allocate a separate match counter. */
public final class ZombieProfileLifecycle {
    private final MilitaryProfileStore store;
    private final MilitaryProgressService profiles;
    private final ZombieProgress results;
    public ZombieProfileLifecycle(MilitaryProfileStore store,MilitaryProgressService profiles,ZombieProgress results){
        this.store=Objects.requireNonNull(store);this.profiles=Objects.requireNonNull(profiles);this.results=Objects.requireNonNull(results);
    }
    public long allocate()throws IOException{return store.allocateMatch();}
    public void enter(UUID player,UUID session,long sequence,int board,boolean eligible,LocalDate date)throws IOException{
        var profile=profiles.loadOrCreate(player,date,player.getLeastSignificantBits());
        if(profile.active()!=null){
            if(matches(profile,session,sequence,board)&&profile.active().eligible()==eligible)return;
            throw new IOException("Another profile session is active");
        }
        if(profile.statistics().lastSequence()>=sequence)throw new IOException("Already settled session");
        profiles.startZombie(player,sequence,session,board,eligible,date);
    }
    private static boolean matches(MilitaryProfile p,UUID session,long sequence,int board){
        var a=p.active();return a!=null&&a.id().equals(session)&&a.mode()==MilitaryChallenges.Mode.ZOMBIES&&a.map().equals("zombies:board_"+board)&&p.challenges().match()==sequence;
    }
    public void settle(UUID player,UUID session,long sequence,int board,Optional<ZombieRun.Result> result,Instant end,LocalDate date)throws IOException{
        Objects.requireNonNull(result);var p=store.read(player).orElse(null);
        if(result.isPresent()){
            var r=result.orElseThrow();if(!r.player().equals(player)||r.board()!=board||results.settle(sequence,session,r,end,date).isEmpty())throw new IOException("Missing or mismatched Zombies result");
            return;
        }
        // Entry may have failed before the profile was opened. Never close another match.
        if(p==null)return;
        if(p.active()==null){
            if(p.statistics().lastSequence()<sequence)return;
            if(p.statistics().history().stream().anyMatch(r->r.sequence()==sequence&&r.matchId().equals(session)&&r.mode()==MilitaryChallenges.Mode.ZOMBIES&&r.mapId().equals("zombies:board_"+board)&&r.outcome()==MilitaryStatistics.Outcome.INTERRUPTED))return;
            throw new IOException("Unexpected settled profile");
        }
        if(!matches(p,session,sequence,board))throw new IOException("Another profile session is active");
        var a=p.active();
        if(!profiles.finish(new MilitaryStatistics.Report(sequence,session,player,a.mode(),a.map(),end,0,MilitaryStatistics.Outcome.INTERRUPTED,a.eligible(),OptionalInt.empty(),MilitaryStatistics.Counts.empty(),0,Map.of(),0,0)))throw new IOException("Interrupted settlement not committed");
    }
}
