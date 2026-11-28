package fr.reapxr.games.core;
import java.util.function.IntToLongFunction;
/** Pure rank model. Prestige 0=initial, 1..10=classic, 11=master. XP curve injected. */
public record MilitaryRank(int prestige,int level,long xp) {
    public MilitaryRank {
        if(prestige<0||prestige>11||level<1||level>(prestige==11?1000:55)||xp<0)throw new IllegalArgumentException("Invalid rank");
    }
    public static MilitaryRank initial(){return new MilitaryRank(0,1,0);}
    public int maxLevel(){return prestige==11?1000:55;}
    public boolean customClasses(){return prestige==11||level>=4;}
    public boolean unlocked(int requiredLevel){if(requiredLevel<1||requiredLevel>55)throw new IllegalArgumentException(); return prestige==11||level>=requiredLevel;}
    public boolean canPrestige(IntToLongFunction curve){return prestige<11&&level==55&&xp>=threshold(curve,55);}
    public MilitaryRank addXp(long gained,IntToLongFunction curve){
        if(gained<0)throw new IllegalArgumentException();
        int l=level;long total=Math.addExact(xp,gained);long required=threshold(curve,l);
        while(l<maxLevel()&&total>=required){total-=required;l++;required=threshold(curve,l);}
        if(l==maxLevel())total=Math.min(total,required);
        return new MilitaryRank(prestige,l,total);
    }
    public MilitaryRank nextPrestige(IntToLongFunction curve){
        if(!canPrestige(curve))throw new IllegalStateException("Prestige not available");
        return new MilitaryRank(prestige+1,1,0);
    }
    private static long threshold(IntToLongFunction curve,int level){long n=curve.applyAsLong(level);if(n<=0)throw new IllegalArgumentException("XP threshold must be positive");return n;}
}
