package fr.reapxr.games.core;

/** Arcade arena bot supply only. Never used for BR, humans or survival.
 * A fresh instance belongs to one equipped life; native reload is still required. */
public final class ArenaBotAmmo {
    public static final int EMPTY_DELAY=60;
    private final int pack;
    private long emptySince=-1;
    public ArenaBotAmmo(int pack){
        if(pack<=0)throw new IllegalArgumentException("Reserve pack");
        this.pack=pack;
    }
    public int recover(long tick,int loaded,int reserve,boolean busy){
        if(tick<0||loaded<0||reserve<0)throw new IllegalArgumentException("Ammo state");
        if(loaded>0||reserve>0||busy){emptySince=-1;return 0;}
        if(emptySince<0||tick<emptySince){emptySince=tick;return 0;}
        if(tick-emptySince<EMPTY_DELAY)return 0;
        emptySince=-1;return pack;
    }
    public void reset(){emptySince=-1;}
}
