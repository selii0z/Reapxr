package fr.reapxr.games.zombies;

import java.util.Comparator;
import java.util.Objects;
import java.util.UUID;

/** Historical end-XP and personal leaderboard ordering, independent of SAPHXR. */
public final class ZombieResultRules {
    private ZombieResultRules() {}
    public static int xp(int waves) { return waves<10?0:Math.min(waves,100)*100; }
    public static int board(int map,boolean personal,boolean group) {
        if(map<0||map>2)throw new IllegalArgumentException("map");
        return map*4+(personal?2:0)+(group?1:0);
    }
    public record Score(int board,UUID player,int waves,int kills,long ticks) {
        public Score { Objects.requireNonNull(player); if(board<0||board>=12||waves<0||kills<0||ticks<=0)throw new IllegalArgumentException("score"); }
    }
    public static final Comparator<Score> ORDER=Comparator.comparingInt(Score::waves).reversed()
        .thenComparing(Comparator.comparingInt(Score::kills).reversed())
        .thenComparing(Comparator.comparingLong(Score::ticks).reversed()).thenComparing(Score::player);
    public static boolean better(Score candidate,Score previous) {
        Objects.requireNonNull(candidate);
        if(previous==null)return true;
        if(candidate.board()!=previous.board()||!candidate.player().equals(previous.player()))throw new IllegalArgumentException("different score key");
        return ORDER.compare(candidate,previous)<0;
    }
}
