package fr.reapxr.games.core;
import java.util.*;
import java.util.function.IntToLongFunction;
/** Independent per-weapon XP, challenge counters and unlocks. No prestige reset. */
public record WeaponProgress(int level,long xp,Map<Challenge,Long> counters) {
    public enum Challenge {
        ELIMINATIONS(500), HEADSHOTS(100), DOUBLE_KILLS(50), FIVE_KILL_STREAKS(25), NO_ACCESSORIES(100), AIMED(250), FULL_ACCESSORIES(200);
        public final long target;Challenge(long n){target=n;}
    }
    public WeaponProgress {if(level<1||level>50||xp<0)throw new IllegalArgumentException("Weapon progress");counters=Map.copyOf(counters);for(var e:counters.entrySet())if(e.getValue()<0||e.getValue()>e.getKey().target)throw new IllegalArgumentException("Challenge counter");}
    public static WeaponProgress initial(){return new WeaponProgress(1,0,Map.of());}
    public static long proposedCurve(int level){if(level<1||level>50)throw new IllegalArgumentException();return 500L+100L*(level-1);}
    private static long threshold(IntToLongFunction curve,int l){long n=curve.applyAsLong(l);if(n<=0)throw new IllegalArgumentException("XP curve");return n;}
    public WeaponProgress gain(long amount,IntToLongFunction curve){if(amount<0)throw new IllegalArgumentException("XP");int l=level;long total=Math.addExact(xp,amount);while(l<50&&total>=threshold(curve,l)){total-=threshold(curve,l);l++;}if(l==50)total=Math.min(total,threshold(curve,l));return new WeaponProgress(l,total,counters);}
    public WeaponProgress count(Challenge c,long amount){if(amount<0)throw new IllegalArgumentException("Challenge");var copy=new EnumMap<Challenge,Long>(Challenge.class);copy.putAll(counters);long current=copy.getOrDefault(c,0L);copy.put(c,current+Math.min(amount,c.target-current));return new WeaponProgress(level,xp,copy);}
    public boolean camouflageUnlocked(Challenge c){return counters.getOrDefault(c,0L)>=c.target;}
    public Set<Challenge> unlockedCamouflages(){var out=EnumSet.noneOf(Challenge.class);for(var c:Challenge.values())if(camouflageUnlocked(c))out.add(c);return Set.copyOf(out);}
}
